package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import kotlin.math.abs

/** Displays the equipment overview or the selected slot.
 * @param page Parsed equipment page. @param access Allowed actions. @param onBack Returns from a slot.
 * @param onAction Submits a game action. @param onDraftChanged Reports pending edits.
 * @param responseRevision Server revision for those edits. @param world HvWorld of the active equipment.
 * @return Unit. Callers: GameShell and EquipmentScreenTest.
 */
@Composable
internal fun EquipmentScreen(page: CharacterSectionsPage, access: PageInteraction,
    onBack: (NativeAction) -> Unit, onAction: (NativeAction) -> Unit,
    onDraftChanged: (Boolean) -> Unit, responseRevision: Int, world: HvWorld = HvWorld.Persistent) {
    val slots = page.groups.firstOrNull { it.title == "Equipment Slots" }?.rows.orEmpty()
    if (page.equipmentSelection) {
        EquipmentSelection(page, slots.firstOrNull(), access, onBack, onAction, onDraftChanged, responseRevision)
    } else {
        EquipmentOverview(page, slots, access, onAction, world)
    }
}

private enum class EquipmentTab(val label: Int) {
    Gear(R.string.equipment_ui_loadout), Stats(R.string.equipment_ui_stats)
}

/** Shares one local plan between gear, stats and their fixed cost and damage readouts.
 * @param page CharacterSectionsPage with equipment and observed stats. @param slots List of equipped slots.
 * @param access PageInteraction permissions. @param onAction (NativeAction) -> Unit for navigation or set changes.
 * @param world HvWorld for estimates. @return Unit. Callers: EquipmentScreen.
 */
@Composable
private fun EquipmentOverview(page: CharacterSectionsPage, slots: List<CharacterSectionRow>, access: PageInteraction,
    onAction: (NativeAction) -> Unit, world: HvWorld) {
    val groups = remember(page) { page.groups.filter { it.title != "Equipment Slots" && it.rows.isNotEmpty() } }
    var view by rememberSaveable(groups.isEmpty()) { mutableStateOf(EquipmentTab.Gear) }
    key(world, page.activeEquipmentSet, slots) {
        val state = remember { AssistantState(slots) }
        val listStates = rememberSaveableStateHolder()
        val gearList = rememberLazyListState()
        val panel by remember(page, state) { derivedStateOf {
            val previews = state.visibleItems.values.map { it.previewItem(page.equipmentPlayerLevel) }
            page.projectPanel(previews, if (state.simulating) state.vitals.toMap() else emptyMap())
        } }
        val changes by remember(page, state) { derivedStateOf {
            panel.rows.filter { abs(it.current - it.target) >= .005 }.associateBy { it.key }
        } }
        var onlyChanges by rememberSaveable(state.changed) { mutableStateOf(false) }
        var detail by remember { mutableStateOf<EquipmentDetail?>(null) }
        var expanded by remember { mutableStateOf(state.items.keys.firstOrNull()) }
        val simulating = state.simulating
        val colors = MaterialTheme.colorScheme
        LaunchedEffect(expanded, simulating, view) {
            if (!simulating || view != EquipmentTab.Gear || expanded == null) return@LaunchedEffect
            val index = slots.indexOfFirst { it.title == expanded } + page.notices.size
            val layout = gearList.layoutInfo
            val row = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (row == null || row.offset < layout.viewportStartOffset ||
                row.offset > (layout.viewportEndOffset - layout.afterContentPadding) / 2) {
                gearList.animateScrollToItem(index)
            }
        }
        BackHandler(enabled = simulating && detail == null && LocalPageActive.current) { state.simulating = false }
        PageWithActions(actions = {
            EquipmentEstimates(page, panel, state, world, access.canSubmit)
        }) {
            if (page.navigation.isNotEmpty() || state.items.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    BoxWithConstraints(Modifier.weight(1f)) {
                        val compact = maxWidth < 180.dp * LocalDensity.current.fontScale
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (!simulating && page.navigation.isNotEmpty()) {
                                val labels = page.navigation.associateWith { characterLabel(it.label) }
                                CharacterChoiceMenu(page.navigation, page.navigation.firstOrNull { it.selected } ?: page.navigation.first(),
                                    label = { labels.getValue(it) }, enabled = access.canSubmit,
                                    available = { it.selected || access.allows(it.action) }, onSelect = { it.action?.let(onAction) })
                            }
                            if (simulating && view == EquipmentTab.Gear) {
                                TextButton(onClick = state::maximize, enabled = state.canMaximize,
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.upgradeAccent),
                                    modifier = Modifier.weight(1f, fill = false)) {
                                    Text(stringResource(R.string.assist_max_set))
                                }
                            }
                            if (simulating && view == EquipmentTab.Stats && changes.isNotEmpty()) {
                                FilterChip(onlyChanges, { onlyChanges = !onlyChanges }, modifier = Modifier.weight(1f, fill = false), label = { Text(stringResource(R.string.assist_changes_only)) })
                            }
                            if (simulating && state.changed) {
                                val reset = stringResource(R.string.ability_ui_reset_all)
                                if (compact) IconButton(onClick = state::reset) {
                                    Icon(Icons.Default.RestartAlt, reset, Modifier.size(20.dp))
                                } else TextButton(onClick = state::reset,
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)) { Text(reset) }
                            }
                        }
                    }
                    if (state.items.isNotEmpty()) SimulationButton(simulating, state.changed) {
                        state.simulating = !simulating
                        if (!simulating && !state.changed) view = EquipmentTab.Gear
                    }
                }
            }
            MotionSegments(EquipmentTab.entries.map { stringResource(it.label) }, view.ordinal,
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                enabled = { EquipmentTab.entries[it] != EquipmentTab.Stats || groups.isNotEmpty() }) {
                view = EquipmentTab.entries[it]
            }
            val padding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 16.dp).withPageBottom()
            Box(Modifier.weight(1f).fillMaxWidth().pageArrival(view, position = view.ordinal)) {
                listStates.SaveableStateProvider(view) {
                    when (view) {
                        EquipmentTab.Gear -> LazyColumn(Modifier.fillMaxSize(), state = gearList, contentPadding = padding,
                            verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(page.notices) { EquipmentNotice(it) }
                            if (slots.isEmpty()) item { Text(stringResource(R.string.game_ui_no_equipment)) }
                            items(slots, key = { it.title }) { slot ->
                                LoadoutSlot(slot, state.visibleItems[slot.title], page.equipmentPlayerLevel, access,
                                    simulating, expanded == slot.title, onExpand = { expanded = if (it) slot.title else null },
                                    onUpdate = { state.items.getValue(slot.title).value = it },
                                    onDetail = { detail = it }, onAction = onAction)
                            }
                        }
                        EquipmentTab.Stats -> EquipmentStats(page.notices, groups, changes, onlyChanges,
                            panel.approximate || state.incomplete, state, access.canSubmit, padding)
                    }
                }
            }
        }
        detail?.let { EquipmentReadoutSheet(it.name, it.originalName, it.readout) { detail = null } }
    }
}

/** 在配装和结果页提供同一个模拟开关，关闭后仍可继续编辑本套方案。
 * @param active Boolean，当前展示模拟值。@param changed Boolean，是否有可继续的调整。
 * @param toggle () -> Unit，切换当前配装与模拟方案。@return Unit。Callers: EquipmentOverview。
 */
@Composable
private fun SimulationButton(active: Boolean, changed: Boolean, toggle: () -> Unit) {
    val label = when {
        active -> R.string.assist_simulating
        changed -> R.string.assist_resume
        else -> R.string.assist_simulate
    }
    val colors = MaterialTheme.colorScheme
    Button(onClick = toggle, colors = ButtonDefaults.buttonColors(
        containerColor = if (active) colors.upgradeAccent else colors.upgradeButton,
        contentColor = if (active) colors.surface else colors.upgradeAccent),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        if (!active) {
            Icon(Icons.Default.Science, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(stringResource(label))
        if (active) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Default.Close, stringResource(R.string.assist_exit), Modifier.size(16.dp))
        }
    }
}

/** 配装时打开换装列表，模拟时整行只展开本地调节项。详情始终取自当前装备。
 * @param slot CharacterSectionRow，装备部位。@param item PlannedItem?，可用的装备方案。
 * @param level Int?，角色等级。@param access PageInteraction，页面访问权限。
 * @param simulating Boolean，模拟开关。@param expanded Boolean，是否选中本部位。
 * @param onExpand (Boolean) -> Unit，展开或收起部位。@param onUpdate (PlannedItem) -> Unit，更新模拟方案。
 * @param onDetail (EquipmentDetail) -> Unit，查看详情。@param onAction (NativeAction) -> Unit，进入换装。
 * @return Unit。Callers: EquipmentOverview。
 */
@Composable
private fun LoadoutSlot(slot: CharacterSectionRow, item: PlannedItem?, level: Int?, access: PageInteraction,
    simulating: Boolean, expanded: Boolean, onExpand: (Boolean) -> Unit, onUpdate: (PlannedItem) -> Unit,
    onDetail: (EquipmentDetail) -> Unit, onAction: (NativeAction) -> Unit) {
    val open = simulating && expanded && item != null
    val link = slot.actions.firstOrNull { it.isPageNavigation }
    val select: (() -> Unit)? = when {
        simulating && item != null -> ({ onExpand(!open) })
        !simulating && link != null -> ({ onAction(link) })
        else -> null
    }
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.large, color = if (open) colors.upgradePanel else colors.surfaceContainerLow,
        contentColor = colors.onSurface, border = if (open) BorderStroke(1.dp, colors.upgradeAccent.copy(alpha = .38f)) else null) {
        Column {
            EquipmentSlot(slot, onDetail = onDetail, canNavigate = simulating || access.canNavigate, onChange = select,
                plan = item, simulationOpen = if (simulating && item != null) open else null)
            if (simulating && item != null) MotionReveal(open) {
                UpgradeControls(item, access.canSubmit, level, onUpdate)
            }
        }
    }
}

/** Localizes the body location supplied by the equipment page.
 * @param title Server slot name.
 * @return Localized slot label. Callers: BattleCheckContent, EquipmentSlot, CharmEditor, EquipmentSelection, EquipmentSources, AssistantMaterials and DamageResults.
 */
@Composable
internal fun equipmentSlotLabel(title: String): String =
    if (title == "Helmet") stringResource(R.string.equipment_slot_head) else equipmentTerm(title)

/** Displays slot information and the active row action, keeping original details accessible.
 * @param slot Parsed slot. @param onDetail Displays the parsed tooltip. @param current Labels the equipped item in a picker.
 * @param modifier Row placement. @param canNavigate Enables slot navigation. @param onChange Opens the picker or toggles local controls.
 * @param plan PlannedItem? visible levels. @param simulationOpen Boolean? expansion state, null outside a simulated slot.
 * @return Unit. Callers: LoadoutSlot and EquipmentSelection.
 */
@Composable
private fun EquipmentSlot(slot: CharacterSectionRow, onDetail: (EquipmentDetail) -> Unit, current: Boolean = false,
    modifier: Modifier = Modifier, canNavigate: Boolean = true, onChange: (() -> Unit)? = null,
    plan: PlannedItem? = null, simulationOpen: Boolean? = null) {
    val details = slot.readout
    val slotLabel = equipmentSlotLabel(slot.title)
    val actionLabel = stringResource(if (simulationOpen != null) R.string.assist_upgrade_slot else R.string.equipment_ui_change_slot, slotLabel)
    val action = when {
        onChange != null -> Modifier.clickable(enabled = canNavigate,
            onClickLabel = actionLabel, onClick = onChange)
        details != null -> Modifier.clickable(onClickLabel = stringResource(R.string.game_ui_details)) {
            onDetail(EquipmentDetail(slot.detail, details, slot.originalEquipmentName))
        }
        else -> Modifier
    }
    val colors = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth().then(action).heightIn(min = 52.dp)
        .padding(start = if (current) 4.dp else 12.dp, end = if (onChange != null && details != null) 2.dp else 10.dp,
            top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (current) stringResource(R.string.equipment_ui_current) else slotLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (simulationOpen == true) colors.upgradeAccent else colors.onSurface)
                if (plan != null) {
                    val (forge, iw) = plan.plan.current
                    val target = plan.plan.target
                    val style = MaterialTheme.typography.labelMedium
                    Text(colors.upgradeLevel(stringResource(R.string.assist_forge), forge, target.forge),
                        style = style, color = colors.onSurfaceVariant)
                    Text(colors.upgradeLevel("IW", iw, target.iw), style = style, color = colors.onSurfaceVariant)
                }
            }
            if (slot.emptyEquipmentSlot) {
                val status = if (slot.detail.isBlank() || slot.detail.equals("(empty)", true))
                    stringResource(R.string.character_ui_empty) else gameText(slot.detail)
                Text(status, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            } else EquipmentNameText(slot.detail, originalName = slot.originalEquipmentName, style = MaterialTheme.typography.bodyMedium)
        }
        if (onChange != null && details != null) {
            IconButton(onClick = { onDetail(EquipmentDetail(slot.detail, details, slot.originalEquipmentName)) }) {
                Icon(Icons.Default.Info, stringResource(R.string.equipment_slot_details, slotLabel), Modifier.size(20.dp),
                    tint = colors.onSurfaceVariant)
            }
        }
        if (simulationOpen != null) {
            Icon(Icons.Default.ExpandMore, actionLabel, Modifier.padding(end = 10.dp).size(22.dp).disclosureArrow(simulationOpen),
                tint = if (simulationOpen || plan?.changed == true) colors.upgradeAccent else colors.onSurfaceVariant)
        } else if (onChange != null && details == null) Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
    }
}

/** Pairs projected changes with their original stat rows, including non-numeric server values in the full list.
 * @param notices List of server messages. @param groups List of observed stat groups. @param changes Map of projected differences.
 * @param onlyChanges Boolean hides unchanged rows. @param incomplete Boolean marks estimates with incomplete inputs.
 * @param state AssistantState for the active set. @param online Boolean permits skill reads. @param padding PaddingValues for the list.
 * @return Unit. Callers: EquipmentOverview.
 */
@Composable
private fun EquipmentStats(notices: List<String>, groups: List<CharacterSectionGroup>, changes: Map<StatKey, PanelValue>,
    onlyChanges: Boolean, incomplete: Boolean, state: AssistantState, online: Boolean, padding: PaddingValues) {
    val filter = onlyChanges && changes.isNotEmpty()
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(notices) { EquipmentNotice(it) }
        if (state.simulating && state.changed && incomplete) item { Text(stringResource(R.string.assist_partial)) }
        if (state.simulating && state.changed && changes.isEmpty() && !incomplete) item { Text(stringResource(R.string.assist_unchanged)) }
        for (group in groups) {
            val rows = if (filter) group.rows.filter { StatKey(group.title, it.title) in changes } else group.rows
            if (rows.isEmpty()) continue
            item(key = group.title) {
                EstimateCard {
                    Text(messageText(group.title), Modifier.padding(bottom = 6.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, color = colors.primary)
                    rows.forEach { row ->
                        val change = changes[StatKey(group.title, row.title)]
                        val value = messageText(row.value)
                        val label = messageText(row.title)
                        if (change == null) EstimateRow(label, value)
                        else EstimateRow(label, colors.upgradeResult(change.key.label, value,
                            change.target.estimateText() + change.unit, change.target - change.current, showDelta = false))
                    }
                    if (state.simulating && group.title == "Vitals") VitalSettings(state, online)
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
    val differenceInk = if (change == null) colors.onSurfaceVariant
        else colors.equipmentDeltaColor(change.attribute.label, change.delta.signum())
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
