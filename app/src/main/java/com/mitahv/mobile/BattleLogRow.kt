package com.mitahv.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.battleDrops
import com.mitahv.mobile.i18n.GameTranslator
import com.mitahv.mobile.i18n.LocalGameTranslator

private val powerUp = Regex("""^.+? drops a (.+? Gem) power ?up!\.?$""")
private val damageWarning = Regex("""^Your (.+?) is (?:critically )?damaged, and .+$""")
private val incomingDamage = Regex("""\b(?:(?:hits|crits|glances|blasts) you|You (?:take|suffer))\b.* damage""")

internal data class LogItem(val name: String, val group: RewardGroup)

/** 从原文选图；使用技能与使用药品共享 You use 句式，只给已知道具配图。
 * @param line 原始日志。@return 识别到的物品及分类，其他日志返回 null。Callers: BattleLogRow、HvTextTranslatorTest。
 */
internal fun battleLogItem(line: String): LogItem? {
    val source = line.replace('\u00a0', ' ').trim()
    val name = when {
        source.startsWith("You use ") -> source.removePrefix("You use ").removeSuffix(".").takeIf { it in itemSprites }
        '[' in source -> battleDrops(source).lastOrNull()?.name
        " drops a " in source -> powerUp.matchEntire(source)?.groupValues?.get(1)
        "damaged, and" in source -> damageWarning.matchEntire(source)?.groupValues?.get(1)
        else -> null
    } ?: return null
    val group = rewardGroup(name)
    if (group == RewardGroup.Other && name !in itemSprites) return null
    return LogItem(name, group)
}

/** 用对象占位符定位译文中的装备，避免译名空格、同名角色或词典差异影响装备样式。
 * @param line 原始战斗日志。@param name 已识别的装备原名。@param game 当前页面词典。
 * @return 装备两侧的译文，无法定位时返回 null。Callers: BattleLogRow、HvTextTranslatorTest。
 */
internal fun logEquipmentContext(line: String, name: String, game: GameTranslator): EquipmentNameContext? {
    val source = line.replace('\u00a0', ' ')
    val start = source.lastIndexOf(name)
    if (start < 0) return null
    val marker = '\uFFFC'
    val text = game.battleLog(source.replaceRange(start, start + name.length, marker.toString()))
    val index = text.lastIndexOf(marker)
    if (index < 0) return null
    return EquipmentNameContext(text.substring(0, index), text.substring(index + 1))
}

/** 只给普通道具文字着色，保留角色名、方括号和数量。
 * @param line 服务器原句。@param item 识别出的物品。@param game 当前页面词典。@param dark 是否为深色主题。
 * @return 可自然换行的整句译文。Callers: BattleLogRow、HvTextTranslatorTest。
 */
internal fun styledBattleLog(line: String, item: LogItem?, game: GameTranslator, dark: Boolean): AnnotatedString {
    val text = game.battleLog(line)
    if (item == null) return AnnotatedString(text)
    val name = item.name
    val label = if (text == line) name else game.battleTerm(name)
    val start = text.lastIndexOf(label)
    if (start < 0 || label.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text.substring(0, start))
        val tone = when (item.group) {
            RewardGroup.Crystal -> EquipmentNameTone.Phase
            RewardGroup.Token, RewardGroup.Artifact, RewardGroup.Trophy -> EquipmentNameTone.Holy
            RewardGroup.Consumable, RewardGroup.Food -> EquipmentNameTone.Wind
            else -> EquipmentNameTone.Shade
        }
        withStyle(SpanStyle(color = tone.color(dark), fontWeight = FontWeight.SemiBold)) { append(label) }
        append(text.substring(start + label.length))
    }
}

/** 展示一行战斗记录，图标与首行对齐，文字按主题区分受伤、回复和收益。
 * @param line 原始日志。@return Unit。Callers: BattleLogSheet、BattleHistoryScreen。
 */
@Composable
internal fun BattleLogRow(line: String) {
    val game = LocalGameTranslator.current
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    val item = remember(line) { battleLogItem(line) }
    val ink = when {
        "damaged, and" in line || incomingDamage.containsMatchIn(line) -> colors.error
        line.startsWith("Recovered ") || line.startsWith("You recover ") -> EquipmentNameTone.Wind.color(dark)
        line.startsWith("You gain ") && line.endsWith(" Credits!") -> EquipmentNameTone.Holy.color(dark)
        line.startsWith("You gain ") && line.endsWith(" EXP!") -> colors.primary
        else -> colors.onSurface
    }
    if (item?.group == RewardGroup.Equipment) {
        val context = remember(line, item, game) { logEquipmentContext(line, item.name, game) }
        if (context != null) {
            EquipmentNameText(item.name, style = MaterialTheme.typography.bodyMedium, context = context, contextColor = ink)
        } else {
            Text(game.battleLog(line), color = ink, style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    val text = remember(line, item, game, dark) { styledBattleLog(line, item, game, dark) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (item != null) {
            ItemArtwork(item.name, item.group.name, Modifier.size(20.dp))
        }
        Text(text, color = ink, style = MaterialTheme.typography.bodyMedium)
    }
}
