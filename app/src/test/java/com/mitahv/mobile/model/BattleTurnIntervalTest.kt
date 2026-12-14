package com.mitahv.mobile.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BattleTurnIntervalTest {
    /** Confirms intervals use the same uninterrupted manual or automatic submission sequence.
     * @return Unit. Callers: JUnit test runner.
     */
    @Test fun recordsOnlyConsecutiveConfirmedTurnsInOneRunAndRound() {
        val encounter = Any()
        val automaticRun = Any()
        val first = page(encounter, 1)
        val afterFirst = page(encounter, 1).also { it.recordConfirmedTurn(first, 1_000L, automaticRun) }
        assertNull(afterFirst.turnIntervalMs)

        val afterSecond = page(encounter, 1).also { it.recordConfirmedTurn(afterFirst, 1_264L, automaticRun) }
        assertEquals(264L, afterSecond.turnIntervalMs)

        val restartedRun = Any()
        val afterRestart = page(encounter, 1).also { it.recordConfirmedTurn(afterSecond, 2_000L, restartedRun) }
        assertNull(afterRestart.turnIntervalMs)
        val afterRestartSecond = page(encounter, 1).also {
            it.recordConfirmedTurn(afterRestart, 2_075L, restartedRun)
        }
        assertEquals(75L, afterRestartSecond.turnIntervalMs)

        val nextRound = page(encounter, 2).also { it.recordConfirmedTurn(afterRestartSecond, 3_000L, restartedRun) }
        assertNull(nextRound.turnIntervalMs)

        val encounterChange = page(Any(), 1).also { it.recordConfirmedTurn(afterRestartSecond, 3_100L, restartedRun) }
        assertNull(encounterChange.turnIntervalMs)

        val manualFirst = page(encounter, 1).also { it.recordConfirmedTurn(first, 4_000L, null) }
        val manualSecond = page(encounter, 1).also { it.recordConfirmedTurn(manualFirst, 4_510L, null) }
        assertEquals(510L, manualSecond.turnIntervalMs)
    }

    /** Creates a minimal game-page snapshot for timing tests.
     * @param encounter Any identity shared across one encounter.
     * @param round Int combat round for the new page.
     * @return BattlePage with the requested identity and round.
     * Callers: recordsOnlyConsecutiveConfirmedTurnsInOneRunAndRound.
     */
    private fun page(encounter: Any, round: Int) = BattlePage(
        token = "token", playerVitals = emptyList(), enemies = emptyList(), quickActions = emptyList(),
        skills = emptyList(), spells = emptyList(), items = emptyList(), log = emptyList(), completion = "",
        experienceBarWidth = 0f, encounterKey = encounter, round = BattleRoundFacts(current = round, floor = 1),
    )
}
