package com.mitahv.mobile.data

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

private val playerLevelPattern = Regex("""\bLv\.\s*([\d,]+)\b""", RegexOption.IGNORE_CASE)
/** Extracts a player level from the level readout. No parameters.
 * @receiver Document returned by the game. @return Int? for a recognized level. Callers: parsePageResponse and BattlePageParser.
 */
internal fun Document.hvPlayerLevel(): Int? = selectFirst("#level_readout").hvText().hvPlayerLevel()

/** Extracts the number from the raw level readout. No parameters.
 * @receiver String displayed by the server. @return Int? for a recognized level. Callers: Document.hvPlayerLevel, CharacterPageParser.parse and OverviewHeader.
 */
internal fun String.hvPlayerLevel(): Int? = playerLevelPattern.find(this)
    ?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()

/**
 * Reads native HTML text and decodes HV's caseless 10px and 12px bitmap alphabets.
 * @receiver Nullable [Element] containing the page text.
 * @param title Whether bitmap words form a proper name.
 * @return Decoded [String], preserving the case of literal HTML text.
 * Callers: HV page parsers including BattlePageParser and CharacterSectionsParser.
 */
internal fun Element?.hvText(title: Boolean = false): String {
    if (this == null) return ""
    if (childrenSize() == 0) return classGlyph(this)?.let { bitmapCase(it, title) } ?: inlineGlyph(this) ?: text()
    // Ordinary HTML text can be read directly. Only sprite text needs a mutable copy for decoding.
    if (stream().noneMatch { node -> node.childrenSize() == 0 &&
            (classGlyph(node) != null || inlineGlyph(node) != null) }) return text()
    val copy = clone()
    decodeBitmapText(copy, title)
    return copy.text()
}

/** 读取角色面板属性，连字符后的词及触发条件按面板惯例使用小写。
 * @receiver Element，属性名单元格。无参数。@return String，与角色面板一致的属性名。
 * Callers: CharacterSectionsParser.equipment、CharacterPageParser.parse。
 */
internal fun Element.hvStatLabel(): String {
    val label = hvText(title = true)
    val suffix = label.indexOfAny(listOf("-", " On "))
    return if (suffix < 0) label else label.take(suffix) + label.drop(suffix).lowercase()
}

/**
 * Replaces sprite runs with text in a cloned DOM tree.
 * @param element [Element] containing sprites or nested layout.
 * @param title Whether the text is a proper name.
 * @return [Unit]. Updates the clone in place.
 * Callers: HvHtmlText.kt:hvText and recursive descent.
 */
private fun decodeBitmapText(element: Element, title: Boolean) {
    val children = element.children()
    val glyphs = children.map { classGlyph(it) ?: inlineGlyph(it) }
    if (children.isNotEmpty() && element.ownText().isBlank() && glyphs.all { it != null }) {
        // Whitespace between sprite elements is layout only; c39/c59 encode real spaces.
        // common.get_dynamic_digit_string() emits digits backwards and floats them right.
        val visualOrder = if (children.all {
                FLOAT_RIGHT.containsMatchIn(it.attr("style")) && inlineGlyph(it) != null
            }) glyphs.asReversed() else glyphs
        element.text(bitmapCase(visualOrder.joinToString(""), title))
        return
    }
    children.toList().forEach { child ->
        val glyph = classGlyph(child) ?: inlineGlyph(child)
        if (glyph != null) child.replaceWith(TextNode(glyph)) else decodeBitmapText(child, title)
    }
}

/**
 * Reads the character encoded by a CSS sprite.
 * @param element [Element] to inspect for a glyph class.
 * @return Glyph [String], or null for ordinary elements.
 * Callers: HvHtmlText.kt:hvText, decodeBitmapText.
 */
private fun classGlyph(element: Element): String? {
    if (!element.hasAttr("class") || element.childrenSize() != 0) return null
    val name = element.classNames().firstOrNull { GLYPH_CLASS.matches(it) } ?: return null
    if (element.ownText().isNotBlank()) return null
    return when (name[1]) {
        '2', '4' -> PUNCTUATION_GLYPHS.getOrNull(name[2].digitToInt(36))?.toString()
        '3', '5' -> if (name[2] == '9') " " else name[2].toString()
        else -> null
    }
}

private val BITMAP_WORD = Regex("""\bn/a\b|[a-z]+(?:'[a-z]+)*""")
private val BITMAP_TERMS = listOf("HP", "MP", "SP", "OC", "AP", "XP", "EXP", "GP", "HV",
    "STR", "DEX", "AGI", "END", "INT", "WIS", "ST", "PFUDOR", "IWBTH", "Lv", "Hath", "Credits",
    "GrindFest", "Isekai", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "C", "N/A")
    .associateBy { it.lowercase() }

/**
 * Supplies readable casing for a run of sprites, which encode one glyph per letter.
 * @param text [String] assembled from glyphs in visual order.
 * @param title Boolean indicating title case for names and stat labels.
 * @return Formatted [String] with conventional game abbreviations.
 * Callers: HvHtmlText.kt:hvText, decodeBitmapText.
 */
private fun bitmapCase(text: String, title: Boolean): String {
    return BITMAP_WORD.replace(text) { word ->
        val index = word.range.first
        if (word.value == "x" && index > 0 && text[index - 1].isDigit()) return@replace "x"
        val sentenceStart = index == 0 || (index >= 2 && text[index - 1] == ' ' && text[index - 2] in ".!?")
        BITMAP_TERMS[word.value] ?: if (sentenceStart || title)
            word.value.replaceFirstChar(Char::uppercaseChar) else word.value
    }
}

private fun inlineGlyph(element: Element): String? {
    if (!element.hasAttr("style") || element.childrenSize() != 0) return null
    val style = element.attr("style")
    val height = FONT_IMAGE.find(style)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    if (element.ownText().isNotBlank()) return null
    val offset = FONT_POSITION.find(style)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    if (offset > 0 || -offset % height != 0) return null
    return PUNCTUATION_GLYPHS.getOrNull(-offset / height)?.toString()
}

// Sprite row indices come from hvg.css and /y/font/12b.png; punctuation indices
// 10, 11, 15, 16 and 22 are also explicit in hvc.js get_dynamic_digit_string().
private const val PUNCTUATION_GLYPHS = "0123456789.,!?%+-=/\\'\":;()[]_"
private val GLYPH_CLASS = Regex("c(?:[24][0-9a-s]|[35][9a-z])")
private val FLOAT_RIGHT = Regex("float\\s*:\\s*right", RegexOption.IGNORE_CASE)
private val FONT_IMAGE = Regex("url\\([^)]*/font/(10|12)[bgary]\\.png[^)]*\\)", RegexOption.IGNORE_CASE)
private val FONT_POSITION = Regex("(?:background-position\\s*:\\s*|url\\([^)]*\\)\\s*)0(?:px)?\\s+(-?\\d+)(?:px)?", RegexOption.IGNORE_CASE)

/** 按页面文本规则读取说明片段，纯文本直接由 Jsoup 的文本节点规范化空白。
 * @param value String，说明或分类片段。
 * @param decodeGlyphs Boolean，是否把游戏的图片字形转换为文字。
 * @return String，规范化后的可见文字。
 * Callers: BazaarSectionsParser.Page.shop、mail、CharacterSectionsParser.inventory、abilities。
 */
internal fun fragmentText(value: String, decodeGlyphs: Boolean = false): String {
    if (value.isEmpty()) return ""
    if ('<' !in value && '&' !in value && '\u0000' !in value) return TextNode(value).text().trim { it <= ' ' }
    val document = Jsoup.parseBodyFragment(value)
    return if (decodeGlyphs) document.hvText() else document.text()
}

/** 只提取指定函数调用中的字符串字面量及转义字符，不执行脚本。
 * @param call String，控件的提示事件文本。
 * @param name String，预期的完整函数名。
 * @return List<String>，按出现顺序排列的字符串参数。
 * Callers: BazaarSectionsParser.Page.shop、CharacterSectionsParser.inventory、abilities。
 */
internal fun tooltipStrings(call: String, name: String): List<String> {
    if (!call.trimStart().startsWith("$name(")) return emptyList()
    val result = mutableListOf<String>()
    var i = call.indexOf('(') + 1
    while (i < call.length) {
        val quote = call[i++]
        if (quote != '\'' && quote != '"') continue
        val value = StringBuilder()
        while (i < call.length) {
            val c = call[i++]
            if (c == quote) break
            if (c == '\\' && i < call.length) value.append(call[i++]) else value.append(c)
        }
        result += value.toString()
    }
    return result
}
