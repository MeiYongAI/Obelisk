package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*

private data class SettingsDraft(val snapshot: String, val values: Map<String, String>, val toggles: Map<String, Boolean>)
private val SettingsDraftSaver = mapSaver<SettingsDraft>(
    save = { mapOf("snapshot" to it.snapshot) + it.values.mapKeys { "value:${it.key}" } + it.toggles.mapKeys { "toggle:${it.key}" } },
    restore = { saved -> SettingsDraft(saved.getValue("snapshot") as String,
        saved.filterKeys { it.startsWith("value:") }.mapKeys { it.key.removePrefix("value:") }.mapValues { it.value as String },
        saved.filterKeys { it.startsWith("toggle:") }.mapKeys { it.key.removePrefix("toggle:") }.mapValues { it.value as Boolean }) },
)

/** Shows the character preferences tab and returns from each category to its list.
 * @param page CharacterSectionsPage with the current world's preferences.
 * @param access PageInteraction controlling navigation and submission.
 * @param onAction (NativeAction) -> Unit submitting the complete form.
 * @param onDraftChanged (Boolean) -> Unit reporting unsaved changes to the character navigation guard.
 * @param responseRevision Int identifying the latest accepted game response.
 * @return Unit. Callers: MainActivity.kt:GameShell.
 */
@Composable
internal fun GameSettingsScreen(page: CharacterSectionsPage, access: PageInteraction, onAction: (NativeAction) -> Unit,
    onDraftChanged: (Boolean) -> Unit, responseRevision: Int) {
    val busy = !access.canSubmit
    val form = page.combinedSettingsForm() ?: return
    val initialValues = form.fields.associate { it.name to it.value }
    val initialToggles = form.fields.associate { it.name to it.checked }
    val snapshot = "${form.action.url}:" + form.fields.joinToString { "${it.name}=${it.value}/${it.checked}" }
    var draft by rememberSaveable(snapshot, stateSaver = SettingsDraftSaver) {
        mutableStateOf(SettingsDraft(snapshot, initialValues, initialToggles))
    }
    val values = if (draft.snapshot == snapshot) draft.values else initialValues
    val toggles = if (draft.snapshot == snapshot) draft.toggles else initialToggles
    val changes = form.fields.filter { values[it.name] != it.value || toggles[it.name] != it.checked }
        .mapTo(mutableSetOf()) { it.name }
    val dirty = changes.isNotEmpty()
    val draftCallback by rememberUpdatedState(onDraftChanged)
    LaunchedEffect(dirty, responseRevision) { draftCallback(dirty) }
    DisposableEffect(Unit) { onDispose { draftCallback(false) } }
    var sectionTitle by rememberSaveable { mutableStateOf<String?>(null) }
    var choiceName by rememberSaveable { mutableStateOf<String?>(null) }
    var infoTitle by remember { mutableStateOf<String?>(null) }
    var lootFamily by rememberSaveable { mutableIntStateOf(0) }
    val section = page.forms.firstOrNull { it.title == sectionTitle }
    val compact = LocalConfiguration.current.screenWidthDp < 370 * LocalDensity.current.fontScale
    val listStates = rememberSaveableStateHolder()
    /** Replace one draft value. @param name String control key. @param value String draft text.
     * @return Unit. Callers: text fields and SettingsChoiceSheet in GameSettingsScreen. */
    fun updateValue(name: String, value: String) { draft = SettingsDraft(snapshot, values + (name to value), toggles) }
    /** Update one switch. @param name String control key. @param value Boolean selected state.
     * @return Unit. Callers: SettingsSwitch in GameSettingsScreen. */
    fun updateToggle(name: String, value: Boolean) { draft = SettingsDraft(snapshot, values, toggles + (name to value)) }
    BackHandler(enabled = section != null && choiceName == null) { sectionTitle = null }

    PageWithActions(showActions = dirty, tonalElevation = 3.dp, actions = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { draft = SettingsDraft(snapshot, initialValues, initialToggles) }, enabled = !busy) {
                Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.hv_settings_undo))
            }
            Button(onClick = { onAction(form.actionWith(values, toggles)) }, enabled = !busy && form.canSubmit(values),
                modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.hv_settings_save))
                if (dirty) Text("  ·  ${changes.size}")
            }
        }
    }) {
        if (section != null) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { sectionTitle = null }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back))
            }
            Text(settingsTitle(section.title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (section.description.isNotBlank()) IconButton(onClick = { infoTitle = section.title }) {
                Icon(Icons.Default.Info, stringResource(R.string.game_ui_details))
            }
        }
        if (section?.title == "Auto-Sell / Auto-Salvage") {
            MotionSegments(listOf(R.string.hv_settings_armor, R.string.hv_settings_weapons, R.string.hv_settings_shields)
                .map { stringResource(it) }, lootFamily, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                lootFamily = it
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!compact) Text(stringResource(R.string.hv_settings_equipment), Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                listOf(R.string.hv_settings_sell, R.string.hv_settings_salvage).forEach { label ->
                    Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                }
            }
        }
        PageStack(section?.title to (if (section?.title == "Auto-Sell / Auto-Salvage") lootFamily else 0), depth = { if (it.first == null) 0 else 1 },
            modifier = Modifier.weight(1f).fillMaxWidth()) { (title, lootFamily) ->
            val section = page.forms.firstOrNull { it.title == title }
            listStates.SaveableStateProvider("$title:$lootFamily") {
                if (section?.title in listOf("Quickbar Slots", "Auto-Cast Slots")) {
                    LazyVerticalGrid(columns = GridCells.Adaptive(144.dp), modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp).withPageBottom(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (page.notices.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { SettingsNotices(page.notices) }
                        if (section!!.title == "Auto-Cast Slots" && page.summary.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(messageText(page.summary.joinToString("\n")), Modifier.padding(bottom = 8.dp),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(section.fields, key = { it.name }) { field ->
                            SettingsSlot(field, values[field.name] ?: field.value, !access.canNavigate) { choiceName = field.name }
                        }
                    }
                } else LazyColumn(Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp).withPageBottom(),
                    verticalArrangement = Arrangement.spacedBy(PreferenceSpacing)) {
                    if (page.notices.isNotEmpty()) item { SettingsNotices(page.notices) }
                    when {
                        section == null -> page.forms.groupBy { settingsCategory(it.title) }.toSortedMap().forEach { (category, groups) ->
                            item { AppSettingsHeading(stringResource(categoryLabel(category))) }
                            itemsIndexed(groups, key = { _, item -> item.title }) { index, group ->
                                val field = group.fields.singleOrNull()?.takeIf { it.kind == CharacterFieldKind.Choice }
                                val summary = when {
                                    field != null -> field.options.firstOrNull { it.value == values[field.name] }
                                        ?.let { settingsOptionTitle(field, it) }.orEmpty()
                                    group.title == "Quickbar Slots" || group.title == "Auto-Cast Slots" -> {
                                        val used = group.fields.count { slot -> slot.options.any {
                                            it.value == values[slot.name] && !it.isUnassigned && it.label.isNotBlank()
                                        } }
                                        "$used / ${group.fields.size}"
                                    }
                                    group.fields.all { it.kind == CharacterFieldKind.Toggle } ->
                                        "${group.fields.count { toggles[it.name] == true }} / ${group.fields.size}"
                                    else -> ""
                                }
                                SettingsNavigationRow(group, summary, index, groups.size, group.fields.any { it.name in changes },
                                    enabled = access.canNavigate && field?.enabled != false) {
                                    if (field != null) choiceName = field.name else sectionTitle = group.title
                                }
                            }
                        }
                        section.title == "Auto-Sell / Auto-Salvage" -> {
                            val pairs = section.fields.groupBy { it.name.removePrefix("as_c_").removePrefix("as_s_") }
                                .filter { (id, _) -> lootCategory(id) == lootFamily }.values.toList()
                            items(pairs, key = { it.first().name }) { fields ->
                                SettingsLootRow(fields, values, !access.canNavigate, compact) { choiceName = it.name }
                            }
                        }
                        else -> itemsIndexed(section.fields, key = { _, item -> item.name }) { index, field ->
                            when (field.kind) {
                                CharacterFieldKind.Toggle -> SettingsSwitch(field, toggles[field.name] ?: field.checked, !busy, index, section.fields.size) { updateToggle(field.name, it) }
                                CharacterFieldKind.Text -> OutlinedTextField(value = values[field.name] ?: field.value,
                                    onValueChange = { if (field.maxLength == null || it.length <= field.maxLength) updateValue(field.name, it) },
                                    shape = MaterialTheme.shapes.large, label = { Text(settingsFieldTitle(field)) },
                                    supportingText = if (field.hint.isBlank()) null else ({ Text(messageText(field.hint)) }),
                                    keyboardOptions = KeyboardOptions(keyboardType = if (field.name in listOf("fontsize", "fontoff")) KeyboardType.Decimal else KeyboardType.Text),
                                    singleLine = true, enabled = !busy && field.enabled, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                                CharacterFieldKind.Choice -> SettingsSlot(field, values[field.name] ?: field.value, !access.canNavigate) { choiceName = field.name }
                            }
                        }
                    }
                }
            }
        }
    }
    page.forms.firstOrNull { it.title == infoTitle }?.let { group ->
        AlertDialog(onDismissRequest = { infoTitle = null }, title = { Text(settingsTitle(group.title)) },
            text = { Text(gameText(group.description), Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { infoTitle = null }) { Text(stringResource(R.string.game_ui_close)) } })
    }
    form.fields.firstOrNull { it.name == choiceName }?.let { field ->
        val group = page.forms.first { candidate -> candidate.fields.any { it.name == field.name } }
        SettingsChoiceSheet(field, values[field.name] ?: field.value, busy,
            onSelect = { updateValue(field.name, it); choiceName = null }, onDismiss = { choiceName = null },
            group = group.takeIf { it.fields.size == 1 })
    }
}

/** Group a server section for display. @param title String original heading.
 * @return Int section order. Callers: GameSettingsScreen.
 */
private fun settingsCategory(title: String): Int = when (title) {
    "Quickbar Slots", "Auto-Cast Slots", "Equipment Sets" -> 1
    "Auto-Sell / Auto-Salvage", "Shrine Trophy Upgrades" -> 2
    "Font Engine", "Vital Bar Style" -> 3
    else -> 0
}
/** Resolve a localized group heading. @param category Int section order.
 * @return Int string resource. Callers: GameSettingsScreen.
 */
private fun categoryLabel(category: Int): Int = when (category) {
    1 -> R.string.hv_settings_battle
    2 -> R.string.hv_settings_loot
    3 -> R.string.hv_settings_web
    else -> R.string.hv_settings_general
}
// Original equipment type IDs: armor < 100, weapons/staves 100–216, shields 230–242.
/** Group armor, weapons and shields by the game’s item type. @param id String form suffix.
 * @return Int segment index. Callers: GameSettingsScreen.
 */
private fun lootCategory(id: String): Int = when (id.toIntOrNull() ?: 0) {
    in 100..229 -> 1
    in 230..242 -> 2
    else -> 0
}

/** Translate a preference group. @param title String original heading.
 * @return String display title. Callers: GameSettingsScreen, SettingsNavigationRow, SettingsChoiceSheet.
 */
@Composable
private fun settingsTitle(title: String): String = when (title) {
    "Font Engine" -> stringResource(R.string.hv_settings_font)
    "Equipment Sets" -> stringResource(R.string.hv_settings_sets)
    else -> gameText(title)
}

/** Quickbar indices and auto-cast controls share the game's action list. */
private val CharacterSectionField.isActionSlot: Boolean
    get() = name.toIntOrNull() != null || name.startsWith("ac_")

private val CharacterFieldOption.isUnassigned: Boolean
    get() = label == "(Not Assigned)"

/** Resolve a preference label. @param field CharacterSectionField from the form.
 * @return String display name. Callers: GameSettingsScreen, SettingsSwitch, SettingsSlot, SettingsChoiceSheet.
 */
@Composable
private fun settingsFieldTitle(field: CharacterSectionField): String = when (field.name) {
    "fontlocal" -> stringResource(R.string.hv_settings_custom_font)
    "fontface" -> stringResource(R.string.hv_settings_font_family)
    "fontsize" -> stringResource(R.string.hv_settings_font_size)
    "fontwght" -> stringResource(R.string.hv_settings_font_weight)
    "fontstyle" -> stringResource(R.string.hv_settings_font_style)
    "fontoff" -> stringResource(R.string.hv_settings_font_offset)
    "eqs_ability" -> stringResource(R.string.hv_settings_set_abilities)
    "eqs_item" -> stringResource(R.string.game_ui_battle_slots)
    "eqs_skillbar" -> stringResource(R.string.hv_settings_set_skills)
    else -> if (field.isActionSlot) stringResource(R.string.character_ui_slot, field.label.removePrefix("Autocast "))
        else if (field.name.startsWith("as_")) gameText(field.label.substringBefore(" · ")) + " · " +
            stringResource(if (field.name.startsWith("as_c_")) R.string.hv_settings_sell else R.string.hv_settings_salvage)
        else gameText(field.label)
}

/** Describe a selection without changing the submitted value. @param field CharacterSectionField owning the choice.
 * @param option CharacterFieldOption selection. @return String display value.
 * Callers: GameSettingsScreen, SettingsSlot, SettingsLootRow, SettingsChoiceSheet.
 */
@Composable
private fun settingsOptionTitle(field: CharacterSectionField, option: CharacterFieldOption): String = when {
    field.name.startsWith("as_") -> if (option.value == "0") stringResource(R.string.hv_settings_off)
        else "≤ " + gameText(option.label.removePrefix("Sell ").removePrefix("Salvage "))
    field.name == "trophyupgrade" -> when (option.value) {
        "0" -> stringResource(R.string.hv_settings_default)
        "1" -> stringResource(R.string.hv_settings_no_upgrade)
        else -> "T${option.value}"
    }
    field.name == "fontwght" || field.name == "fontstyle" -> when (option.value) {
        "" -> stringResource(R.string.hv_settings_default)
        "normal" -> stringResource(R.string.hv_font_regular)
        "bold" -> stringResource(R.string.hv_font_bold)
        "bolder" -> stringResource(R.string.hv_font_bolder)
        "lighter" -> stringResource(R.string.hv_font_lighter)
        "italic" -> stringResource(R.string.hv_font_italic)
        "oblique" -> stringResource(R.string.hv_font_oblique)
        else -> option.label
    }
    field.name == "difflevel" -> gameText(option.label.substringBefore(" · "))
    field.name == "title_override" -> if (option.value == "0") stringResource(R.string.hv_settings_level_default)
        else gameText(option.label.substringBefore(" · "))
    option.isUnassigned -> stringResource(R.string.character_ui_empty)
    else -> gameText(option.label)
}

/** Display server feedback. @param notices List<String> messages. @return Unit. Callers: GameSettingsScreen.
 */
@Composable
private fun SettingsNotices(notices: List<String>) {
    notices.forEach { message ->
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large) {
            Text(messageText(message), Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

/** Display a preference group and its current choice or occupied slot count.
 * @param form CharacterSectionForm defining the group. @param summary String value shown on the right.
 * @param index Int position. @param size Int group size. @param changed Boolean marking unsaved values.
 * @param enabled Boolean allowing navigation. @param onClick () -> Unit opening the sheet or page.
 * @return Unit. Callers: GameSettingsScreen.
 */
@Composable
private fun SettingsNavigationRow(form: CharacterSectionForm, summary: String, index: Int, size: Int,
    changed: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val icon = when (form.title) {
        "Challenge Level" -> Icons.Default.Speed
        "Display Title" -> Icons.Default.Badge
        "Equipment Sets" -> Icons.Default.Layers
        "Quickbar Slots" -> Icons.Default.ViewModule
        "Auto-Cast Slots" -> Icons.Default.AutoFixHigh
        "Auto-Sell / Auto-Salvage" -> Icons.Default.Recycling
        "Shrine Trophy Upgrades" -> Icons.Default.Redeem
        "Font Engine" -> Icons.Default.TextFields
        else -> Icons.Default.BarChart
    }
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onClick, enabled = enabled, shape = preferenceShape(index, size),
        color = if (changed) colors.secondaryContainer else colors.surfaceContainerLow) {
        PreferenceRow(icon) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(2.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(settingsTitle(form.title), Modifier.padding(end = 8.dp), style = MaterialTheme.typography.bodyLarge)
                if (summary.isNotBlank()) Text(summary, style = MaterialTheme.typography.labelLarge, color = colors.primary)
            }
            Icon(if (form.fields.singleOrNull()?.kind == CharacterFieldKind.Choice) Icons.Default.ArrowDropDown
                else Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        }
    }
}

/** Display a whole-row switch in a preference group.
 * @param field CharacterSectionField defining the switch. @param checked Boolean draft value.
 * @param enabled Boolean permitting changes. @param index Int row position. @param size Int group size.
 * @param onToggle (Boolean) -> Unit editing the draft. @return Unit. Callers: GameSettingsScreen.
 */
@Composable
private fun SettingsSwitch(field: CharacterSectionField, checked: Boolean, enabled: Boolean, index: Int, size: Int,
    onToggle: (Boolean) -> Unit) {
    Surface(shape = preferenceShape(index, size), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .toggleable(checked, enabled = enabled && field.enabled, role = Role.Switch, onValueChange = onToggle)
            .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(settingsFieldTitle(field), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = checked, onCheckedChange = null, enabled = enabled && field.enabled)
        }
    }
}

/** Draw the action identified by its original label, or the empty slot affordance.
 * @param option CharacterFieldOption from the game. @param title String localized action name.
 * @param inPicker Boolean indicating that the empty choice clears the slot.
 * @return Unit. Callers: SettingsSlot, SettingsChoiceSheet.
 */
@Composable
private fun SettingsActionIcon(option: CharacterFieldOption, title: String, inPicker: Boolean) {
    val modifier = Modifier.size(32.dp)
    if (option.isUnassigned) {
        Icon(if (inPicker) Icons.Default.Block else Icons.Default.Add, null, modifier.padding(5.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        BattleIcon(battleActionKeys[option.label], title, modifier.clip(MaterialTheme.shapes.extraSmall))
    }
}

/** Show a slot and its draft assignment. @param field CharacterSectionField for the slot.
 * @param value String draft ID. @param busy Boolean blocking input. @param onClick () -> Unit opening choices.
 * @return Unit. Callers: GameSettingsScreen.
 */
@Composable
private fun SettingsSlot(field: CharacterSectionField, value: String, busy: Boolean, onClick: () -> Unit) {
    val option = field.options.firstOrNull { it.value == value }
    val colors = MaterialTheme.colorScheme
    val empty = option?.isUnassigned == true
    val optionTitle = option?.let { settingsOptionTitle(field, it) } ?: value
    val changed = value != field.value
    Surface(onClick = onClick, enabled = !busy && field.enabled, shape = MaterialTheme.shapes.large,
        color = if (changed) colors.secondaryContainer else colors.surfaceContainerLow) {
        if (!field.isActionSlot) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(settingsFieldTitle(field), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(optionTitle, color = colors.primary, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Default.ArrowDropDown, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
            }
        } else Column(Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(settingsFieldTitle(field), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    color = if (empty) colors.onSurfaceVariant else colors.primary)
                if (option != null) SettingsActionIcon(option, optionTitle, inPicker = false)
            }
            Text(optionTitle, style = MaterialTheme.typography.titleSmall,
                color = if (empty) colors.onSurfaceVariant else LocalContentColor.current)
        }
    }
}

/** Pair sale and salvage thresholds for one equipment type. @param fields List<CharacterSectionField> for the type.
 * @param values Map<String, String> draft choices. @param busy Boolean blocking input.
 * @param compact Boolean moving the equipment name above the two thresholds on narrow screens.
 * @param onSelect (CharacterSectionField) -> Unit opening a threshold. @return Unit. Callers: GameSettingsScreen.
 */
@Composable
private fun SettingsLootRow(fields: List<CharacterSectionField>, values: Map<String, String>, busy: Boolean, compact: Boolean,
    onSelect: (CharacterSectionField) -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        val name = gameText(fields.first().label.substringBefore(" · "))
        Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (compact) Text(name, Modifier.padding(start = 4.dp, top = 4.dp), style = MaterialTheme.typography.titleSmall)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!compact) Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                listOf("as_c_", "as_s_").forEach { prefix ->
                    val field = fields.firstOrNull { it.name.startsWith(prefix) }
                    if (field != null) {
                        val option = field.options.firstOrNull { it.value == (values[field.name] ?: field.value) }
                        FilledTonalButton(onClick = { onSelect(field) }, enabled = !busy && field.enabled,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = when (option?.value) {
                                    "0" -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    field.value -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.tertiaryContainer
                                },
                                contentColor = when (option?.value) {
                                    "0" -> MaterialTheme.colorScheme.onSurfaceVariant
                                    field.value -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onTertiaryContainer
                                }),
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)) {
                            Text(option?.let { settingsOptionTitle(field, it) }.orEmpty(), style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center)
                        }
                    } else Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** Show available choices near the current selection. @param field CharacterSectionField being edited.
 * @param value String selected ID. @param busy Boolean blocking input. @param onSelect (String) -> Unit updating the draft.
 * @param onDismiss () -> Unit closing the sheet. @param group CharacterSectionForm? single-choice parent.
 * @return Unit. Callers: GameSettingsScreen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsChoiceSheet(field: CharacterSectionField, value: String, busy: Boolean,
    onSelect: (String) -> Unit, onDismiss: () -> Unit, group: CharacterSectionForm?) {
    val title = group?.let { settingsTitle(it.title) } ?: settingsFieldTitle(field)
    val description = group?.description.orEmpty()
    var showInfo by remember { mutableStateOf(false) }
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    PageBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.semantics { paneTitle = title }) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            if (description.isNotBlank()) IconButton(onClick = { showInfo = true }) { Icon(Icons.Default.Info, stringResource(R.string.game_ui_details)) }
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.game_ui_close)) }
        }
        val list = rememberLazyListState(initialFirstVisibleItemIndex =
            (field.options.indexOfFirst { it.value == value } - 2).coerceAtLeast(0))
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).selectableGroup(), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp).withPageBottom(),
            verticalArrangement = Arrangement.spacedBy(PreferenceSpacing)) {
            itemsIndexed(field.options, key = { _, option -> option.value }) { index, option ->
                val selected = option.value == value
                Surface(selected = selected, onClick = { onSelect(option.value) }, enabled = !busy && field.enabled && option.enabled,
                    shape = preferenceShape(index, field.options.size),
                    color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = if (!field.enabled || !option.enabled) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        else if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val optionTitle = settingsOptionTitle(field, option)
                        if (field.isActionSlot) SettingsActionIcon(option, optionTitle, inPicker = true)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(optionTitle, style = MaterialTheme.typography.bodyLarge)
                            val detail = option.label.substringAfter(" · ", "")
                            if (detail.isNotBlank()) when {
                                field.name == "title_override" && option.value != "0" ->
                                    Text(gameText(detail), style = MaterialTheme.typography.bodyMedium)
                                field.name == "difflevel" -> Text(
                                    "${stringResource(R.string.game_ui_exp)} ${detail.replaceFirst('X', '×')}",
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        if (selected) Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                    }
                }
            }
        }
    }
    if (showInfo) AlertDialog(onDismissRequest = { showInfo = false }, title = { Text(title) },
        text = { Text(gameText(description), Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { showInfo = false }) { Text(stringResource(R.string.game_ui_close)) } })
}
