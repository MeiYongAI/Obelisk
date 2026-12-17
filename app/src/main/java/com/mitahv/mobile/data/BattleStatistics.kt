package com.mitahv.mobile.data

import com.mitahv.mobile.model.BattlePage
import com.mitahv.mobile.model.BattleRoundFacts
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.HvWorld
import java.util.UUID

internal enum class BattleOutcome { Victory, Defeat, Escape, Complete }

/** A single encounter. Only finished reports are published to the history. */
internal data class BattleReport(
    val id: String = UUID.randomUUID().toString(),
    val started: Long,
    val finished: Long? = null,
    val scene: BattleScene?,
    val difficulty: String?,
    val round: Int?,
    val totalRounds: Int?,
    val floor: Int?,
    val partial: Boolean,
    val outcome: BattleOutcome = BattleOutcome.Complete,
    val totals: BattleTotals = BattleTotals(),
    val staminaHundredths: Int? = null,
)

/** 按已进入的轮数计算精力，使用百分之一点为单位，避免跨过 60 点时出现浮点误差。
 * @param scene 战斗模式。@param world 战斗所在世界。@param rounds 当前轮数。@param opening 开战精力，单位为百分之一点。
 * @return 预计消耗的百分之一点数，缺少计费依据时为 null。Callers: BattleProgress.accept、BattleJournalTest。
 */
internal fun staminaCost(scene: BattleScene?, world: HvWorld, rounds: Int?, opening: Int?): Int? {
    if (scene == BattleScene.Encounter || scene == BattleScene.Colosseum) return 0
    if (scene == null || scene == BattleScene.General || rounds == null || rounds <= 0 || opening == null) return null
    val entry = if (scene == BattleScene.Battle1000) 100 else 0
    val multiplier = if (world == HvWorld.Isekai) 2 else 1
    val great = ((opening - entry - 6000) / (3 * multiplier)).coerceIn(0, rounds)
    return entry + (2 * rounds + great) * multiplier
}

/** Mutable only during collection. The journal seals these counters at the final result. */
internal class BattleTotals {
    var experience = 0L
    var credits = 0L
    var turns = 0L
    var kills = 0L
    var physical = 0L
    var magical = 0L
    var bonus = 0L
    var incomingPhysical = 0L
    var incomingMagical = 0L
    var absorbed = 0L
    var crits = 0L
    var hits = 0L
    val actions = linkedMapOf<String, Long>()
    val loot = linkedMapOf<String, Long>()
    val consumed = linkedMapOf<String, Long>()
    val proficiency = linkedMapOf<String, Double>()
    val dealt get() = physical + magical + bonus
    val taken get() = incomingPhysical + incomingMagical
    val actionCount get() = actions.values.sum()
    val hasRewards get() = loot.isNotEmpty() || consumed.isNotEmpty() || proficiency.isNotEmpty()

    /** Adds one confirmed chronological group. Item use can be a zero-turn action.
     * @param lines List<String> from one server log group. @param countAction Boolean indicating a complete action boundary.
     * @return Unit. Callers: BattleProgress.accept, BattleJournalTest.
     */
    fun record(lines: List<String>, countAction: Boolean) {
        val action = if (countAction) BattleRoundFacts.actionName(lines) else null
        val spell = lines.any { it.startsWith("You cast ") }
        if (action != null) {
            actions.add(action)
            val instant = lines.any { it.startsWith("You use ") } && instantItem.containsMatchIn(action)
            if (!instant) turns++ else if (!action.endsWith(" Gem")) consumed.add(action)
        }
        for ((index, line) in lines.withIndex()) {
            if (line.endsWith(" has been defeated.") && !line.startsWith("You ")) kills++
            if (line.startsWith("You gain ", true)) {
                gain.find(line)?.let { gain ->
                    val amount = gain.groupValues[1].amount()
                    if (gain.groupValues[2].equals("EXP", true)) experience += amount else credits += amount
                }
                proficiencyGain.find(line)?.let { match ->
                    val name = match.groupValues[2]
                    proficiency[name] = proficiency.getOrDefault(name, 0.0) + match.groupValues[1].toDouble()
                }
            }
            val converted = lines.getOrNull(index + 1)?.startsWith("A traveling salesmoogle ") == true
            if ('[' in line && !converted) battleDrops(line).forEach { stack ->
                val item = stack.name
                val count = stack.quantity?.amount() ?: 1L
                val money = creditDrop.matchEntire(item)
                if (money != null) credits += money.groupValues[1].amount()
                else if (!item.endsWith(" Gem")) loot.add(item, count)
            }
            if ("absorbs " in line) shield.find(line)?.let { absorbed += it.groupValues[1].amount() }
            if ("damage" !in line) continue
            val value = damage.find(line)?.groupValues?.get(1)?.amount() ?: continue
            when {
                incoming.containsMatchIn(line) -> if (" casts " in line) incomingMagical += value else incomingPhysical += value
                direct.containsMatchIn(line) -> {
                    if (spell) magical += value else physical += value
                    if (critical.containsMatchIn(line)) crits++
                    hits++
                }
                extra.containsMatchIn(line) -> bonus += value
            }
        }
    }

    /** Increments a named counter.
     * @param name String server label. @param count Long number of units.
     * @return Unit. Callers: BattleTotals.record, BattleTotals.include.
     */
    private fun MutableMap<String, Long>.add(name: String, count: Long = 1L) {
        this[name] = getOrDefault(name, 0L) + count
    }

    /** Accumulates one saved result into a fresh set of filter totals.
     * @param other BattleTotals of a finished encounter.
     * @return Unit. Callers: BattleHistoryContent, BattleJournalTest.
     */
    fun include(other: BattleTotals) {
        experience += other.experience
        credits += other.credits
        turns += other.turns
        kills += other.kills
        physical += other.physical
        magical += other.magical
        bonus += other.bonus
        incomingPhysical += other.incomingPhysical
        incomingMagical += other.incomingMagical
        absorbed += other.absorbed
        hits += other.hits
        crits += other.crits
        other.actions.forEach { (name, n) -> actions.add(name, n) }
        other.loot.forEach { (name, n) -> loot.add(name, n) }
        other.consumed.forEach { (name, n) -> consumed.add(name, n) }
        other.proficiency.forEach { (name, n) -> proficiency[name] = proficiency.getOrDefault(name, 0.0) + n }
    }

    companion object {
        private val instantItem = Regex("""\b(?:Gem|Draught|Potion|Elixir|Drink|Candy|Infusion|Scroll|Vase|Bubble)\b""")
        private val gain = Regex("""^You gain (\d[\d,]*) (EXP|Credits?)\b""", RegexOption.IGNORE_CASE)
        private val proficiencyGain = Regex("""(\d+(?:\.\d+)?) points? of (.+?) proficiency""")
        private val creditDrop = Regex("""(\d[\d,]*) Credits?""")
        private val damage = Regex("""(\d[\d,]*) (?:additional )?(?:points of )?(?:\w+ )?damage\b""")
        private val incoming = Regex("""\b(?:(?:glances|hits|crits) you|which (?:glances|hits|crits)|[Yy]ou (?:take|suffer))\b""")
        private val direct = Regex("""^(?:You|Your offhand attack|Arcane Blow) (?:\d+x-)?(?:glance|hit|crit)|\b(?:glanced|hit|crit|eviscerated) for """)
        private val critical = Regex("""\bcrits?\b""")
        private val extra = Regex("""Strike hits |explodes for |^Your |^You counter| for \d[\d,]* (?:damage|points of )""")
        private val shield = Regex("""absorbs (\d[\d,]*)""")

        /** Converts a matched game number to an integer.
         * @receiver String digits with optional grouping commas.
         * @return Long amount. Callers: BattleTotals.record.
         */
        private fun String.amount() = replace(",", "").toLong()
    }
}

/** Current confirmed report and the visible log window, without request tokens or HTML. */
internal class BattleProgress(private val openingStamina: Int? = null) {
    var report: BattleReport? = null
        private set
    var previousLog = emptyList<String>()
        private set
    private var waitingForRound = false
    @Transient private var lastTurn: Any? = null

    /** Applies one accepted response. A full reload can replay some or all of the previous window.
     * @param page BattlePage confirmed by the request owner. @param full Boolean distinguishing HTML from action deltas.
     * @param now Long epoch milliseconds at confirmation.
     * @param onLines 可选日志接收器，仅接收已确认且去重后的原文，按时间正序。
     * @return BattleReport? newly completed report, exactly once. Callers: BattleJournal.accept, BattleJournalTest.
     */
    fun accept(page: BattlePage, full: Boolean, now: Long, onLines: ((String, List<String>) -> Unit)? = null): BattleReport? {
        val before = report
        if (page.turnKey === lastTurn || before?.finished != null) return null
        lastTurn = page.turnKey
        val round = page.round
        val next = waitingForRound && !page.isComplete || (round.current != null && before?.round != null && round.current > before.round)
        val turns = page.logTurns
        // A full page can still contain the preceding round. Only count the unseen tail.
        val fresh = if (full) page.log.asReversed() else emptyList()
        val overlap = if (full && before != null) {
            (minOf(previousLog.size, fresh.size) downTo 1).firstOrNull { count ->
                previousLog.subList(0, count).asReversed() == fresh.subList(0, count)
            } ?: 0
        } else 0
        val partial = if (before == null) !round.sawStart || (round.current ?: 1) > 1 || page.isComplete || turns.size > 1
            else before.partial || (full && !next && previousLog.isNotEmpty() && fresh.isNotEmpty() && overlap == 0) ||
                (next && !round.sawStart) || (round.current != null && before.round != null && round.current > before.round + 1)
        val totals = before?.totals ?: BattleTotals()
        val base = before ?: BattleReport(started = now, scene = page.scene, difficulty = page.difficulty,
            round = round.current, totalRounds = round.total, floor = round.floor, partial = partial, totals = totals)
        var skip = overlap
        for ((index, turn) in turns.withIndex()) {
            if (skip < turn.size) {
                val complete = skip == 0 && (!full || index > 0 || round.sawStart || fresh.size < BattlePageParser.LOG_WINDOW)
                val unseen = if (skip == 0) turn else turn.drop(skip)
                totals.record(unseen, complete)
                onLines?.invoke(base.id, unseen)
            }
            skip = (skip - turn.size).coerceAtLeast(0)
        }
        if (page.log.isNotEmpty() || next) previousLog = page.log
        waitingForRound = page.continuation?.isNextRound == true
        val result = base.copy(scene = page.scene ?: base.scene, difficulty = page.difficulty ?: base.difficulty,
            round = round.current ?: base.round, totalRounds = round.total ?: base.totalRounds, floor = round.floor ?: base.floor,
            partial = partial, finished = now.takeIf { page.isFinalResult },
            outcome = if (page.isFinalResult) outcome(page) else BattleOutcome.Complete)
        report = if (page.isFinalResult) result.copy(staminaHundredths =
            staminaCost(result.scene, page.world, result.round, openingStamina)) else result
        return report?.takeIf { it.finished != null }
    }

    /** Resolves the final outcome from the official completion text and last messages.
     * @param page BattlePage with a final result.
     * @return BattleOutcome, leaving unrecognized results neutral. Callers: BattleProgress.accept.
     */
    private fun outcome(page: BattlePage): BattleOutcome {
        val text = (page.completion + " " + page.log.take(4).joinToString(" ")).lowercase()
        return when {
            "you have been defeated" in text || "被击败" in text || "被擊敗" in text -> BattleOutcome.Defeat
            "run away" in text || "you have escaped" in text || "逃跑" in text -> BattleOutcome.Escape
            "victorious" in text || "胜利" in text || "勝利" in text -> BattleOutcome.Victory
            else -> BattleOutcome.Complete
        }
    }
}
