package com.mitahv.mobile

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import kotlin.math.sign

/** 升级模拟的操作色，独立于品质、属性收益和导航选中色。
 * @receiver ColorScheme，当前配色。无参数。@return Color，模拟强调色。
 * Callers: upgradePanel、upgradeButton、EquipmentOverview、SimulationButton、LoadoutSlot、EquipmentSlot、EstimateSlider、UpgradeControls、upgradeLevel。
 */
internal val ColorScheme.upgradeAccent: Color
    get() = if (surface.luminance() < .5f) Color(0xFF87D6FF) else Color(0xFF00638B)

/** 在装备卡底色上叠加轻微的蓝色，突出当前展开的部位。
 * @receiver ColorScheme，当前配色。无参数。@return Color，展开卡片底色。Callers: LoadoutSlot、ThemeColorTest。
 */
internal val ColorScheme.upgradePanel: Color
    get() = upgradeAccent.copy(alpha = .055f).compositeOver(surfaceContainerLow)

/** 生成升级模拟入口和未激活滑轨的底色。
 * @receiver ColorScheme，当前配色。无参数。@return Color，浅染操作底色。Callers: SimulationButton、EstimateSlider、ThemeColorTest。
 */
internal val ColorScheme.upgradeButton: Color
    get() = upgradeAccent.copy(alpha = .13f).compositeOver(surface)

/** 按实际收益标记属性变化。法力消耗修正越低越好，装备上的法力节省则相反。
 * @receiver ColorScheme，当前配色。@param label String，未翻译的属性名。@param direction Int，变化量的符号。
 * @return Color，收益色、损失色或中性色。Callers: upgradeResult、EquipmentComparisonRow、ThemeColorTest。
 */
internal fun ColorScheme.equipmentDeltaColor(label: String, direction: Int): Color {
    if (direction == 0) return onSurfaceVariant
    val lowerIsBetter = label == "Burden" || label == "Interference" || label == "Mana Cost Modifier"
    return if ((direction < 0) == lowerIsBetter) bonusInk else error
}

/** 组合单件和整套的属性读数，保留完整文本供无障碍服务朗读。
 * @receiver ColorScheme，当前配色。@param label String，原始属性名。@param current String，当前值及单位。
 * @param target String，模拟值及单位。@param delta Double，带方向的变化量。@param showDelta Boolean，是否显示差值。
 * @return AnnotatedString，原值、模拟值和可选差值。Callers: EquipmentStats、UpgradeControls、EquipmentEstimates、ThemeColorTest。
 */
internal fun ColorScheme.upgradeResult(label: String, current: String, target: String, delta: Double,
    showDelta: Boolean): AnnotatedString = buildAnnotatedString {
    val ink = equipmentDeltaColor(label, delta.sign.toInt())
    withStyle(SpanStyle(color = onSurfaceVariant, fontWeight = FontWeight.Normal)) { append("$current → ") }
    withStyle(SpanStyle(color = ink, fontWeight = FontWeight.Bold)) { append(target) }
    if (showDelta) withStyle(SpanStyle(color = ink)) { append(" (${if (delta > 0) "+" else ""}${delta.estimateText()})") }
}

/** 将升级后的等级标为操作色，未改动时只显示实装等级。
 * @receiver ColorScheme，当前配色。@param label String，锻造或 IW 标签。@param current Int，实装等级。@param target Int，模拟等级。
 * @return AnnotatedString，部位下的等级摘要。Callers: EquipmentSlot、ThemeColorTest。
 */
internal fun ColorScheme.upgradeLevel(label: String, current: Int, target: Int): AnnotatedString = buildAnnotatedString {
    append("$label $current")
    if (target != current) withStyle(SpanStyle(color = upgradeAccent, fontWeight = FontWeight.Bold)) { append("→$target") }
}
