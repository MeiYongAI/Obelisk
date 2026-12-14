package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import okhttp3.HttpUrl

/** Routes the current armory response to its list or equipment editor.
 * @param page BazaarSectionsPage parsed from the active world. @param access PageInteraction for the current request.
 * @param responseRevision Int accepted page revision. @param loadCharm Suspended HttpUrl to BazaarSectionsForm lookup.
 * @param onAction (NativeAction) -> Unit requesting an operation. @param onBack (NativeAction) -> Unit returning to the parent.
 * @return Unit. Callers: MainActivity.kt:GameShell.
 */
@Composable
internal fun ArmoryScreen(page: BazaarSectionsPage, access: PageInteraction, responseRevision: Int,
    loadCharm: suspend (HttpUrl) -> BazaarSectionsForm,
    onAction: (NativeAction) -> Unit, onBack: (NativeAction) -> Unit) {
    val armory = page.armory ?: return
    val subpage = armory.mode != ArmoryViewMode.List
    val listStates = rememberSaveableStateHolder()
    BackHandler(enabled = subpage && armory.backAction != null) {
        if (access.canNavigate) onBack(armory.backAction!!)
    }
    val back: () -> Unit = { armory.backAction?.takeIf(access::allows)?.let(onBack) }
    if (armory.mode == ArmoryViewMode.Detail) ArmoryDetailContent(page, access, responseRevision, back, onAction, loadCharm)
    else ArmoryEquipmentList(page, access, responseRevision, listStates, back, onAction)
}

@Composable
internal fun ArmorySubpageHeader(title: String, onBack: () -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack, enabled = enabled) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back))
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
    }
}

/**
 * Displays equipment for an armory operation and keeps the selection visible during inspection.
 *
 * @param page [BazaarSectionsPage] with equipment, operations, and material costs.
 * @param access [PageInteraction] permissions for navigation and submissions.
 * @param responseRevision Response number identifying the current selection form.
 * @param listStates [SaveableStateHolder] retaining the equipment list positions.
 * @param onBack () -> Unit returning from the current operation to the armory list.
 * @param onAction Callback for the selected equipment or operation [NativeAction].
 * @return [Unit].
 * Callers: ArmoryScreen.kt:ArmoryScreen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArmoryEquipmentList(page: BazaarSectionsPage, access: PageInteraction, responseRevision: Int, listStates: SaveableStateHolder,
    onBack: () -> Unit, onAction: (NativeAction) -> Unit) {
    val armory = page.armory ?: return
    val busy = !access.canSubmit
    val form = page.forms.firstOrNull { f -> f.armoryStatFusion != null || f.fields.any { it.name == "eqids[]" } }
    val fusion = form?.armoryStatFusion
    val donors = remember(fusion) { fusion?.candidates?.associateBy { it.id }.orEmpty() }
    var donorId by rememberSaveable(armory.currentUrl, responseRevision) { mutableStateOf<String?>(null) }
    val managing = armory.screen == "organize" && form != null
    val inlineOperation = armory.screen in setOf("repair", "soulbind", "purchase", "sell", "salvage")
    val initial = remember(form) { form?.fields?.associate { it.key to if (it.kind == "checkbox" && !it.checked) "" else it.value }.orEmpty() }
    val snapshot = remember(page, initial) { bazaarDraftSnapshot(page, initial) }
    var savedDraft by rememberSaveable(snapshot, if (managing || inlineOperation) responseRevision else 0, stateSaver = BazaarDraftSaver) {
        mutableStateOf(BazaarDraft(snapshot, "", initial))
    }
    val draft = if (savedDraft.snapshot == snapshot) savedDraft else remember(snapshot) { BazaarDraft(snapshot, "", initial) }
    SideEffect { if (savedDraft !== draft) savedDraft = draft }
    val fields = form?.fields?.filter { it.name == "eqids[]" }.orEmpty()
    val values = draft.values.toMap()
    val selectedCount = fields.count { !values[it.key].isNullOrBlank() }
    val options = form?.fields?.filterNot { it.name == "eqids[]" }.orEmpty()
    LaunchedEffect(draft, selectedCount == 0) {
        if ((managing || inlineOperation) && selectedCount == 0)
            options.forEach { draft.values[it.key] = initial[it.key].orEmpty() }
    }
    val directOpen = form?.singleEquipment == true && form.actions.singleOrNull()?.method == "GET"
    val canChoose = if (directOpen) access.canNavigate else access.canSubmit
    var reviewOpen by rememberSaveable(snapshot, responseRevision) { mutableStateOf(false) }
    var protectedKey by remember(snapshot) { mutableStateOf<String?>(null) }
    var detailsKey by rememberSaveable(snapshot) { mutableStateOf<String?>(null) }
    /** Opens a GET operation, reviews a fusion donor, or updates the local equipment selection.
     * @param field BazaarSectionsField selected by the user. @return Unit.
     * Callers: ArmoryEquipmentList row and protected-selection confirmation.
     */
    fun choose(field: BazaarSectionsField) {
        if (!canChoose || form == null) return
        if (fusion != null) {
            donorId = field.value
        } else if (directOpen) {
            val entered = values + fields.associate { it.key to if (it.key == field.key) it.value else "" }
            onAction(form.submit(form.actions.single(), entered))
        } else {
            val wasSelected = !draft.values[field.key].isNullOrBlank()
            if (form.singleEquipment) fields.forEach { draft.values[it.key] = "" }
            draft.values[field.key] = if (wasSelected) "" else field.value
        }
    }
    val operation = armory.operations.firstOrNull { it.action.url.queryParameter("screen") == armory.screen }
    val selectionLabel = if (selectedCount > 0 && form != null && !directOpen) operation?.label ?: form.title else null
    val filter = armory.filters.firstOrNull { it.selected } ?: armory.filters.firstOrNull { it.action.url.queryParameter("filter") == armory.filter }
    if (!managing && !inlineOperation && reviewOpen && form != null && selectionLabel != null) {
        BackHandler { reviewOpen = false }
        ArmorySelectionReview(form, values, busy, onValueChange = { key, value -> draft.values[key] = value },
            onBack = { reviewOpen = false }, onSubmit = { reviewOpen = false; onAction(it) })
        return
    }
    PageWithActions(showActions = selectionLabel != null, actions = {
        val summary = if (inlineOperation && form != null) form.equipmentSummary(values) else emptyList()
        val price = if (armory.screen == "purchase" || armory.screen == "sell") summary.singleOrNull()?.second else null
        val errors = if (inlineOperation && form != null) form.actions.associateWith { form.validationError(it, values) } else emptyMap()
        if (managing) {
            Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                options.forEach { field ->
                    Box(Modifier.weight(1f)) {
                        if (field.name in setOf("set_pinned", "set_stored", "set_locked")) {
                            ArmoryManagementField(field, values[field.key].orEmpty(), !busy) { draft.values[field.key] = it }
                        } else BazaarField(field, values[field.key].orEmpty(), !busy) { draft.values[field.key] = it }
                    }
                }
            }
        }
        if (inlineOperation) {
            Column(Modifier.fillMaxWidth().heightIn(max = 144.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)) {
                options.forEach { field ->
                    BazaarField(field, values[field.key].orEmpty(), !busy) { draft.values[field.key] = it }
                }
                if (price == null && summary.isNotEmpty()) {
                    Box(Modifier.padding(top = 8.dp)) { BazaarFacts(summary) }
                }
                errors.values.filterNotNull().distinct().forEach {
                    Text(messageText(it), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.game_ui_selection_count, selectedCount), style = MaterialTheme.typography.labelLarge)
                if (price != null) Text(price, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            if ((managing || inlineOperation) && form != null) {
                val hasChange = !managing || options.any { values[it.key] != initial[it.key] }
                form.actions.forEach { action ->
                    val error = if (managing) form.validationError(action, values) else errors[action]
                    Button(onClick = { onAction(form.submit(action, values)) },
                        enabled = access.allows(action) && hasChange && error == null,
                        modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(when {
                            form.actions.size > 1 -> messageText(action.label)
                            managing -> stringResource(R.string.game_ui_apply)
                            else -> messageText(selectionLabel ?: action.label)
                        })
                    }
                }
            } else Button(onClick = { reviewOpen = true }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                selectionLabel?.let { Text(messageText(it)) }
            }
        }
    }) {
        if (armory.mode == ArmoryViewMode.Fusion) ArmorySubpageHeader(messageText("Stat Fusion"), onBack, access.allows(armory.backAction))
        if (armory.mode == ArmoryViewMode.List) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (armory.operations.isNotEmpty()) ArmoryMenu(armory.operations, operation, access, onAction,
                    operations = true, modifier = Modifier.weight(1f))
                if (armory.filters.isNotEmpty()) ArmoryMenu(armory.filters, filter, access, onAction,
                    operations = false, modifier = Modifier.weight(1f))
                if (form != null && !form.singleEquipment && fields.isNotEmpty()) {
                    val eligible = fields.filter { it.selectionConfirmation == null }
                    val allSelected = eligible.isNotEmpty() && eligible.all { !values[it.key].isNullOrBlank() }
                    TextButton(onClick = {
                        if (allSelected) fields.forEach { draft.values[it.key] = "" }
                        else eligible.forEach { draft.values[it.key] = it.value }
                    }, enabled = !busy && eligible.isNotEmpty(), contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text(stringResource(if (allSelected) R.string.game_ui_clear_selection else R.string.game_ui_select_all))
                    }
                }
            }
            if (armory.summary.isNotEmpty()) {
                FlowRow(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    armory.summary.forEach { (label, value) ->
                        val name = when (label.removeSuffix(":")) {
                            "Inventory Capacity" -> stringResource(R.string.armory_inventory)
                            "Storage Capacity" -> stringResource(R.string.armory_storage)
                            else -> messageText(label)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        if (fusion != null) {
            Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.armory_fusion_target), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer)
                    EquipmentNameText(fusion.targetName, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        listStates.SaveableStateProvider(armory.currentUrl.toString()) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 16.dp).withPageBottom()) {
                items(page.messages) { message ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium) {
                        Text(messageText(message), Modifier.fillMaxWidth().padding(12.dp))
                    }
                }
                if (fields.isEmpty()) item {
                    val empty = page.sections.firstOrNull { it.emptyText.isNotBlank() && it.title != "Credits" }?.emptyText
                    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Default.Inventory2, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.outline)
                        Text(empty?.let { messageText(it) } ?: stringResource(R.string.game_ui_no_items),
                            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                items(fields, key = { it.key }) { field ->
                    val selected = !values[field.key].isNullOrBlank()
                    val donor = donors[field.value]
                    val preview = when {
                        donor != null -> listOfNotNull(stringResource(R.string.armory_fusion_boost, donor.totalBoost),
                            "${gameNumber(donor.credits)} C",
                            if (field.selectionConfirmation != null) stringResource(R.string.armory_fusion_protected) else null
                        ).joinToString("  ·  ")
                        armory.screen in setOf("purchase", "sell") -> form?.equipmentCosts?.get(field.value)?.credits?.let { "$it C" }
                        else -> null
                    }
                    ArmoryEquipmentRow(field, selected, directOpen || donor != null, form?.singleEquipment == true, !canChoose,
                        preview = preview,
                        onDetails = { detailsKey = field.key }, onClick = {
                            if (!selected && field.selectionConfirmation != null) protectedKey = field.key else choose(field)
                        })
                }
            }
        }
    }
    donorId?.let { id ->
        if (form != null && fusion != null) {
            ArmoryFusionReview(form, fusion, donors.getValue(id), busy, onDismiss = { donorId = null }, onSubmit = onAction)
        }
    }
    val detail = detailsKey?.let { key -> fields.firstOrNull { it.key == key } }
    if (detail?.readout != null) {
        EquipmentReadoutSheet(detail.label, detail.originalEquipmentName, detail.readout) { detailsKey = null }
    }
    fields.firstOrNull { it.key == protectedKey }?.let { field ->
        BazaarDialog(onDismissRequest = { protectedKey = null }, title = { Text(stringResource(R.string.game_ui_select_protected)) },
            text = { Text(messageText(field.selectionConfirmation.orEmpty())) },
            confirmButton = { TextButton(onClick = { protectedKey = null; choose(field) }, enabled = canChoose) { Text(stringResource(R.string.game_ui_select)) } },
            dismissButton = { TextButton(onClick = { protectedKey = null }) { Text(stringResource(R.string.game_ui_cancel)) } })
    }
}

/** Shows a direct choice of armory operations or equipment categories.
 * @param links List of BazaarSectionsLink values from the server. @param selected Current link or null.
 * @param access PageInteraction governing navigation. @param onAction (NativeAction) -> Unit opening a choice.
 * @param operations Boolean identifying the primary operation selector. @param modifier Modifier allocating row width.
 * @return Unit. Callers: ArmoryEquipmentList.
 */
@Composable
private fun ArmoryMenu(links: List<BazaarSectionsLink>, selected: BazaarSectionsLink?, access: PageInteraction,
    onAction: (NativeAction) -> Unit, operations: Boolean, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val title = stringResource(if (operations) R.string.armory_operation else R.string.game_ui_filter)
    val colors = MaterialTheme.colorScheme
    val compact = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() < 360.dp || fontScale >= 1.3f }
    Surface(onClick = { open = true }, enabled = links.any { access.allows(it.action) },
        modifier = modifier, shape = MaterialTheme.shapes.large,
        color = if (operations) colors.secondaryContainer else colors.surfaceContainer) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = if (compact) 8.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)) {
            if (!compact) Icon(if (operations) Icons.Default.Tune else Icons.Default.FilterList, null, Modifier.size(18.dp))
            Text(selected?.let { messageText(it.label) } ?: title, Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ExpandMore, null, Modifier.size(18.dp))
        }
    }
    if (open) MobileChoiceSheet(title, links.map { MobileChoice(it.action.url.toString(), it.label, access.allows(it.action)) },
        selected?.action?.url?.toString(), onSelect = { url ->
            open = false
            val choice = links.first { it.action.url.toString() == url }
            if (choice != selected) onAction(choice.action)
        }, onDismiss = { open = false }, searchable = false, compact = !operations)
}

/** Displays an equipment row with a separate action for inspecting its attributes.
 * @param field BazaarSectionsField containing the name, preview and equipment statistics.
 * @param selected Boolean indicating membership in the current selection.
 * @param directOpen Boolean indicating that tapping the row opens the operation directly.
 * @param single Boolean limiting selection to one item.
 * @param busy Boolean disabling the primary row action while a request is pending.
 * @param preview String? showing the cost of the operation.
 * @param onDetails () -> Unit opening the equipment sheet without changing the selection.
 * @param onClick () -> Unit selecting the item or opening its operation.
 * @return Unit. Callers: ArmoryScreen.kt:ArmoryEquipmentList.
 */
@Composable
private fun ArmoryEquipmentRow(field: BazaarSectionsField, selected: Boolean, directOpen: Boolean, single: Boolean,
    busy: Boolean, preview: String?, onDetails: () -> Unit, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = !busy, shape = MaterialTheme.shapes.large,
        modifier = Modifier.semantics { if (!directOpen) this.selected = selected },
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!directOpen) {
                if (single) RadioButton(selected, onClick = null, enabled = !busy)
                else Checkbox(selected, onCheckedChange = null, enabled = !busy)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                EquipmentCandidateName(field.label, originalName = field.originalEquipmentName, showOriginal = true,
                    style = MaterialTheme.typography.titleSmall)
                if (preview != null) Text(preview, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                else (field.equipmentPreview ?: field.details.firstOrNull()?.second)?.takeIf(String::isNotBlank)?.let {
                    Text(messageText(it), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (field.readout != null) IconButton(onClick = onDetails) {
                Icon(Icons.Default.Info, stringResource(R.string.game_ui_show_stats), Modifier.size(20.dp))
            } else if (directOpen) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.padding(12.dp).size(20.dp))
            }
        }
    }
}

/** Reviews the selected equipment, required materials and validation before confirmation.
 * @param form BazaarSectionsForm for the operation. @param values Map of field keys to entered strings.
 * @param busy Boolean blocking submission. @param onValueChange (String, String) -> Unit updating the draft.
 * @param onBack () -> Unit returning to selection. @param onSubmit (NativeAction) -> Unit requesting confirmation.
 * @return Unit. Callers: ArmoryEquipmentList.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArmorySelectionReview(form: BazaarSectionsForm, values: Map<String, String>, busy: Boolean,
    onValueChange: (String, String) -> Unit, onBack: () -> Unit, onSubmit: (NativeAction) -> Unit) {
    val selected = form.fields.filter { it.name == "eqids[]" && !values[it.key].isNullOrBlank() }
    val summary = form.equipmentSummary(values)
    val options = form.fields.filter { it.name != "eqids[]" }
    val error = form.actions.mapNotNull { form.validationError(it, values) }.firstOrNull()
    PageWithActions(modifier = Modifier.fillMaxSize().imePadding(), actions = {
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                form.actions.forEach { action ->
                    Button(onClick = { onSubmit(form.submit(action, values)) },
                        enabled = !busy && form.validationError(action, values) == null, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text(messageText(action.label))
                    }
                }
            }
        }) {
            ArmorySubpageHeader(messageText(form.title), onBack)
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(16.dp).withPageBottom(),
                verticalArrangement = Arrangement.spacedBy(16.dp)) {
                item {
                    if (selected.size == 1) EquipmentCandidateName(selected.single().label, originalName = selected.single().originalEquipmentName, showOriginal = true)
                    else Text(stringResource(R.string.game_ui_selection_count, selected.size), style = MaterialTheme.typography.titleMedium)
                }
                items(options, key = { it.key }) { field ->
                    BazaarField(field, values[field.key].orEmpty(), !busy) { onValueChange(field.key, it) }
                }
                if (summary.isNotEmpty()) item { ArmoryFacts(summary) }
                if (error != null) item { Text(messageText(error), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
            }
        }
}

/** Selects one management change for the checked equipment.
 * @param field BazaarSectionsField defining the choices. @param value String current option ID.
 * @param enabled Boolean allowing changes. @param onValueChange (String) -> Unit storing an option ID.
 * @return Unit. Callers: ArmoryEquipmentList.
 */
@Composable
private fun ArmoryManagementField(field: BazaarSectionsField, value: String, enabled: Boolean,
    onValueChange: (String) -> Unit) {
    val heading = when (field.name) {
        "set_pinned" -> R.string.armory_pinning
        "set_stored" -> R.string.armory_location
        else -> R.string.armory_protection
    }
    val options = field.options.map { (option, sourceLabel) ->
        val label = when (field.name to option) {
                    "set_pinned" to "1" -> R.string.armory_pin
                    "set_pinned" to "-1" -> R.string.armory_unpin
                    "set_stored" to "1" -> R.string.armory_storage
                    "set_stored" to "-1" -> R.string.armory_inventory
                    "set_locked" to "1" -> R.string.armory_protect
                    "set_locked" to "2" -> R.string.armory_lock
                    "set_locked" to "-1" -> R.string.armory_unprotect
                    else -> if (option == "0") R.string.armory_unchanged else null
        }
        option to (label?.let { stringResource(it) } ?: messageText(sourceLabel))
    }
    var open by remember { mutableStateOf(false) }
    val changed = value.isNotEmpty() && value != "0"
    val title = stringResource(heading)
    Surface(onClick = { open = true }, enabled = enabled, shape = MaterialTheme.shapes.medium,
        color = if (changed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            Text(if (changed) options.first { it.first == value }.second else title, Modifier.weight(1f, fill = false),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            Icon(Icons.Default.ExpandMore, null, Modifier.size(16.dp))
        }
    }
    if (open) MobileChoiceSheet(title, options.map { MobileChoice(it.first, it.second) }, value,
        onSelect = { open = false; onValueChange(it) }, onDismiss = { open = false },
        searchable = false, translateLabels = false)
}
