package com.mitahv.mobile

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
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

/** Owns one battle's automatic actions. The entry flag survives returning from battle settings. */
internal class RuleRunner(private val faceEntryConsumed: MutableState<Boolean> = mutableStateOf(false)) {
    // A completed page reserves its direct successor; a playable page pins one camera check to one turn.
    private var presencePage by mutableStateOf<BattlePage?>(null)

    /** Discards the check and prevents another entry attempt in this battle. No parameters.
     * @return Unit. Callers: start, pause, synchronizeSession, RunBattleTurns, BattleSessionScreen, ObserveFacePresence.
     */
    fun cancelPresence() {
        faceEntryConsumed.value = true
        presencePage = null
    }

    /** Revalidates the exact playable turn selected for a one-shot check.
     * @param state Current battle snapshot. @return BattlePage? eligible for face confirmation.
     * Callers: synchronizeSession, BattleSessionScreen, ObserveFacePresence, confirmPresence.
     */
    fun presenceTarget(state: BattleSessionState): BattlePage? {
        val target = presencePage ?: return null
        val page = state.page ?: return null
        return page.takeIf { !running && state.ready && !target.isComplete && !page.isComplete &&
            page.encounterKey === target.encounterKey && page.turnKey === target.turnKey &&
            page.round.current == target.round.current && page.round.floor == target.round.floor }
    }

    /** Starts once for a fresh confirmation, ignoring callbacks from superseded checks.
     * @param state Latest battle snapshot. @param turn Identity observed when the camera opened.
     * @return Unit. Callers: ObserveFacePresence and FacePresenceTest.
     */
    fun confirmPresence(state: BattleSessionState, turn: Any) {
        if (presencePage?.turnKey !== turn) return
        val page = presenceTarget(state)
        if (page != null) start(page) else cancelPresence()
    }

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
     * Callers: BattleSessionScreen, RunBattleTurns, synchronizeSession and confirmPresence.
     */
    fun start(page: BattlePage) {
        cancelPresence()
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
        cancelPresence()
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
     * @param facePresenceEnabled Whether face confirmation is currently authorized.
     * @return Unit. Completing a round disarms the strategy until explicitly confirmed.
     * Callers: RunBattleTurns.
     */
    fun synchronizeSession(session: BattleSessionState, overlayEnabled: Boolean, facePresenceEnabled: Boolean = false) {
        val page = session.page
        if (!running) {
            val target = presencePage
            when {
                session.error != null || session.needsRefresh || session.request is RequestState.RiddleReady -> cancelPresence()
                target == null -> {
                    if (faceEntryConsumed.value || page == null) return
                    if (page.isComplete || session.request is RequestState.BattleBusy) cancelPresence()
                    else if (session.ready && facePresenceEnabled) {
                        faceEntryConsumed.value = true
                        presencePage = page
                    }
                }
                !facePresenceEnabled || page == null || page.encounterKey !== target.encounterKey -> cancelPresence()
                !target.isComplete -> if (presenceTarget(session) == null) cancelPresence()
                page.turnKey === target.turnKey && page.isComplete -> Unit // Still loading the next round.
                session.ready && !page.isComplete && page.turnKey !== target.turnKey &&
                    (target.round.current == null || page.round.current == target.round.current + 1) -> presencePage = page
                else -> cancelPresence()
            }
            return
        }
        when {
            session.error != null || session.needsRefresh -> pause()
            session.request is RequestState.RiddleReady && overlayEnabled -> awaitingAnswer = true
            page != null && page.isComplete && facePresenceEnabled && session.ready && !awaitingAnswer &&
                page.continuation?.isNextRound == true && ownsRound(page) -> {
                pause()
                presencePage = page
            }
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
 * @param facePresenceEnabled Whether a face may start the entry round and subsequent rounds.
 * @param autoNextRound Whether the user enabled automatic round transitions.
 * @param onContinue Requests the next round from the confirmed completion page.
 * @return Unit. Collects battle updates and submits matching rule actions.
 * Callers: BattleScreens.kt:BattleSessionScreen.
 */
@Composable
internal fun RunBattleTurns(runner: RuleRunner, rules: BattleProgram?,
    session: () -> BattleSessionState, submit: (BattlePage, BattleAction) -> Unit,
    autoNextRound: Boolean, onContinue: (BattleContinuation) -> Unit, facePresenceEnabled: Boolean = false) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val memory = remember(runner, rules) { mutableMapOf<String, TacticMemory>() }
    val latestSubmit by rememberUpdatedState(submit)
    val latestSession by rememberUpdatedState(session)
    val latestContinue by rememberUpdatedState(onContinue)
    val window = LocalWindowInfo.current
    val overlay = FloatingBattleController
    if (facePresenceEnabled && rules != null) ObserveFacePresence(runner, session)
    DisposableEffect(runner, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                val controls = overlay.state.value
                if (!controls.enabled) runner.pause() else if (!controls.cameraReady) runner.cancelPresence()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            runner.pause()
            overlay.publishBattleState(false, false, false)
        }
    }
    LaunchedEffect(runner, lifecycle, rules, autoNextRound, facePresenceEnabled, window) {
        // These collectors read the live session even when the stopped Activity renders no HUD frames.
        withContext(Dispatchers.Main.immediate) {
            var overlayWasEnabled = overlay.state.value.enabled
            var continuedTurn: Any? = null
            val commands = overlay.state.distinctUntilChangedBy {
                (it.enabled to it.cameraReady) to (it.pendingAutoStart to it.pendingAutoPause)
            }
            val turns = snapshotFlow {
                // RESUMED can precede first window focus. Do not spend the entry check before the camera is usable.
                Triple(latestSession(), runner.generation.takeIf { runner.running },
                    facePresenceEnabled && !runner.running && window.isWindowFocused)
            }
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
                if ((!allowed && runner.running) || (overlayWasEnabled && !enabled)) runner.pause()
                overlayWasEnabled = enabled
                if (command.pendingAutoPause && overlay.consumePendingAutoPause()) runner.pause()
                if (command.pendingAutoStart && overlay.consumePendingAutoStart() && enabled && canStart &&
                    command.round == round && !runner.running) {
                    runner.start(requireNotNull(page))
                }
                val cameraAllowed = foreground && window.isWindowFocused || enabled && command.cameraReady
                runner.synchronizeSession(state, enabled, facePresenceEnabled && allowed && cameraAllowed && rules != null)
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
