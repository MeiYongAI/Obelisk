package com.mitahv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mitahv.mobile.model.BattleActionOption
import com.mitahv.mobile.i18n.gameActionText

/** 根据 [option]（BattleActionOption）在 [modifier]（Modifier）范围内绘制动作。返回 Unit。
 * Callers: BattleScreen、BattleHud、BattleControls、BattleOptionRow。
 */
@Composable
internal fun BattleActionArtwork(option: BattleActionOption, modifier: Modifier = Modifier) {
    if (option.mode == "items" || option.group in itemGroups) {
        ItemArtwork(option.name, option.group, modifier)
        return
    }
    BattleIcon(option.iconKey ?: battleActionKeys[option.name], gameActionText(option.name), modifier)
}

private val itemGroups = setOf("Items", "Scrolls", "Infusions")
