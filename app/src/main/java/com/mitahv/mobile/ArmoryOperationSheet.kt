package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*

/** Displays upgrade, repair, charm and fusion costs or base attribute values in aligned rows.
 * @param facts List of original label and value pairs. Blank labels identify stand-alone server lines.
 * @return Unit. Callers: ArmoryDetailContent, ArmorySelectionReview and ArmoryOperationSheet.
 */
@Composable
internal fun ArmoryFacts(facts: List<Pair<String, String>>) {
    val colors = MaterialTheme.colorScheme
    val largeText = LocalDensity.current.fontScale >= 1.3f
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            facts.forEachIndexed { index, (label, value) ->
                if (index > 0) HorizontalDivider(color = colors.outlineVariant.copy(alpha = .45f))
                val display = messageText(value)
                Row(Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (label in itemSprites) ItemArtwork(label, "", Modifier.size(26.dp))
                    if (label.isBlank()) Text(display, style = MaterialTheme.typography.titleSmall, color = colors.primary)
                    else if (display.length > 24 || largeText && display.length > 8) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(messageText(label), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                            Text(display, style = MaterialTheme.typography.titleSmall)
                        }
                    } else {
                        Text(messageText(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant)
                        Text(display, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

/** Uses the original item key for the artwork of a short slot or pouch label.
 * @param name String from the server, before localization. @return Unit.
 * Callers: ArmoryCharmSlot and CharmOptionRow.
 */
@Composable
internal fun CharmArtwork(name: String) {
    val key = when {
        name.endsWith(" (Lesser)") || name.endsWith(" (Greater)") ->
            "${name.substringAfterLast('(').removeSuffix(")")} ${name.substringBeforeLast(" (")} Charm"
        name.endsWith(" Pouch") -> name.removeSuffix(" Pouch") + " Charm Pouch"
        else -> name
    }
    if (key in itemSprites) ItemArtwork(key, "", Modifier.size(36.dp))
}

private enum class ArmoryPanel { Form, Charm, Preview }

/** Provides a shared sheet with an optional local return action and a fixed close button.
 * @param title String localized sheet heading. @param onDismiss () -> Unit closing the operation.
 * @param onBack (() -> Unit)? returning from a nested panel. @param content ColumnScope.() -> Unit sheet body and controls.
 * @return Unit. Callers: ArmoryOperationSheet and ArmoryFusionReview.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArmorySheet(title: String, onDismiss: () -> Unit, onBack: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    val state = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    PageBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.surface) {
        if (onBack != null) BackHandler(onBack = onBack)
        Column(Modifier.fillMaxWidth().imePadding().padding(bottom = pageBottom)) {
            Row(Modifier.fillMaxWidth().padding(start = if (onBack == null) 20.dp else 4.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (onBack != null) IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back))
                }
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.game_ui_close)) }
            }
            content()
        }
    }
}

/** Opens empty slots directly on the charm choices and edits the pouch alongside the cost preview.
 * @param form BazaarSectionsForm specifying server choices, costs and actions.
 * @param busy Boolean preventing edits during submission. @param responseRevision Int identifying the current response.
 * @param onDismiss () -> Unit discarding the draft. @param onSubmit (NativeAction) -> Unit requesting confirmation.
 * @return Unit. Callers: ArmoryDetailContent.
 */
@Composable
internal fun ArmoryOperationSheet(form: BazaarSectionsForm, busy: Boolean, responseRevision: Int,
    onDismiss: () -> Unit, onSubmit: (NativeAction) -> Unit) {
    val initial = remember(form) { form.fields.associate { it.key to if (it.kind == "checkbox" && !it.checked) "" else it.value } }
    val draft = rememberSaveable(form.key, responseRevision, saver = BazaarDraftSaver) { BazaarDraft(form.key, "", initial) }
    val values = draft.values.toMap()
    val charm = form.armoryCharm
    val selected = charm?.charms?.single { it.id == values["charmtype"] }
    var panel by rememberSaveable(form.key, responseRevision) {
        mutableStateOf(if (selected?.id == "0") ArmoryPanel.Charm else ArmoryPanel.Form)
    }
    val unchanged = charm?.unchanged(values) == true
    val title = if (panel == ArmoryPanel.Preview) stringResource(R.string.game_ui_show_stats) else messageText(form.title)
    val canReturn = panel == ArmoryPanel.Preview || (panel == ArmoryPanel.Charm && selected?.id != "0")
    val back: (() -> Unit)? = if (canReturn) ({ panel = ArmoryPanel.Form }) else null
    val choicesState = rememberLazyListState()
    val formState = rememberLazyListState()
    val previewState = rememberLazyListState()
    val colors = MaterialTheme.colorScheme
    ArmorySheet(title, onDismiss, back) {
        val listState = when (panel) {
            ArmoryPanel.Charm -> choicesState
            ArmoryPanel.Preview -> previewState
            ArmoryPanel.Form -> formState
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).pageArrival(panel), state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (panel) {
                ArmoryPanel.Charm -> {
                    val config = requireNotNull(charm)
                    item { Text(stringResource(R.string.armory_cp_available, config.maximumPoints - config.otherPoints),
                        Modifier.padding(horizontal = 4.dp), color = colors.primary, style = MaterialTheme.typography.labelLarge) }
                    val choices = config.charms.filterNot { it.id == "0" }.sortedBy { config.unavailableReason(it) != null }
                    if (choices.isEmpty()) item {
                        Text(stringResource(R.string.game_ui_no_items), color = colors.onSurfaceVariant)
                    }
                    items(choices, key = { "choice:${it.id}" }) { option ->
                        CharmOptionRow(option, !busy, selected = option == selected, reason = config.unavailableReason(option)) {
                            draft.values["charmtype"] = option.id
                            panel = ArmoryPanel.Form
                        }
                    }
                }
                ArmoryPanel.Preview -> item { ArmoryFacts(requireNotNull(charm).details(values)) }
                ArmoryPanel.Form -> {
                    if (form.facts.isNotEmpty()) item { ArmoryFacts(form.facts) }
                    if (charm != null && selected != null) {
                        item {
                            CharmOptionRow(selected, !busy, heading = messageText("护符")) { panel = ArmoryPanel.Charm }
                        }
                        item { Text(messageText("护符袋"), Modifier.padding(start = 4.dp, top = 4.dp),
                            color = colors.primary, style = MaterialTheme.typography.labelLarge) }
                        items(charm.pouches, key = { "pouch:${it.id}" }) { pouch ->
                            CharmOptionRow(pouch, !busy, selected = pouch.id == values["pouchtype"],
                                reason = charm.unavailableReason(pouch, selected)) { draft.values["pouchtype"] = pouch.id }
                        }
                    } else items(form.fields, key = { it.key }) { field ->
                        BazaarField(field, values.getValue(field.key), !busy) { draft.values[field.key] = it }
                    }
                    val summary = form.armoryRepair?.summary(values) ?: charm?.summary(values).orEmpty()
                    if (summary.isNotEmpty()) item { ArmoryFacts(summary) }
                    val error = form.actions.mapNotNull { form.validationError(it, values) }.firstOrNull()
                    if (error != null && !unchanged && (initial != values || charm != null || form.armoryRepair != null)) item {
                        Text(messageText(error), Modifier.padding(horizontal = 4.dp), color = colors.error,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    if (charm != null && charm.currentCharm != "0" && charm.charms.any { it.id == "0" && it.disabledReason == null }) item {
                        val destroy = initial + ("charmtype" to "0")
                        val action = form.actions.single()
                        TextButton(onClick = { onSubmit(form.submit(action, destroy)) },
                            enabled = !busy && form.validationError(action, destroy) == null,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.error)) { Text(messageText("Destroy Charm")) }
                    }
                }
            }
        }
        if (panel == ArmoryPanel.Form) Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (charm != null && charm.details(values).isNotEmpty()) {
                FilledTonalIconButton(onClick = { panel = ArmoryPanel.Preview }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.Info, stringResource(R.string.game_ui_show_stats))
                }
            }
            form.actions.forEach { action ->
                val label = if (unchanged) "Replace Charm" else charm?.label(values) ?: action.label
                Button(onClick = {
                    if (unchanged) panel = ArmoryPanel.Charm else onSubmit(form.submit(action, values))
                }, enabled = !busy && (unchanged || form.validationError(action, values) == null),
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(messageText(label)) }
            }
        }
    }
}

/** Displays the cost, selection state and any blocking reason for a charm or pouch.
 * @param option ArmoryCharmOption from the selected slot. @param enabled Boolean permitting input.
 * @param selected Boolean indicating the checked option. @param heading String? field label in the editor.
 * @param reason String? explaining why this option is unavailable.
 * @param onClick () -> Unit selecting an option or opening the picker. @return Unit. Callers: ArmoryOperationSheet.
 */
@Composable
private fun CharmOptionRow(option: ArmoryCharmOption, enabled: Boolean, selected: Boolean = false,
    heading: String? = null, reason: String? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val available = enabled && reason == null
    Surface(onClick = onClick, enabled = available, modifier = Modifier.semantics { if (heading == null) this.selected = selected },
        shape = MaterialTheme.shapes.large, color = if (selected) colors.secondaryContainer else colors.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CharmArtwork(option.name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (heading != null) Text(heading, style = MaterialTheme.typography.labelMedium, color = colors.primary)
                Text(messageText(option.name), style = MaterialTheme.typography.titleSmall,
                    color = if (available) colors.onSurface else colors.onSurfaceVariant)
                if (reason != null) Text(messageText(reason), style = MaterialTheme.typography.bodySmall, color = colors.error)
            }
            Text(messageText("${option.points} CP"), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            if (heading != null) Icon(Icons.Default.ExpandMore, null, Modifier.size(20.dp))
            else if (selected) Icon(Icons.Default.Check, null, Modifier.size(20.dp), tint = colors.primary)
            else Spacer(Modifier.width(20.dp))
        }
    }
}
