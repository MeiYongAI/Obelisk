package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.Icons
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.HentaiVerseClient
import com.mitahv.mobile.data.MonsterGiftStore
import com.mitahv.mobile.data.MonsterLabParser
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl

internal enum class MonsterTool(val label: Int) {
    Gifts(R.string.lab_gifts), Bulk(R.string.lab_bulk), Calculator(R.string.lab_power_calc)
}

internal class MonsterLabSession(val client: HentaiVerseClient, val world: HvWorld, val gifts: MonsterGiftStore?,
    val calculatorPrefs: android.content.SharedPreferences,
    val invalidateSnapshots: () -> Unit) {
    val details = mutableStateMapOf<HttpUrl, MonsterDetail>()
    suspend fun read(url: HttpUrl, action: NativeAction? = null): MonsterDetail {
        val response = if (action == null) client.fetchPage(world, url, forceNetwork = true)
            else {
                invalidateSnapshots()
                client.executeNativeAction(world, action)
            }
        val detail = withContext(Dispatchers.Default) {
            require(response.url.queryParameter("slot") == url.queryParameter("slot"))
            val page = MonsterLabParser.parse(response.html, world, response.url)
            require(page.sections.any { group -> group.facts.any { it.first == "Slot" && it.second == url.queryParameter("slot") } })
            page.monsterDetail()
        }
        details[url] = detail
        return detail
    }
}

/** Shows the lab list with its management handle anchored to the scrolling viewport.
 * @param page BazaarSectionsPage containing monsters. @param access PageInteraction permissions. @param lab MonsterLabSession data source.
 * @param revision Int response revision. @param subpage MonsterTool? active tool. @param onToolChange (MonsterTool?) -> Unit selecting a tool.
 * @param onAction (NativeAction) -> Unit invoking a lab command. @return Unit. Callers: GameShell.
 */
@Composable
internal fun MonsterOverview(page: BazaarSectionsPage, access: PageInteraction, lab: MonsterLabSession,
    revision: Int, subpage: MonsterTool?, onToolChange: (MonsterTool?) -> Unit, onAction: (NativeAction) -> Unit) {
    val group = page.sections.first { it.title == "Monster Lab" }
    val slots = group.entries.filter { it.action?.url?.queryParameter("slot") != null }
    val monsters = slots.filter { it.details.any { fact -> fact.first == "Level" } }
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    LaunchedEffect(lab, monsters, revision, reload, access.canSubmit) {
        if (!access.canSubmit) return@LaunchedEffect
        loading = true
        failed = 0
        try {
            for (entry in monsters) {
                val url = entry.action!!.url
                try { lab.read(url) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { lab.details.remove(url); failed++ }
            }
        } finally { loading = false }
    }
    val plannerState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    if (subpage == MonsterTool.Gifts) {
        MonsterGiftStats(lab) { onToolChange(null) }
        return
    }
    if (subpage == MonsterTool.Calculator) {
        plannerState.SaveableStateProvider("calculator") {
            MonsterPowerCalculator(monsters, lab) { onToolChange(null) }
        }
        return
    }
    if (subpage == MonsterTool.Bulk) {
        plannerState.SaveableStateProvider("bulk") {
            MonsterBulkScreen(monsters, lab, access.canSubmit) { submitted ->
                if (submitted) {
                    plannerState.removeState("bulk")
                    reload++
                }
                onToolChange(null)
            }
        }
        return
    }
    var panelOpen by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = panelOpen) { panelOpen = false }
    PageWithActions(actions = {
        LabPanelHandle(panelOpen) { panelOpen = !panelOpen }
        MotionReveal(panelOpen) {
            MonsterListActions(page.actions, access, !loading && access.canSubmit && monsters.isNotEmpty(),
                onToolChange = { panelOpen = false; onToolChange(it) },
                onAction = { panelOpen = false; onAction(it) })
        }
    }) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(start = 12.dp, top = 4.dp, end = 12.dp, bottom = 12.dp).withPageBottom()) {
            if (loading || failed > 0) item {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed > 0) Text(pluralStringResource(R.plurals.lab_failed, failed, failed), color = MaterialTheme.colorScheme.error)
            }
            items(slots, key = { it.key }) { entry ->
                val detail = lab.details[entry.action?.url]?.takeIf { it.name == entry.title }
                Card(onClick = { entry.action?.let(onAction) }, enabled = access.allows(entry.action),
                    shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        val facts = if (detail?.level == null) entry.details else entry.details.map { fact ->
                            if (fact.first == "Level") "Level" to detail.level else fact
                        }
                        MonsterStatusContent(entry.title, facts)
                        if (entry in monsters) Text(stringResource(R.string.lab_record, detail?.wins ?: "—", detail?.kills ?: "—"),
                            Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (group.emptyText.isNotBlank()) item { Text(messageText(group.emptyText)) }
            else if (slots.isEmpty()) item { Text(stringResource(R.string.lab_no_monsters)) }
            items(page.messages) { Text(messageText(it)) }
        }
    }
}

private val labCommands = listOf(
    "Feed All" to Icons.Outlined.Restaurant,
    "Give Happy Pills" to Icons.Outlined.SentimentSatisfied,
    "Unlock Slot" to Icons.Outlined.LockOpen,
    "Create Monster" to Icons.Outlined.AddCircleOutline,
)

/** Opens or closes the tools within the same action panel.
 * @param expanded Boolean indicating whether management tools are visible.
 * @param onClick () -> Unit toggling the tools.
 * @return Unit. Callers: MonsterOverview.
 */
@Composable
private fun LabPanelHandle(expanded: Boolean, onClick: () -> Unit) {
    val state = stringResource(if (expanded) R.string.lab_panel_expanded else R.string.lab_panel_collapsed)
    Row(Modifier.fillMaxWidth().semantics { stateDescription = state }.clickable(role = Role.Button, onClick = onClick)
        .heightIn(min = 52.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Science, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.lab_actions), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        Icon(Icons.Default.ExpandLess, null, Modifier.disclosureArrow(expanded))
    }
}

@Composable
private fun LabPanelItem(label: String, icon: ImageVector, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val ink = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    Column(modifier.clip(MaterialTheme.shapes.small).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = 48.dp).padding(horizontal = 2.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (enabled) MaterialTheme.colorScheme.primary else ink)
        Text(label, style = MaterialTheme.typography.labelMedium, color = ink, textAlign = TextAlign.Center)
    }
}

/** Lays out game commands and local tools in scrollable groups below the lab header.
 * @param actions List of available [NativeAction] commands.
 * @param access [PageInteraction] determining which commands are enabled.
 * @param bulkEnabled Boolean permitting multiple upgrades.
 * @param onToolChange (MonsterTool) -> Unit opening a local tool.
 * @param onAction (NativeAction) -> Unit requesting confirmation of a command.
 * @return Unit. Callers: MonsterOverview.
 */
@Composable
private fun MonsterListActions(actions: List<NativeAction>, access: PageInteraction, bulkEnabled: Boolean,
    onToolChange: (MonsterTool) -> Unit, onAction: (NativeAction) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        val columns = (maxWidth / (64.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))).toInt().coerceAtLeast(1)
        Column(Modifier.heightIn(max = maxHeight * 0.7f).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
            FlowRow(maxItemsInEachRow = if (columns >= 4) 4 else minOf(2, columns)) {
                for ((label, icon) in labCommands) {
                    val action = actions.firstOrNull { it.label == label }
                    LabPanelItem(messageText(label), icon, access.allows(action), Modifier.weight(1f)) { action?.let(onAction) }
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.outlineVariant)
            FlowRow(maxItemsInEachRow = columns.coerceAtMost(3)) {
                for (tool in MonsterTool.entries) {
                    val icon = when (tool) {
                        MonsterTool.Gifts -> Icons.Outlined.CardGiftcard
                        MonsterTool.Bulk -> Icons.Outlined.Upgrade
                        MonsterTool.Calculator -> Icons.Outlined.Calculate
                    }
                    LabPanelItem(stringResource(tool.label), icon, tool != MonsterTool.Bulk || bulkEnabled, Modifier.weight(1f)) {
                        onToolChange(tool)
                    }
                }
            }
        }
    }
}

/** Shows pending gifts and acknowledges the displayed entries on dismissal.
 * @param lab MonsterLabSession supplying the world and gift history.
 * @return Unit. Callers: MainActivity.kt:GameShell.
 */
@Composable
internal fun MonsterGiftReceipt(lab: MonsterLabSession) {
    val store = lab.gifts ?: return
    val pending by remember(store, lab.world) { store.pending(lab.world) }.collectAsState()
    if (pending.isEmpty()) return
    val displayed = pending
    val dismiss = { store.acknowledge(lab.world, displayed) }
    BazaarDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.lab_received_gifts)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            displayed.forEach { (name, gifts) ->
                item { Text(name, style = MaterialTheme.typography.titleSmall) }
                items(gifts.entries.toList()) { (material, count) ->
                    GiftMaterialRow(material, count)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.app_close)) } })
}

/** Displays cumulative gifts, expandable details and a world-specific reset confirmation.
 * @param lab MonsterLabSession supplying gifts. @param onBack () -> Unit closing the page. @return Unit. Callers: MonsterOverview.
 */
@Composable
private fun MonsterGiftStats(lab: MonsterLabSession, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val store = lab.gifts
    val totals = store?.let { remember(it, lab.world) { it.totals(lab.world) }.collectAsState().value }.orEmpty()
    var confirmReset by rememberSaveable(lab.world) { mutableStateOf(false) }
    val materials = remember(totals) {
        totals.values.flatMap { it.entries }.groupBy { it.key }.mapValues { (_, gifts) -> gifts.sumOf { it.value } }
            .entries.sortedByDescending { it.value }
    }
    var byMonster by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize()) {
        ArmorySubpageHeader(stringResource(R.string.lab_gifts), onBack)
        HorizontalDivider()
        if (materials.isEmpty()) {
            Text(stringResource(R.string.lab_no_gifts), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.lab_gift_total, totals.size, materials.sumOf { it.value }),
                Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { confirmReset = true }) { Text(stringResource(R.string.stats_reset)) }
        }
        if (confirmReset && store != null) AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.stats_reset_gifts)) },
            text = { Text(stringResource(R.string.stats_reset_gifts_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    expanded = null
                    store.reset(lab.world)
                }) { Text(stringResource(R.string.stats_reset), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(stringResource(R.string.app_cancel)) } },
        )
        MotionSegments(listOf(stringResource(R.string.lab_gift_materials), stringResource(R.string.lab_monster)),
            if (byMonster) 1 else 0, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { byMonster = it == 1 }
        val arrival = Modifier.pageArrival(byMonster, position = if (byMonster) 1 else 0)
        key(byMonster) {
            LazyColumn(arrival, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp).withPageBottom()) {
                if (byMonster) {
                    items(totals.entries.sortedByDescending { it.value.values.sum() }, key = { it.key }) { (name, gifts) ->
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { expanded = if (expanded == name) null else name },
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text("×${gifts.values.sum()}")
                            Icon(Icons.Default.ExpandMore, null, Modifier.disclosureArrow(expanded == name))
                        }
                        MotionReveal(expanded == name) {
                            gifts.entries.sortedByDescending { it.value }.forEach { (item, n) -> GiftMaterialRow(item, n) }
                        }
                    }
                } else items(materials, key = { it.key }) { (item, n) -> GiftMaterialRow(item, n) }
            }
        }
    }
}

@Composable
private fun GiftMaterialRow(material: String, count: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(messageText(material), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text("×$count", style = MaterialTheme.typography.labelLarge)
    }
}
