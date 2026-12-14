package com.mitahv.mobile.model

/** Server log facts for this round. A mid-round login does not imply zero previous casts. */
data class BattleRoundFacts(
    val current: Int? = null, val total: Int? = null, val floor: Int? = null,
    val sawStart: Boolean = false, val casts: Map<String, Int> = emptyMap(), val maxHealth: Map<Int, Int> = emptyMap(),
    val history: List<String> = emptyList(),
    val priorRoundCasts: Map<String, Int> = emptyMap(),
    val priorRoundsKnown: Boolean = false,
    val monsterIdsByTarget: Map<Int, Long> = emptyMap(),
    val monsterNamesByTarget: Map<Int, String> = emptyMap(),
) {
    fun totalCasts(name: String): Int = (priorRoundCasts[name] ?: 0) + (casts[name] ?: 0)

    fun after(previous: BattleRoundFacts) = copy(
        priorRoundCasts = (previous.priorRoundCasts.keys + previous.casts.keys).associateWith(previous::totalCasts),
        priorRoundsKnown = sawStart && previous.sawStart && (previous.priorRoundsKnown || previous.current == 1),
    )

    /**
     * Collects round, spawn and action facts from a single group of server messages.
     * @param newestFirst [List] of messages for one action, newest first.
     * @return Updated [BattleRoundFacts] for the current round.
     * Callers: BattlePageParser.kt:parseBattle, parseActionResponse.
     */
    fun observe(newestFirst: List<String>): BattleRoundFacts {
        if (newestFirst.isEmpty()) return this
        var facts = this
        val oldestFirst = newestFirst.asReversed()
        for (line in oldestFirst) {
            if (line.startsWith("Initializing ")) {
                val round = roundPattern.find(line)
                // Random encounters have a single round and their start line can omit the counter.
                val singleRound = if (line.startsWith("Initializing random encounter", ignoreCase = true)) 1 else null
                facts = BattleRoundFacts(round?.groupValues?.get(1)?.toIntOrNull() ?: singleRound,
                    round?.groupValues?.get(2)?.toIntOrNull() ?: singleRound,
                    floorPattern.find(line)?.groupValues?.get(1)?.toIntOrNull(), sawStart = true)
            }
            val spawn = spawnPattern.matchEntire(line)
            if (spawn != null) spawn.groupValues[4].toIntOrNull()?.let { hp ->
                val id = spawn.groupValues[2].toLongOrNull()?.takeIf { it > 0 }
                val slot = spawn.groupValues[1][0] - 'A'
                facts = facts.copy(maxHealth = facts.maxHealth + (slot to hp),
                    monsterNamesByTarget = facts.monsterNamesByTarget + ((slot + 1) to spawn.groupValues[3]),
                    monsterIdsByTarget = if (id == null) facts.monsterIdsByTarget - (slot + 1) else facts.monsterIdsByTarget + ((slot + 1) to id))
            }
        }
        val name = actionName(oldestFirst) ?: return facts
        val counts = facts.casts.toMutableMap()
        counts[name] = (counts[name] ?: 0) + 1
        if ("You gain the effect Cloak of the Fallen." in oldestFirst)
            counts["Cloak of the Fallen"] = (counts["Cloak of the Fallen"] ?: 0) + 1
        return facts.copy(casts = counts, history = listOf(name) + facts.history)
    }
    companion object {
        /** Identifies the player action in a single turn, excluding spawn messages.
         * @param oldestFirst List<String> containing chronological log lines.
         * @return String? canonical action name, or null for initialization. Callers: observe, BattleTotals.record.
         */
        internal fun actionName(oldestFirst: List<String>): String? {
            if (oldestFirst.any { it.startsWith("Initializing ") || it.startsWith("Spawned Monster ") }) return null
            // The first line after the separator identifies the player's action. Spirit exhaustion and
            // target effect messages can precede it, and Scan uses a separate formatted log entry.
            val first = oldestFirst.firstOrNull { it != "Spirit Stance Exhausted" && " gains the effect " !in it } ?: return null
            return when {
                first.startsWith("Scanning ") -> "Scan"
                first.contains("Spirit Stance Engaged") || first.contains("Spirit Stance Disengaged") -> "Spirit"
                first.contains("Defending.") -> "Defend"
                first.contains("Focusing.") -> "Focus"
                else -> castPattern.matchEntire(first)?.groupValues?.get(1) ?: "Attack"
            }
        }

        private val roundPattern = Regex("""Round (\d+)\s*/\s*(\d+)""")
        private val floorPattern = Regex("""Floor (\d+)""")
        private val spawnPattern = Regex("""Spawned Monster ([A-J]): MID=(\d+) \((.+)\) LV=\d+ HP=(\d+)""")
        private val castPattern = Regex("""You (?:cast|use) ([\w -]+)\.?""")
    }
}
