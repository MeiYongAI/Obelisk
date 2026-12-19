package com.mitahv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.i18n.gameActionText
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.BattleScene
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date

/** Localizes the result without inferring victory from the return destination.
 * @receiver BattleOutcome from the server.
 * @return String outcome label. Callers: BattleReportContent, BattleHistoryContent.
 */
@Composable
private fun BattleOutcome.label() = stringResource(when (this) {
    BattleOutcome.Victory -> R.string.stats_victory
    BattleOutcome.Defeat -> R.string.stats_defeat
    BattleOutcome.Escape -> R.string.stats_escape
    BattleOutcome.Complete -> R.string.game_ui_battle_complete
})

/** Formats only the available encounter metadata.
 * @receiver BattleReport for a single encounter.
 * @return String identifying mode, difficulty and progress. Callers: BattleReportContent, BattleHistoryContent.
 */
@Composable
private fun BattleReport.description() = listOfNotNull(
    scene?.let { battleSceneLabel(it) }, difficulty?.let { gameText(it) },
    floor?.let { stringResource(R.string.game_ui_battle_floor, it) },
    round?.let { stringResource(R.string.game_ui_battle_round, it.toString(), totalRounds?.toString() ?: "—") },
).joinToString(" · ")

/** Renders a compact two-column summary with natural wrapping at large font sizes.
 * @param pairs List<Pair<String, String>> of localized labels and formatted values.
 * @return Unit. Callers: BattleReportContent, BattleHistoryContent.
 */
@Composable
private fun StatGrid(pairs: List<Pair<String, String>>) {
    val config = LocalConfiguration.current
    val columns = if (config.screenWidthDp / config.fontScale < 260) 1 else 2
    pairs.chunked(columns).forEach { group ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((label, value) in group) Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                Text(value, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Displays a single named metric with a trailing number.
 * @param label String localized metric. @param value String formatted number. @param emphasis Boolean marking a total.
 * @return Unit. Callers: BattleReportContent, LazyListScope.rewardRows.
 */
@Composable
private fun StatLine(label: String, value: String, emphasis: Boolean = false) {
    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = if (emphasis) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            color = if (emphasis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = if (emphasis) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
    }
}

/** Displays the final encounter or a selected history entry. The enclosing screen owns navigation.
 * @param report BattleReport containing the observed totals. @param modifier Modifier for available height.
 * @param messages List<String> with current completion notices. @param onLog (() -> Unit)? opens the live log.
 * @return Unit. Callers: BattleScreen, BattleHistoryScreen.
 */
@Composable
internal fun BattleReportContent(report: BattleReport, modifier: Modifier, messages: List<String> = emptyList(), onLog: (() -> Unit)? = null) {
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 4 } }
    val stats = report.totals
    val groups = remember(report) { stats.rewardGroups() }
    val elapsed = (requireNotNull(report.finished) - report.started).takeIf { it > 0 && !report.partial }
    val duration = elapsed?.let {
        if (it < 1000) stringResource(R.string.stats_ms, it) else android.text.format.DateUtils.formatElapsedTime(it / 1000)
    }
    val rate = elapsed?.let { String.format(locale, "%.2f", stats.turns * 1000.0 / it) }
    var tab by rememberSaveable(report.id) { mutableIntStateOf(0) }
    val tabs = listOf(stringResource(R.string.stats_combat), stringResource(R.string.stats_rewards), stringResource(R.string.stats_actions))
    val styles = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val actions = remember(report) { stats.actions.entries.sortedByDescending { it.value } }
    val listState = rememberLazyListState()
    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp).withPageBottom(),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item("result") {
            val tint = when (report.outcome) {
                BattleOutcome.Victory -> colors.primaryContainer
                BattleOutcome.Defeat -> colors.errorContainer
                else -> colors.secondaryContainer
            }
            Surface(shape = MaterialTheme.shapes.extraLarge, color = tint) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(report.outcome.label(), Modifier.weight(1f), style = styles.headlineSmall)
                        if (onLog != null) IconButton(onClick = onLog) {
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong, stringResource(R.string.game_ui_battle_log))
                        }
                    }
                    val description = report.description()
                    if (description.isNotEmpty()) Text(description, style = styles.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    StatGrid(listOf(stringResource(R.string.game_ui_exp) to numbers.format(stats.experience),
                        stringResource(R.string.stats_credits) to numbers.format(stats.credits)))
                    StatLine(stringResource(R.string.stats_stamina), report.staminaHundredths?.let { numbers.format(it / 100.0) } ?: "—")
                    if (report.partial) Text(stringResource(R.string.stats_partial), style = styles.labelMedium)
                }
            }
        }
        if (messages.isNotEmpty()) item("notes") {
            val notes = messages.filterNot { line ->
                line in listOf("You are victorious!", "You have been defeated!", "You have run away!") ||
                    (stats.experience > 0 && line.startsWith("You gain ") && line.endsWith(" exp", true))
            }
            notes.forEach { Text(messageText(it), Modifier.padding(horizontal = 4.dp, vertical = 4.dp), style = styles.bodyMedium) }
        }
        item("tabs") { MotionSegments(tabs, tab, Modifier.fillMaxWidth().padding(vertical = 6.dp)) { tab = it } }
        when (tab) {
            0 -> item("combat") {
                Column(Modifier.pageArrival(tab, position = tab).padding(horizontal = 4.dp)) {
                    StatGrid(listOf(stringResource(R.string.stats_time) to (duration ?: "—"),
                        stringResource(R.string.stats_kills) to numbers.format(stats.kills),
                        stringResource(R.string.stats_turns) to numbers.format(stats.turns),
                        stringResource(R.string.stats_speed) to (rate ?: "—")))
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    StatLine(stringResource(R.string.stats_dealt), numbers.format(stats.dealt), true)
                    StatLine(stringResource(R.string.stats_physical), numbers.format(stats.physical))
                    StatLine(stringResource(R.string.stats_magical), numbers.format(stats.magical))
                    StatLine(stringResource(R.string.stats_bonus), numbers.format(stats.bonus))
                    StatLine(stringResource(R.string.stats_crit), "${numbers.format(stats.crits)} / ${numbers.format(stats.hits)}")
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    StatLine(stringResource(R.string.stats_taken), numbers.format(stats.taken), true)
                    StatLine(stringResource(R.string.stats_physical), numbers.format(stats.incomingPhysical))
                    StatLine(stringResource(R.string.stats_magical), numbers.format(stats.incomingMagical))
                    if (stats.absorbed > 0) StatLine(stringResource(R.string.stats_shield), numbers.format(stats.absorbed))
                }
            }
            1 -> rewardRows(stats, groups, numbers)
            2 -> {
                item("count") { StatLine(stringResource(R.string.stats_actions), numbers.format(stats.actionCount), true) }
                items(actions, key = { "action-${it.key}" }) { (name, count) -> StatLine(gameActionText(name), numbers.format(count)) }
            }
        }
    }
}

/** Adds the same item balance and proficiency rows to a single battle or a filtered total.
 * @receiver LazyListScope hosting the rows.
 * @param groups Ordered item names by category.
 * @param stats BattleTotals to display. @param numbers NumberFormat for the current language.
 * @return Unit. Callers: BattleReportContent, BattleHistoryContent.
 */
private fun LazyListScope.rewardRows(stats: BattleTotals, groups: Map<RewardGroup, List<String>>, numbers: NumberFormat) {
    if (!stats.hasRewards) item { Text(stringResource(R.string.stats_empty), Modifier.padding(12.dp)) }
    for ((group, names) in groups) {
        val detailed = group == RewardGroup.Consumable
        item("group-$group") {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(group.title), Modifier.weight(2f), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary)
                if (detailed) {
                    for (id in listOf(R.string.stats_loot, R.string.stats_spent, R.string.stats_net))
                        Text(stringResource(id), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
                } else Text(numbers.format(names.sumOf { stats.loot.getValue(it) }),
                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            HorizontalDivider()
        }
        items(names, key = { "loot-$it" }) { name ->
            val gained = stats.loot[name] ?: 0L
            val used = stats.consumed[name] ?: 0L
            Row(Modifier.fillMaxWidth().heightIn(min = 38.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (group == RewardGroup.Figurine) {
                    ItemArtwork(name, group.name, Modifier.size(24.dp))
                    Spacer(Modifier.width(6.dp))
                }
                if (group == RewardGroup.Equipment) EquipmentNameText(name, Modifier.weight(1f).padding(end = 8.dp),
                    style = MaterialTheme.typography.bodyMedium)
                else Text(gameActionText(name), Modifier.weight(2f), style = MaterialTheme.typography.bodyMedium)
                if (detailed) {
                    for (n in listOf(gained, used, gained - used)) Text(numbers.format(n), Modifier.weight(1f),
                        textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall,
                        color = if (n < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                } else Text(numbers.format(gained), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
    if (stats.proficiency.isNotEmpty()) item("prof") {
        Text(stringResource(R.string.stats_prof), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        stats.proficiency.forEach { (name, n) -> StatLine(gameActionText(name), "+${numbers.format(n)}") }
    }
}

/** 显示全屏统计列表、单场详情及保存的战斗日志。
 * @param journal BattleJournal scoped to the active account and world. @param onDismiss () -> Unit 返回原页面。
 * @return Unit. Callers: ObeliskApp.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BattleHistoryScreen(journal: BattleJournal, onDismiss: () -> Unit) {
    var revision by remember(journal) { mutableIntStateOf(0) }
    var removal by remember(journal) { mutableStateOf<List<BattleReport>>(emptyList()) }
    val reports by produceState<List<BattleReport>?>(null, journal, journal.current?.finished, revision) {
        value = withContext(Dispatchers.IO) { journal.history() }
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    if (removal.isNotEmpty()) AlertDialog(
        onDismissRequest = { removal = emptyList() },
        title = { Text(stringResource(R.string.stats_delete)) },
        text = { Text(stringResource(R.string.stats_delete_prompt, removal.size)) },
        confirmButton = { TextButton(onClick = {
            journal.delete(removal)
            removal = emptyList()
            selected = null
            revision++
        }) { Text(stringResource(R.string.app_confirm), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { removal = emptyList() }) { Text(stringResource(R.string.app_cancel)) } },
    )
    val detail = reports?.firstOrNull { it.id == selected }
    var showLog by rememberSaveable { mutableStateOf(false) }
    val hasLog by key(journal, detail?.id) {
        produceState(false, showLog) {
            if (detail != null && !showLog) value = journal.hasLog(detail)
        }
    }
    val log = if (detail != null && showLog) key(journal, detail.id) {
        produceState<List<String>?>(null) { value = journal.log(detail) }.value
    } else null
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val back: () -> Unit = {
        when {
            showLog -> showLog = false
            selected != null -> selected = null
            else -> onDismiss()
        }
    }
    androidx.activity.compose.BackHandler(enabled = LocalPageActive.current, onBack = back)
    val level = when {
        selected == null -> 0
        showLog -> 2
        else -> 1
    }
    val logVisible = showLog
    val entries = reports
    val frame = androidx.compose.runtime.key(level) {
        val screen: @Composable () -> Unit = {
            Scaffold(contentWindowInsets = pageFrameInsets, topBar = {
                TopAppBar(title = { Text(stringResource(if (logVisible) R.string.game_ui_battle_log else R.string.stats_title)) },
                    navigationIcon = {
                        PageBackButton(onClick = back)
                    }, actions = {
                        if (detail != null && !logVisible) {
                            if (hasLog) IconButton(onClick = { showLog = true }) {
                                Icon(Icons.AutoMirrored.Filled.ReceiptLong, stringResource(R.string.game_ui_battle_log))
                            }
                            IconButton(onClick = { removal = listOf(detail) }) {
                                Icon(Icons.Default.Delete, stringResource(R.string.stats_delete))
                            }
                        }
                        if (logVisible && !log.isNullOrEmpty()) BattleLogExport(log, live = false)
                    })
            }) { padding ->
                Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
                    when {
                        entries == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        detail != null && logVisible && log == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        log != null && log.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(stringResource(R.string.game_ui_battle_log_empty))
                        }
                        detail != null && log != null -> LazyColumn(Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(16.dp).withPageBottom(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(log) { BattleLogRow(it) }
                        }
                        detail != null -> holder.SaveableStateProvider(detail.id) {
                            BattleReportContent(detail, Modifier.fillMaxSize())
                        }
                        entries.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.stats_empty)) }
                        else -> holder.SaveableStateProvider("history") { BattleHistoryContent(entries, { removal = it }) { selected = it.id } }
                    }
                }
            }
        }
        screen
    }
    PageFrame(level, frame)
}

/** Filters by local calendar day and battle mode. Averages use the selected encounter count.
 * @param onDelete (List<BattleReport>) -> Unit requesting confirmation for the visible records.
 * @param reports List<BattleReport> newest first. @param onSelect (BattleReport) -> Unit showing a saved result.
 * @return Unit. Callers: BattleHistoryScreen.
 */
@Composable
private fun BattleHistoryContent(reports: List<BattleReport>, onDelete: (List<BattleReport>) -> Unit, onSelect: (BattleReport) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val dates = remember(locale) { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale) }
    val numbers = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 1 } }
    var period by rememberSaveable { mutableIntStateOf(0) }
    var scene by rememberSaveable { mutableStateOf<BattleScene?>(null) }
    var modes by remember { mutableStateOf(false) }
    var showRewards by rememberSaveable { mutableStateOf(false) }
    val rewardNumbers = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 4 } }
    val filtered = remember(reports, period, scene) {
        val start = if (period == 0) 0L else LocalDate.now().minusDays(if (period == 1) 0L else 6L)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        reports.filter { (scene == null || it.scene == scene) && requireNotNull(it.finished) >= start }
    }
    val stamina = remember(filtered) { filtered.mapNotNull { it.staminaHundredths } }
    val totals = remember(filtered) { BattleTotals().apply { filtered.forEach { include(it.totals) } } }
    MotionSegments(listOf(stringResource(R.string.stats_all), stringResource(R.string.stats_today), stringResource(R.string.stats_week)),
        period, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { period = it }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            TextButton(onClick = { modes = true }) {
                Text(scene?.let { battleSceneLabel(it) } ?: stringResource(R.string.stats_scope))
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(expanded = modes, onDismissRequest = { modes = false }) {
                for (mode in listOf(null) + reports.mapNotNull { it.scene }.distinct()) DropdownMenuItem(
                    text = { Text(mode?.let { battleSceneLabel(it) } ?: stringResource(R.string.stats_scope)) },
                    onClick = { scene = mode; modes = false })
            }
        }
        Spacer(Modifier.weight(1f))
        TextButton(enabled = filtered.isNotEmpty(), onClick = { onDelete(filtered) }) {
            Text(stringResource(R.string.stats_delete_filter, filtered.size))
        }
    }
    val groups = remember(totals) { totals.rewardGroups() }
    val list = key(period, scene) { rememberLazyListState() }
    LazyColumn(Modifier.fillMaxSize().pageArrival(period to scene, position = period), state = list,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp).withPageBottom()) {
        if (filtered.isEmpty()) item { Text(stringResource(R.string.stats_empty), Modifier.padding(12.dp)) }
        else item("totals") {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    StatGrid(listOf(stringResource(R.string.stats_count) to numbers.format(filtered.size),
                        stringResource(R.string.stats_wins) to numbers.format(filtered.count { it.outcome == BattleOutcome.Victory })))
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Row {
                        Spacer(Modifier.weight(1f))
                        for (id in listOf(R.string.stats_total, R.string.stats_average)) Text(stringResource(id),
                            Modifier.weight(1.3f), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
                    }
                    for ((label, value) in listOf(stringResource(R.string.game_ui_exp) to totals.experience, stringResource(R.string.stats_credits) to totals.credits,
                        stringResource(R.string.stats_turns) to totals.turns, stringResource(R.string.stats_kills) to totals.kills,
                        stringResource(R.string.stats_dealt) to totals.dealt, stringResource(R.string.stats_taken) to totals.taken)) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            for (n in listOf(value.toDouble(), value.toDouble() / filtered.size)) Text(numbers.format(n),
                                Modifier.weight(1.3f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        val count = if (stamina.isNotEmpty() && stamina.size < filtered.size) " (${stamina.size}/${filtered.size})" else ""
                        Text(stringResource(R.string.stats_stamina) + count, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        val sum = stamina.sumOf { it.toLong() } / 100.0
                        for (divisor in listOf(1, stamina.size)) Text(if (stamina.isEmpty()) "—" else rewardNumbers.format(sum / divisor),
                            Modifier.weight(1.3f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (filtered.any { it.partial }) Text(stringResource(R.string.stats_partial), style = MaterialTheme.typography.labelMedium)
                }
            }
            if (totals.hasRewards) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { showRewards = !showRewards },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.stats_rewards), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.Default.ExpandMore, null, Modifier.disclosureArrow(showRewards))
                }
            }
        }
        if (showRewards && totals.hasRewards) {
            rewardRows(totals, groups, rewardNumbers)
        }
        if (filtered.isNotEmpty()) item("history") {
            Text(stringResource(R.string.stats_history), Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleMedium)
        }
        items(filtered, key = { it.id }) { record ->
            Row(Modifier.fillMaxWidth().clickable { onSelect(record) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(record.description().ifEmpty { stringResource(R.string.hv_settings_battle) }, style = MaterialTheme.typography.titleSmall)
                    Text(dates.format(Date(requireNotNull(record.finished))), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(record.outcome.label(), Modifier.padding(horizontal = 6.dp), style = MaterialTheme.typography.labelLarge,
                    color = if (record.outcome == BattleOutcome.Defeat) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
            HorizontalDivider()
        }
    }
}
