package com.mitahv.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.LocalGameTranslator
import com.mitahv.mobile.model.WeaponBases

/** 按品质、前缀、本体、后缀换行，读屏和搜索仍使用完整的装备名。
 * @param name String，显示名。@param modifier Modifier，调用方提供的布局和语义。
 * @param originalName String?，改名装备的原名。@param preserveName Boolean，是否保留玩家原文。
 * @param showOriginal Boolean，是否在别名下显示原名。@param style TextStyle，当前排版。
 * @param color Color，本体和未识别文本的前景色。
 * @param context 装备名前后的日志原文片段，随装备共同换行。@param contextColor 日志正文颜色。
 * Callers: BattleLogRow。
 * @return Unit。Callers: EquipmentSlot、EquipmentComparisonDialog、EquipmentCandidateName、ArmoryFusionReview、
 * ArmoryEquipmentList、ItemWorldEquipmentRow、BattleHud、BazaarSectionsScreen、BazaarEntry、BazaarDetailsDialog、
 * BazaarField、BazaarQuantityDialog、LotteryScreen、LotteryPrizeDetails、LotteryHistorySearch、MailAttachmentName、EquipmentNameText。
 */
@Composable
internal fun EquipmentNameText(
    name: String,
    modifier: Modifier = Modifier,
    originalName: String? = null,
    preserveName: Boolean = false,
    showOriginal: Boolean = false,
    style: TextStyle = LocalTextStyle.current,
    color: Color = Color.Unspecified,
    context: EquipmentNameContext? = null,
    contextColor: Color = Color.Unspecified,
) {
    if (showOriginal && originalName != null && originalName != name) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            EquipmentNameText(name, originalName = originalName, style = style, color = color)
            EquipmentNameText(originalName, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val translator = LocalGameTranslator.current
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val label = remember(name, originalName, preserveName, translator) {
        equipmentNameText(name, originalName, preserveName, translator::equipmentTerm)
    }
    if (label.parts.singleOrNull()?.role == NameRole.Verbatim) {
        val tone = label.parts.single().tone
        Text(name, modifier, style = style, color = tone?.color(dark) ?: color,
            fontWeight = if (tone != null) FontWeight.Bold else null)
        return
    }
    val spoken = if (context == null) label.text else context.before + label.text + context.after
    FlowRow(modifier.clearAndSetSemantics { text = AnnotatedString(spoken) },
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
        itemVerticalAlignment = Alignment.CenterVertically) {
        if (context != null && context.before.isNotBlank()) Text(context.before.trimEnd(), style = style, color = contextColor)
        for (part in label.parts) {
            val tone = requireNotNull(part.tone)
            val ink = tone.color(dark)
            when (part.role) {
                NameRole.Grade -> {
                    val seal = requireNotNull(tone.seal)
                    Text(part.text, Modifier.gradeSeal(seal).padding(horizontal = 7.dp),
                        color = seal.ink, fontWeight = FontWeight.Bold, style = style)
                }
                NameRole.Prefix -> Text(part.text, Modifier.prefixFacet(tone, dark).padding(horizontal = 4.dp),
                    color = ink, fontWeight = FontWeight.SemiBold, style = style)
                NameRole.Base -> {
                    val base = remember(part, ink) { buildAnnotatedString {
                        append(part.text)
                        addStyle(SpanStyle(color = ink), 0, part.tintLength)
                    } }
                    Text(base, color = color, fontWeight = FontWeight.Bold, style = style)
                }
                NameRole.Suffix -> Text(part.text, Modifier.affixWash(ink, dark).padding(horizontal = 3.dp),
                    color = ink, fontWeight = FontWeight.SemiBold, style = style)
                NameRole.Verbatim -> error("A custom name must be displayed as one label")
            }
        }
        if (context != null && context.after.isNotBlank()) Text(context.after.trimStart(), style = style, color = contextColor)
    }
}

/** 生成左上、右下切角的轮廓。
 * @param width Float，宽度像素。@param height Float，高度像素。@param cut Float，切角边长像素。
 * @return Path，封闭的轮廓。Callers: gradeSeal、prefixFacet。
 */
private fun cutPlate(width: Float, height: Float, cut: Float) = Path().apply {
    moveTo(cut, 0f); lineTo(width, 0f); lineTo(width, height - cut)
    lineTo(width - cut, height); lineTo(0f, height); lineTo(0f, cut); close()
}

/** 绘制切角品质铭牌。斜向反光和细边随文字尺寸缩放，路径和渐变按尺寸缓存。
 * @receiver Modifier，品质文字外层。@param seal GradeSeal，底色、亮面和字色。
 * @return Modifier，带铭牌背景的修饰符。Callers: EquipmentNameText。
 */
private fun Modifier.gradeSeal(seal: GradeSeal): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val cut = minOf(h * .23f, 5.dp.toPx(), w / 3)
    val outline = cutPlate(w, h, cut)
    val facets = Path().apply {
        moveTo(0f, cut); lineTo(cut, 0f); lineTo(cut * 2, 0f); lineTo(0f, cut * 2); close()
        moveTo(w, h - cut); lineTo(w - cut, h); lineTo(w - cut * 2, h); lineTo(w, h - cut * 2); close()
    }
    val face = Brush.linearGradient(0f to seal.edge, .28f to seal.light, .64f to seal.light, 1f to seal.edge,
        end = Offset(w, h))
    val rim = Brush.linearGradient(seal.rim, end = Offset(w, h))
    val bevel = Stroke(width = if (seal.iridescent) 1.35.dp.toPx() else .8.dp.toPx())
    onDrawBehind {
        drawPath(outline, face)
        drawPath(facets, Color.White.copy(alpha = .27f))
        drawPath(outline, rim, style = bevel)
    }
}

/** 用半透明切面区分前缀和后缀，虚空使用蓝紫到青色的折光边缘。
 * @receiver Modifier，前缀文字外层。@param tone EquipmentNameTone，前缀色。@param dark Boolean，页面是否为深色。
 * @return Modifier，带底色和边缘的修饰符。Callers: EquipmentNameText。
 */
private fun Modifier.prefixFacet(tone: EquipmentNameTone, dark: Boolean): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val cut = minOf(h * .18f, 4.dp.toPx(), w / 4)
    val outline = cutPlate(w, h, cut)
    val ink = tone.color(dark)
    val tint = affixTint(ink, dark)
    val ethereal = tone == EquipmentNameTone.Ethereal
    val face = if (ethereal) Brush.linearGradient(listOf(affixTint(EquipmentNameTone.Phase.color(dark), dark),
        tint, affixTint(EquipmentNameTone.Shade.color(dark), dark)))
        else Brush.horizontalGradient(listOf(tint, tint.copy(alpha = .36f)))
    val edge = if (ethereal) Brush.linearGradient(listOf(Color(0xFF17BCCD), Color(0xFF90AFFF), Color(0xFFA36FED)))
        else Brush.horizontalGradient(listOf(ink.copy(alpha = .4f), ink.copy(alpha = .12f)))
    val stroke = Stroke(width = if (ethereal) .85.dp.toPx() else .55.dp.toPx())
    onDrawBehind {
        drawPath(outline, face)
        drawPath(outline, edge, style = stroke)
    }
}

/** 在后缀下半部绘制斜切的同色底纹，不改变文字内容或点击范围。
 * @receiver Modifier，后缀文字外层。@param ink Color，已适配页面明暗的词缀色。@param dark Boolean，页面是否为深色。
 * @return Modifier，带底纹的修饰符。Callers: EquipmentNameText。
 */
private fun Modifier.affixWash(ink: Color, dark: Boolean): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val cut = minOf(h * .2f, w / 4)
    val wash = Path().apply {
        moveTo(cut, h * .44f); lineTo(w, h * .44f); lineTo(w - cut, h * .95f); lineTo(0f, h * .95f); close()
    }
    val tint = affixTint(ink, dark)
    val fill = Brush.horizontalGradient(listOf(tint, tint.copy(alpha = .25f)))
    onDrawBehind { drawPath(wash, fill) }
}

/** 限制底纹的明度，保证文字与最浓处的对比度。
 * @param ink Color，词缀字色。@param dark Boolean，是否为深色主题。
 * @return Color，底纹的起始色。Callers: prefixFacet、affixWash、EquipmentNameTextTest。
 */
internal fun affixTint(ink: Color, dark: Boolean): Color =
    if (dark) ink.copy(alpha = .23f).compositeOver(Color.Black) else ink.copy(alpha = .17f).compositeOver(Color.White)

/** 同一条记录中装备名称两侧的文字，不参与装备染色。 */
internal data class EquipmentNameContext(val before: String, val after: String)

internal data class EquipmentLabel(val parts: List<EquipmentNamePart>) {
    val text = parts.joinToString(" ") { it.text }
}

/** 翻译完整装备名的各个片段。玩家自定义名称仅继承原装备的品质色。
 * @param name String，显示名称。@param originalName String?，改名装备的英文原名。
 * @param preserveName Boolean，是否按原文展示。@param translate (String) -> String，游戏词典翻译。
 * @return EquipmentLabel，带语义色和完整读屏文字的名称。Callers: EquipmentNameText、EquipmentNameTextTest。
 */
internal fun equipmentNameText(
    name: String,
    originalName: String? = null,
    preserveName: Boolean = false,
    translate: (String) -> String,
): EquipmentLabel {
    if (preserveName || originalName != null && originalName != name) {
        val quality = originalName?.let(::parseEquipmentName)?.grade?.let(equipmentGrades::getValue)
        return EquipmentLabel(listOf(EquipmentNamePart(name, NameRole.Verbatim, quality)))
    }
    val parts = equipmentNameParts(name) ?: return EquipmentLabel(listOf(EquipmentNamePart(name, NameRole.Verbatim, null)))
    return EquipmentLabel(parts.map { part ->
        val word = translate(part.text).trim()
        val length = if (part.role == NameRole.Base) materialLength(part.text, word, translate) else word.length
        part.copy(text = word, tintLength = length)
    })
}

/** 从完整译名中确定系列的着色范围，保留词典原有的间距。不可拆分的名称整体着色。
 * @param base String，原始装备类型。@param word String，完整的本体译名。
 * @param translate (String) -> String，用于匹配系列词或部位词的装备词典。
 * @return Int，参与染色的 UTF-16 长度。Callers: equipmentNameText。
 */
private fun materialLength(base: String, word: String, translate: (String) -> String): Int {
    if (' ' !in base || base in WeaponBases.twoHand || base == "Sword Chucks") return word.length
    val family = base.substringBeforeLast(' ')
    if (base == word) return family.length
    val prefix = translate(family).trim()
    if (prefix.isNotEmpty() && word.startsWith(prefix)) return prefix.length
    val slot = translate(base.substringAfterLast(' ')).trim()
    if (slot.isNotEmpty() && word.endsWith(slot) && word.length > slot.length) return word.removeSuffix(slot).trimEnd().length
    return word.length
}

internal enum class NameRole { Grade, Prefix, Base, Suffix, Verbatim }

internal data class EquipmentNamePart(val text: String, val role: NameRole, val tone: EquipmentNameTone?,
    val tintLength: Int = text.length)

internal class GradeSeal(edge: Long, light: Long, val ink: Color = Color.White, val iridescent: Boolean = false) {
    val edge = Color(edge)
    val light = Color(light)
    val rim = if (iridescent) listOf(Color(0xFFF5406F), Color(0xFFFFDA80), Color(0xFF15C2B4), Color(0xFF9060FF), Color(0xFFE52DB1))
        else listOf(this.edge, this.light, this.edge, this.light)
}

internal enum class EquipmentNameTone(private val light: Long, private val dark: Long, val seal: GradeSeal? = null) {
    Flimsy(0xFF5D504A, 0xFFD4C8C0, GradeSeal(0xFF473932, 0xFF6B5850)),
    Crude(0xFF575454, 0xFFCEC9C7, GradeSeal(0xFF444142, 0xFF706B6B)),
    Fair(0xFF55565F, 0xFFC8C8D0, GradeSeal(0xFF464958, 0xFF63697B)),
    Average(0xFF42536D, 0xFFC0CFDA, GradeSeal(0xFF94A6BE, 0xFFDCE6EF, Color(0xFF162535))),
    Superior(0xFF365F53, 0xFFABE0D3, GradeSeal(0xFF8ABCAA, 0xFFD6F3DE, Color(0xFF162D24))),
    Fine(0xFF35621F, 0xFFC1E996, GradeSeal(0xFF30541E, 0xFF507324)),
    Exquisite(0xFF006044, 0xFF7DEDC0, GradeSeal(0xFF005345, 0xFF00795B)),
    Magnificent(0xFF1555AC, 0xFF87C9FF, GradeSeal(0xFF19398F, 0xFF006CB4)),
    Legendary(0xFF83229D, 0xFFF7AFFF, GradeSeal(0xFF52209F, 0xFFAA268C)),
    Peerless(0xFF765000, 0xFFFFD760, GradeSeal(0xFFE29927, 0xFFFFE991, Color(0xFF422000))),
    Ultimate(0xFF98361E, 0xFFFFB38D, GradeSeal(0xFF191631, 0xFF52315F, Color(0xFFFFEDB5), iridescent = true)),
    Fire(0xFFAB3011, 0xFFFFA682),
    Ice(0xFF005AB6, 0xFF82CFFF),
    Lightning(0xFF815000, 0xFFFFD254),
    Wind(0xFF006442, 0xFF6DE6A7),
    Holy(0xFF705803, 0xFFFFE497),
    Dark(0xFF51308C, 0xFFC5B4FF),
    Ethereal(0xFF4030A1, 0xFFC5D9FF),
    Power(0xFF9B3900, 0xFFFFAC5F),
    Phase(0xFF005D83, 0xFF69DDFF),
    Shade(0xFF7332A5, 0xFFDAA3FF),
    Reactive(0xFF2651A7, 0xFF92BCFF),
    Leather(0xFF714623, 0xFFE9BE8C),
    Cloth(0xFF316064, 0xFF9ADAD8),
    Blade(0xFF253853, 0xFFDBE9FF),
    Heavy(0xFF543240, 0xFFFFD9C5),
    Force(0xFF2448A0, 0xFFA6BFFF),
    Frost(0xFF006369, 0xFF6EE3F1),
    Destruction(0xFF8020AB, 0xFFE7A1FF),
    Slaughter(0xFFB00F35, 0xFFFFA0A9),
    Balance(0xFF8E4300, 0xFFFFB867),
    Defense(0xFF175885, 0xFF8FCEFF),
    Warding(0xFF5942A2, 0xFFC2ADFF),
    Speed(0xFF006151, 0xFF64E5C6),
    Focus(0xFF973179, 0xFFFF9DD9),
    Shadow(0xFF57427B, 0xFFCFBAF1),
    Steel(0xFF42546C, 0xFFB6D0E2);

    /** 返回主题背景上的文字颜色。
     * @param darkTheme Boolean，页面是否为深色。@return Color，前景色。Callers: EquipmentNameText、EquipmentNameTextTest。
     */
    fun color(darkTheme: Boolean) = Color(if (darkTheme) dark else light)
}

private val equipmentGrades = EquipmentNameTone.entries.filter { it.seal != null }.associateBy { it.name }
private val equipmentPrefixes = mapOf(
    "Fiery" to EquipmentNameTone.Fire, "Ruby" to EquipmentNameTone.Fire,
    "Arctic" to EquipmentNameTone.Ice, "Cobalt" to EquipmentNameTone.Frost,
    "Shocking" to EquipmentNameTone.Lightning, "Amber" to EquipmentNameTone.Lightning,
    "Tempestuous" to EquipmentNameTone.Wind, "Jade" to EquipmentNameTone.Wind,
    "Hallowed" to EquipmentNameTone.Holy, "Zircon" to EquipmentNameTone.Holy,
    "Demonic" to EquipmentNameTone.Dark, "Onyx" to EquipmentNameTone.Dark,
    "Ethereal" to EquipmentNameTone.Ethereal, "Radiant" to EquipmentNameTone.Holy,
    "Reinforced" to EquipmentNameTone.Steel, "Mithril" to EquipmentNameTone.Steel,
    "Shielding" to EquipmentNameTone.Defense, "Savage" to EquipmentNameTone.Slaughter,
    "Charged" to EquipmentNameTone.Speed, "Agile" to EquipmentNameTone.Speed,
    "Mystic" to EquipmentNameTone.Focus, "Frugal" to EquipmentNameTone.Warding,
)
private val equipmentBases = buildMap {
    for (base in WeaponBases.oneHand) put(base, EquipmentNameTone.Blade)
    for (base in WeaponBases.twoHand + "Sword Chucks") put(base, EquipmentNameTone.Heavy)
    for (base in WeaponBases.shields) put(base, if (base == "Force Shield") EquipmentNameTone.Force else EquipmentNameTone.Steel)
    for (base in WeaponBases.staves) put(base, when (base) {
        "Oak Staff" -> EquipmentNameTone.Holy
        "Redwood Staff" -> EquipmentNameTone.Fire
        "Willow Staff" -> EquipmentNameTone.Wind
        "Katalox Staff" -> EquipmentNameTone.Dark
        "Ebony Staff" -> EquipmentNameTone.Shadow
        else -> EquipmentNameTone.Cloth
    })
    val materials = mapOf(
        "Power" to EquipmentNameTone.Power, "Phase" to EquipmentNameTone.Phase,
        "Shade" to EquipmentNameTone.Shade, "Reactive" to EquipmentNameTone.Reactive,
        "Silk" to EquipmentNameTone.Cloth, "Gossamer" to EquipmentNameTone.Cloth,
        "Cotton" to EquipmentNameTone.Cloth, "Ironsilk" to EquipmentNameTone.Steel,
        "Drakehide" to EquipmentNameTone.Leather, "Kevlar" to EquipmentNameTone.Leather,
        "Leather" to EquipmentNameTone.Leather, "Dragon Hide" to EquipmentNameTone.Leather,
        "Chain" to EquipmentNameTone.Steel, "Chainmail" to EquipmentNameTone.Steel,
        "Plate" to EquipmentNameTone.Steel, "Shield" to EquipmentNameTone.Steel,
    )
    val pieces = listOf("Cap", "Helmet", "Robe", "Breastplate", "Cuirass", "Armor", "Gloves", "Gauntlets",
        "Pants", "Leggings", "Greaves", "Shoes", "Boots", "Sabatons")
    for ((material, tone) in materials) for (piece in pieces) put("$material $piece", tone)
}
private val equipmentSuffixes = mapOf(
    "Slaughter" to EquipmentNameTone.Slaughter, "Balance" to EquipmentNameTone.Balance,
    "Swiftness" to EquipmentNameTone.Speed, "the Nimble" to EquipmentNameTone.Speed,
    "the Vampire" to EquipmentNameTone.Slaughter, "the Illithid" to EquipmentNameTone.Focus,
    "the Banshee" to EquipmentNameTone.Shadow, "the Battlecaster" to EquipmentNameTone.Warding,
    "Destruction" to EquipmentNameTone.Destruction, "Focus" to EquipmentNameTone.Focus,
    "Surtr" to EquipmentNameTone.Fire, "the Fire-eater" to EquipmentNameTone.Fire,
    "Niflheim" to EquipmentNameTone.Ice, "the Frost-born" to EquipmentNameTone.Frost,
    "Mjolnir" to EquipmentNameTone.Lightning, "the Thunder-child" to EquipmentNameTone.Lightning,
    "Freyr" to EquipmentNameTone.Wind, "the Wind-waker" to EquipmentNameTone.Wind,
    "Heimdall" to EquipmentNameTone.Holy, "the Thrice-blessed" to EquipmentNameTone.Holy,
    "Fenrir" to EquipmentNameTone.Dark, "the Spirit-ward" to EquipmentNameTone.Dark,
    "the Elementalist" to EquipmentNameTone.Frost, "the Heaven-sent" to EquipmentNameTone.Holy,
    "the Demon-fiend" to EquipmentNameTone.Dark, "the Earth-walker" to EquipmentNameTone.Wind,
    "the Curse-weaver" to EquipmentNameTone.Shadow, "the Barrier" to EquipmentNameTone.Defense,
    "Warding" to EquipmentNameTone.Warding, "Protection" to EquipmentNameTone.Defense,
    "Dampening" to EquipmentNameTone.Steel, "Stoneskin" to EquipmentNameTone.Steel,
    "Deflection" to EquipmentNameTone.Speed, "the Shadowdancer" to EquipmentNameTone.Shadow,
    "the Arcanist" to EquipmentNameTone.Focus, "the Fleet" to EquipmentNameTone.Speed,
    "Negation" to EquipmentNameTone.Warding, "the Stone-skinned" to EquipmentNameTone.Steel,
    "the Ox" to EquipmentNameTone.Fire, "the Raccoon" to EquipmentNameTone.Balance,
    "the Cheetah" to EquipmentNameTone.Speed, "the Turtle" to EquipmentNameTone.Defense,
    "Turtle" to EquipmentNameTone.Defense, "the Fox" to EquipmentNameTone.Focus,
    "the Owl" to EquipmentNameTone.Warding, "Priestess" to EquipmentNameTone.Holy,
    "the Hulk" to EquipmentNameTone.Slaughter,
)

internal data class EquipmentName(val grade: String, val prefix: String?, val base: String, val suffix: String?)

/** 识别完整英文装备名，排除玩家起的别名和普通描述。
 * @param name String，游戏给出的装备原名。
 * @return EquipmentName?，品质、前缀、装备类型和后缀，无法识别时为空。
 * Callers: equipmentNameParts、equipmentNameText、EquipmentReadout.forumCode。
 */
internal fun parseEquipmentName(name: String): EquipmentName? {
    val source = name.trim()
    val grade = source.substringBefore(' ')
    if (grade !in equipmentGrades) return null
    var remainder = source.removePrefix("$grade ")
    val prefix = remainder.substringBefore(' ').takeIf { it in equipmentPrefixes }
    if (prefix != null) remainder = remainder.removePrefix("$prefix ")
    val base = remainder.substringBefore(" of ")
    if (base !in equipmentBases) return null
    val suffix = if (" of " in remainder) remainder.substringAfter(" of ") else null
    if (suffix != null && suffix !in equipmentSuffixes) return null
    return EquipmentName(grade, prefix, base, suffix)
}

/** 按游戏中的显示顺序为装备名各部分选择主题色。
 * @param name String，英文装备原名。
 * @return List<EquipmentNamePart>?，可分别翻译和着色的片段，无法识别时为空。
 * Callers: equipmentNameText、AppMessageTranslator.equipmentLabel、LotteryHistorySearch.indexed、EquipmentNameTextTest。
 */
internal fun equipmentNameParts(name: String): List<EquipmentNamePart>? {
    val (grade, prefix, base, suffix) = parseEquipmentName(name) ?: return null
    return buildList {
        add(EquipmentNamePart(grade, NameRole.Grade, equipmentGrades.getValue(grade)))
        prefix?.let { add(EquipmentNamePart(it, NameRole.Prefix, equipmentPrefixes.getValue(it))) }
        add(EquipmentNamePart(base, NameRole.Base, equipmentBases.getValue(base)))
        if (suffix != null) add(EquipmentNamePart("of $suffix", NameRole.Suffix, equipmentSuffixes.getValue(suffix)))
    }
}
