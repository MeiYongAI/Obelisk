package com.mitahv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.outlined.PlaylistAddCheck
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.model.*

/** Equipment response associated with a single accepted character page. A missing response is never set 1. */
internal data class OverviewLoadout(val revision: Int, val personaId: String, val equipment: CharacterSectionsPage?,
    val error: String? = null) {
    val activeSet = equipment?.takeIf { it.route == HvRoute.Equipment && !it.equipmentSelection }
        ?.activeEquipmentSet?.takeIf { it > 0 }
    val slot = personaId.toIntOrNull()?.takeIf { it > 0 }?.let { persona -> activeSet?.let { BattleSlot(persona, it) } }
}

/** Shows level progress and lets the player switch persona, equipment and exact scene assignments.
 * @param page CharacterPage with persona permissions. @param loadout OverviewLoadout? for this response.
 * @param library BattleProgramStore? for the shared collection and current account and world selection. @param compact Boolean for narrow layouts.
 * @param enabled Boolean permitting changes. @param onPersonaSelected (String) -> Unit accepting a persona ID.
 * @param onSetSelected (Int) -> Unit accepting a set number. @param onRenamePersona (String) -> Unit saving a name.
 * @param onCreatePersona (String) -> Unit submitting the selected creation mode.
 * @return Unit. Callers: CharacterScreen.
 */
@Composable
internal fun OverviewHeader(page: CharacterPage, loadout: OverviewLoadout?, library: BattleProgramStore?, compact: Boolean,
    enabled: Boolean, onPersonaSelected: (String) -> Unit, onSetSelected: (Int) -> Unit,
    onRenamePersona: (String) -> Unit, onCreatePersona: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var expanded by rememberSaveable { mutableStateOf(false) }
    var picker by remember(page.personaId, loadout?.activeSet, enabled) { mutableStateOf("") }
    val dismiss = { picker = "" }
    val slot = loadout?.slot
    val sets = loadout?.equipment?.navigation.orEmpty().filter { (it.equipmentSet ?: 0) > 0 }
    val selectable = enabled && slot != null && sets.any { !it.selected && it.action?.method == "POST" }
    val bindings = library?.bindings.orEmpty()
    val available = library?.programs.orEmpty().filter { it.canApply }.associateBy { it.id }
    val personaDescription = stringResource(R.string.game_ui_switch_persona)
    val setDescription = stringResource(R.string.equipment_ui_set)
    val level = page.level.hvPlayerLevel()
    val experience = page.levelExperience
    Surface(shape = RoundedCornerShape(24.dp), color = colors.primaryContainer.copy(alpha = .50f), contentColor = colors.onSurface) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, top = 4.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically) {
                FlowRow(Modifier.weight(1f).clip(MaterialTheme.shapes.large).clickable(enabled && page.canSwitchPersona) {
                    picker = "persona"
                }.semantics { contentDescription = personaDescription }.heightIn(min = 48.dp).padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.Center, horizontalArrangement = Arrangement.spacedBy(5.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(page.personaName, style = type.titleLarge, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (page.canSwitchPersona) Icon(Icons.Default.ExpandMore, null, Modifier.size(18.dp).disclosureArrow(picker == "persona"))
                    }
                    if (experience == null && page.level.isNotBlank()) Text(if (level == null) gameText(page.level) else stringResource(R.string.overview_level, level),
                        style = type.labelMedium, color = colors.onSurfaceVariant)
                }
                Row(Modifier.clip(MaterialTheme.shapes.large).clickable(selectable) { picker = "set" }
                    .semantics { contentDescription = setDescription }.heightIn(min = 48.dp).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(loadout?.activeSet?.let { stringResource(R.string.rule_set_number, it) } ?: "—",
                        style = type.titleSmall, color = colors.primary)
                    if (selectable) Icon(Icons.Default.ExpandMore, null, Modifier.size(18.dp).disclosureArrow(picker == "set"), tint = colors.primary)
                }
                if (page.canRenamePersona || page.canClonePersona || page.canCreateBlankPersona) Box {
                    IconButton(onClick = { picker = "more" }, enabled = enabled) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.game_ui_more_actions))
                    }
                    DropdownMenu(expanded = picker == "more", onDismissRequest = dismiss) {
                        if (page.canRenamePersona) DropdownMenuItem(text = { Text(stringResource(R.string.game_ui_rename_persona)) },
                            leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { picker = "rename" })
                        if (page.canClonePersona) DropdownMenuItem(text = { Text(stringResource(R.string.game_ui_clone_persona)) },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = { picker = "clone" })
                        if (page.canCreateBlankPersona) DropdownMenuItem(text = { Text(stringResource(R.string.game_ui_blank_persona)) },
                            leadingIcon = { Icon(Icons.Default.PersonAdd, null) }, onClick = { picker = "blank" })
                    }
                }
            }
            if (experience != null) LevelProgress(experience)
            HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = colors.outlineVariant.copy(alpha = .6f))
            val count = if (slot != null && library != null) overviewScenes.count { (scene, _) -> BindingScope(slot, scene) in bindings } else null
            OverviewDisclosure(Icons.AutoMirrored.Outlined.PlaylistAddCheck, stringResource(R.string.block_title), when {
                count != null -> stringResource(R.string.overview_bound, count, overviewScenes.size)
                library == null -> stringResource(R.string.block_sign_in)
                loadout == null && page.personaId.isNotBlank() && enabled -> "…"
                else -> stringResource(R.string.overview_unknown_set)
            }, expanded && count != null, enabled && count != null) { expanded = !expanded }
            if (loadout?.error != null) Text(loadout.error, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                color = colors.error, style = type.bodySmall)
            if (slot != null && library != null) MotionReveal(expanded) {
                library.manualProgram?.let { Text(stringResource(R.string.binding_manual, it.name),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = colors.primary, style = type.titleSmall) }
                if (available.isEmpty()) Text(stringResource(R.string.binding_need_program),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = type.bodyMedium)
                overviewScenes.forEachIndexed { index, (scene, icon) ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 52.dp, end = 16.dp), color = colors.outlineVariant)
                    val program = available[bindings[BindingScope(slot, scene)]]
                    SceneAssignment(icon, battleSceneLabel(scene), program?.name, compact,
                        enabled && available.isNotEmpty()) { picker = scene.name }
                }
            }
        }
    }
    when (picker) {
        "", "more" -> Unit
        "persona" -> MobileChoiceSheet(personaDescription,
            page.personaOptions.map { MobileChoice(it.id, it.name) }, page.personaId,
            onSelect = { if (it != page.personaId) onPersonaSelected(it) }, onDismiss = dismiss,
            searchable = false, translateLabels = false, listStatus = {
                if (page.usedPersonaCount != null && page.personaSlotCapacity != null) {
                    Text(stringResource(R.string.game_ui_persona_count, page.usedPersonaCount, page.personaSlotCapacity),
                        Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = colors.onSurfaceVariant, style = type.labelLarge)
                }
            })
        "set" -> MobileChoiceSheet(stringResource(R.string.binding_select_set), sets.map {
            val id = requireNotNull(it.equipmentSet)
            MobileChoice(id.toString(), stringResource(R.string.rule_set_number, id), it.selected || it.action?.method == "POST")
        }, loadout?.activeSet?.toString(), onSelect = { if (it.toInt() != loadout?.activeSet) onSetSelected(it.toInt()) },
            onDismiss = dismiss, searchable = false, translateLabels = false)
        "rename" -> {
            var name by rememberSaveable(page.personaName) { mutableStateOf(page.personaName) }
            AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.game_ui_rename_persona)) },
                text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text(stringResource(R.string.game_ui_persona_name)) }, modifier = Modifier.fillMaxWidth()) },
                confirmButton = { Button(enabled = name.trim().isNotEmpty() && name.trim() != page.personaName,
                    onClick = { dismiss(); onRenamePersona(name.trim()) }) { Text(stringResource(R.string.game_ui_save)) } },
                dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.game_ui_cancel)) } })
        }
        "clone", "blank" -> {
            val kind = picker
            AlertDialog(onDismissRequest = dismiss,
                title = { Text(stringResource(if (kind == "clone") R.string.game_ui_clone_persona_title else R.string.game_ui_blank_persona_title)) },
                text = { Text(stringResource(if (kind == "clone") R.string.game_ui_clone_persona_message else R.string.game_ui_blank_persona_message)) },
                confirmButton = { Button(onClick = { dismiss(); onCreatePersona(kind) }) { Text(stringResource(R.string.game_ui_create)) } },
                dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.game_ui_cancel)) } })
        }
        else -> if (slot != null && library != null) AssignmentSheet(BindingScope(slot, BattleScene.valueOf(picker)),
            available.values.toList(), bindings, dismiss, library::saveBindings)
    }
}
