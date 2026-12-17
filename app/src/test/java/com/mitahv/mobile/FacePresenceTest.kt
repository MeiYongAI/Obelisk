package com.mitahv.mobile

import com.mitahv.mobile.model.*
import org.junit.Assert.*
import org.junit.Test

class FacePresenceTest {
    private val first = BattlePage("fixture", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
        emptyList(), emptyList(), "", 0f, round = BattleRoundFacts(current = 1, total = 3))
    private val completed = first.copy(turnKey = Any(), isComplete = true, completionControl = BattleContinuation("Next round"))
    private val second = first.copy(turnKey = Any(), round = BattleRoundFacts(current = 2, total = 3))
    private val ready = BattleSessionState(RequestState.BattleReady(second))

    /** Simulates a confirmed round transition from the active strategy.
     * @param enabled Whether face presence was enabled. @return Disarmed runner. Callers: transition tests below.
     */
    private fun transitioned(enabled: Boolean = true) = RuleRunner().apply {
        start(first)
        synchronizeSession(BattleSessionState(RequestState.BattleReady(completed)), false, enabled)
        synchronizeSession(BattleSessionState(RequestState.BattleBusy(completed)), false, enabled)
        synchronizeSession(ready, false, enabled)
    }

    /** Checks the opt-in boundary and one-shot restart. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun onlyConfirmedSuccessorStartsOnce() {
        val disabled = transitioned(false)
        disabled.confirmPresence(ready, second.turnKey)
        assertFalse(disabled.running)
        val runner = transitioned()
        assertFalse(runner.running)
        assertSame(second, runner.presenceTarget(ready))
        runner.confirmPresence(ready, second.turnKey)
        assertTrue(runner.running)
        val generation = runner.generation
        runner.confirmPresence(ready, second.turnKey)
        assertEquals(generation, runner.generation)
    }

    /** Rejects manual combat and cancelled or interrupted sessions. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun cancellationAndManualRoundsDoNotResume() {
        val manual = RuleRunner()
        manual.synchronizeSession(BattleSessionState(RequestState.BattleReady(completed)), false, true)
        assertNull(manual.presenceTarget(ready))
        for (runner in listOf(transitioned().apply { pause() }, transitioned().apply { cancelPresence() },
            transitioned().apply { synchronizeSession(ready, false, false) },
            transitioned().apply { synchronizeSession(ready.copy(error = "network"), false, true) },
            transitioned().apply { synchronizeSession(BattleSessionState(RequestState.Loading), false, true) })) {
            runner.confirmPresence(ready, second.turnKey)
            assertFalse(runner.running)
        }
    }

    /** Rejects a late camera event even if the requested turn was once valid. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun staleCameraResultsNeverSubmit() {
        for (page in listOf(second.copy(turnKey = Any()), second.copy(encounterKey = Any()),
            second.copy(round = BattleRoundFacts(current = 3)), second.copy(isComplete = true))) {
            val runner = transitioned()
            runner.confirmPresence(BattleSessionState(RequestState.BattleReady(page)), second.turnKey)
            assertFalse(runner.running)
        }
    }

    /** Checks missing, disabled and tracking-only capabilities. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun unsupportedDevicesNeverEnableDetection() {
        assertNull(faceMode(null, 1))
        assertNull(faceMode(intArrayOf(0), 10))
        assertNull(faceMode(intArrayOf(1), 0))
        assertNull(faceMode(intArrayOf(2), null))
        assertEquals(1, faceMode(intArrayOf(0, 2, 1), 10))
        assertEquals(2, faceMode(intArrayOf(0, 2), 3))
    }

    /** A first playable turn requires neither a prior run nor a hold timer. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun firstValidResultStartsOnceOnEntry() {
        val entry = BattleSessionState(RequestState.BattleReady(first))
        val runner = RuleRunner()
        runner.synchronizeSession(entry.copy(loading = true), false, true)
        assertNull(runner.presenceTarget(entry))
        runner.synchronizeSession(entry, false, false) // Resumed but not focused yet.
        assertNull(runner.presenceTarget(entry))
        runner.synchronizeSession(entry, false, true)
        assertSame(first, runner.presenceTarget(entry))
        assertFalse(runner.running)
        assertTrue(hasConfidentFace(50))
        runner.confirmPresence(entry, first.turnKey)
        assertTrue(runner.running)
        runner.confirmPresence(entry, first.turnKey)
        assertEquals(1L, runner.generation)
        val turn = BattleSessionState(RequestState.BattleReady(first.copy(turnKey = Any())))
        runner.synchronizeSession(turn, false, true)
        assertTrue(runner.running)
        assertNull(runner.presenceTarget(turn))
        runner.synchronizeSession(BattleSessionState(RequestState.BattleReady(completed)), false, true)
        runner.synchronizeSession(ready, false, true)
        runner.confirmPresence(ready, first.turnKey)
        assertFalse(runner.running)
        assertSame(second, runner.presenceTarget(ready))
        runner.confirmPresence(ready, second.turnKey)
        assertEquals(2L, runner.generation)
    }

    /** No confidence or an invalid result never authorizes automatic input. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun missingAndUncertainFacesDoNotStart() {
        for (score in listOf(null, 0, 49, 101)) assertFalse(hasConfidentFace(score))
        assertTrue(hasConfidentFace(100))
    }

    /** Recreating battle controls must respect the previous stop. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun entryDoesNotRepeatAfterCancelOrPause() {
        val entry = BattleSessionState(RequestState.BattleReady(first))
        for (startFirst in listOf(false, true)) {
            val consumed = androidx.compose.runtime.mutableStateOf(false)
            val runner = RuleRunner(consumed)
            runner.synchronizeSession(entry, false, true)
            if (startFirst) {
                runner.confirmPresence(entry, first.turnKey)
                runner.pause()
            } else runner.cancelPresence()
            for (current in listOf(runner, RuleRunner(consumed))) {
                current.synchronizeSession(entry, false, true)
                current.confirmPresence(entry, first.turnKey)
                assertFalse(current.running)
                current.synchronizeSession(ready, false, true)
                assertNull(current.presenceTarget(ready))
            }
        }
    }

    /** Confirmations for an older encounter cannot affect a new one. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun newBattleIgnoresPreviousCameraResult() {
        val fresh = first.copy(encounterKey = Any(), turnKey = Any())
        val entry = BattleSessionState(RequestState.BattleReady(fresh))
        val runner = RuleRunner()
        runner.synchronizeSession(entry, false, true)
        runner.confirmPresence(entry, first.turnKey)
        assertFalse(runner.running)
        assertSame(fresh, runner.presenceTarget(entry))
        runner.confirmPresence(entry, fresh.turnKey)
        assertTrue(runner.running)
    }
}
