package com.mitahv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
 * @return Unit. Callers: BattleScreen, BattleHistorySheet.
 */
@Composable
internal fun BattleReportContent(report: BattleReport, modifier: Modifier, messages: List<String> = emptyList(), onLog: (() -> Unit)? = null) {
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 4 } }
    val stats = report.totals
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
    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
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
                        "Credits" to numbers.format(stats.credits)))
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
            1 -> rewardRows(stats, numbers)
            2 -> {
                item("count") { StatLine(stringResource(R.string.stats_actions), numbers.format(stats.actionCount), true) }
                items(actions, key = { "action-${it.key}" }) { (name, count) -> StatLine(gameActionText(name), numbers.format(count)) }
            }
        }
    }
}

/** Adds the same item balance and proficiency rows to a single battle or a filtered total.
 * @receiver LazyListScope hosting the rows.
 * @param stats BattleTotals to display. @param numbers NumberFormat for the current language.
 * @return Unit. Callers: BattleReportContent, BattleHistoryContent.
 */
private fun LazyListScope.rewardRows(stats: BattleTotals, numbers: NumberFormat) {
    val items = (stats.loot.keys + stats.consumed.keys).sortedByDescending { stats.loot[it] ?: 0L }
    if (items.isEmpty() && stats.proficiency.isEmpty()) item { Text(stringResource(R.string.stats_empty), Modifier.padding(12.dp)) }
    if (items.isNotEmpty()) item("headings") {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Spacer(Modifier.weight(2f))
            for (id in listOf(R.string.stats_loot, R.string.stats_spent, R.string.stats_net))
                Text(stringResource(id), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
        }
    }
    items(items, key = { "loot-$it" }) { name ->
        val gained = stats.loot[name] ?: 0L
        val used = stats.consumed[name] ?: 0L
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(messageText(name), Modifier.weight(2f), style = MaterialTheme.typography.bodyMedium)
            for (n in listOf(gained, used, gained - used)) Text(numbers.format(n), Modifier.weight(1f),
                textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall, color = if (n < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
    }
    if (stats.proficiency.isNotEmpty()) item("prof") {
        Text(stringResource(R.string.stats_prof), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        stats.proficiency.forEach { (name, n) -> StatLine(gameText(name), "+${numbers.format(n)}") }
    }
}

/** Presents history and single-encounter detail in the same modal sheet.
 * @param journal BattleJournal scoped to the active account and world. @param onDismiss () -> Unit closing the sheet.
 * @return Unit. Callers: GameActionMenu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BattleHistorySheet(journal: BattleJournal, onDismiss: () -> Unit) {
    val reports by produceState<List<BattleReport>?>(null, journal, journal.current?.finished) {
        value = withContext(Dispatchers.IO) { journal.history() }
    }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val detail = reports?.firstOrNull { it.id == selected }
    val state = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val holder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    PageBottomSheet(onDismiss, state, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.9f).padding(bottom = pageBottom)) {
            Row(Modifier.fillMaxWidth().padding(start = if (detail == null) 20.dp else 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (detail != null) IconButton(onClick = { selected = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back))
                }
                Text(stringResource(R.string.stats_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.app_close)) }
            }
            if (detail != null) androidx.activity.compose.BackHandler { selected = null }
            when {
                detail != null -> BattleReportContent(detail, Modifier.fillMaxSize().pageArrival(detail.id, 1))
                reports == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                reports!!.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(stringResource(R.string.stats_empty)) }
                else -> holder.SaveableStateProvider("history") { BattleHistoryContent(reports!!) { selected = it.id } }
            }
        }
    }
}

/** Filters by local calendar day and battle mode. Averages use the selected encounter count.
 * @param reports List<BattleReport> newest first. @param onSelect (BattleReport) -> Unit showing a saved result.
 * @return Unit. Callers: BattleHistorySheet.
 */
@Composable
private fun BattleHistoryContent(reports: List<BattleReport>, onSelect: (BattleReport) -> Unit) {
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
    val totals = remember(filtered) { BattleTotals().apply { filtered.forEach { include(it.totals) } } }
    MotionSegments(listOf(stringResource(R.string.stats_all), stringResource(R.string.stats_today), stringResource(R.string.stats_week)),
        period, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) { period = it }
    Box(Modifier.padding(horizontal = 12.dp)) {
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
    val list = key(period, scene) { rememberLazyListState() }
    LazyColumn(Modifier.fillMaxSize().pageArrival(period to scene, position = period), state = list,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)) {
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
                    for ((label, value) in listOf(stringResource(R.string.game_ui_exp) to totals.experience, "Credits" to totals.credits,
                        stringResource(R.string.stats_turns) to totals.turns, stringResource(R.string.stats_kills) to totals.kills,
                        stringResource(R.string.stats_dealt) to totals.dealt, stringResource(R.string.stats_taken) to totals.taken)) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            for (n in listOf(value.toDouble(), value.toDouble() / filtered.size)) Text(numbers.format(n),
                                Modifier.weight(1.3f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
                        }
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
            rewardRows(totals, rewardNumbers)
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
