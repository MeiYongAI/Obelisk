package com.mitahv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*

private val itemSlotLabel = Regex("Slot ([SN]?[0-9]+)")
private val equipmentSetLabel = Regex("Set ([0-9]+)")
private val abilitySlotLabel = Regex("(Major|Supportive|Protection Augment|Drain Augment) ([0-9]+)")

/** Opens a dropdown anchored to the selected label.
 * @param options List<T> available entries. @param current T selected entry. @param label Composable (T) -> String title.
 * @param enabled Boolean permitting menu access. @param available (T) -> Boolean allowing individual selections.
 * @param onSelect (T) -> Unit applying a new choice. @return Unit. Callers: EquipmentOverview and ItemShopScreen.
 */
@Composable
internal fun <T> CharacterChoiceMenu(options: List<T>, current: T, label: @Composable (T) -> String,
    enabled: Boolean = true, available: (T) -> Boolean = { true }, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }, enabled = enabled,
            modifier = Modifier.heightIn(min = 48.dp).widthIn(max = 132.dp)) {
            Text(label(current), Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ExpandMore, null, Modifier.padding(start = 4.dp).size(20.dp).disclosureArrow(open))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, enabled = enabled && available(option),
                    trailingIcon = { if (option == current) Icon(Icons.Default.Check, null) },
                    onClick = { open = false; if (option != current) onSelect(option) })
            }
        }
    }
}

@Composable
internal fun characterLabel(text: String): String {
    itemSlotLabel.matchEntire(text)?.let { return stringResource(R.string.character_ui_slot, it.groupValues[1]) }
    equipmentSetLabel.matchEntire(text)?.let { return stringResource(R.string.character_ui_set, it.groupValues[1]) }
    abilitySlotLabel.matchEntire(text)?.let {
        val label = when (it.groupValues[1]) {
            "Major" -> R.string.character_ui_major_slot
            "Supportive" -> R.string.character_ui_supportive_slot
            "Protection Augment" -> R.string.character_ui_protection_slot
            else -> R.string.character_ui_drain_slot
        }
        return stringResource(label, it.groupValues[2])
    }
    return when (text) {
        "(Empty)" -> stringResource(R.string.character_ui_empty)
        "Battle Item" -> stringResource(R.string.character_ui_battle_item)
        "Ability" -> stringResource(R.string.game_ui_abilities)
        "Ability Slots" -> stringResource(R.string.game_ui_ability_slots)
        "Item Inventory" -> stringResource(R.string.game_ui_item_inventory)
        else -> messageText(text)
    }
}

/** 显示训练或物品栏。
 * @param page CharacterSectionsPage 当前角色子页。@param planner TrainingPlanner 账号续练状态。
 * @param access PageInteraction 可用操作。@param onAction (NativeAction) -> Unit 手动操作。
 * @param responseRevision Int 最新响应序号。@return Unit。Callers: MainActivity.kt:GameShell。
 */
@Composable
internal fun CharacterSectionsScreen(
    page: CharacterSectionsPage,
    planner: TrainingPlanner,
    access: PageInteraction,
    onAction: (NativeAction) -> Unit,
    responseRevision: Int = 0,
) {
    when (page.route) {
        HvRoute.Training -> TrainingScreen(page, planner, !access.canSubmit, responseRevision, onAction)
        HvRoute.ItemInventory -> InventoryScreen(page, access, onAction)
        else -> Unit
    }
}
