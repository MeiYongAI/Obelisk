package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.background
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.CharacterSectionRow
import com.mitahv.mobile.model.CharacterAbilityInfo
import com.mitahv.mobile.model.canAffordNextTier
import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.CharacterAbilityTier
import com.mitahv.mobile.model.CharacterAbilityUpgradeRequirements
import com.mitahv.mobile.model.NativeAction

private val slotFamilies = listOf("r", "g", "b", "p")
private val slotFamilyLabels = listOf(R.string.ability_ui_major, R.string.ability_ui_supportive,
    R.string.ability_ui_protection, R.string.ability_ui_drain)
private val slotColumns = GridCells.Adaptive(52.dp)
private val slotSpacing = Arrangement.spacedBy(4.dp)

private fun CharacterSectionRow.actionFor(field: String) = actions.firstOrNull { action ->
    action.fields.any { it.first == field }
}

private val CharacterAbilityInfo.canEquipFromResearch: Boolean
    get() = acquired && equippedSlotIds.isEmpty()

internal val CharacterSectionsPage.masteryPointsText: String?
    get() = summary.firstOrNull { it.substringBefore(':').trim().equals("mastery points", ignoreCase = true) }
        ?.substringAfter(':')?.trim()

/**
 * Displays skill learning, slot assignments and upgrades available to equipped skills.
 * @param page CharacterSectionsPage with server-provided skills, slots, points and forms.
 * @param busy Boolean blocking submissions while the active page is being updated.
 * @param onAction Callback for the NativeAction explicitly selected by the player.
 * @param loadTree Suspends to fetch a CharacterSectionsPage from a linked category URL.
 * @param pageFailed Boolean indicating that the shell is displaying a failed page request and its retry action.
 * @return Unit. Renders the skill screen and any player-selected dialogs.
 * Callers: MainActivity.kt:GameShell and AbilitiesScreenTest.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AbilitiesScreen(page: CharacterSectionsPage, busy: Boolean, onAction: (NativeAction) -> Unit,
    loadTree: suspend (okhttp3.HttpUrl) -> CharacterSectionsPage, pageFailed: Boolean = false, responseRevision: Int? = null,
    advancingId: String? = null, submitting: Boolean = false) {
    val rows = page.groups.flatMap { it.rows }
    val slots = rows.filter { it.abilitySlot != null }
    var showingSlots by rememberSaveable { mutableStateOf(false) }
    var dialogTree by rememberSaveable { mutableStateOf<String?>(null) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var unlockSlotId by rememberSaveable { mutableStateOf<String?>(null) }
    var assignAbilityId by rememberSaveable { mutableStateOf<String?>(null) }
    val cache = remember(responseRevision) { mutableStateMapOf<String, CachedAbilityTree>() }
    val catalog = remember(page, responseRevision) { AbilityCatalog(page, cache) }
    SideEffect { catalog.retainCurrent() }
    val balance = remember(page.summary) { page.abilityPoints }
    val listStates = rememberSaveableStateHolder()
    var simulating by rememberSaveable { mutableStateOf(false) }
    val arrival = Modifier.fillMaxSize().pageArrival(simulating, if (simulating) 1 else 0)
    if (simulating) {
        Box(arrival) {
            listStates.SaveableStateProvider("simulator") {
                AbilitySimulator(slots.mapNotNull { it.abilitySlot?.equippedName?.takeIf(String::isNotBlank) }) { simulating = false }
            }
        }
        return
    }
    val resetAll = rows.firstNotNullOfOrNull { it.actionFor("reset_all") }
    PageWithActions(modifier = arrival, actions = {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)) {
            val stacked = maxWidth < 324.dp || LocalDensity.current.fontScale >= 1.35f
            val balances: @Composable () -> Unit = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    AbilityPoints(page, mastery = false)
                    AbilityPoints(page, mastery = true)
                    if (submitting && advancingId == null) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                }
            }
            val actions: @Composable () -> Unit = {
                val padding = PaddingValues(horizontal = 7.dp)
                TextButton(onClick = { simulating = true }, contentPadding = padding) { Text(stringResource(R.string.ability_sim_title)) }
                TextButton(onClick = { showingSlots = true }, enabled = slots.isNotEmpty() && !busy,
                    contentPadding = padding) { Text(stringResource(R.string.ability_ui_slots)) }
                TextButton(onClick = { resetAll?.let(onAction) }, enabled = resetAll != null && !busy,
                    contentPadding = padding) { Text(stringResource(R.string.ability_ui_reset_all)) }
            }
            if (stacked) Column {
                balances()
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { actions() }
            } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { balances() }
                actions()
            }
        }
    }) {
        listStates.SaveableStateProvider("research") {
            AbilityResearchList(page, catalog, !busy && !pageFailed, loadTree) { id, row ->
                AbilityRow(row, busy, balance, advancingId, onAction, onDetail = { dialogTree = id; detailId = row.ability!!.id },
                    onChooseSlot = { dialogTree = id; assignAbilityId = row.ability!!.id })
            }
        }
    }

    val dialogRows = catalog.tree(dialogTree)?.groups.orEmpty().flatMap { it.rows }
    val abilities = dialogRows.filter { it.ability != null }
    abilities.firstOrNull { it.ability?.id == detailId }?.let { row ->
        val equipped = (slots + dialogRows).filter { it.abilitySlot?.id in row.ability!!.equippedSlotIds &&
            it.abilitySlot?.equippedName == row.title && it.unequipAction != null }.distinctBy { it.abilitySlot!!.id }
        AbilityDetailDialog(row, equipped, busy, balance, onDismiss = { detailId = null }, onAction = { detailId = null; onAction(it) },
            onChooseSlot = { detailId = null; assignAbilityId = row.ability!!.id })
    }
    val selectedLock = dialogRows.firstOrNull { it.abilitySlot?.id == unlockSlotId && it.unlockSlotAction != null }
    if (showingSlots) {
        AbilitySlotsDialog(slots, page, busy, onDismiss = { showingSlots = false }, onAction = onAction)
    } else if (selectedLock != null) {
        AbilitySlotUnlockDialog(selectedLock, page, busy, onDismiss = { unlockSlotId = null }, onAction = {
            unlockSlotId = null
            onAction(it)
        })
    } else abilities.firstOrNull { row -> row.ability?.let { it.id == assignAbilityId && it.canEquipFromResearch } == true }?.let { ability ->
        val info = requireNotNull(ability.ability)
        val id = info.id
        val treeId = dialogTree
        if (treeId != null && catalog.needsSlotRead(treeId)) {
            var attempt by rememberSaveable(treeId, id) { mutableIntStateOf(0) }
            var failed by remember(catalog, treeId, id, attempt) { mutableStateOf(false) }
            LaunchedEffect(catalog, treeId, attempt) {
                try { catalog.refreshSlots(treeId, loadTree) }
                catch (_: java.io.IOException) { failed = true }
                catch (_: IllegalArgumentException) { failed = true }
            }
            TitledDialog(stringResource(R.string.ability_ui_choose_slot), onDismiss = { assignAbilityId = null }) {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    if (failed) TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.app_retry)) }
                    else CircularProgressIndicator(Modifier.size(24.dp))
                }
            }
            return@let
        }
        val compatible = dialogRows.filter { slot ->
            val target = slot.abilitySlot ?: return@filter false
            target.family == info.family && (slot.unlockSlotAction != null ||
                (target.unlocked && slot.form?.fields?.any { it.name == "equip_ability" && it.enabled } == true &&
                slot.form.canSubmit(mapOf("equip_ability" to id))))
        }
        if (compatible.isEmpty()) AlertDialog(onDismissRequest = { assignAbilityId = null },
            title = { Text(stringResource(R.string.ability_ui_choose_slot)) }, text = { Text(stringResource(R.string.ability_ui_no_slots)) },
            confirmButton = { TextButton(onClick = { assignAbilityId = null }) { Text(stringResource(R.string.game_ui_close)) } })
        else TitledDialog(stringResource(R.string.ability_ui_choose_slot), onDismiss = { assignAbilityId = null }) {
            AbilitySlotGrid(compatible, showFamilies = false, enabled = { !busy }) { slot ->
                if (slot.unlockSlotAction != null) unlockSlotId = slot.abilitySlot!!.id
                else {
                    assignAbilityId = null
                    slot.form?.let { onAction(it.actionWith(mapOf("equip_ability" to id), emptyMap())) }
                }
            }
        }
    }
}

@Composable
internal fun AbilityNotices(page: CharacterSectionsPage) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        page.notices.forEach { message ->
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                Text(messageText(message), Modifier.fillMaxWidth().padding(12.dp))
            }
        }
    }
}

/**
 * Shows the reported balance for actions available in the current view.
 * @param page CharacterSectionsPage containing the server's point readouts.
 * @param mastery Boolean selecting mastery points for slots or ability points for skills.
 * @return Unit. Emits a balance only when the page supplies one.
 * Callers: AbilitiesScreen.kt:AbilitiesScreen.
 */
@Composable
internal fun AbilityPoints(page: CharacterSectionsPage, mastery: Boolean) {
    val amount = if (mastery) page.masteryPointsText else page.summary
        .firstOrNull { it.substringBefore(':').trim().equals("ability points", ignoreCase = true) }?.substringAfter(':')?.trim()
    if (amount == null) return
    val label = if (mastery) R.string.ability_ui_balance_mp else R.string.ability_ui_balance_ap
    Text(stringResource(label, amount), Modifier.padding(vertical = 6.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Displays one skill, with separate targets for inspection, slot selection and spending points.
 * @param row CharacterSectionRow describing the skill and its server-provided actions.
 * @param busy Boolean disabling mutations while a request is pending.
 * @param onAction Callback receiving the chosen unlock or upgrade NativeAction.
 * @param onDetail Callback opening the skill description.
 * @param onChooseSlot Callback opening the compatible slot picker for a learned skill.
 * @return Unit. Renders the skill row and its available controls.
 * Callers: AbilitiesScreen.kt:AbilitiesScreen.
 */
@Composable
private fun AbilityRow(row: CharacterSectionRow, busy: Boolean, balance: Int?, advancingId: String?, onAction: (NativeAction) -> Unit,
    onDetail: () -> Unit, onChooseSlot: () -> Unit) {
    val ability = requireNotNull(row.ability)
    val advance = row.actionFor("unlock_ability")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.weight(1f).clip(MaterialTheme.shapes.small)
            .clickable(onClickLabel = stringResource(R.string.game_ui_details), onClick = onDetail)
            .heightIn(min = 52.dp).padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
                AbilityArtwork(row.title, size = 32.dp, acquired = ability.acquired)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                AbilityRank(row)
            }
        }
        when {
            ability.canEquipFromResearch -> AbilityEquipButton(row, busy, onChooseSlot)
            advance != null -> AbilityAdvanceButton(row, advance, busy, balance, onAction, inList = true, advancingId = advancingId)
        }
        if (ability.equippedSlotIds.isNotEmpty()) TextButton(onClick = onDetail, contentPadding = PaddingValues(horizontal = 6.dp)) {
            Text(stringResource(R.string.inventory_ui_equipped), style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AbilityEquipButton(row: CharacterSectionRow, busy: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.ability_ui_assign_named, messageText(row.title))
    OutlinedButton(onClick = onClick, enabled = !busy, shape = MaterialTheme.shapes.small,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
        Text(stringResource(R.string.inventory_ui_equip),
            Modifier.clearAndSetSemantics { contentDescription = description }, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun AbilityRank(row: CharacterSectionRow) {
    val ability = requireNotNull(row.ability)
    Text(messageText(row.title), style = MaterialTheme.typography.titleSmall)
    if (ability.maxTier <= 0) return
    val rank = stringResource(R.string.ability_ui_rank, ability.currentTier, ability.maxTier)
    Row(Modifier.width(152.dp).height(7.dp).semantics { contentDescription = rank },
        horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(ability.maxTier) { index ->
            val color = if (index < ability.currentTier) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Spacer(Modifier.weight(1f).fillMaxHeight().background(color, RoundedCornerShape(2.dp)))
        }
    }
}

/**
 * Shows the next server-permitted skill action.
 * @param row CharacterSectionRow supplying the skill name and price.
 * @param action NativeAction to submit on a tap.
 * @param busy Boolean disabling the control during a pending request.
 * @param onAction Callback receiving the selected NativeAction.
 * @param inList Includes the skill name and cost in the list button's accessibility label.
 * @return Unit. Displays the action button.
 * Callers: AbilityRow and AbilityDetailDialog.
 */
@Composable
private fun AbilityAdvanceButton(row: CharacterSectionRow, action: NativeAction, busy: Boolean, balance: Int?,
    onAction: (NativeAction) -> Unit, inList: Boolean = false, advancingId: String? = null) {
    val ability = requireNotNull(row.ability)
    val actionLabel = messageText(action.label)
    val labelModifier = if (inList) {
        val cost = ability.upgradeCost.takeIf { it.isNotBlank() }?.let { abilityCost(it) }
            ?: ability.upgradeRequirements?.let { stringResource(R.string.ability_ui_point_cost, it.requiredAbilityPoints.toString()) }
        val description = listOfNotNull("${messageText(row.title)}, $actionLabel", cost).joinToString(" · ")
        Modifier.clearAndSetSemantics { contentDescription = description }
    } else Modifier
    FilledTonalButton(onClick = { onAction(action) }, enabled = !busy && ability.canAffordNextTier(balance),
        shape = if (inList) MaterialTheme.shapes.small else ButtonDefaults.shape,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        Box(labelModifier, contentAlignment = Alignment.Center) {
            val advancing = advancingId == ability.id
            Text(actionLabel, Modifier.alpha(if (advancing) 0f else 1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center, style = MaterialTheme.typography.labelLarge)
            if (advancing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        }
    }
}

private val slotCost = Regex("Unlock Cost: ([0-9,]+) Mastery Points?", RegexOption.IGNORE_CASE)

internal val CharacterSectionRow.slotCostText: String?
    get() = slotCost.matchEntire(detail)?.groupValues?.get(1)

@Composable
internal fun slotUnlockLabel(row: CharacterSectionRow): String {
    return row.slotCostText?.let { stringResource(R.string.ability_ui_slot_price, it) }
        ?: row.detail.takeIf { it.isNotBlank() }?.let { messageText(it) } ?: stringResource(R.string.ability_ui_locked)
}

@Composable
internal fun ColumnScope.AbilitySlotGrid(slots: List<CharacterSectionRow>, showFamilies: Boolean,
    selectedId: String? = null, enabled: (CharacterSectionRow) -> Boolean, onSelect: (CharacterSectionRow) -> Unit) {
    LazyVerticalGrid(columns = slotColumns, modifier = Modifier.weight(1f, fill = false),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = slotSpacing, verticalArrangement = slotSpacing) {
        slots.groupBy { it.abilitySlot!!.family }.forEach { (family, rows) ->
            if (showFamilies) item(key = "family:$family", span = { GridItemSpan(maxLineSpan) }) {
                val label = slotFamilyLabels.getOrNull(slotFamilies.indexOf(family))
                Text(label?.let { stringResource(it) } ?: family, Modifier.padding(top = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleSmall)
            }
            items(rows, key = { it.abilitySlot!!.id }) { slot ->
                AbilitySlotIcon(slot, enabled(slot), slot.abilitySlot!!.id == selectedId) { onSelect(slot) }
            }
        }
    }
}

@Composable
private fun AbilitySlotIcon(row: CharacterSectionRow, enabled: Boolean, isSelected: Boolean, onClick: () -> Unit) {
    val slot = requireNotNull(row.abilitySlot)
    val title = characterLabel(row.title)
    val state = when {
        !slot.unlocked -> slotUnlockLabel(row)
        slot.equippedName.isBlank() -> stringResource(R.string.character_ui_empty)
        else -> messageText(slot.equippedName)
    }
    val empty = slot.unlocked && slot.equippedName.isBlank()
    Surface(onClick = onClick, enabled = enabled, shape = MaterialTheme.shapes.small,
        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.semantics {
            contentDescription = "$title, $state"
            if (isSelected) selected = true
        }) {
        Column(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(3.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            when {
                !slot.unlocked -> Icon(Icons.Default.Lock, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.outline)
                empty -> Text(state, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> AbilityArtwork(slot.equippedName, size = 30.dp)
            }
            Text(row.title.substringAfterLast(' '), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AbilityDetailDialog(row: CharacterSectionRow, equippedSlots: List<CharacterSectionRow>, busy: Boolean, balance: Int?, onDismiss: () -> Unit,
    onAction: (NativeAction) -> Unit, onChooseSlot: () -> Unit) {
    val ability = requireNotNull(row.ability)
    val upgrade = row.actionFor("unlock_ability")
    val reset = row.actionFor("reset_ability")
    val current = ability.tiers.firstOrNull { it.number == ability.currentTier }
    val next = ability.tiers.firstOrNull { it.number == ability.currentTier + 1 }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 520.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.heightIn(max = 640.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AbilityArtwork(row.title, size = 38.dp, acquired = ability.acquired)
                    Column(Modifier.weight(1f)) {
                        Text(messageText(row.title), style = MaterialTheme.typography.titleLarge)
                        if (ability.maxTier > 0) Text(stringResource(R.string.ability_ui_rank, ability.currentTier, ability.maxTier),
                            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.game_ui_close)) }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (ability.tiers.isEmpty()) {
                        if (row.value.isNotBlank()) Text(messageText(row.value), style = MaterialTheme.typography.labelLarge)
                        if (row.expandedDetail.isNotBlank()) Text(messageText(row.expandedDetail))
                    } else {
                        if (ability.description.isNotBlank()) Text(messageText(ability.description).trim(),
                            style = MaterialTheme.typography.bodyMedium)
                        AbilityEffects(current, next)
                        if (next != null) {
                            val requirements = ability.upgradeRequirements?.let { it.copy(availableAbilityPoints = balance ?: it.availableAbilityPoints) }
                            if (requirements != null) AbilityRequirements(requirements,
                                showStatus = upgrade != null || requirements.hasUnmetOrUnknownCondition)
                            else if (next.requirements.isNotBlank()) Text(messageText(next.requirements),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else if (ability.upgradeCost.isNotBlank()) AbilityRequirement(abilityCost(ability.upgradeCost), met = null)
                            if (upgrade == null && requirements?.hasUnmetOrUnknownCondition == false)
                                Text(stringResource(R.string.ability_ui_upgrade_unavailable), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (reset != null || equippedSlots.isNotEmpty() || ability.canEquipFromResearch || upgrade != null) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        itemVerticalAlignment = Alignment.CenterVertically) {
                        if (reset != null) TextButton(onClick = { onAction(reset) }, enabled = !busy,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text(messageText(reset.label))
                        }
                        if (ability.canEquipFromResearch) AbilityEquipButton(row, busy, onChooseSlot)
                        equippedSlots.forEach { slot ->
                            val label = stringResource(R.string.equipment_ui_unequip)
                            OutlinedButton(onClick = { slot.unequipAction?.let(onAction) }, enabled = !busy) {
                                Text(if (equippedSlots.size == 1) label else "$label ${characterLabel(slot.title)}")
                            }
                        }
                        if (upgrade != null) AbilityAdvanceButton(row, upgrade, busy, balance, onAction)
                    }
                } else Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private val CharacterAbilityUpgradeRequirements.hasUnmetOrUnknownCondition: Boolean
    get() = levelMet != true || missingAbilityPoints != 0

@Composable
private fun AbilityRequirements(requirements: CharacterAbilityUpgradeRequirements,
    showStatus: Boolean = true) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        AbilityRequirement(stringResource(R.string.ability_ui_player_level, requirements.requiredLevel),
            requirements.levelMet.takeIf { showStatus })
        AbilityRequirement(stringResource(R.string.ability_ui_point_cost, requirements.requiredAbilityPoints.toString()),
            requirements.missingAbilityPoints?.let { it == 0 }.takeIf { showStatus })
    }
}

@Composable
private fun AbilityRequirement(label: String, met: Boolean?) {
    val description = when (met) {
        true -> "$label, ${stringResource(R.string.ability_ui_condition_met)}"
        false -> "$label, ${stringResource(R.string.ability_ui_condition_unmet)}"
        null -> label
    }
    val color = if (met == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (met != null) Icon(if (met) Icons.Default.Check else Icons.Default.Close, null, Modifier.size(14.dp), tint = color)
        Text(label, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
private fun AbilityEffects(current: CharacterAbilityTier?, next: CharacterAbilityTier?) {
    val before = messageText(current?.effects.orEmpty()).trim()
    val after = messageText(next?.effects.orEmpty()).trim()
    if (before.isEmpty() && after.isEmpty()) return
    val beforeLines = before.lines()
    val afterLines = after.lines()
    val shared = if (before.isEmpty() || after.isEmpty()) 0 else beforeLines.zip(afterLines)
        .takeWhile { (left, right) -> left == right }.size
    val currentEffect = beforeLines.drop(shared).joinToString("\n")
    val nextEffect = afterLines.drop(shared).joinToString("\n")
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (shared > 0) Text(beforeLines.take(shared).joinToString("\n"), style = MaterialTheme.typography.bodyMedium)
            val currentLabel = current?.let { stringResource(R.string.ability_ui_current_rank, it.number) }.orEmpty()
            val nextLabel = next?.let { stringResource(R.string.ability_ui_next_rank, it.number) }.orEmpty()
            if (currentEffect.isNotBlank() && nextEffect.isNotBlank()) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 280.dp * LocalDensity.current.fontScale &&
                        listOf(currentEffect, nextEffect).all { effect -> effect.lines().size <= 3 && effect.lines().all { it.length <= 28 } }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            AbilityEffectText(currentLabel, currentEffect, Modifier.weight(1f))
                            AbilityEffectText(nextLabel, nextEffect, Modifier.weight(1f))
                        }
                    } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AbilityEffectText(currentLabel, currentEffect)
                        AbilityEffectText(nextLabel, nextEffect)
                    }
                }
            } else {
                if (currentEffect.isNotBlank()) AbilityEffectText(currentLabel, currentEffect)
                if (nextEffect.isNotBlank()) AbilityEffectText(nextLabel, nextEffect)
            }
        }
    }
}

@Composable
private fun AbilityEffectText(label: String, effect: String, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(effect, style = MaterialTheme.typography.bodyLarge)
    }
}


@Composable
private fun abilityCost(raw: String): String {
    val points = Regex("([0-9,]+) AP", RegexOption.IGNORE_CASE).matchEntire(raw)
    return if (points != null) stringResource(R.string.ability_ui_point_cost, points.groupValues[1]) else messageText(raw)
}
