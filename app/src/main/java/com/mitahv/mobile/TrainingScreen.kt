package com.mitahv.mobile

import android.os.SystemClock
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import com.mitahv.mobile.data.TrainingPlan
import com.mitahv.mobile.data.trainingTargets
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
 * @param planner Single-course authorization for this account.
 * @param busy Whether a server request prevents training actions.
 * @param responseRevision Response number identifying the current progress reading.
 * @param onAction Refreshes or cancels the current paid level.
 * @return [Unit].
 * Callers: CharacterSectionsScreen.kt:CharacterSectionsScreen.
 */
@Composable
internal fun TrainingScreen(page: CharacterSectionsPage, planner: TrainingPlanner, busy: Boolean, responseRevision: Int,
    onAction: (NativeAction) -> Unit) {
    val rows = remember(page.groups) { page.groups.flatMap { it.rows }.filter { it.training != null } }
    var detailName by rememberSaveable { mutableStateOf<String?>(null) }
    val plan = planner.plan
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) TrainingNotifications.refresh(context)
    }
    val active = page.trainingProgress != null || plan.running
    LaunchedEffect(active) {
        if (active && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    val manualBusy = busy || planner.checking || plan.running
    val compactHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() < 480.dp }
    Column(Modifier.fillMaxSize()) {
        if (!compactHeight) page.trainingProgress?.let {
            TrainingProgressPanel(it, manualBusy, responseRevision, onAction,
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
                item(key = "progress") { TrainingProgressPanel(progress, manualBusy, responseRevision, onAction) }
            }
            if (planner.scheduleFailed) item(key = "scheduleError") {
                Text(stringResource(R.string.training_job_failed), color = MaterialTheme.colorScheme.error)
            }
            plan.goal?.let { goal ->
                item(key = "target") {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val editable = rows.any { it.title == goal.course && !page.trainingTargets(it).isEmpty() }
                        Column(Modifier.weight(1f).clickable(enabled = editable && !busy,
                            onClickLabel = stringResource(R.string.plan_target)) { detailName = goal.course }
                            .heightIn(min = 48.dp), verticalArrangement = Arrangement.Center) {
                            Text(gameText(goal.course) + " → " + goal.level, style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary)
                            plan.stop?.let { Text(stringResource(it.message), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error) }
                        }
                        TextButton(onClick = { planner.save(TrainingPlan()) }, enabled = !busy) {
                            Text(stringResource(if (plan.running) R.string.training_stop_auto else R.string.game_ui_close))
                        }
                    }
                    HorizontalDivider()
                }
            }
            items(rows, key = { it.title }) { row ->
                TrainingRow(row, page) { detailName = row.title }
            }
        }
    }
    rows.firstOrNull { it.title == detailName }?.let { row ->
        val close: () -> Unit = { detailName = null }
        if (!page.trainingTargets(row).isEmpty() && (!plan.running || plan.goal?.course == row.title)) {
            TrainingPlanDialog(page, row, plan.goal?.takeIf { it.course == row.title }, busy, close) {
                planner.save(it)
                close()
            }
        } else {
            AlertDialog(onDismissRequest = close, title = { Text(gameText(row.title)) }, text = {
                val info = requireNotNull(row.training)
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TrainingLevel(row, info)
                    Text(gameText(info.effect))
                    if (info.atCurrentCap) Text(stringResource(info.capLabel))
                    else if (page.trainingProgress?.name == row.title) Text(stringResource(R.string.training_ui_in_progress))
                }
            }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.game_ui_close)) } })
        }
    }
}

/** 整行共用一个点击入口，价格和时长仅用于展示。
 * @param row CharacterSectionRow 课程。@param page CharacterSectionsPage 当前训练页。
 * @param onDetails () -> Unit 查看课程或设置目标。@return Unit。Callers: TrainingScreen。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TrainingRow(row: CharacterSectionRow, page: CharacterSectionsPage, onDetails: () -> Unit) {
    val info = requireNotNull(row.training)
    val active = page.trainingProgress?.name == row.title
    Row(Modifier.fillMaxWidth().clickable(onClick = onDetails).heightIn(min = 72.dp)
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(gameText(row.title), style = MaterialTheme.typography.titleSmall)
                TrainingLevel(row, info)
            }
            TrainingEffect(info.effect)
        }
        Column(horizontalAlignment = Alignment.End) {
            when {
                active -> Text(stringResource(R.string.training_ui_in_progress), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
                info.atCurrentCap -> Text(stringResource(info.capLabel), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    if (page.trainingProgress == null && row.actions.singleOrNull() == null) {
                        Text(stringResource(R.string.training_ui_unavailable), style = MaterialTheme.typography.labelMedium)
                    }
                    info.cost?.let { Text("$it C", style = MaterialTheme.typography.labelLarge) }
                    TrainingDuration(info.duration)
                }
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

private val CharacterTrainingInfo.atCurrentCap: Boolean
    get() = currentLevel != null && levelCap != null && currentLevel >= levelCap

private val CharacterTrainingInfo.capLabel: Int
    get() = if (levelCap == 0) R.string.training_ui_unavailable else R.string.training_ui_at_cap

/** 显示简短课程效果，译注保留在详情中。
 * @param effect String 课程效果。@return Unit。Callers: TrainingRow。
 */
@Composable
private fun TrainingEffect(effect: String) {
    Text(gameText(effect).substringBefore('（').trimEnd(), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** 显示当前等级与等级上限。
 * @param row CharacterSectionRow 课程。@param info CharacterTrainingInfo 等级信息。@return Unit。Callers: TrainingRow、TrainingScreen。
 */
@Composable
private fun TrainingLevel(row: CharacterSectionRow, info: CharacterTrainingInfo) {
    val description = stringResource(R.string.training_ui_level, row.value)
    Text(row.value, Modifier.semantics { contentDescription = description },
        style = MaterialTheme.typography.labelLarge,
        color = if (info.atCurrentCap) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
}

/** 显示单级训练时间。
 * @param duration String? 时长。@param modifier Modifier 行布局。@return Unit。Callers: TrainingRow。
 */
@Composable
private fun TrainingDuration(duration: String?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (duration != null) {
            Icon(Icons.Default.Schedule, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(gameText(duration), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 根据服务器进度更新倒计时，完成后请求核实。
 * @param progress CharacterTrainingProgress 当前训练。@param busy Boolean 是否由续练或请求锁定手动操作。
 * @param responseRevision Int 服务器响应版本。@param onAction (NativeAction) -> Unit 刷新或取消训练。
 * @param modifier Modifier 面板布局。@return Unit。Callers: TrainingScreen。
 */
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
