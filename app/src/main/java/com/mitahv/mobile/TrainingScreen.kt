package com.mitahv.mobile

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.CharacterSectionRow
import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.CharacterTrainingInfo
import com.mitahv.mobile.model.CharacterTrainingProgress
import com.mitahv.mobile.model.NativeAction
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * Displays training progress and the cost and availability of each course.
 *
 * @param page [CharacterSectionsPage] containing courses and active training.
 * @param busy Whether a server request prevents training actions.
 * @param responseRevision Response number identifying the current progress reading.
 * @param onAction Callback for the selected training [NativeAction].
 * @return [Unit].
 * Callers: CharacterSectionsScreen.kt:CharacterSectionsScreen.
 */
@Composable
internal fun TrainingScreen(page: CharacterSectionsPage, busy: Boolean, responseRevision: Int,
    onAction: (NativeAction) -> Unit) {
    val rows = remember(page.groups) { page.groups.flatMap { it.rows }.filter { it.training != null } }
    var detailName by rememberSaveable { mutableStateOf<String?>(null) }
    val compactHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 480.dp }
    Column(Modifier.fillMaxSize()) {
        if (!compactHeight) page.trainingProgress?.let {
            TrainingProgressPanel(it, busy, responseRevision, onAction,
                Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp))
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp).withPageBottom()) {
            items(page.notices) { message ->
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.large) {
                    Text(messageText(message), Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            if (compactHeight) page.trainingProgress?.let { progress ->
                item(key = "progress") { TrainingProgressPanel(progress, busy, responseRevision, onAction) }
            }
            items(rows, key = { it.title }) { row ->
                TrainingRow(row, requireNotNull(row.training), page.trainingProgress?.name == row.title, busy,
                    onDetails = { detailName = row.title }, onAction = onAction)
            }
        }
    }
    rows.firstOrNull { it.title == detailName }?.let { row ->
        row.training?.let { info ->
            TrainingDetails(row, info, page.trainingProgress?.name == row.title, busy,
                onDismiss = { detailName = null }, onAction = { detailName = null; onAction(it) })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainingRow(row: CharacterSectionRow, info: CharacterTrainingInfo, active: Boolean,
    busy: Boolean, onDetails: () -> Unit, onAction: (NativeAction) -> Unit) {
    val action = row.actions.firstOrNull()
    val canStart = !active && !info.atCurrentCap && action != null
    Row(Modifier.fillMaxWidth().clickable(onClick = onDetails).heightIn(min = 64.dp)
        .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(gameText(row.title), style = MaterialTheme.typography.titleSmall)
                TrainingLevel(row, info)
            }
            TrainingEffect(info.effect)
        }
        val cost = info.cost?.let { "$it C" }
        if (canStart) {
            val label = cost ?: stringResource(R.string.training_ui_start)
            val description = stringResource(R.string.training_ui_start_cost, gameText(row.title), label)
            TextButton(onClick = { action?.let(onAction) }, enabled = !busy,
                modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(label, style = MaterialTheme.typography.titleSmall)
                    TrainingDuration(info.duration)
                }
            }
        } else if (active || !info.atCurrentCap || info.levelCap == 0) {
            Column(horizontalAlignment = Alignment.End) {
                Text(stringResource(if (active) R.string.training_ui_in_progress else R.string.training_ui_unavailable),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (cost != null && !active) Text(cost, style = MaterialTheme.typography.labelMedium)
                TrainingDuration(info.duration)
            }
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

private val CharacterTrainingInfo.atCurrentCap: Boolean
    get() = currentLevel != null && levelCap != null && currentLevel >= levelCap

private val CharacterTrainingInfo.capLabel: Int
    get() = if (levelCap == 0) R.string.training_ui_unavailable else R.string.training_ui_at_cap

@Composable
private fun TrainingEffect(effect: String) {
    // Keep parenthesized translation notes in the details dialog.
    Text(gameText(effect).substringBefore('（').trimEnd(), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun TrainingLevel(row: CharacterSectionRow, info: CharacterTrainingInfo) {
    val description = stringResource(R.string.training_ui_level, row.value)
    Text(row.value, Modifier.semantics { contentDescription = description },
        style = MaterialTheme.typography.labelLarge,
        color = if (info.atCurrentCap) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
}

@Composable
private fun TrainingDuration(duration: String?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (duration != null) {
            Icon(Icons.Default.Schedule, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(gameText(duration), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TrainingStartButton(row: CharacterSectionRow, info: CharacterTrainingInfo, busy: Boolean,
    onAction: (NativeAction) -> Unit) {
    val action = row.actions.firstOrNull()
    val cost = info.cost?.let { "$it C" } ?: stringResource(R.string.training_ui_start)
    val description = stringResource(R.string.training_ui_start_cost, gameText(row.title), cost)
    FilledTonalButton(onClick = { action?.let(onAction) }, enabled = !busy && action != null,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
        contentPadding = PaddingValues(horizontal = 12.dp)) {
        Icon(Icons.Default.ArrowUpward, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(cost)
    }
}

@Composable
private fun TrainingDetails(row: CharacterSectionRow, info: CharacterTrainingInfo, active: Boolean,
    busy: Boolean, onDismiss: () -> Unit, onAction: (NativeAction) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(gameText(row.title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                TrainingLevel(row, info)
                TrainingDuration(info.duration)
            }
            Text(gameText(info.effect), style = MaterialTheme.typography.bodyLarge)
            if (active || info.atCurrentCap) Text(stringResource(if (active) R.string.training_ui_in_progress else info.capLabel),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
    }, confirmButton = {
        if (!info.atCurrentCap && !active) TrainingStartButton(row, info, busy, onAction)
    }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.game_ui_close)) } })
}

@Composable
private fun TrainingProgressPanel(progress: CharacterTrainingProgress, busy: Boolean, responseRevision: Int,
    onAction: (NativeAction) -> Unit, modifier: Modifier = Modifier) {
    val sampledAt = rememberSaveable(progress.endsAtServer, responseRevision) { SystemClock.elapsedRealtime() }
    var elapsed by remember(progress, responseRevision) { mutableLongStateOf(0L) }
    var refreshed by rememberSaveable(progress.endsAtServer) { mutableStateOf(false) }
    val percent = progress.percentAfter(elapsed)
    val remaining = progress.remainingSecondsAfter(elapsed)
    val currentOnAction by rememberUpdatedState(onAction)
    LaunchedEffect(progress, responseRevision) {
        do {
            elapsed = SystemClock.elapsedRealtime() - sampledAt
            if (progress.percentAfter(elapsed) >= 100.0 || progress.totalSeconds == null) break
            delay(1000)
        } while (true)
    }
    LaunchedEffect(percent >= 100.0, busy, refreshed) {
        if (percent >= 100.0 && !busy && !refreshed) progress.refreshAction?.let {
            refreshed = true
            currentOnAction(it)
        }
    }
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(gameText(progress.name), style = MaterialTheme.typography.titleMedium)
                    val time = remaining?.let { String.format(Locale.ROOT, "%d:%02d:%02d", it / 3600, it / 60 % 60, it % 60) }
                    Text(if (time != null) stringResource(R.string.training_ui_remaining, time)
                        else stringResource(R.string.training_ui_in_progress), style = MaterialTheme.typography.labelLarge)
                }
                Text("${percent.toInt()}%", style = MaterialTheme.typography.labelLarge)
                progress.cancelAction?.let { action ->
                    IconButton(onClick = { onAction(action) }, enabled = !busy && percent < 100.0) {
                        Icon(Icons.Default.Close, stringResource(R.string.training_ui_cancel), Modifier.size(20.dp))
                    }
                }
            }
            LinearProgressIndicator(progress = { (percent / 100.0).toFloat() }, modifier = Modifier.fillMaxWidth().padding(end = 8.dp))
        }
    }
}
