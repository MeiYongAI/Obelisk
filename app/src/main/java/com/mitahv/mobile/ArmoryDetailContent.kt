package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import java.io.IOException
import okhttp3.HttpUrl

/** Shows equipment operations and retains the active tab and scroll position during inspection.
 * @param page BazaarSectionsPage containing equipment data. @param access PageInteraction controlling actions.
 * @param responseRevision Int server revision. @param onBack () -> Unit returning to the list.
 * @param onAction (NativeAction) -> Unit handling an operation.
 * @param loadCharm Suspended HttpUrl to BazaarSectionsForm lookup for the selected slot.
 * @return Unit. Callers: ArmoryScreen.
 */
@Composable
internal fun ArmoryDetailContent(
    page: BazaarSectionsPage,
    access: PageInteraction,
    responseRevision: Int,
    onBack: () -> Unit,
    onAction: (NativeAction) -> Unit,
    loadCharm: suspend (HttpUrl) -> BazaarSectionsForm,
) {
    val busy = !access.canSubmit
    val equipment = page.sections.firstOrNull() ?: return
    val equipmentKey = requireNotNull(page.armory).currentUrl.toString()
    val charmForm = page.forms.firstOrNull { it.armoryCharm != null }
    val repairForm = page.forms.firstOrNull { it.armoryRepair != null }
    val renameForm = page.forms.firstOrNull { it.key == "rename" }
    val remainingForms = page.forms.filterNot { it == charmForm || it == repairForm || it == renameForm }
    val upgradeGroups = page.sections.drop(1).filter { it.title == "Upgrade" }
    val charmGroups = page.sections.drop(1).filter { it.title == "Charms" }
    val rollGroups = page.sections.drop(1).filter { it.title in setOf("Base Stat Rolls", "Stat Fusion") }
    val otherGroups = page.sections.drop(1).filterNot { it in upgradeGroups || it in charmGroups || it in rollGroups }
    val itemWorldActions = page.actions.filter { it.url.queryParameter("s") == "Battle" && it.url.queryParameter("ss") == "iw" }
    val fusionActions = page.actions.filter { it.url.queryParameter("screen") == "statfuse" }
    val menuActions = page.actions.filterNot { it in itemWorldActions }
    val tabs = buildList {
        if (upgradeGroups.isNotEmpty() || itemWorldActions.isNotEmpty()) add(ArmoryDetailTab.Upgrade)
        if (charmGroups.isNotEmpty() || charmForm != null) add(ArmoryDetailTab.Charms)
        if (rollGroups.isNotEmpty() || fusionActions.isNotEmpty()) add(ArmoryDetailTab.Rolls)
    }
    var selectedTab by rememberSaveable(equipmentKey) {
        mutableStateOf(if (charmForm != null) ArmoryDetailTab.Charms else tabs.firstOrNull())
    }
    val activeTab = selectedTab.takeIf { it in tabs } ?: tabs.firstOrNull()
    var operationKey by rememberSaveable(equipmentKey, responseRevision) { mutableStateOf<String?>(null) }
    val slotForms = remember(equipmentKey, responseRevision) { mutableStateMapOf<HttpUrl, BazaarSectionsForm>() }
    val slot = charmGroups.firstNotNullOfOrNull { group -> group.entries.find { it.key == operationKey } }
    val slotUrl = slot?.action?.url
    val context = LocalContext.current
    var slotError by remember(equipmentKey, responseRevision) { mutableStateOf<Pair<String, String>?>(null) }
    LaunchedEffect(slotUrl, responseRevision) {
        if (slotUrl == null || slotUrl in slotForms) return@LaunchedEffect
        try {
            slotForms[slotUrl] = loadCharm(slotUrl)
        } catch (error: IOException) {
            slotError = slot.key to failureMessage(error, context)
            operationKey = null
        }
    }
    var menuOpen by remember { mutableStateOf(false) }
    var statsOpen by rememberSaveable(equipmentKey) { mutableStateOf(false) }
    val scrollStates = rememberSaveableStateHolder()
    LaunchedEffect(charmForm?.armoryCharm?.slot) {
        if (charmForm != null) selectedTab = ArmoryDetailTab.Charms
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, enabled = access.allows(page.armory.backAction)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back))
            }
            Text(messageText("Modify"), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            if (equipment.readout != null) IconButton(onClick = { statsOpen = true }) {
                Icon(Icons.Default.Info, stringResource(R.string.game_ui_equipment_stats))
            }
            if (renameForm != null) IconButton(onClick = { operationKey = renameForm.key }, enabled = !busy) {
                Icon(Icons.Default.Edit, messageText(renameForm.title))
            }
            if (repairForm != null) IconButton(onClick = { operationKey = repairForm.key }, enabled = !busy) {
                Icon(Icons.Default.Build, messageText(repairForm.title))
            }
            if (remainingForms.isNotEmpty() || menuActions.isNotEmpty()) Box {
                IconButton(onClick = { menuOpen = true }, enabled = !busy || menuActions.any(access::allows)) {
                    Icon(Icons.Default.MoreVert, stringResource(R.string.game_ui_more_actions))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    remainingForms.forEach { form ->
                        DropdownMenuItem(text = { Text(messageText(form.title)) }, enabled = !busy,
                            onClick = { menuOpen = false; operationKey = form.key })
                    }
                    menuActions.forEach { action ->
                        DropdownMenuItem(text = { Text(messageText(action.label)) }, enabled = access.allows(action),
                            onClick = { menuOpen = false; onAction(action) })
                    }
                }
            }
        }
        EquipmentCandidateName(equipment.title, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp)
            .semantics { heading() }, originalName = equipment.originalEquipmentName, showOriginal = true,
            style = MaterialTheme.typography.titleMedium)
        if (tabs.size > 1) MotionSegments(tabs.map { stringResource(it.label) }, tabs.indexOf(activeTab),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            if (activeTab != tabs[it]) operationKey = null
            selectedTab = tabs[it]
        }
        val viewport = Modifier.weight(1f).fillMaxWidth().pageArrival(activeTab, position = tabs.indexOf(activeTab))
        scrollStates.SaveableStateProvider("$equipmentKey:${activeTab?.name}") {
            LazyColumn(viewport, contentPadding = PaddingValues(16.dp).withPageBottom(),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(page.messages) { message ->
                    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                        Text(messageText(message), Modifier.fillMaxWidth().padding(12.dp),
                            color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
                otherGroups.forEach { group ->
                    if (group.facts.isNotEmpty() || group.emptyText.isNotBlank()) item {
                        BazaarFacts(group.facts)
                        if (group.emptyText.isNotBlank()) Text(messageText(group.emptyText),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                    items(group.entries, key = { "other:${group.title}:${it.key}" }) { entry ->
                        ArmoryDetailEntry(entry, !access.allows(entry.action), onAction)
                    }
                }
                when (activeTab) {
                    ArmoryDetailTab.Upgrade -> {
                        upgradeGroups.forEach { group ->
                            if (group.facts.isNotEmpty()) item { ArmoryFacts(group.facts) }
                            if (group.emptyText.isNotBlank()) item { Text(messageText(group.emptyText)) }
                            items(group.entries, key = { "upgrade:${it.key}" }) { entry -> ArmoryDetailEntry(entry, !access.allows(entry.action), onAction) }
                        }
                        items(itemWorldActions) { action ->
                            OutlinedButton(onClick = { onAction(action) }, enabled = access.allows(action),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(messageText(action.label)) }
                        }
                    }
                    ArmoryDetailTab.Charms -> {
                        charmGroups.forEach { group ->
                            if (group.facts.isNotEmpty()) item { ArmoryFacts(group.facts) }
                            if (group.emptyText.isNotBlank()) item { Text(messageText(group.emptyText)) }
                            items(group.entries, key = { "charm:${it.key}" }) { entry ->
                                val loading = slot == entry && slotUrl != null && slotUrl !in slotForms
                                ArmoryCharmSlot(entry, busy || loading, loading) {
                                    slotError = null
                                    operationKey = if (charmForm != null && entry.action?.label == charmForm.title)
                                        charmForm.key else entry.key
                                }
                                slotError?.takeIf { it.first == entry.key }?.let { (_, message) ->
                                    Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        if (charmForm != null && charmGroups.all { it.entries.isEmpty() }) item {
                            FilledTonalButton(onClick = { operationKey = charmForm.key }, enabled = !busy,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(messageText(charmForm.title)) }
                        }
                    }
                    ArmoryDetailTab.Rolls -> {
                        items(fusionActions) { action ->
                            FilledTonalButton(onClick = { onAction(action) }, enabled = access.allows(action),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(messageText(action.label)) }
                        }
                        rollGroups.sortedBy { it.title != "Stat Fusion" }.forEach { group ->
                            if (group.facts.isNotEmpty()) item { ArmoryFacts(group.facts) }
                            if (group.emptyText.isNotBlank()) item { Text(messageText(group.emptyText)) }
                            if (group.title == "Base Stat Rolls" && group.entries.isNotEmpty()) item {
                                ArmoryFacts(group.entries.map { entry ->
                                    entry.title.removeSuffix(":") to entry.details.joinToString(" · ") {
                                        if (it.first.isBlank()) it.second else "${it.first}: ${it.second}"
                                    }
                                })
                            } else items(group.entries, key = { "roll:${it.key}" }) { entry -> ArmoryDetailEntry(entry, !access.allows(entry.action), onAction) }
                        }
                    }
                    null -> Unit
                }
            }
        }
    }
    if (statsOpen && equipment.readout != null) {
        EquipmentReadoutSheet(equipment.title, equipment.originalEquipmentName, equipment.readout) { statsOpen = false }
    }
    val operation = if (slotUrl != null) slotForms[slotUrl] else page.forms.firstOrNull { it.key == operationKey }
    if (operation != null) key(operationKey) {
        ArmoryOperationSheet(operation, busy, responseRevision, onDismiss = { operationKey = null }, onSubmit = onAction)
    }
}

private enum class ArmoryDetailTab(val label: Int) {
    Upgrade(R.string.armory_detail_upgrade),
    Charms(R.string.armory_detail_charms),
    Rolls(R.string.armory_detail_rolls),
}

/** Displays one slot with its condition and pouch, or an empty-slot affordance.
 * @param entry BazaarSectionsEntry containing the slot and its details. @param busy Boolean blocking navigation.
 * @param loading Boolean showing a pending slot lookup. @param onOpen () -> Unit opening the selected slot.
 * @return Unit. Callers: ArmoryDetailContent.
 */
@Composable
private fun ArmoryCharmSlot(entry: BazaarSectionsEntry, busy: Boolean, loading: Boolean, onOpen: () -> Unit) {
    val charm = entry.details.firstOrNull()?.first.orEmpty()
    val available = entry.enabled && entry.action != null
    val colors = MaterialTheme.colorScheme
    Surface(onClick = onOpen, enabled = !busy && available,
        shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (charm.isNotBlank()) CharmArtwork(charm)
            else Icon(if (available) Icons.Default.Add else Icons.Default.Lock, null,
                Modifier.size(36.dp).padding(6.dp), tint = colors.onSurfaceVariant)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(messageText(entry.title), style = MaterialTheme.typography.titleSmall)
                if (charm.isNotBlank()) Text(messageText(charm), style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                entry.details.getOrNull(1)?.second?.let { pouch ->
                    Text(messageText(pouch), style = MaterialTheme.typography.bodySmall,
                        color = if (pouch.endsWith("（损毁）")) colors.error else colors.onSurfaceVariant)
                }
            }
            entry.details.firstOrNull()?.second?.let { value ->
                Text(messageText(value), style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            }
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else if (available) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = colors.onSurfaceVariant)
        }
    }
}

/** Renders a permitted operation or its server-supplied unavailable reason.
 * @param entry BazaarSectionsEntry with operation and details. @param busy Boolean disabling the operation.
 * @param onAction (NativeAction) -> Unit requesting confirmation. @return Unit. Callers: ArmoryDetailContent.
 */
@Composable
private fun ArmoryDetailEntry(entry: BazaarSectionsEntry, busy: Boolean, onAction: (NativeAction) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (entry.action != null || !entry.enabled) {
            Button(onClick = { entry.action?.let(onAction) }, enabled = !busy && entry.enabled && entry.action != null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(messageText(entry.title)) }
        } else Text(messageText(entry.title), style = MaterialTheme.typography.titleSmall)
        if (entry.details.isNotEmpty()) BazaarFacts(entry.details)
    }
}
