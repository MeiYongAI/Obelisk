package com.mitahv.mobile

import com.mitahv.mobile.data.BattleProgram
import com.mitahv.mobile.data.BattleMonsterDatabase
import com.mitahv.mobile.data.MonsterRecord
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import com.mitahv.mobile.model.BattleEquipment
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.gameActionText
import com.mitahv.mobile.i18n.battleLogText
import com.mitahv.mobile.i18n.messageText

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import com.materialkolor.hct.Hct
import com.materialkolor.ktx.toColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import com.mitahv.mobile.model.BattleVital
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.SportsMartialArts
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.model.ArenaChallenge
import com.mitahv.mobile.model.ArenaPage
import com.mitahv.mobile.model.BattleAction
import com.mitahv.mobile.model.BattleActionOption
import com.mitahv.mobile.model.BattlePage
import com.mitahv.mobile.data.BattleJournal
import com.mitahv.mobile.data.BattleReport
import com.mitahv.mobile.model.BattleContinuation
import com.mitahv.mobile.model.BattleEnemy
import com.mitahv.mobile.model.BattleEffect
import com.mitahv.mobile.model.NativeAction
import okhttp3.HttpUrl
import kotlinx.coroutines.delay

/** Renders the current fight, verification challenge and automatic battle controls.
 *
 * @param session Provider for the latest battle request and UI state.
 * @param world World identifier used by battle rules.
 * @param program Active native rule program for this account and world.
 * @param onSettings Opens battle settings.
 * @param onOpenEquipmentLink Opens equipment URL entry from the app menu.
 * @param settingsEnabled Whether battle settings can be opened.
 * @param faceAutoStart Whether a face may start automatic battle on entry and on later rounds.
 * @param faceEntryConsumed Whether this battle has already used or declined its initial check.
 * @param autoNextRound Whether completed rounds should continue automatically.
 * @param responseRevision Revision of the latest accepted native response.
 * @param loadImage Loads an image used by the verification challenge.
 * @param onRetry Reloads the current battle page.
 * @param onRiddleAction Submits an action from the verification page.
 * @param onSubmitBattleAction Submits the page, action and automatic run identity (null for manual input).
 * @param onContinue Continues the selected battle transition.
 * @param onLeaveBattle Leaves a completed battle.
 * @param overlayEnabled Whether the foreground floating service permits background execution.
 * @param onToggleOverlay Starts or stops the floating service.
 * @param showMonsterData Displays class, attack type and power on enemy cards and in details.
 * @param monsterDatabase Local monster cache shared with the rule runner.
 * @param journal BattleJournal? containing the account’s confirmed results.
 * @return Unit. Draws the current battle or verification interface.
 * Callers: MainActivity.kt:ObeliskApp and BattleProgramScreenTest session scenarios.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun BattleSessionScreen(
    session: () -> BattleSessionState,
    world: String,
    program: BattleProgram?,
    onSettings: () -> Unit,
    settingsEnabled: Boolean,
    autoNextRound: Boolean,
    responseRevision: Int,
    loadImage: suspend (HttpUrl) -> ByteArray,
    onRetry: () -> Unit,
    onRiddleAction: (NativeAction) -> Unit,
    onSubmitBattleAction: (BattlePage, BattleAction, Any?) -> Unit,
    onContinue: (BattleContinuation) -> Unit,
    onLeaveBattle: () -> Unit,
    overlayEnabled: Boolean = false,
    onToggleOverlay: () -> Unit = {},
    onOpenEquipmentLink: () -> Unit = {},
    showMonsterData: Boolean = false,
    monsterDatabase: BattleMonsterDatabase = BattleMonsterDatabase.shared(LocalContext.current),
    journal: BattleJournal? = null,
    faceAutoStart: Boolean = false,
    faceEntryConsumed: androidx.compose.runtime.MutableState<Boolean> = remember { mutableStateOf(false) },
) {
    val snapshot = session()
    val (state, loading, nativeBusy, error, needsRefresh) = snapshot
    val page = snapshot.page
    val runner = remember(program, world, faceEntryConsumed) { RuleRunner(faceEntryConsumed) }
    val waiting = loading || nativeBusy || state is RequestState.BattleBusy
    var showProgress by remember(waiting, page?.turnKey) { mutableStateOf(waiting && page == null) }
    if (waiting && page != null) LaunchedEffect(page.turnKey) {
        delay(1_000)
        showProgress = true
    }
    // Lock input immediately. Only the appearance waits for a slow response.
    val shortTurnRequest = state is RequestState.BattleBusy && !showProgress && !nativeBusy && !needsRefresh && error == null
    val refreshEnabled = !loading && !nativeBusy && state !is RequestState.BattleBusy
    val refresh = { runner.pause(); onRetry() }
    val ready = snapshot.ready
    val settingsButton: @Composable () -> Unit = {
        androidx.compose.material3.IconButton(onClick = { runner.pause(); onSettings() }, enabled = settingsEnabled) {
            Icon(Icons.Default.Settings, stringResource(R.string.app_settings))
        }
    }
    val playable = ready && page?.isComplete == false
    val betweenRounds = page?.isComplete == true && page.continuation?.isNextRound == true
    val advancing = betweenRounds && !nativeBusy && error == null && !needsRefresh &&
        ((autoNextRound && ready) || state is RequestState.BattleBusy)
    val needsMonsterData = program?.readsMonsterData == true
    val monsterData = if (showMonsterData || needsMonsterData) {
        val data = remember(monsterDatabase) { BattleMonsterData(monsterDatabase) }
        val currentSession by rememberUpdatedState(session)
        LaunchedEffect(data) { data.observe { currentSession().page } }
        data
    } else null
    RunBattleTurns(runner, program, {
        val current = session()
        if (needsMonsterData) current.copy(monsterRecords = monsterData?.lookupFor(current.page)?.takeIf { it.settled }?.records) else current
    }, { current, action -> onSubmitBattleAction(current, action, runner.intervalRunKey) }, autoNextRound, onContinue, faceAutoStart)
    BackHandler {
        val page = (state as? RequestState.BattleReady)?.page
        if (!loading && page?.isComplete == true) {
            val continuation = page.continuation
            if (continuation == null) onLeaveBattle()
            else if (continuation.destination != null) onContinue(continuation)
        } else if (refreshEnabled && state is RequestState.Failed) {
            refresh()
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        PageWithActions(modifier = Modifier.fillMaxSize().windowInsetsPadding(pageFrameInsets),
            showActions = state !is RequestState.BattleReady && state !is RequestState.BattleBusy && state !is RequestState.RiddleReady, actions = {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) { settingsButton() }
        }) {
            BattleTopBar(onRefresh = refresh, refreshEnabled = refreshEnabled,
                titleRes = if (state is RequestState.RiddleReady) R.string.game_ui_riddle_title else R.string.hv_settings_battle,
                onOpenEquipmentLink = onOpenEquipmentLink,
                overlayEnabled = overlayEnabled,
                onToggleOverlay = onToggleOverlay,
                journal = journal,
                onCancelFaceCheck = if (faceAutoStart && program != null && runner.presenceTarget(snapshot) != null)
                    runner::cancelPresence else null)
            if (error != null) Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(messageText(error), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = refresh, enabled = refreshEnabled) {
                    Text(stringResource(R.string.app_retry))
                }
            }
            val phase = when (state) {
                is RequestState.BattleReady, is RequestState.BattleBusy -> RequestState.BattleReady::class
                else -> state::class
            }
            Box(Modifier.fillMaxWidth().weight(1f).pageArrival(phase), contentAlignment = Alignment.Center) {
                when (state) {
                    is RequestState.BattleReady, is RequestState.BattleBusy -> {
                        val page = when (state) {
                            is RequestState.BattleReady -> state.page
                            is RequestState.BattleBusy -> state.page
                            else -> error("Expected battle state")
                        }
                        BattleScreen(
                            report = journal?.current,
                            settingsButton = settingsButton,
                            page = page,
                            busy = loading || nativeBusy || needsRefresh || state is RequestState.BattleBusy ||
                                (!page.isComplete && runner.running && !runner.waitingOn(page)),
                            onSubmitAction = { action ->
                                val current = session()
                                if (current.ready && current.page?.turnKey === page.turnKey &&
                                    (!runner.running || runner.waitingOn(page))) {
                                    runner.cancelPresence()
                                    onSubmitBattleAction(page, action, null)
                                }
                            },
                            advancing = advancing,
                            autoAvailable = program != null,
                            running = runner.running,
                            canStart = playable,
                            onToggleAuto = {
                                if (runner.running) runner.pause()
                                else {
                                    val current = session()
                                    val latest = current.page
                                    if (current.ready && latest != null && !latest.isComplete &&
                                        latest.encounterKey === page.encounterKey &&
                                        latest.round.current == page.round.current && latest.round.floor == page.round.floor) {
                                        runner.start(latest)
                                    }
                                }
                            },
                            notice = runner.notice,
                            onContinue = onContinue,
                            onLeaveBattle = onLeaveBattle,
                            keepActionColors = shortTurnRequest && !runner.running,
                            monsterLookup = if (showMonsterData) monsterData?.lookupFor(page) else null,
                        )
                    }
                    is RequestState.RiddleReady -> RiddleScreen(
                        settingsButton = settingsButton,
                        page = state.page,
                        busy = loading || nativeBusy || needsRefresh,
                        onAction = { answer ->
                            runner.markAnswerSubmitted()
                            onRiddleAction(answer)
                        },
                        loadImage = loadImage,
                        responseRevision = responseRevision,
                        needsRefresh = needsRefresh,
                    )
                    is RequestState.Failed -> Column(
                        Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(messageText(state.message))
                        Button(onClick = refresh, enabled = refreshEnabled) {
                            Text(stringResource(R.string.app_retry))
                        }
                    }
                    else -> androidx.compose.material3.LoadingIndicator(Modifier.size(44.dp))
                }
                if (showProgress) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}

/** 显示当前竞技场列表。
 * @param page 服务器提供的竞技场挑战。
 * @param busy 是否禁用开战操作。
 * @param onStartChallenge 提交所选挑战。
 * @return Unit。Callers: MainActivity.kt:GameShell、设备界面测试。
 */
@Composable
internal fun ArenaScreen(
    page: ArenaPage,
    busy: Boolean,
    onStartChallenge: (ArenaChallenge) -> Unit,
) {
    var pending by remember(page) { mutableStateOf<ArenaChallenge?>(null) }
    BattleEntryGrid(challengeColumns) {
        if (page.challenges.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(if (page.emptyMessage.isBlank()) stringResource(R.string.game_ui_no_challenges) else messageText(page.emptyMessage),
                    style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        itemsIndexed(page.challenges, key = { index, challenge -> "${challenge.id ?: index}:${challenge.name}" }) { _, challenge ->
            BattleChallengeEntry(
                title = gameText(challenge.name), minimumLevel = challenge.minimumLevel, rounds = challenge.rounds,
                highestClear = challenge.highestClear, experienceMultiplier = challenge.experienceMultiplier,
                entryCost = challenge.entryCost, clearBonus = challenge.clearBonus,
                status = if (challenge.available) challenge.availabilityInfo else "",
            ) {
                if (challenge.available) {
                    FilledTonalButton(onClick = { pending = challenge }, enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)) {
                        Text(stringResource(R.string.game_ui_start))
                    }
                } else {
                    ChallengeUnavailable(challenge.availabilityInfo)
                }
            }
        }
    }
    pending?.let { challenge ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(gameText(challenge.name)) },
            text = {
                val cost = challenge.entryCost.takeIf { it.hasEntryValue() }
                Text(if (cost == null) stringResource(R.string.game_ui_start_challenge) else stringResource(R.string.game_ui_entry_cost, messageText(cost)))
            },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    pending = null
                    onStartChallenge(challenge)
                }) { Text(stringResource(R.string.game_ui_start)) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(R.string.game_ui_cancel)) }
            },
        )
    }
}

/** 呈现战场，按回合管理手动选定的动作和目标。
 * @param page BattlePage 已确认的战斗快照。@param busy Boolean 是否正在提交。
 * @param onSubmitAction (BattleAction) -> Unit 提交动作。@param advancing Boolean 是否正在进入下一轮。
 * @param autoAvailable Boolean 是否存在自动配置。@param running Boolean 自动执行状态。
 * @param canStart Boolean 能否开始。@param onToggleAuto () -> Unit 切换自动执行。
 * @param notice RuleTurn? 规则提示。@param onContinue (BattleContinuation) -> Unit 继续结算。
 * @param onLeaveBattle () -> Unit 离开战斗。@param keepActionColors Boolean 短请求期间保持控件色彩。
 * @param monsterLookup BattleMonsterLookup? 怪物资料。@param settingsButton 可组合的设置入口。
 * @param report BattleReport? 当前战斗的统计。
 * @return Unit。Callers: BattleSessionScreen、BattleProgramScreenTest。
 */
@Composable
internal fun BattleScreen(
    page: BattlePage,
    busy: Boolean,
    onSubmitAction: (BattleAction) -> Unit,
    advancing: Boolean,
    autoAvailable: Boolean,
    running: Boolean,
    canStart: Boolean,
    onToggleAuto: () -> Unit,
    notice: com.mitahv.mobile.data.RuleTurn?,
    onContinue: (BattleContinuation) -> Unit,
    onLeaveBattle: () -> Unit,
    keepActionColors: Boolean = false,
    monsterLookup: BattleMonsterLookup? = null,
    settingsButton: @Composable () -> Unit = {},
    report: BattleReport? = null,
) {
    var panel by remember(page.encounterKey, page.round.current, page.round.floor) { mutableStateOf(BattlePanel.Attack) }
    var pendingOption by remember(page.turnKey) { mutableStateOf<BattleActionOption?>(null) }
    var lastPlayablePage by remember(page.encounterKey) { mutableStateOf<BattlePage?>(null) }
    if (!page.isComplete) SideEffect { lastPlayablePage = page }
    // The completion pane may remove the targets and commands. Keep the last confirmed field
    // visible and locked until the server provides the new round's roster.
    val field = if (advancing) lastPlayablePage ?: page else page
    var detail by remember(page.turnKey) { mutableStateOf<BattleDetail?>(null) }
    var enemyTarget by remember(page.encounterKey, page.round.current, page.round.floor, page.isComplete) { mutableStateOf<Int?>(null) }
    val enemyDetail = enemyTarget?.let { id -> page.enemies.firstOrNull { it.target == id } }
    var showLog by remember(page.encounterKey) { mutableStateOf(false) }
    var showEffects by remember(page.encounterKey) { mutableStateOf(false) }
    val isComplete = page.isComplete
    val attackEnabled = page.controls.any { it.mode == "attack" && it.enabled }
    val actionEnabled = !busy && !isComplete

    val chooseOption: (BattleActionOption) -> Unit = { option ->
        if (option.enabled && actionEnabled) {
            panel = BattlePanel.Attack
            if (option.targetsEnemy) {
                pendingOption = option
            } else {
                pendingOption = null
                onSubmitAction(BattleAction(option.mode, skill = option.skill))
            }
        }
    }
    val onTarget: (BattleEnemy) -> Unit = { enemy ->
        if (actionEnabled && enemy.targetable) {
            val option = pendingOption
            if (option != null) {
                onSubmitAction(BattleAction(option.mode, enemy.target, option.skill))
            } else if (panel == BattlePanel.Attack && attackEnabled) {
                onSubmitAction(BattleAction("attack", enemy.target))
            }
        }
    }

    BackHandler(enabled = !isComplete && (pendingOption != null || panel != BattlePanel.Attack)) {
        pendingOption = null
        panel = BattlePanel.Attack
    }
    val enemyScroll = key(field.encounterKey, field.round.current, field.round.floor, field.isComplete) { rememberLazyListState() }
    val finishControls: @Composable () -> Unit = {
        val continuation = page.continuation
        Row(verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { if (continuation != null) onContinue(continuation) else onLeaveBattle() },
                enabled = !busy && !advancing,
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 52.dp),
            ) {
                val label = continuation?.let { messageText(it.label) }
                    ?: stringResource(R.string.game_ui_return_to_challenge)
                Text(label)
            }
            settingsButton()
        }
    }
    if (page.isFinalResult && report != null) {
        Column(Modifier.fillMaxSize().padding(bottom = pageBottom).pageArrival(report.id)) {
            BattleReportContent(report, Modifier.fillMaxWidth().weight(1f), page.completionLines) { showLog = true }
            finishControls()
        }
        if (showLog) BattleLogSheet(page.log) { showLog = false }
        return
    }
    val playerStatus: @Composable () -> Unit = { BattlePlayerStatus(field, onOpenEffects = { showEffects = true }) }
    BattleLayout(
        player = playerStatus,
        battlefield = { modifier, stacked ->
            Column(modifier) {
                BattleHud(field, pendingOption, busy, onCancelPending = { pendingOption = null }, onOpenLog = { showLog = true })
                if (stacked) playerStatus()
                val activePanel = if (field.isComplete) BattlePanel.Attack else panel
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().pageArrival(activePanel, position = activePanel.ordinal)) {
                    val enemyColumns = when {
                        maxWidth >= 840.dp -> 3
                        maxWidth >= 600.dp || (maxWidth >= 320.dp && field.enemies.size >= 5) -> 2
                        else -> 1
                    }
                    val columnWidth = (maxWidth - 24.dp - 8.dp * (enemyColumns - 1)) / enemyColumns
                    val compactRows = field.enemies.size > 4 && (maxHeight < 560.dp || !stacked)
                    // Reserve the level, padding and overflow count before assigning any badge slots.
                    val effectLimit = ((columnWidth - 128.dp) / 25.dp).toInt().coerceIn(1, 6)
                    if (!field.isComplete && panel != BattlePanel.Attack) {
                        val choices = when (panel) {
                            BattlePanel.Skill -> field.skills
                            BattlePanel.Magic -> field.spells
                            BattlePanel.Items -> field.items
                            BattlePanel.Attack -> emptyList()
                        }
                        BattleOptionPanel(
                            title = stringResource(panel.labelRes),
                            options = choices,
                            remainingCooldowns = field.remainingCooldowns,
                            busy = busy || isComplete,
                            modifier = Modifier.fillMaxSize(),
                            onSelect = chooseOption,
                            onDismiss = { panel = BattlePanel.Attack },
                            onDetail = { option, cost -> detail = BattleDetail(option.name, option.description, cost, option) },
                        )
                    } else LazyColumn(
                        state = enemyScroll, modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = if (compactRows) 4.dp else 10.dp).withPageBottom(),
                        verticalArrangement = Arrangement.spacedBy(if (compactRows) 4.dp else 8.dp),
                    ) {
                        if (field.isComplete) {
                            item(key = "completion") {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                ) {
                                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (page.completionLines.isEmpty()) {
                                            Text(stringResource(R.string.game_ui_battle_complete), style = MaterialTheme.typography.titleMedium)
                                        } else {
                                            page.completionLines.forEachIndexed { index, line ->
                                                Text(messageText(line), style = if (index == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            items(
                                field.enemies.chunked(enemyColumns),
                                key = { row -> "enemy-row-${row.first().target}" },
                            ) { row ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    row.forEach { enemy ->
                                        BattleEnemyCard(
                                            enemy = enemy,
                                            record = monsterLookup?.records?.get(enemy.target),
                                            onClick = { onTarget(enemy) },
                                            enabled = actionEnabled && enemy.targetable && (pendingOption != null || attackEnabled),
                                            onDetail = { enemyTarget = enemy.target },
                                            showDetail = !advancing,
                                            effectLimit = effectLimit,
                                            targeting = pendingOption != null && enemy.targetable,
                                            compact = compactRows,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    repeat(enemyColumns - row.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        }
                    }
                }
            }
        },
        controls = {
            if (field.isComplete) {
                finishControls()
            } else {
                notice?.let { RuleRunNotice(it) }
                BattleControls(field, panel.takeIf { pendingOption == null }, pendingOption, busy || isComplete,
                    keepActionColors = keepActionColors,
                    settingsButton = settingsButton,
                    canBrowse = !isComplete,
                    autoAvailable = autoAvailable, running = running, canStart = canStart, onToggleAuto = onToggleAuto,
                    onPanelSelected = {
                        pendingOption = null
                        panel = it
                    },
                    onChooseOption = chooseOption, onSubmitAction = onSubmitAction)
            }
        },
    )
    if (showLog) BattleLogSheet(page.log, onDismiss = { showLog = false })
    if (showEffects) BattleEffectsDialog(page.playerEffects, onDismiss = { showEffects = false })
    enemyDetail?.let { enemy ->
        AlertDialog(
            onDismissRequest = { enemyTarget = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(enemy.name)
                    if (enemy.level.isNotBlank()) Text(
                        stringResource(R.string.game_ui_level, enemy.level),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val record = monsterLookup?.records?.get(enemy.target)
                    if (record != null) Text(stringResource(R.string.battle_monster_details,
                        namedLabel("family", record.monsterClass), namedLabel("attackType", record.attack), record.plvl))
                    else if (monsterLookup?.settled == true) Text(stringResource(R.string.battle_monster_unknown))
                    BattleEnemyMeters(enemy)
                    if (enemy.effects.isNotEmpty()) {
                        HorizontalDivider()
                        BattleEffectChips(enemy.effects) { info ->
                            enemyTarget = null
                            detail = info
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { enemyTarget = null }) { Text(stringResource(R.string.game_ui_close)) }
            },
        )
    }
    detail?.let { info ->
        AlertDialog(onDismissRequest = { detail = null }, title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                info.action?.let { BattleActionArtwork(it, Modifier.size(36.dp)) }
                Text(info.action?.displayName() ?: gameText(info.title))
            }
        },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (info.description.isNotBlank()) Text(gameText(info.description))
                if (info.meta.isNotBlank()) Text(messageText(info.meta), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } },
            confirmButton = { TextButton(onClick = { detail = null }) { Text(stringResource(R.string.game_ui_close)) } })
    }
}

/** 竖屏在战场上方显示玩家状态，横屏将其放入操作栏。
 * @param player @Composable () -> Unit 玩家状态。
 * @param battlefield @Composable (Modifier, Boolean) -> Unit 战场及是否在其上方显示玩家状态。
 * @param controls @Composable () -> Unit 战斗操作。
 * @return Unit。Callers: BattleScreen。
 */
@Composable
private fun BattleLayout(
    player: @Composable () -> Unit,
    battlefield: @Composable (Modifier, Boolean) -> Unit,
    controls: @Composable () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 540.dp && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize()) {
                battlefield(Modifier.weight(1.25f).fillMaxHeight(), false)
                Column(Modifier.weight(1f).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = pageBottom),
                    verticalArrangement = Arrangement.SpaceBetween) {
                    player()
                    controls()
                }
            }
        } else {
            val controlsMaxHeight = maxHeight * .48f
            PageWithActions(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, actions = {
                Column(Modifier.heightIn(max = controlsMaxHeight).verticalScroll(rememberScrollState())) { controls() }
            }) { battlefield(Modifier.fillMaxSize(), true) }
        }
    }
}

/** 显示 [page]（BattlePage）的轮次、回合间隔、可选目标数与装备。选择目标期间将回合间隔和取消操作收在技能提示栏内。
 * [pendingOption] 为 BattleActionOption? 待选动作，[busy] 为 Boolean 提交锁。
 * [onCancelPending] 为 () -> Unit 取消选择，[onOpenLog] 为 () -> Unit 日志入口。
 * 返回 Unit。Callers: BattleScreen。
 */
@Composable
private fun BattleHud(page: BattlePage, pendingOption: BattleActionOption?, busy: Boolean, onCancelPending: () -> Unit, onOpenLog: () -> Unit) {
    var showEquipment by remember(page.encounterKey) { mutableStateOf(false) }
    val equipment = page.currentEquipment
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val hudHeight = with(LocalDensity.current) {
        maxOf(48.dp, type.titleMedium.lineHeight.toDp() + type.labelMedium.lineHeight.toDp() + 8.dp)
    }
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow).padding(horizontal = 14.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = hudHeight), verticalAlignment = Alignment.CenterVertically) {
            val round = page.round
            val interval = stringResource(R.string.battle_turn_interval, page.turnIntervalMs?.toString() ?: "—")
            if (pendingOption != null) {
                Row(Modifier.weight(1f).background(colors.secondaryContainer, MaterialTheme.shapes.medium)
                    .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BattleActionArtwork(pendingOption, Modifier.size(30.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.game_ui_choose_target, pendingOption.displayName()),
                            style = type.labelLarge, color = colors.onSecondaryContainer,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(interval, style = type.labelMedium.copy(fontFeatureSettings = "tnum"),
                            color = colors.onSecondaryContainer)
                    }
                    androidx.compose.material3.IconButton(onClick = onCancelPending, enabled = !busy) {
                        Icon(Icons.Filled.Close, stringResource(R.string.game_ui_cancel_selection))
                    }
                }
            } else Column(Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (round.floor != null && round.current == null && round.total == null)
                        stringResource(R.string.game_ui_battle_floor, round.floor)
                    else stringResource(R.string.game_ui_battle_round, round.current?.toString() ?: "—", round.total?.toString() ?: "—"),
                        style = type.titleMedium, fontWeight = FontWeight.Bold, color = colors.primary, maxLines = 1,
                        modifier = Modifier.weight(1f, fill = false), overflow = TextOverflow.Ellipsis)
                    Text(interval, style = type.labelLarge.copy(fontFeatureSettings = "tnum"), color = colors.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(if (page.isComplete) stringResource(R.string.game_ui_enemy_count, page.enemies.size)
                    else stringResource(R.string.game_ui_enemy_targets, page.enemies.size, page.enemies.count { it.targetable }),
                    style = type.labelMedium, color = colors.onSurfaceVariant)
            }
            if (equipment != null) TextButton(onClick = { showEquipment = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(stringResource(R.string.tactic_equipment))
            }
            androidx.compose.material3.IconButton(onClick = onOpenLog) {
                Icon(Icons.Filled.History, stringResource(R.string.game_ui_battle_log))
            }
        }
    }
    if (showEquipment && equipment != null) AlertDialog(onDismissRequest = { showEquipment = false },
        title = { Text(stringResource(R.string.tactic_equipment)) }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val build = BattleEquipment.builds.indexOf(page.battleBuild)
                if (build >= 0) Text(stringArrayResource(R.array.tactic_builds)[build + 1], style = MaterialTheme.typography.titleSmall)
                listOf("Main Hand" to equipment.main, "Off Hand" to equipment.off).forEach { (label, hand) ->
                    Text(gameText(label), style = MaterialTheme.typography.labelMedium)
                    when {
                        hand == null -> Text("—")
                        hand.empty -> Text(stringResource(R.string.tactic_empty_hand))
                        else -> EquipmentNameText(hand.name)
                    }
                }
                for (school in BattleEquipment.schools) equipment.bonuses[school]?.let { value ->
                    Text(gameText(school) + "  " + value + "%")
                }
            }
        }, confirmButton = { TextButton(onClick = { showEquipment = false }) { Text(stringResource(R.string.game_ui_close)) } })
}

/** 展示 [page]（BattlePage）中的生命、魔力、灵力、斗气、状态和经验进度。
 * [onOpenEffects] 为 () -> Unit 状态详情入口。返回 Unit。Callers: BattleScreen。
 */
@Composable
private fun BattlePlayerStatus(page: BattlePage, onOpenEffects: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow).padding(horizontal = 14.dp)) {
        if (page.playerVitals.isNotEmpty()) BoxWithConstraints(Modifier.fillMaxWidth()) {
            val count = page.playerVitals.size
            val available = (maxWidth - 12.dp * (count - 1)) / count
            val inline = page.enemies.size >= 5 && available >= 72.dp * LocalDensity.current.fontScale
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                page.playerVitals.forEach { vital -> BattleVitalCell(vital, inline, Modifier.weight(1f)) }
            }
        }
        val effects = page.playerEffects
        val label = stringResource(R.string.game_ui_player_effect_count, effects.size)
        Row(Modifier.fillMaxWidth().height(48.dp).clip(MaterialTheme.shapes.small)
            .clickable(enabled = effects.isNotEmpty(), role = Role.Button, onClick = onOpenEffects)
            .semantics { contentDescription = label }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(label, Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (effects.isNotEmpty()) BoxWithConstraints(Modifier.weight(1f)) {
                val slots = ((maxWidth.value + 4) / 34).toInt().coerceAtLeast(1)
                BattleEffectStrip(effects, limit = if (slots >= effects.size) slots else (slots - 1).coerceAtLeast(1))
            }
        }
    }
    val expLabel = stringResource(R.string.game_ui_exp)
    BattleMeter((page.experienceBarWidth / 1234f).coerceIn(0f, 1f), colors.primary,
        Modifier.fillMaxWidth().height(2.dp).semantics { contentDescription = expLabel })
}

@Composable
private fun BattleEffectsDialog(effects: List<BattleEffect>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game_ui_player_effect_count, effects.size)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(effects) { effect ->
                    val info = effect.detail()
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            BattleEffectBadge(effect)
                            Text(gameText(info.title), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            if (info.meta.isNotBlank()) Text(messageText(info.meta), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        }
                        if (info.description.isNotBlank()) Text(gameText(info.description), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.game_ui_close)) } },
    )
}

/** 在固定轨道内直接绘制进度，数值变化不改变子布局宽度。
 * @param value Float 已测比例。@param color Color 填充色。@param modifier Modifier 尺寸与语义。
 * @return Unit。Callers: BattlePlayerStatus、BattleVitalCell、BattleEnemyBar。
 */
@Composable
private fun BattleMeter(value: Float, color: Color, modifier: Modifier) {
    Spacer(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f) }.drawBehind {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(color.copy(alpha = .16f), cornerRadius = radius)
        val width = size.width * value
        if (width > 0f) {
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            drawRoundRect(color, Offset(left, 0f), Size(width, size.height), radius)
        }
    })
}

/** 为玩家与怪物的同类资源选择统一且适应明暗主题的颜色。
 * @param label Int? 资源标签标识，未知资源使用主题色。
 * @return Color 进度色。Callers: BattleVitalCell、BattleEnemyBar。
 */
@Composable
private fun battleResourceColor(label: Int?): Color {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .5f
    return when (label) {
        R.string.game_ui_hp -> if (dark) Color(0xff68d6a1) else Color(0xff178055)
        R.string.game_ui_mp -> if (dark) Color(0xff8abaff) else Color(0xff2866bf)
        R.string.game_ui_sp -> if (dark) Color(0xffff959e) else Color(0xffbf3c53)
        R.string.game_ui_overcharge -> if (dark) Color(0xffffc165) else Color(0xffab6200)
        else -> MaterialTheme.colorScheme.primary
    }
}

/** 显示 [vital]（BattleVital）的数值和已测进度。[inline] 为 Boolean，决定标签与数值是否并排。
 * [modifier] 为 Modifier 等宽约束。返回 Unit。Callers: BattlePlayerStatus。
 */
@Composable
private fun BattleVitalCell(vital: BattleVital, inline: Boolean, modifier: Modifier) {
    val label = when (vital.name) {
        "Health" -> R.string.game_ui_hp
        "Mana" -> R.string.game_ui_mp
        "Spirit" -> R.string.game_ui_sp
        "Overcharge" -> R.string.game_ui_overcharge
        else -> null
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val name = label?.let { stringResource(it) } ?: gameText(vital.name)
        val colors = MaterialTheme.colorScheme
        val type = MaterialTheme.typography
        if (!inline) Text(name, color = colors.onSurfaceVariant, style = type.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (inline) Text(name, modifier = Modifier.weight(1f, fill = false), color = colors.onSurfaceVariant,
                style = type.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(vital.value, Modifier.weight(1f), style = if (inline) type.titleMedium else type.titleLarge,
                textAlign = if (inline) TextAlign.End else TextAlign.Start, fontWeight = FontWeight.SemiBold, maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = if (inline) 17.sp else 21.sp, stepSize = 1.sp))
        }
        if (vital.measured) BattleMeter(vital.fraction, battleResourceColor(label), Modifier.fillMaxWidth().height(6.dp))
        else Spacer(Modifier.height(6.dp))
    }
}

/** 保留网页标记的色相，按明暗主题调整描边和编号底色的明度。
 * @param rgb Int 网页边框的 24 位 RGB 值。@param dark Boolean 是否使用深色背景。
 * @return Color 与卡片和编号文字形成对比的颜色。
 * Callers: BattleEnemyCard、ThemeColorTest.enemyOutlinesAndSlotNumbersStayDistinctAcrossThemes、
 * BattleProgramScreenTest.manualSpellTargetsTheChosenEnemyAndResetsOnANewTurn。
 */
internal fun battleEnemyAccent(rgb: Int, dark: Boolean): Color =
    Hct.fromInt(0xff000000.toInt() or rgb).withTone(if (dark) 64.0 else 44.0).toColor()

/** 显示等宽敌人条目，用边框和编号标记怪物，用准星提示可选目标。
 * @param enemy BattleEnemy 当前目标。@param record MonsterRecord? 已知资料。
 * @param enabled Boolean 允许提交。@param onClick () -> Unit 提交目标。@param onDetail () -> Unit 打开资料。
 * @param showDetail Boolean 允许查看。@param effectLimit Int 状态上限。@param targeting Boolean 技能选中提示。
 * @param compact Boolean 密集阵容下缩小留白。@param modifier Modifier 布局约束。
 * @return Unit。Callers: BattleScreen。
 */
@Composable
private fun BattleEnemyCard(
    enemy: BattleEnemy, record: MonsterRecord?, enabled: Boolean, onClick: () -> Unit, onDetail: () -> Unit,
    showDetail: Boolean, effectLimit: Int, targeting: Boolean, compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val active = enemy.targetable
    val dark = colors.surface.luminance() < .5f
    val accent = if (active) enemy.borderRgb?.let { rgb ->
        remember(rgb, dark) { battleEnemyAccent(rgb, dark) }
    } else null
    val background = when {
        accent != null -> lerp(colors.surfaceContainer, accent, .08f)
        active -> colors.surfaceContainer
        else -> colors.surfaceContainerLow
    }
    Surface(modifier, shape = MaterialTheme.shapes.large, color = background,
        border = accent?.let { BorderStroke(1.5.dp, it) }) {
        Box(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(start = 10.dp, end = 10.dp, top = if (compact) 4.dp else 7.dp, bottom = if (compact) 3.dp else 7.dp),
                verticalArrangement = Arrangement.spacedBy(if (compact) 0.dp else 3.dp)) {
                Row(Modifier.fillMaxWidth().padding(end = 34.dp).heightIn(min = 20.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (targeting) Icon(Icons.Filled.MyLocation, null, Modifier.size(16.dp), tint = colors.primary)
                    Box(Modifier.background(accent ?: colors.surfaceContainerHighest, MaterialTheme.shapes.extraSmall)
                        .widthIn(min = 18.dp).heightIn(min = if (compact) 16.dp else 18.dp).padding(horizontal = 2.dp),
                        contentAlignment = Alignment.Center) {
                        Text(enemy.target.toString(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                            color = if (accent == null) colors.onSurfaceVariant else if (dark) Color.Black else Color.White, maxLines = 1)
                    }
                    val nameHeight = with(LocalDensity.current) { (if (compact) 18.sp else 20.sp).toDp() }
                    Text(enemy.name, modifier = Modifier.height(nameHeight),
                        style = if (compact) MaterialTheme.typography.labelLarge.copy(lineHeight = 16.sp) else MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 14.sp, stepSize = 1.sp),
                        color = if (active) colors.onSurface else colors.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().padding(end = 34.dp).height(22.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val summary = when {
                        record != null -> stringResource(R.string.battle_monster_summary,
                            namedLabel("family", record.monsterClass), namedLabel("attackType", record.attack), record.plvl)
                        enemy.level.isNotBlank() -> stringResource(R.string.game_ui_level, enemy.level)
                        else -> ""
                    }
                    Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (enemy.effects.isNotEmpty()) BattleEffectStrip(enemy.effects, limit = effectLimit, compact = true)
                }
                BattleEnemyMeters(enemy, compact)
            }
            androidx.compose.material3.IconButton(onClick = onDetail, enabled = showDetail,
                modifier = Modifier.align(Alignment.TopEnd).size(48.dp)) {
                Icon(Icons.Filled.Info, stringResource(R.string.game_ui_named_details, enemy.name),
                    modifier = Modifier.size(18.dp), tint = colors.onSurfaceVariant)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BattleLogSheet(log: List<String>, onDismiss: () -> Unit) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    PageBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(.75f)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.game_ui_battle_log), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                androidx.compose.material3.IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, stringResource(R.string.game_ui_close))
                }
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp).withPageBottom(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (log.isEmpty()) {
                    item { Text(stringResource(R.string.game_ui_battle_log_empty), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                } else {
                    itemsIndexed(log) { _, line -> Text(battleLogText(line), style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

/** 排列快捷栏、架势、操作分类和自动执行入口。
 * @param page BattlePage 当前战场。@param panel BattlePanel? 当前分类。@param pendingOption BattleActionOption? 待选目标的动作。
 * @param busy Boolean 禁用提交。@param settingsButton 可组合的设置入口。@param keepActionColors Boolean 短请求保持颜色。
 * @param canBrowse Boolean 能否切换分类。@param autoAvailable Boolean 有自动配置。@param running Boolean 正在自动执行。
 * @param canStart Boolean 允许启动。@param onToggleAuto () -> Unit 启停自动执行。
 * @param onPanelSelected (BattlePanel) -> Unit 选择分类。@param onChooseOption (BattleActionOption) -> Unit 选择快捷动作。
 * @param onSubmitAction (BattleAction) -> Unit 提交架势。@return Unit。Callers: BattleScreen。
 */
@Composable
private fun BattleControls(
    page: BattlePage,
    panel: BattlePanel?,
    pendingOption: BattleActionOption?,
    busy: Boolean,
    settingsButton: @Composable () -> Unit,
    keepActionColors: Boolean,
    canBrowse: Boolean,
    autoAvailable: Boolean,
    running: Boolean,
    canStart: Boolean,
    onToggleAuto: () -> Unit,
    onPanelSelected: (BattlePanel) -> Unit,
    onChooseOption: (BattleActionOption) -> Unit,
    onSubmitAction: (BattleAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val commands = page.controls.filter { it.mode == "spirit" || it.mode == "defend" || it.mode == "focus" }
    Surface(color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (page.quickActions.isNotEmpty()) {
                val shortcutWidth = 60.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                LazyRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(page.quickActions, key = { "quick-${it.id}" }) { option ->
                        val remaining = page.remainingCooldowns[option.name]?.takeUnless { option.enabled }
                        val chosen = pendingOption?.id == option.id
                        val name = option.displayName()
                        val label = if (remaining == null) name else name + " · " + pluralStringResource(R.plurals.game_ui_cd_left, remaining, remaining)
                        Column(Modifier.width(shortcutWidth).clip(MaterialTheme.shapes.medium)
                            .background(if (chosen) colors.secondaryContainer else Color.Transparent)
                            .clickable(enabled = !busy && option.enabled, role = Role.Button) { onChooseOption(option) }
                            .clearAndSetSemantics { selected = chosen; contentDescription = label }.padding(vertical = 2.dp)
                            .alpha(if (option.enabled && (!busy || keepActionColors)) 1f else .56f),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(contentAlignment = Alignment.Center) {
                                BattleActionArtwork(option, Modifier.size(32.dp))
                                if (remaining != null) Text(remaining.toString(), Modifier.background(Color.Black.copy(alpha = .85f), CircleShape)
                                    .padding(horizontal = 5.dp), color = Color.White, style = MaterialTheme.typography.labelMedium)
                            }
                            Text(name, style = MaterialTheme.typography.labelMedium, letterSpacing = 0.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 12.sp, stepSize = 1.sp))
                        }
                    }
                }
            }
            if (commands.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    commands.forEach { control ->
                        val label = when (control.mode) {
                            "spirit" -> R.string.game_ui_spirit_stance
                            "defend" -> R.string.game_ui_defend
                            else -> R.string.game_ui_focus
                        }
                        val tonal = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (control.selected) colors.secondaryContainer else colors.surfaceContainerHigh,
                            contentColor = if (control.selected) colors.onSecondaryContainer else colors.onSurface)
                        FilledTonalButton(onClick = { onSubmitAction(BattleAction(control.mode)) }, enabled = !busy && control.enabled,
                            colors = if (keepActionColors && control.enabled) tonal.copy(disabledContentColor = tonal.contentColor,
                                disabledContainerColor = tonal.containerColor) else tonal,
                            contentPadding = PaddingValues(horizontal = 4.dp),
                            modifier = Modifier.weight(if (control.mode == "spirit") 1.3f else 1f).heightIn(min = 48.dp)) {
                            if (control.selected) Icon(Icons.Filled.Check, null, Modifier.size(16.dp))
                            Text(stringResource(label), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 14.sp, stepSize = 1.sp))
                        }
                    }
                    settingsButton()
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                BattlePanel.entries.forEach { item ->
                    val control = page.controls.firstOrNull { it.mode == item.control }
                    if (control != null) Surface(
                        selected = panel == item, onClick = { onPanelSelected(item) }, enabled = canBrowse && control.enabled,
                        modifier = Modifier.weight(1f).heightIn(min = 56.dp), shape = MaterialTheme.shapes.large,
                        color = if (panel == item) colors.secondaryContainer else Color.Transparent,
                        contentColor = if (panel == item) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    ) {
                        Column(Modifier.padding(horizontal = 2.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                            Icon(item.icon, null, modifier = Modifier.size(21.dp))
                            Text(stringResource(item.labelRes), style = MaterialTheme.typography.labelMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (autoAvailable) BattleAutoButton(running, canStart, onToggleAuto, keepActionColors, Modifier.weight(1.12f))
                if (commands.isEmpty()) settingsButton()
            }
        }
    }
}

/** 显示自动执行开关。[running]、[canStart]、[keepColors] 是 Boolean 执行、可启动及保持颜色标记。
 * [onToggleAuto] 为 () -> Unit 启停回调，[modifier] 是 Modifier 布局约束。返回 Unit。Callers: BattleControls。
 */
@Composable
private fun BattleAutoButton(running: Boolean, canStart: Boolean, onToggleAuto: () -> Unit, keepColors: Boolean, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val visible = running || canStart || keepColors
    Surface(onClick = onToggleAuto, enabled = running || canStart, modifier = modifier.heightIn(min = 56.dp),
        color = when { running -> colors.errorContainer; visible -> colors.primary; else -> colors.surfaceContainerHighest },
        contentColor = when { running -> colors.onErrorContainer; visible -> colors.onPrimary; else -> colors.onSurfaceVariant },
        shape = MaterialTheme.shapes.large) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
            Icon(if (running) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, Modifier.size(22.dp))
            Text(stringResource(if (running) R.string.block_pause else R.string.block_auto_run),
                style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/** 显示 [title]（String）下的 [options]（List<BattleActionOption>）及 [remainingCooldowns]（Map<String, Int>）。
 * [busy] 是 Boolean 提交锁，[modifier] 是 Modifier 容器，[onSelect] 为 (BattleActionOption) -> Unit 选择动作，
 * [onDismiss] 为 () -> Unit 关闭面板，[onDetail] 为 (BattleActionOption, String) -> Unit 打开说明。返回 Unit。Callers: BattleScreen。
 */
@Composable
private fun BattleOptionPanel(
    title: String,
    options: List<BattleActionOption>,
    remainingCooldowns: Map<String, Int>,
    busy: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (BattleActionOption) -> Unit,
    onDismiss: () -> Unit,
    onDetail: (BattleActionOption, String) -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            androidx.compose.material3.IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, stringResource(R.string.game_ui_close))
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = key(title) { rememberLazyListState() },
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp).withPageBottom(),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (options.isEmpty()) item {
                Text(stringResource(R.string.game_ui_no_actions), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            options.groupBy { it.group }.forEach { (group, entries) ->
                if (group.isNotBlank() && group != "Items") item(key = "group-$group") {
                    Text(battleActionGroupText(group), Modifier.padding(start = 4.dp, top = 4.dp), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
                items(entries, key = { "option-${it.id}" }) { option ->
                    val detailCost = option.costText(includeCooldown = true)
                    BattleOptionRow(option, busy, remainingCooldowns[option.name]?.takeUnless { option.enabled },
                        onSelect = { onSelect(option) }, onDetail = { onDetail(option, detailCost) })
                }
            }
        }
    }
}

@Composable
private fun battleActionGroupText(group: String): String = when (group) {
    "Innate" -> stringResource(R.string.game_ui_action_group_innate)
    "Weapon" -> stringResource(R.string.game_ui_action_group_weapon)
    "Damage" -> stringResource(R.string.game_ui_action_group_damage)
    "Deprecating" -> stringResource(R.string.game_ui_action_group_deprecating)
    "Curative" -> stringResource(R.string.game_ui_action_group_curative)
    "Supportive" -> stringResource(R.string.game_ui_action_group_supportive)
    else -> gameText(group)
}

/** 按固定顺序显示怪物的生命、魔力和灵力，保留未返回的资源位置。
 * @param enemy BattleEnemy 当前怪物快照。@param compact Boolean 密集阵容下缩小行距。
 * @return Unit。Callers: BattleScreen、BattleEnemyCard。
 */
@Composable
private fun BattleEnemyMeters(enemy: BattleEnemy, compact: Boolean = false) {
    val style = MaterialTheme.typography.labelSmall.copy(lineHeight = if (compact) 12.sp else 15.sp,
        letterSpacing = 0.sp, fontFeatureSettings = "tnum")
    Column(Modifier.fillMaxWidth()) {
        BattleEnemyBar(R.string.game_ui_hp, enemy.healthFraction.takeIf { enemy.healthMeasured }, style)
        BattleEnemyBar(R.string.game_ui_mp, enemy.magicFraction, style)
        BattleEnemyBar(R.string.game_ui_sp, enemy.spiritFraction, style)
    }
}

/** 左侧资源标签和右侧百分比等宽对齐。未测数据仅显示中性轨道和破折号。
 * @param label Int 资源标签标识。@param value Float? 已测比例，缺失时为 null。
 * @param style TextStyle 统一的标签与数值样式。@return Unit。Callers: BattleEnemyMeters。
 */
@Composable
private fun BattleEnemyBar(label: Int, value: Float?, style: androidx.compose.ui.text.TextStyle) {
    val colors = MaterialTheme.colorScheme
    val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.4f)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(label), Modifier.width(25.dp * scale), style = style, color = colors.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        val track = Modifier.weight(1f).height(if (label == R.string.game_ui_hp) 6.dp else 4.dp)
        if (value != null) BattleMeter(value, battleResourceColor(label), track)
        else Spacer(track.background(colors.outlineVariant.copy(alpha = .45f), CircleShape))
        Text(if (value == null) "—" else stringResource(R.string.game_ui_percent, (value * 100).toInt()),
            Modifier.width(34.dp * scale), style = style, textAlign = TextAlign.End, maxLines = 1,
            color = if (value == null) colors.onSurfaceVariant else colors.onSurface)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun BattleEffectChips(effects: List<com.mitahv.mobile.model.BattleEffect>, onDetail: (BattleDetail) -> Unit) {
    if (effects.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        effects.forEach { effect ->
            val detail = effect.detail()
            androidx.compose.material3.AssistChip(onClick = { onDetail(detail) },
                leadingIcon = { BattleEffectBadge(effect) }, label = {
                Text(gameText(effect.name))
            }, modifier = Modifier.heightIn(min = 48.dp))
        }
    }
}

/** 显示 [option]（BattleActionOption）的原图、名称和消耗。[busy] 是 Boolean 提交锁，[remaining] 为 Int? 剩余冷却。
 * [onSelect]、[onDetail] 为 () -> Unit 选择与查看回调。返回 Unit。Callers: BattleOptionPanel。
 */
@Composable
private fun BattleOptionRow(option: BattleActionOption, busy: Boolean, remaining: Int?, onSelect: () -> Unit, onDetail: () -> Unit) {
    val displayName = option.displayName()
    val cost = option.costText()
    val cooldown = remaining?.let { pluralStringResource(R.plurals.game_ui_cd_left, it, it) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier.weight(1f).clickable(enabled = !busy && option.enabled, role = Role.Button, onClick = onSelect)
                    .heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BattleActionArtwork(option, Modifier.size(36.dp).alpha(if (option.enabled) 1f else .55f))
                Column(Modifier.weight(1f)) {
                    Text(displayName, style = MaterialTheme.typography.titleSmall,
                        color = if (option.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (cost.isNotEmpty()) Text(cost, style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (cooldown != null) {
                    Text(cooldown, Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
                        .padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (option.description.isNotBlank() || option.costText(true).isNotBlank()) {
                androidx.compose.material3.IconButton(onClick = onDetail) {
                    Icon(Icons.Filled.Info, stringResource(R.string.game_ui_named_details, displayName),
                        Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun BattleActionOption.displayName(): String = gameActionText(name)

@Composable
private fun BattleActionOption.costText(includeCooldown: Boolean = false): String = listOfNotNull(
    manaCost?.takeIf { it > 0 }?.let { stringResource(R.string.game_ui_mp_cost, it) },
    chargeCost?.takeIf { it > 0 }?.let { stringResource(R.string.game_ui_charge_cost, it) },
    if (includeCooldown) cooldown?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.game_ui_cooldown_turns, it, it) } else null,
).joinToString(" · ")

private data class BattleDetail(val title: String, val description: String, val meta: String, val action: BattleActionOption? = null)

@Composable
private fun com.mitahv.mobile.model.BattleEffect.detail() = BattleDetail(name, description, when (duration) {
    "autocast" -> stringResource(R.string.game_ui_autocast_duration)
    "permanent" -> stringResource(R.string.game_ui_permanent_duration)
    "decaying" -> stringResource(R.string.game_ui_decaying_duration)
    else -> duration.toIntOrNull()?.let { pluralStringResource(R.plurals.game_ui_effect_duration, it, it) } ?: duration
})

private enum class BattlePanel(val labelRes: Int, val icon: ImageVector, val control: String) {
    Attack(R.string.game_ui_attack, Icons.Filled.SportsMartialArts, "attack"),
    Skill(R.string.game_ui_skills, Icons.Filled.Bolt, "skill"),
    Magic(R.string.game_ui_magic, Icons.Filled.AutoFixHigh, "skill"),
    Items(R.string.game_ui_items, Icons.Filled.Inventory2, "items"),
}
