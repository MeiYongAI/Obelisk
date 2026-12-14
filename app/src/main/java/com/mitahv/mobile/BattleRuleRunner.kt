package com.mitahv.mobile

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.withContext

internal data class BattleSessionState(
    val request: RequestState,
    val loading: Boolean = false,
    val nativeBusy: Boolean = false,
    val error: String? = null,
    val needsRefresh: Boolean = false,
    val monsterRecords: Map<Int, MonsterRecord>? = null,
) {
    val page: BattlePage? get() = when (request) {
        is RequestState.BattleReady -> request.page
        is RequestState.BattleBusy -> request.page
        else -> null
    }
    val ready get() = !loading && !nativeBusy && error == null && !needsRefresh && request is RequestState.BattleReady
}

internal class RuleRunner {
    var running by mutableStateOf(false); private set
    var notice by mutableStateOf<RuleTurn?>(null); private set
    private var submitted: Any? = null
    private var stoppedTurn by mutableStateOf<Any?>(null)
    private var encounterKey: Any? = null
    private var round: Int? = null
    private var floor: Int? = null
    private var awaitingAnswer = false
    private var answerSubmitted = false
    var generation by mutableLongStateOf(0L); private set
    var intervalRunKey by mutableStateOf(Any()); private set

    /** Starts rule execution for the supplied battle round.
     *
     * @param page Latest playable page whose encounter and round the runner owns.
     * @return Unit. Resets the stop notice and advances the rule generation and assigns a unique identity for interval samples.
     * Callers: BattleSessionScreen, RunBattleTurns, and synchronizeSession.
     */
    fun start(page: BattlePage) {
        encounterKey = page.encounterKey
        round = page.round.current
        floor = page.round.floor
        generation++
        intervalRunKey = Any()
        notice = null
        stoppedTurn = null
        awaitingAnswer = false
        answerSubmitted = false
        running = true
    }

    /** Checks whether the page belongs to the encounter round selected at start.
     *
     * @param page Battle page to compare with the runner's selected encounter.
     * @return Boolean indicating whether the runner still owns this round.
     * Callers: BattleRuleRunner.kt:RuleRunner.synchronizeSession.
     */
    fun ownsRound(page: BattlePage) =
        page.encounterKey === encounterKey && page.round.current == round && page.round.floor == floor

    /** Checks whether the runner is waiting for the supplied turn to change.
     *
     * @param page Current battle page to compare with the stopped turn.
     * @return Boolean indicating that this turn already produced a stop decision.
     * Callers: BattleRuleRunner.kt:RunBattleTurns and BattleScreens.kt:BattleSessionScreen.
     */
    fun waitingOn(page: BattlePage) = running && stoppedTurn === page.turnKey

    /** Pauses rule execution and clears the per-turn stop marker. No parameters.
     *
     * @return Unit.
     * Callers: RuleRunner.accept, RuleRunner.synchronizeSession, RunBattleTurns and BattleSessionScreen.
     */
    fun pause() {
        running = false
        stoppedTurn = null
        awaitingAnswer = false
        answerSubmitted = false
    }

    /** Records the user's submission so only an answered challenge can resume an armed run. No parameters.
     *
     * @return Unit.
     * Callers: BattleSessionScreen's verification submit callback.
     */
    fun markAnswerSubmitted() {
        if (running && awaitingAnswer) answerSubmitted = true
    }

    /** Binds an armed strategy to acknowledged turn, round and manual challenge transitions.
     *
     * @param session BattleSessionState representing the latest server response.
     * @param overlayEnabled Boolean indicating that the user enabled the floating battle service.
     * @return Unit. Completing or changing rounds always disarms the strategy.
     * Callers: RunBattleTurns.
     */
    fun synchronizeSession(session: BattleSessionState, overlayEnabled: Boolean) {
        if (!running) return
        val page = session.page
        when {
            session.error != null || session.needsRefresh -> pause()
            session.request is RequestState.RiddleReady && overlayEnabled -> awaitingAnswer = true
            page == null || page.isComplete -> pause()
            !session.ready -> Unit
            awaitingAnswer -> {
                // A full page after a riddle can have a new encounter key. Resume only a confirmed round.
                val sameNumberedRound = (round != null || floor != null) &&
                    page.round.current == round && page.round.floor == floor
                if (answerSubmitted && (ownsRound(page) || sameNumberedRound)) start(page) else pause()
            }
            !ownsRound(page) -> pause()
        }
    }
    /** Applies a rule decision once for its turn and submits legal actions.
     *
     * @param key Identity key for the evaluated battle turn.
     * @param result Rule engine decision for that turn.
     * @param submit Callback that sends a selected action to the game.
     * @return Unit. Updates runner state or invokes submit for a new action.
     * Callers: BattleRuleRunner.kt:RunBattleTurns.
     */
    fun accept(key: Any, result: RuleTurn, submit: (BattleAction) -> Unit) {
        if (!running) return
        if (submitted === key) { pause(); return }
        when (result) {
            is RuleTurn.Submit -> {
                stoppedTurn = null
                notice = null
                submitted = key
                submit(result.action)
            }
            is RuleTurn.Stop -> {
                stoppedTurn = key
                notice = result
            }
            else -> { notice = result; pause() }
        }
    }
}

/** Drives a rule runner while its battle session is ready.
 *
 * Background execution is allowed only while the floating battle service is enabled.
 * The service keeps this process active while the activity is not resumed.
 *
 * @param runner RuleRunner that owns the current battle turn.
 * @param rules Compiled battle rules, or null when automatic execution is unavailable.
 * @param session Latest battle session state provider.
 * @param submit Callback that submits an action for the evaluated page.
 * @param autoNextRound Whether the user enabled automatic round transitions.
 * @param onContinue Requests the next round from the confirmed completion page.
 * @return Unit. Collects battle updates and submits matching rule actions.
 * Callers: BattleScreens.kt:BattleSessionScreen.
 */
@Composable
internal fun RunBattleTurns(runner: RuleRunner, rules: BattleProgram?,
    session: () -> BattleSessionState, submit: (BattlePage, BattleAction) -> Unit,
    autoNextRound: Boolean, onContinue: (BattleContinuation) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val memory = remember(runner, rules) { mutableMapOf<String, TacticMemory>() }
    val latestSubmit by rememberUpdatedState(submit)
    val latestSession by rememberUpdatedState(session)
    val latestContinue by rememberUpdatedState(onContinue)
    val overlay = FloatingBattleController
    DisposableEffect(runner, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && !overlay.state.value.enabled) runner.pause()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            runner.pause()
            overlay.publishBattleState(false, false, false)
        }
    }
    LaunchedEffect(runner, lifecycle, rules, autoNextRound) {
        // These collectors read the live session even when the stopped Activity renders no HUD frames.
        withContext(Dispatchers.Main.immediate) {
            var overlayWasEnabled = overlay.state.value.enabled
            var continuedTurn: Any? = null
            val commands = overlay.state.distinctUntilChangedBy { Triple(it.enabled, it.pendingAutoStart, it.pendingAutoPause) }
            val turns = snapshotFlow { latestSession() to runner.generation.takeIf { runner.running } }
            combine(commands, lifecycle.currentStateFlow, turns) { _, _, _ -> Unit }.collectLatest {
                val command = overlay.state.value
                val enabled = command.enabled
                val state = latestSession()
                val page = state.page
                val visibility = lifecycle.currentState
                val foreground = visibility.isAtLeast(Lifecycle.State.RESUMED)
                val allowed = foreground || enabled && visibility.isAtLeast(Lifecycle.State.CREATED)
                val canStart = allowed && rules != null && state.ready && page?.isComplete == false
                val round = page?.let(::ControlRound) ?: command.round.takeIf { state.request is RequestState.RiddleReady }
                val generation = runner.generation
                if (!allowed || overlayWasEnabled && !enabled) runner.pause()
                overlayWasEnabled = enabled
                if (command.pendingAutoPause && overlay.consumePendingAutoPause()) runner.pause()
                if (command.pendingAutoStart && overlay.consumePendingAutoStart() && enabled && canStart &&
                    command.round == round && !runner.running) {
                    runner.start(requireNotNull(page))
                }
                runner.synchronizeSession(state, enabled)
                overlay.publishBattleState(runner.running, true, state.request is RequestState.RiddleReady,
                    canStart && !runner.running, round, page?.isFinalResult == true, page)
                if (page == null || !state.ready || !allowed) return@collectLatest
                if (page.isComplete) {
                    val next = page.continuation
                    if (autoNextRound && next?.isNextRound == true && continuedTurn !== page.turnKey) {
                        continuedTurn = page.turnKey
                        latestContinue(next)
                    }
                    return@collectLatest
                }
                if (!runner.running || runner.generation != generation || runner.waitingOn(page) || rules == null) {
                    return@collectLatest
                }
                if (rules.readsMonsterData && state.monsterRecords == null) return@collectLatest
                val decision = if (rules.usesRuleFrames) {
                    withContext(Dispatchers.Default) { rules.next(page, memory, state.monsterRecords.orEmpty()) }
                } else rules.next(page)
                val current = latestSession()
                val controls = overlay.state.value
                val latestAllowed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || controls.enabled
                if (current.ready && current.page?.turnKey === page.turnKey && runner.generation == generation &&
                    runner.running && !controls.pendingAutoPause && (!enabled || controls.enabled) && latestAllowed) {
                    runner.accept(page.turnKey, decision) { latestSubmit(page, it) }
                }
            }
        }
    }
}

@Composable
internal fun RuleRunNotice(result: RuleTurn) {
    val message = when (result) {
        RuleTurn.NoAction -> stringResource(R.string.block_no_action)
        is RuleTurn.Stop -> listOf(stringResource(R.string.block_halt, result.number), result.message).filter(String::isNotBlank).joinToString("\n")
        is RuleTurn.Submit -> return
    }
    Text(message, Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.bodyMedium)
}
