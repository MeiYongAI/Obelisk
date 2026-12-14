package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.CharacterSectionRow
import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.NativeAction

internal val CharacterSectionRow.unequipAction: NativeAction?
    get() {
        val slot = abilitySlot ?: return null
        if (!slot.unlocked || slot.equippedName.isBlank()) return null
        return actions.firstOrNull {
            it.method == "POST" && ("equip_slot" to slot.id) in it.fields && ("equip_ability" to "0") in it.fields
        }
    }

internal val CharacterSectionRow.unlockSlotAction: NativeAction?
    get() {
        val slot = abilitySlot ?: return null
        return actions.firstOrNull { !slot.unlocked && it.method == "POST" && ("unlock_slot" to slot.id) in it.fields }
    }

private fun CharacterSectionRow.canAffordSlot(page: CharacterSectionsPage): Boolean {
    val balance = page.masteryPointsText?.replace(",", "")?.toIntOrNull()
    val cost = slotCostText?.replace(",", "")?.toIntOrNull()
    return cost == null || balance == null || cost <= balance
}

@Composable
internal fun AbilitySlotsDialog(slots: List<CharacterSectionRow>, page: CharacterSectionsPage, busy: Boolean,
    onDismiss: () -> Unit, onAction: (NativeAction) -> Unit) {
    var selectedId by rememberSaveable(slots) { mutableStateOf<String?>(null) }
    val row = slots.firstOrNull { it.abilitySlot!!.id == selectedId }
    val remove = row?.unequipAction
    val action = remove ?: row?.unlockSlotAction
    TitledDialog(stringResource(R.string.ability_ui_slots), onDismiss) {
        AbilitySlotGrid(slots, showFamilies = true, selectedId = selectedId,
            enabled = { !busy && (it.unequipAction != null || it.unlockSlotAction != null) },
            onSelect = { selectedId = it.abilitySlot!!.id })
        if (row != null && action != null) {
            val slot = requireNotNull(row.abilitySlot)
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(characterLabel(row.title), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (remove != null) messageText(slot.equippedName) else slotUnlockLabel(row),
                        style = MaterialTheme.typography.titleSmall)
                }
                FilledTonalButton(onClick = { selectedId = null; onAction(action) },
                    enabled = !busy && (remove != null || row.canAffordSlot(page))) {
                    Text(if (remove != null) stringResource(R.string.equipment_ui_unequip) else messageText(action.label))
                }
            }
        }
    }
}

@Composable
internal fun AbilitySlotUnlockDialog(row: CharacterSectionRow, page: CharacterSectionsPage, busy: Boolean,
    onDismiss: () -> Unit, onAction: (NativeAction) -> Unit) {
    val action = requireNotNull(row.unlockSlotAction)
    AlertDialog(onDismissRequest = onDismiss, title = { Text(characterLabel(row.title)) },
        text = { Text(slotUnlockLabel(row)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.game_ui_close)) } },
        confirmButton = {
            FilledTonalButton(onClick = { onAction(action) }, enabled = !busy && row.canAffordSlot(page)) {
                Text(messageText(action.label))
            }
        }
    )
}
