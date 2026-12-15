package com.mitahv.mobile

import com.mitahv.mobile.model.EquipmentReadout
import com.mitahv.mobile.model.WeaponBases
import kotlin.math.roundToInt

private val primaryAttributes = setOf("Strength", "Dexterity", "Agility", "Endurance", "Intelligence", "Wisdom")
private val rainbow = listOf("#f00", "#f90", "#fc0", "#0c0", "#09f", "#00c", "#c0f")
private val elementalPrefixes = mapOf("Fiery" to "Surtr", "Arctic" to "Niflheim", "Shocking" to "Mjolnir", "Tempestuous" to "Freyr")

/** 按 HVUT 的装备模板输出实物的英文名称、公开链接、等级、平均基础值和主属性缩写。
 * @receiver EquipmentReadout，游戏返回的原始属性，无参数。
 * @return String?，可粘贴到论坛的 BBCode，缺少公开链接或安全的原名时为空。
 * Callers: EquipmentCopyActions、EquipmentShareTest。
 */
internal fun EquipmentReadout.forumCode(): String? {
    val url = publicUrl ?: return null
    if (canonicalName.isBlank() || canonicalName.any { it == '[' || it == ']' || it.isISOControl() }) return null
    val title = parseEquipmentName(canonicalName)?.forumTitle() ?: canonicalName
    val attributes = groups.flatMap { it.rows }.filter { it.label in primaryAttributes }.joinToString("") { it.label.take(1) }
    val details = buildList {
        when {
            levelLabel == "Unassigned" -> add(levelLabel)
            levelLabel != null -> add("Lv.$levelLabel")
            "Soulbound" in category -> add("Soulbound")
        }
        averageBase?.let { add("AVG: ${it.roundToInt()}") }
        if (attributes.isNotEmpty()) add(attributes)
    }
    val id = url.pathSegments[url.pathSegments.lastIndex - 1]
    return "[$id] [url=$url]$title[/url]" + if (details.isEmpty()) "" else details.joinToString(", ", " (", ")")
}

/** 为单个片段生成颜色和粗体标记，粗体包在颜色外面。
 * @receiver String，名称片段。@param color String?，论坛色值。@param bold Boolean，是否加粗。
 * @return String，带格式的片段。Callers: EquipmentName.forumTitle。
 */
private fun String.marked(color: String? = null, bold: Boolean = false): String {
    val text = if (color == null) this else "[color=$color]$this[/color]"
    return if (bold) "[b]$text[/b]" else text
}

/** 根据 HVUT 默认规则分别突出品质、前缀、类型、部位和后缀。
 * @receiver EquipmentName，已识别的英文装备名，无参数。
 * @return String，装备链接中的 BBCode 名称。Callers: EquipmentReadout.forumCode。
 */
private fun EquipmentName.forumTitle(): String {
    val entire = grade == "Peerless" || grade == "Ultimate"
    val quality = when (grade) {
        "Peerless", "Ultimate" -> grade.mapIndexed { i, c -> c.toString().marked(rainbow[i % rainbow.size]) }.joinToString("")
        "Legendary" -> grade.marked("#f90", true)
        "Magnificent" -> grade.marked("#69f")
        "Exquisite" -> grade.marked("#3c3")
        else -> grade
    }
    val armor = base !in WeaponBases.all && base != "Sword Chucks"
    val type = when {
        armor -> base.substringBeforeLast(' ')
        base == "Mace" -> "Great Mace"
        else -> base
    }
    val slot = if (armor) base.substringAfterLast(' ') else null
    val effect = suffix?.removePrefix("the ")
    val slaughter = effect == "Slaughter"
    val elemental = prefix in elementalPrefixes
    val holy = prefix == "Hallowed" && effect in listOf("Destruction", "Heimdall", "Heaven-sent")
    val dark = prefix == "Demonic" && effect in listOf("Destruction", "Fenrir", "Demon-fiend")
    val special = when (type) {
        "Rapier" -> prefix == "Ethereal" && effect in listOf("Balance", "Nimble")
        "Club", "Axe", in WeaponBases.twoHand, "Sword Chucks" -> prefix == "Ethereal" && slaughter
        "Dagger", "Shortsword", "Wakizashi" -> (elemental && effect in listOf("Battlecaster", "Focus")) ||
            (type == "Wakizashi" && prefix == "Ethereal" && effect in listOf("Balance", "Nimble"))
        "Oak Staff" -> holy && effect != "Heaven-sent"
        "Willow Staff" -> (dark && effect != "Demon-fiend") || (prefix in listOf("Shocking", "Tempestuous") && effect == "Destruction")
        "Redwood Staff" -> elemental && effect == "Destruction"
        else -> false
    }
    val blade = type in listOf("Rapier", "Shortsword") && slaughter
    val staff = (type == "Katalox Staff" && (holy || dark)) || (type == "Redwood Staff" && elemental &&
        (effect == "Elementalist" || elementalPrefixes[prefix] == effect))
    val shield = type in WeaponBases.shields && type != "Force Shield" && effect in listOf("Barrier", "Battlecaster")
    val phase = type == "Phase" && (effect in elementalPrefixes.values || effect in listOf("Heimdall", "Fenrir"))
    val cloth = type in listOf("Phase", "Cotton", "Gossamer", "Ironsilk") && effect in listOf("Elementalist", "Heaven-sent", "Demon-fiend")
    val shade = type == "Shade" && effect == "Shadowdancer"
    val both = special || blade || shield || shade || (type == "Reactive" && effect == "Barrier")
    val color = when {
        special || (blade && prefix == "Ethereal") || ((phase || cloth) && prefix in listOf("Radiant", "Charged")) ||
            (prefix == "Savage" && (shade || (type == "Power" && slaughter))) -> "#f00"
        staff || (blade && prefix in listOf("Hallowed", "Demonic")) || (shield && prefix == "Reinforced") ||
            (phase && prefix in listOf("Mystic", "Frugal")) || (shade && prefix == "Agile") ||
            (type == "Power" && prefix == "Savage") -> "#f90"
        else -> null
    }
    val boldType = both || staff || phase || type == "Force Shield" || type == "Power"
    val boldSlot = cloth && slot == if (effect == "Elementalist") "Shoes" else "Robe"
    val boldSuffix = both || cloth || (type == "Force Shield" && effect == "Protection") || (type == "Power" && slaughter)
    return listOfNotNull(quality, prefix?.marked(color), type.marked(bold = boldType && !entire),
        slot?.marked(bold = boldSlot && !entire), suffix?.let { "of $it".marked(bold = boldSuffix && !entire) })
        .joinToString(" ").marked(bold = entire)
}
