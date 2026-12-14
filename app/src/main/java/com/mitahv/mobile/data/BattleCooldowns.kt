package com.mitahv.mobile.data

import com.mitahv.mobile.model.BattleActionOption

/** Each .tls separator (or one action-response textlog) delimits one action, not one log line. */
internal object BattleCooldowns {
    private val cast = Regex("""You (?:cast|use) (.+?)\.?""")
    private val zeroTurnItems = Move.Item.choices.toSet()
    private val attack = Regex("""^(?:You (?:hit|crit|glance|miss|strike)\b|Arcane Blow\b|.+ (?:dodges|parries|evades) your attack\b|You gain the effect (?:Defending|Focusing)\b)""")

    /** Advances cooldowns once per confirmed turn and looks up only observed casts or items.
     * @param previous Map<String, Int> of remaining turns by action name.
     * @param oldestFirst List<String> of messages in server execution order.
     * @param options List<BattleActionOption> groups in lookup priority order.
     * @return Map<String, Int> of remaining cooldowns for the next turn.
     * Callers: BattlePageParser.parseBattle and BattlePageParser.parseActionResponse.
     */
    fun observe(previous: Map<String, Int>, oldestFirst: List<String>, vararg options: List<BattleActionOption>): Map<String, Int> {
        val used = oldestFirst.firstNotNullOfOrNull { cast.matchEntire(it)?.groupValues?.get(1) }
            ?: "Scan".takeIf { oldestFirst.any { line -> line.startsWith("Scanning ") } }
        val remaining = when {
            oldestFirst.any { it.startsWith("Initializing ") } -> mutableMapOf()
            used in zeroTurnItems -> previous.toMutableMap()
            used != null || oldestFirst.any(attack::containsMatchIn) ->
                previous.filterValues { it > 1 }.mapValues { it.value - 1 }.toMutableMap()
            else -> mutableMapOf() // The duration of this action could not be verified.
        }
        for (line in oldestFirst) {
            if (line.startsWith("Cooldown expired for ")) remaining.remove(line.removePrefix("Cooldown expired for ").removeSuffix("."))
        }
        if (used != null) {
            val option = options.firstNotNullOfOrNull { group ->
                group.firstOrNull { it.name == used && (it.mode == "items" || (it.cooldown ?: 0) > 0) }
            }
            val base = if (option?.mode == "items") 40 else option?.cooldown
            if (base != null) remaining[used] = base
        }
        return remaining
    }
}
