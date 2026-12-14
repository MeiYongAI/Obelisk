package com.mitahv.mobile

import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Displays the bulk upgrade editor and review within the window safe area.
 * @param monsters List<BazaarSectionsEntry> available for editing. @param lab MonsterLabSession for this world.
 * @param enabled Boolean allowing submissions. @param onBack (Boolean) -> Unit reporting whether submission was attempted.
 * @return Unit. Callers: MonsterOverview.kt:MonsterOverview.
 */
@Composable
internal fun MonsterBulkScreen(monsters: List<BazaarSectionsEntry>, lab: MonsterLabSession,
    enabled: Boolean, onBack: (submitted: Boolean) -> Unit) {
    var goals by rememberSaveable { mutableStateOf(Bundle()) }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var status by rememberSaveable { mutableStateOf("") }
    var finished by rememberSaveable { mutableStateOf(false) }
    val editorState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    val focus = LocalFocusManager.current
    val options = monsters.associateWith { entry ->
        lab.details[entry.action?.url]?.takeIf { it.name == entry.title }?.upgrades.orEmpty()
    }
    fun id(entry: BazaarSectionsEntry, upgrade: MonsterUpgrade) = "${entry.action!!.url}|${entry.title}|${upgrade.key}"
    fun edit(id: String, text: String?) {
        goals = Bundle(goals).apply { if (text == null) remove(id) else putString(id, text) }
    }
    val plan = options.flatMap { (entry, upgrades) ->
        upgrades.mapNotNull { upgrade ->
            val goal = goals.getString(id(entry, upgrade))?.toIntOrNull() ?: return@mapNotNull null
            if (goal !in (upgrade.rank + 1)..upgrade.limit) return@mapNotNull null
            UpgradeTarget(entry.action!!.url, entry.title, upgrade, goal)
        }
    }
    fun back() {
        if (running) return
        if (reviewing && !attempted) reviewing = false else onBack(attempted)
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().padding(bottom = pageBottom)) {
        ArmorySubpageHeader(stringResource(if (reviewing) R.string.lab_review else R.string.lab_bulk), ::back, !running)
        HorizontalDivider()
        if (attempted) {
            if (running) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (running || finished) status else stringResource(R.string.lab_interrupted),
                Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            return@Column
        }
        if (reviewing) {
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp)) {
                plan.groupBy { it.url }.values.forEach { targets ->
                    item { Text(targets.first().name, style = MaterialTheme.typography.titleMedium) }
                    items(targets) { target ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Text(messageText(target.upgrade.title), Modifier.weight(1f))
                            Text("${target.upgrade.rank} → ${target.goal}")
                        }
                    }
                    item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
                }
                items(monsterBudgets(plan)) { budget ->
                    Text(stringResource(R.string.lab_budget, messageText(budget.material), budget.cost, budget.stock),
                        Modifier.padding(vertical = 4.dp), color = if (budget.cost > budget.stock) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface)
                }
                if (plan.any { it.cost == null || it.upgrade.stock == null || 1 !in it.upgrade.actions })
                    item { Text(stringResource(R.string.lab_plan_unavailable), color = MaterialTheme.colorScheme.error) }
            }
        } else {
            editorState.SaveableStateProvider("matrix") {
                MonsterRankTable(options, { entry, stat -> goals.getString(id(entry, stat)) },
                    { entry, stat, value -> edit(id(entry, stat), value) }, Modifier.weight(1f))
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.lab_goal_count, goals.size()), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Button(onClick = {
                focus.clearFocus()
                if (!reviewing) reviewing = true else {
                    val frozen = plan.toList()
                    val total = frozen.sumOf { it.levels }
                    attempted = true
                    running = true
                    scope.launch {
                        var done = 0
                        try {
                            runMonsterUpgrades(frozen, lab::read) { completed, name ->
                                done = completed
                                status = resources.getString(R.string.lab_working, name, done, total)
                            }
                            status = resources.getString(R.string.lab_done, done, total)
                            finished = true
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) {
                            status = resources.getString(R.string.lab_stopped, done, total)
                            finished = true
                        }
                        finally { running = false }
                    }
                }
            }, enabled = enabled && plan.isNotEmpty() && plan.size == goals.size() && (!reviewing || canRunMonsterPlan(plan))) {
                Text(stringResource(if (reviewing) R.string.lab_submit else R.string.lab_review))
            }
        }
    }
}

/** Shows the selected group and an inline editor that retains its last value during collapse.
 * @param options Map<BazaarSectionsEntry, List<MonsterUpgrade>> ranks by monster.
 * @param goal (BazaarSectionsEntry, MonsterUpgrade) -> String? planned value.
 * @param edit (BazaarSectionsEntry, MonsterUpgrade, String?) -> Unit applying a draft value.
 * @param modifier Modifier constraining the table. @return Unit. Callers: MonsterBulkScreen.
 */
@Composable
private fun MonsterRankTable(
    options: Map<BazaarSectionsEntry, List<MonsterUpgrade>>,
    goal: (BazaarSectionsEntry, MonsterUpgrade) -> String?,
    edit: (BazaarSectionsEntry, MonsterUpgrade, String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var group by rememberSaveable { mutableIntStateOf(0) }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var openMonster by rememberSaveable { mutableStateOf("") }
    var openStat by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val groupLabels = listOf(R.string.lab_primary, R.string.lab_elemental, R.string.lab_chaos)
    val prefix = listOf("crystal-0-", "crystal-1-", "chaos-")[group]
    val columns = options.values.flatten().filter { it.key.startsWith(prefix) }
        .distinctBy { it.key }.sortedBy { it.key.substringAfterLast('-').toInt() }
    val listState = rememberLazyListState()
    fun collapse() {
        focus.clearFocus()
        openMonster = ""
        openStat = ""
    }
    Column(modifier) {
        MotionSegments(groupLabels.map { stringResource(it) }, group,
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            if (group != it) {
                collapse()
                group = it
                page = 0
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 8.dp).pageArrival(group, position = group)) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val minCell = 48.dp * scale
            val preferredNameWidth = (maxWidth * 0.28f).coerceIn(96.dp, 190.dp)
            val nameWidth = if (maxWidth >= 96.dp + minCell * 6)
                preferredNameWidth.coerceAtMost(maxWidth - minCell * 6)
            else preferredNameWidth.coerceAtMost(maxWidth * 0.5f)
            val capacity = ((maxWidth - nameWidth) / minCell).toInt().coerceAtLeast(1)
            val pages = columns.chunked(capacity)
            val current = page.coerceIn(0, pages.lastIndex.coerceAtLeast(0))
            val visible = pages.getOrNull(current).orEmpty()
            val cellWidth = (maxWidth - nameWidth) / visible.size.coerceAtLeast(1)
            Column {
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (pages.size > 1) {
                        Row(Modifier.width(nameWidth), horizontalArrangement = Arrangement.SpaceBetween) {
                            IconButton(onClick = { collapse(); page = current - 1 }, enabled = current > 0) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.lab_prev_columns))
                            }
                            IconButton(onClick = { collapse(); page = current + 1 }, enabled = current < pages.lastIndex) {
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.lab_next_columns))
                            }
                        }
                    } else Text(stringResource(R.string.lab_monster), Modifier.width(nameWidth).padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.labelMedium)
                    visible.forEach { stat ->
                        val title = messageText(stat.title)
                        Text(if (title.length > 4 && title.all { it.isLetter() && it.code < 128 }) title.take(3) else title,
                            Modifier.width(cellWidth).clearAndSetSemantics { contentDescription = title },
                            style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center)
                    }
                }
                LazyColumn(state = listState) {
                    items(options.keys.toList(), key = { it.action!!.url.toString() }) { entry ->
                        val url = entry.action!!.url.toString()
                        val stats = options.getValue(entry).associateBy { it.key }
                        val expanded = url == openMonster
                        val active = stats[openStat]?.takeIf { expanded && visible.any { col -> col.key == it.key } }
                        fun select(stat: MonsterUpgrade) {
                            if (expanded && openStat == stat.key) collapse() else {
                                focus.clearFocus()
                                openMonster = url
                                openStat = stat.key
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.width(nameWidth).heightIn(min = 48.dp).clickable(enabled = stats.isNotEmpty()) {
                                if (expanded) collapse() else {
                                    val candidates = visible.mapNotNull { stats[it.key] }
                                    (candidates.firstOrNull { goal(entry, it) != null } ?: candidates.firstOrNull())?.let(::select)
                                }
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.ExpandMore, null, Modifier.size(16.dp).disclosureArrow(active != null))
                                Text(entry.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                            if (stats.isEmpty()) Text(stringResource(R.string.lab_unread), style = MaterialTheme.typography.labelSmall)
                            else visible.forEach { col ->
                                val stat = stats[col.key]
                                val target = stat?.let { goal(entry, it) }
                                val selected = active != null && active.key == col.key
                                val title = messageText(col.title)
                                val rankText = stat?.rank?.toString() ?: "—"
                                val description = stringResource(R.string.lab_cell, entry.title, title, rankText) +
                                    if (target != null) " → $target" else ""
                                Column(Modifier.width(cellWidth).heightIn(min = 48.dp)
                                    .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                    .clickable(enabled = stat != null) { stat?.let(::select) }
                                    .semantics { contentDescription = description },
                                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                    Text(rankText, style = MaterialTheme.typography.bodyMedium)
                                    if (target != null) Text("→ ${target.ifBlank { "?" }}", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                        MotionReveal(active != null) {
                            val previous = remember { mutableStateOf(active) }
                            if (active != null) SideEffect { previous.value = active }
                            val shown = requireNotNull(active ?: previous.value)
                            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Column(Modifier.padding(horizontal = 8.dp)) {
                                    val target = goal(entry, shown)
                                    if (shown.rank < shown.limit) {
                                        MonsterGoalRow(shown, target ?: shown.rank.toString(),
                                            { value -> edit(entry, shown, value.takeUnless { it.toIntOrNull() == shown.rank }) },
                                            { edit(entry, shown, null) })
                                    } else Text(stringResource(R.string.lab_capped, messageText(shown.title), shown.rank),
                                        Modifier.padding(8.dp), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun MonsterGoalRow(upgrade: MonsterUpgrade, text: String, change: (String) -> Unit, remove: () -> Unit) {
    val label = messageText(upgrade.title)
    val rank = text.toIntOrNull()
    val valid = rank != null && rank in upgrade.rank..upgrade.limit
    val focus = LocalFocusManager.current
    val targetLabel = stringResource(R.string.lab_target_rank, label)
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(R.string.lab_current_rank, upgrade.rank, upgrade.limit),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        IconButton(onClick = {
            val next = (rank ?: upgrade.rank + 1).coerceAtMost(upgrade.limit + 1) - 1
            if (next <= upgrade.rank) remove() else change(next.toString())
        }, enabled = rank != upgrade.rank) { Icon(Icons.Default.Remove, stringResource(R.string.lab_decrease, label)) }
        Column(Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            BasicTextField(text, { if (it.length <= 2 && it.all(Char::isDigit)) change(it) },
                Modifier.fillMaxWidth().semantics { contentDescription = targetLabel }.padding(vertical = 6.dp),
                textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface),
                singleLine = true, cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
            HorizontalDivider(color = if (valid) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.error)
        }
        IconButton(onClick = { change(((rank ?: upgrade.rank).coerceAtLeast(upgrade.rank) + 1).toString()) },
            enabled = (rank ?: upgrade.rank) < upgrade.limit) { Icon(Icons.Default.Add, stringResource(R.string.lab_increase, label)) }
        IconButton(onClick = remove, enabled = rank != upgrade.rank) { Icon(Icons.Default.Close, stringResource(R.string.lab_remove_goal, label), Modifier.size(18.dp)) }
    }
}
