package com.mitahv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.equipmentTerm
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*

/** Displays the equipment overview or the selected slot.
 * @param page Parsed equipment page. @param access Allowed actions. @param onBack Returns from a slot.
 * @param onAction Submits a game action. @param onDraftChanged Reports pending edits.
 * @param responseRevision Server revision for those edits.
 * @return Unit. Callers: GameShell and EquipmentScreenTest.
 */
@Composable
internal fun EquipmentScreen(page: CharacterSectionsPage, access: PageInteraction,
    onBack: (NativeAction) -> Unit, onAction: (NativeAction) -> Unit,
    onDraftChanged: (Boolean) -> Unit, responseRevision: Int) {
    val slots = page.groups.firstOrNull { it.title == "Equipment Slots" }?.rows.orEmpty()
    if (page.equipmentSelection) {
        EquipmentSelection(page, slots.firstOrNull(), access, onBack, onAction, onDraftChanged, responseRevision)
    } else {
        EquipmentOverview(page, slots, access, onAction)
    }
}

/** Displays the loadout and stats.
 * @param page Parsed page. @param slots Equipped slots. @param access Allowed actions.
 * @param onAction Submits a game action.
 * @return Unit. Callers: EquipmentScreen.
 */
@Composable
private fun EquipmentOverview(page: CharacterSectionsPage, slots: List<CharacterSectionRow>, access: PageInteraction,
    onAction: (NativeAction) -> Unit) {
    val busy = !access.canSubmit
    var stats by rememberSaveable { mutableStateOf(false) }
    var detail by remember { mutableStateOf<EquipmentDetail?>(null) }
    val listStates = rememberSaveableStateHolder()
    val statGroups = page.groups.filter { it.title != "Equipment Slots" && it.rows.isNotEmpty() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (page.navigation.isNotEmpty()) CharacterChoiceMenu(page.navigation,
                current = page.navigation.firstOrNull { it.selected } ?: page.navigation.first(),
                label = { characterLabel(it.label) }, enabled = !busy,
                available = { it.selected || access.allows(it.action) },
                onSelect = { it.action?.let(onAction) })
            if (statGroups.isNotEmpty()) MotionSegments(
                listOf(stringResource(R.string.equipment_ui_loadout), stringResource(R.string.equipment_ui_stats)),
                if (stats) 1 else 0, Modifier.weight(1f)) { stats = it == 1 }
        }
        val arrival = Modifier.pageArrival(stats, position = if (stats) 1 else 0)
        listStates.SaveableStateProvider(if (stats) "stats" else "slots") {
            LazyColumn(Modifier.fillMaxSize().then(arrival), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp).withPageBottom(),
                verticalArrangement = Arrangement.spacedBy(if (stats) 8.dp else 6.dp)) {
                items(page.notices) { EquipmentNotice(it) }
                if (stats) items(statGroups, key = { it.title }) { EquipmentStats(it) }
                else items(slots, key = { it.title }) { slot ->
                    val link = slot.actions.firstOrNull { it.isPageNavigation }
                    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                        EquipmentSlot(slot, onDetail = { detail = it }, canNavigate = access.canNavigate,
                            onChange = link?.let { action -> { onAction(action) } })
                    }
                }
            }
        }
    }
    detail?.let { EquipmentReadoutSheet(it.name, it.originalName, it.readout) { detail = null } }
}

/** Localizes the body location supplied by the equipment page.
 * @param title Server slot name.
 * @return Localized slot label. Callers: EquipmentSlot, EquipmentSelection and EquipmentSources.
 */
@Composable
internal fun equipmentSlotLabel(title: String): String =
    if (title == "Helmet") stringResource(R.string.equipment_slot_head) else equipmentTerm(title)

/** Displays a slot as one target for opening its picker, or inspecting the current item within the picker.
 * @param slot Parsed slot. @param onDetail Displays the parsed tooltip. @param current Labels the equipped item in a picker.
 * @param modifier Row placement. @param canNavigate Enables slot navigation. @param onChange Opens the picker when supplied by the server.
 * @return Unit. Callers: EquipmentOverview and EquipmentSelection.
 */
@Composable
private fun EquipmentSlot(slot: CharacterSectionRow, onDetail: (EquipmentDetail) -> Unit, current: Boolean = false,
    modifier: Modifier = Modifier, canNavigate: Boolean = true, onChange: (() -> Unit)? = null) {
    val details = slot.readout
    val slotLabel = equipmentSlotLabel(slot.title)
    val action = when {
        onChange != null -> Modifier.clickable(enabled = canNavigate,
            onClickLabel = stringResource(R.string.equipment_ui_change_slot, slotLabel), onClick = onChange)
        details != null -> Modifier.clickable(onClickLabel = stringResource(R.string.game_ui_details)) {
            onDetail(EquipmentDetail(slot.detail, details, slot.originalEquipmentName))
        }
        else -> Modifier
    }
    Row(modifier.fillMaxWidth().then(action).heightIn(min = if (current) 48.dp else 52.dp)
        .padding(horizontal = if (current) 4.dp else 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (current) stringResource(R.string.equipment_ui_current) else slotLabel,
            Modifier.width(if (current) 64.dp else 52.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (slot.emptyEquipmentSlot) {
            val status = if (slot.detail.isBlank() || slot.detail.equals("(empty)", true))
                stringResource(R.string.character_ui_empty) else gameText(slot.detail)
            Text(status, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else EquipmentNameText(slot.detail, Modifier.weight(1f), originalName = slot.originalEquipmentName, style = MaterialTheme.typography.bodyMedium)
        if (onChange != null) Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EquipmentStats(group: CharacterSectionGroup) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(messageText(group.title), Modifier.padding(bottom = 4.dp).semantics { heading() },
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            group.rows.forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(messageText(row.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(messageText(row.value), style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

/** Lets the player inspect candidates, preview slot changes and submit a selected equipment ID.
 * @param page Slot selection page. @param slot Current equipment. @param access Allowed actions.
 * @param onBack Returns to the overview. @param onAction Submits a game action.
 * @param onDraftChanged Reports a pending selection. @param responseRevision Server response revision.
 * @return Unit. Callers: EquipmentScreen.
 */
@Composable
private fun EquipmentSelection(page: CharacterSectionsPage, slot: CharacterSectionRow?, access: PageInteraction,
    onBack: (NativeAction) -> Unit, onAction: (NativeAction) -> Unit, onDraftChanged: (Boolean) -> Unit, responseRevision: Int) {
    val busy = !access.canSubmit
    val form = page.forms.firstOrNull { it.fields.any { field -> field.name == "eqids[]" } }
    val field = form?.fields?.firstOrNull { it.name == "eqids[]" }
    val initial = field?.value.orEmpty()
    var selected by rememberSaveable(slot?.title, initial, responseRevision) { mutableStateOf(initial) }
    var comparing by rememberSaveable(slot?.title, responseRevision) { mutableStateOf(false) }
    var detail by remember { mutableStateOf<EquipmentDetail?>(null) }
    val currentOnDraftChanged by rememberUpdatedState(onDraftChanged)
    val dirty = selected != initial
    LaunchedEffect(dirty, responseRevision) { currentOnDraftChanged(dirty) }
    DisposableEffect(Unit) { onDispose { currentOnDraftChanged(false) } }
    val unequip = page.groups.flatMap { it.rows }.flatMap { it.actions }
        .firstOrNull { action -> action.fields.any { it == "action" to "unequip" } }
    val options = remember(field) { field?.options.orEmpty().filter { it.value.isNotBlank() } }
    val groups = remember(options) { options.groupBy { it.group } }
    val candidate = options.firstOrNull { it.value == selected && it.value != slot?.readout?.equipmentId }
    val back = slot?.actions?.firstOrNull { it.isPageNavigation }
    PageWithActions(showActions = form != null, actions = {
        Row(Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { comparing = true }, enabled = candidate != null, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.equipment_ui_compare))
            }
            if (form != null) Button(onClick = { onAction(form.actionWith(mapOf("eqids[]" to selected), emptyMap())) },
                enabled = !busy && candidate != null && form.canSubmit(mapOf("eqids[]" to selected)),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.equipment_ui_equip))
            }
        }
    }) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (back != null) IconButton(onClick = { onBack(back) }, enabled = access.canNavigate) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.equipment_ui_back))
            }
            Text(slot?.title?.let { equipmentSlotLabel(it) }.orEmpty(), style = MaterialTheme.typography.titleMedium)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().selectableGroup(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp).withPageBottom(),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (slot != null || unequip != null) item(key = "current") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
                    if (slot != null) EquipmentSlot(slot, onDetail = { detail = it }, current = true, modifier = Modifier.weight(1f))
                    if (unequip != null) TextButton(onClick = { onAction(unequip) }, enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.equipment_ui_unequip)) }
                }
            }
            items(page.notices) { EquipmentNotice(it) }
            groups.forEach { (group, candidates) ->
                if (group.isNotBlank()) item(key = "group:$group") {
                    Text(messageText(group), Modifier.padding(top = 8.dp, bottom = 2.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                }
                items(candidates, key = { it.value }) { option ->
                    val enabled = !busy && field?.enabled == true && option.enabled
                    Surface(selected = selected == option.value, onClick = { selected = option.value }, enabled = enabled,
                        shape = MaterialTheme.shapes.medium, color = if (selected == option.value)
                            MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 10.dp, end = 2.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RadioButton(selected = selected == option.value, onClick = null, enabled = enabled)
                            EquipmentCandidateName(option.label, Modifier.weight(1f), originalName = option.originalEquipmentName)
                            if (option.readout != null) IconButton(onClick = { detail = option.readout?.let { EquipmentDetail(option.label, it, option.originalEquipmentName) } }) {
                                Icon(Icons.Default.Info, stringResource(R.string.game_ui_details), Modifier.size(20.dp))
                            } else Spacer(Modifier.width(8.dp))
                        }
                    }
                }
            }
        }
    }
    if (comparing && candidate != null) EquipmentComparisonDialog(slot, candidate) { comparing = false }
    detail?.let { EquipmentReadoutSheet(it.name, it.originalName, it.readout) { detail = null } }
}

/** Compares the two named items in a scrollable, read-only dialog.
 * @param slot Current slot and tooltip. @param candidate Locally selected item. @param onDismiss Returns to the picker.
 * @return Unit. Callers: EquipmentSelection.
 */
@Composable
private fun EquipmentComparisonDialog(slot: CharacterSectionRow?, candidate: CharacterFieldOption, onDismiss: () -> Unit) {
    val changes = remember(slot, candidate) { equipmentChanges(slot, candidate.readout) }
    val groups = remember(changes) { changes.orEmpty().groupBy { it.attribute.group } }
    TitledDialog(stringResource(R.string.equipment_comparison_title), onDismiss) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = 20.dp)) {
            val stacked = maxWidth < 308.dp * LocalDensity.current.fontScale
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (slot != null) item {
                    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.equipment_compare_current), Modifier.width(64.dp),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (slot.emptyEquipmentSlot) Text(stringResource(R.string.character_ui_empty), style = MaterialTheme.typography.bodyMedium)
                        else EquipmentNameText(slot.detail, originalName = slot.originalEquipmentName, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item {
                    Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.equipment_compare_candidate), Modifier.width(64.dp),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        EquipmentCandidateName(candidate.label, originalName = candidate.originalEquipmentName)
                    }
                }
                if (changes.isNullOrEmpty()) item {
                    Text(stringResource(if (changes == null) R.string.equipment_ui_comparison_unavailable else R.string.equipment_ui_no_changes),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    stickyHeader {
                        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                            Column {
                                EquipmentComparisonRow(stacked, null)
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                    groups.forEach { (group, rows) ->
                        if (group.isNotEmpty()) item {
                            Text(gameText(group), Modifier.padding(top = 8.dp, bottom = 2.dp).semantics { heading() },
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        items(rows) { change -> EquipmentComparisonRow(stacked, change) }
                    }
                }
            }
        }
    }
}

/** Aligns a changed attribute with the column headings, placing its name above the values at narrow widths.
 * @param stacked Whether the three numbers need the whole row. @param change Stat values, or null for the header.
 * @return Unit. Callers: EquipmentComparisonDialog.
 */
@Composable
private fun EquipmentComparisonRow(stacked: Boolean, change: EquipmentStatChange?) {
    val colors = MaterialTheme.colorScheme
    val heading = change == null
    val attribute = change?.attribute
    val unit = when (attribute?.unit) { null -> ""; "x" -> "×"; else -> attribute.unit }
    val name = if (attribute == null) stringResource(R.string.equipment_ui_stats) else
        gameText(attribute.label) + if (unit.isEmpty()) "" else " ($unit)"
    val currentLabel = stringResource(R.string.equipment_compare_current)
    val candidateLabel = stringResource(R.string.equipment_compare_candidate)
    val differenceLabel = stringResource(R.string.equipment_compare_difference)
    val current = change?.current?.toPlainString() ?: "—"
    val candidate = change?.candidate?.toPlainString() ?: "—"
    val delta = change?.delta
    val difference = if (delta == null) "" else (if (delta.signum() > 0) "+" else "") + delta.toPlainString()
    val differenceInk = if (delta == null) colors.onSurfaceVariant else {
        val lowerIsBetter = attribute?.label == "Burden" || attribute?.label == "Interference"
        if ((delta.signum() > 0) != lowerIsBetter) colors.primary else colors.error
    }
    val body = MaterialTheme.typography.bodyMedium
    val style = if (heading) MaterialTheme.typography.labelMedium else body.copy(fontFeatureSettings = "tnum")
    val semantics = if (heading) Modifier.semantics { heading() } else {
        val spokenDifference = if (unit == "%") stringResource(R.string.equipment_ui_percentage_points, difference) else difference + unit
        val absent = stringResource(R.string.equipment_compare_absent)
        val reading = listOf(name, "$currentLabel ${change?.current?.let { current + unit } ?: absent}",
            "$candidateLabel ${change?.candidate?.let { candidate + unit } ?: absent}", "$differenceLabel $spokenDifference").joinToString(", ")
        Modifier.semantics(mergeDescendants = true) { contentDescription = reading }
    }
    Column(Modifier.fillMaxWidth().then(semantics).padding(vertical = if (heading) 7.dp else 4.dp)) {
        if (stacked && !heading) Text(name, style = body)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (!stacked) Text(name, Modifier.weight(1.85f), style = style, color = if (heading) colors.onSurfaceVariant else colors.onSurface)
            Text(if (heading) currentLabel else current, Modifier.weight(1f), style = style,
                color = colors.onSurfaceVariant, textAlign = TextAlign.End)
            Text(if (heading) candidateLabel else candidate, Modifier.weight(1f), style = style,
                color = if (heading) colors.onSurfaceVariant else colors.onSurface, textAlign = TextAlign.End)
            Text(if (heading) differenceLabel else difference, Modifier.weight(1.12f), style = style,
                color = differenceInk, textAlign = TextAlign.End)
        }
    }
}

// These leading symbols are status markers in the source equipment list, separate from translation decoration.
// Only their presentation changes; the original name and the submitted equipment ID stay untouched.
private data class EquipmentMarker(val symbol: String, val icon: ImageVector, val label: Int)
private val equipmentMarkers = listOf(
    EquipmentMarker("🗡", Icons.Default.CheckCircle, R.string.equipment_ui_equipped),
    EquipmentMarker("🛡", Icons.Default.Shield, R.string.equipment_ui_protected),
    EquipmentMarker("⚠", Icons.Default.Warning, R.string.equipment_ui_damaged),
    EquipmentMarker("❌", Icons.Default.Block, R.string.equipment_ui_unusable),
    EquipmentMarker("📦", Icons.Default.Inventory2, R.string.equipment_ui_stored),
    EquipmentMarker("📌", Icons.Default.PushPin, R.string.equipment_ui_pinned),
    EquipmentMarker("🔒", Icons.Default.Lock, R.string.equipment_ui_locked),
    EquipmentMarker("🔺", Icons.Default.KeyboardArrowUp, R.string.equipment_ui_high_level),
)

/** Displays the equipment name and its game-supplied status symbols.
 * @param raw Marked equipment name. @param modifier Compose layout modifier.
 * @param originalName Canonical name for aliases. @param showOriginal Whether to include that name.
 * @param style Typography for the display name. @return Unit. Callers: EquipmentSelection and EquipmentReadoutSheet.
 */
@Composable
internal fun EquipmentCandidateName(raw: String, modifier: Modifier = Modifier, originalName: String? = null,
    showOriginal: Boolean = false, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium) {
    var name = raw.trimStart()
    val markers = buildList {
        while (true) {
            val marker = equipmentMarkers.firstOrNull { name.startsWith(it.symbol) } ?: break
            add(marker)
            name = name.removePrefix(marker.symbol).trimStart('\uFE0F', '\uFE0E', ' ')
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        EquipmentNameText(name, originalName = originalName, showOriginal = showOriginal, style = style)
        if (markers.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            markers.forEach { Icon(it.icon, stringResource(it.label), Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun EquipmentNotice(message: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large) {
        Text(messageText(message), Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}
