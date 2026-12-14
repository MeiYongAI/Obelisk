package com.mitahv.mobile.data

import com.mitahv.mobile.model.BattleEnemy
import com.mitahv.mobile.model.BattlePage

internal data class TacticValue(val scope: String, val name: String, val expr: TacticExpr)
internal data class TacticRow(val condition: TacticExpr, val move: Move, val name: String,
    val filter: TacticExpr?, val rank: List<TacticExpr>, val message: String)

/** Evaluates shared observations before testing the ordered action blocks. */
internal class RuleEvaluator(val values: List<TacticValue>, val guards: List<TacticExpr>) {
    /** Evaluates shared observations and guards once for [page] using [memory] and [metadata].
     * Returns the eligible frame. Callers: BattleProgram.next.
     */
    fun prepare(page: BattlePage, memory: TacticMemory, metadata: Map<Int, MonsterRecord>): TacticFrame? {
        val frame = TacticFrame(page, metadata, memory.begin(page), memory.history)
        for (value in values) frame.define(value)
        if (guards.any { frame.read(it, null)?.let { n -> n != 0.0 } != true }) return null
        memory.finish(frame.saved)
        return frame
    }

    /** Selects a legal action for [row] in [frame] on [page]. [number] identifies a manual handoff.
     * Returns null on fallthrough. Callers: BattleProgram.next.
     */
    fun select(row: TacticRow, frame: TacticFrame, page: BattlePage, number: Int): RuleTurn? {
        if (frame.read(row.condition, null)?.let { it != 0.0 } != true) return null
        if (row.move == Move.Wait) return RuleTurn.Stop(number, row.message)
        val action = page.actionFor(row.move, row.name) ?: return null
        if (!action.targetsEnemy) return RuleTurn.Submit(action.at(0))
        var best: BattleEnemy? = null
        var bestScores: List<Double> = emptyList()
        for (enemy in frame.living) {
            if (row.filter != null && frame.read(row.filter, enemy)?.let { it != 0.0 } != true) continue
            val scores = row.rank.mapNotNull { frame.read(it, enemy) }
            if (scores.size != row.rank.size) continue
            val difference = scores.indices.firstOrNull { scores[it] != bestScores.getOrNull(it) }
            if (best == null || difference != null && scores[difference] > bestScores[difference]) {
                best = enemy
                bestScores = scores
            }
        }
        if (best != null) return RuleTurn.Submit(action.at(best.target))
        return null
    }
}

internal data class TacticCell(val scope: String, val name: String, val target: Int?)

/** Observations advance once per acknowledged turn. A new encounter clears all cells. */
internal class TacticMemory {
    private var encounter: Any? = null
    private var round: Pair<Int?, Int?>? = null
    private var turn: Any? = null
    private var previous = emptyMap<TacticCell, Double>()
    private var current = emptyMap<TacticCell, Double>()
    val history = mutableMapOf<TacticCell, List<Double>>()

    /** Opens the snapshot preceding [page]. Returns previous encounter or round values. Callers: RuleEvaluator.prepare. */
    fun begin(page: BattlePage): Map<TacticCell, Double> {
        val wave = page.round.current to page.round.floor
        if (turn !== page.turnKey) {
            if (encounter !== page.encounterKey) history.clear()
            else {
                for ((cell, value) in current) history[cell] = (history[cell].orEmpty().takeLast(23) + value)
                if (round != wave) history.keys.removeAll { it.scope != "fight" }
            }
            previous = when {
                encounter !== page.encounterKey -> emptyMap()
                round != wave -> current.filterKeys { it.scope == "fight" }
                else -> current
            }
            encounter = page.encounterKey
            round = wave
            turn = page.turnKey
            current = emptyMap()
        }
        return previous
    }

    /** Records computed [cells] for the next observed turn. Returns Unit. Callers: RuleEvaluator.prepare. */
    fun finish(cells: Map<TacticCell, Double>) { current = cells }
}
