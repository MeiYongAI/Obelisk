package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mitahv.mobile.i18n.LocalMessageTranslator
import com.mitahv.mobile.i18n.messageText
import kotlinx.coroutines.launch

/** Opens a centered panel with a fixed heading and a close control.
 * @param title Localized heading. @param onDismiss Returns to the underlying page. @param content Dialog body.
 * @return Unit. Callers: AbilitiesScreen, AbilitySlotDialog and EquipmentComparisonDialog.
 */
@Composable
internal fun TitledDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 520.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.heightIn(max = 640.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.game_ui_close)) }
                }
                content()
            }
        }
    }
}

internal data class MobileChoice(
    val value: String,
    val label: String,
    val enabled: Boolean = true,
    val group: String = "",
)

/** Presents selectable choices in a modal sheet, optionally using wrapping chips.
 * @param title Localized heading displayed at the top.
 * @param choices Values and labels available for selection.
 * @param selectedValue Currently selected value, or null.
 * @param onSelect Callback receiving the chosen value after the sheet closes.
 * @param onDismiss Callback closing the sheet without a choice.
 * @param searchable Whether to show a field that filters the choices.
 * @param compact Whether to arrange choices in a wrapping chip layout.
 * @param translateLabels Boolean, false for verbatim user names and already localized choices.
 * @param listStatus Optional composable above list choices, replacing the generic empty message.
 * @return Unit. Callers: ActionDialog, BlockChoices, BazaarSectionsScreen, BazaarPageComponents and BattleBindingsScreen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MobileChoiceSheet(
    title: String,
    choices: List<MobileChoice>,
    selectedValue: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    searchable: Boolean = choices.size > 12,
    compact: Boolean = false,
    translateLabels: Boolean = true,
    listStatus: (@Composable () -> Unit)? = null,
) {
    val translator = LocalMessageTranslator.current
    val sheetTitle = messageText(title)
    var search by rememberSaveable(title) { mutableStateOf("") }
    var closing by remember { mutableStateOf(false) }
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val scope = rememberCoroutineScope()
    fun closeWith(action: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            sheetState.hide()
            if (!sheetState.isVisible) action() else closing = false
        }
    }
    val filtered = choices.filter { choice ->
        !searchable || search.isBlank() || listOf(choice.label, choice.group).any {
            it.contains(search.trim(), ignoreCase = true) ||
                (translateLabels && translator.translate(it).contains(search.trim(), ignoreCase = true))
        }
    }
    val displayLabel: @Composable (MobileChoice) -> String = { if (translateLabels) messageText(it.label) else it.label }
    PageBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.semantics { paneTitle = sheetTitle },
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(sheetTitle, Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall)
                IconButton(onClick = { closeWith(onDismiss) }, enabled = !closing) {
                    Icon(Icons.Filled.Close, stringResource(R.string.game_ui_close_menu))
                }
            }
            if (searchable && !compact) OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                label = { Text(stringResource(R.string.game_ui_search)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 8.dp),
            )
            if (compact) {
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 480.dp)
                        .verticalScroll(rememberScrollState()).selectableGroup()
                        .padding(PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp).withPageBottom()),
                ) {
                    if (filtered.isEmpty()) Text(stringResource(R.string.game_ui_no_matches), Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    filtered.groupBy { it.group }.forEach { (group, options) ->
                        if (group.isNotBlank()) Text(messageText(group),
                            Modifier.padding(horizontal = 4.dp, vertical = 8.dp).semantics { heading() },
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            options.forEach { choice ->
                                val selected = choice.value == selectedValue
                                FilterChip(
                                    selected = selected,
                                    onClick = { closeWith { onDismiss(); onSelect(choice.value) } },
                                    enabled = choice.enabled && !closing,
                                    label = { Text(displayLabel(choice), Modifier.widthIn(max = 260.dp)) },
                                    leadingIcon = if (selected) ({ Icon(Icons.Filled.Check, null) }) else null,
                                )
                            }
                        }
                    }
                }
            } else LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).selectableGroup(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp).withPageBottom(),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (listStatus != null) item { listStatus() }
                else if (filtered.isEmpty()) item {
                    Text(stringResource(R.string.game_ui_no_matches), Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                filtered.groupBy { it.group }.forEach { (group, options) ->
                    if (group.isNotBlank()) item {
                        Text(messageText(group), Modifier.padding(horizontal = 16.dp, vertical = 8.dp).semantics { heading() },
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    itemsIndexed(options) { _, choice ->
                        val selected = choice.value == selectedValue
                        Surface(
                            selected = selected,
                            onClick = { closeWith { onDismiss(); onSelect(choice.value) } },
                            enabled = choice.enabled && !closing,
                            shape = MaterialTheme.shapes.large,
                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerLow,
                            contentColor = if (!choice.enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                                else if (selected) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurface,
                        ) {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(displayLabel(choice), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                if (selected) Icon(Icons.Filled.Check, null, Modifier.size(24.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
