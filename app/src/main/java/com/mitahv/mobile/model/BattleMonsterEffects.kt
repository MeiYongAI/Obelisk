package com.mitahv.mobile.model

private val elementalEffects = setOf("Searing Skin", "Freezing Limbs", "Turbulent Air", "Deep Burns", "Breached Defense", "Blunted Attack")

/** Tracks hidden effects by server target while all six status slots are occupied.
 * @param previous Map of server target IDs to effects from the same round.
 * @param enemies List of current BattleEnemy readings.
 * @param additions List of combat log lines in newest-first order.
 * @return Map of current target IDs to tracked effects. Callers: BattlePageParser.parseBattle,
 * BattlePageParser.parseActionResponse, BattleMonsterFactsTest, BattleProgramTest.
 */
internal fun monsterEffectHistory(previous: Map<Int, List<BattleEffect>>, enemies: List<BattleEnemy>,
                                 additions: List<String>): Map<Int, List<BattleEffect>> {
    if (previous.isEmpty() && enemies.none { it.targetable && it.effects.size >= 5 }) return emptyMap()
    val next = mutableMapOf<Int, List<BattleEffect>>()
    for (enemy in enemies) {
        if (!enemy.targetable || enemy.effects.size < 5) continue
        val visible = enemy.effects.associateBy { it.name.substringBefore(" (x") }
        when (visible.size) {
            5 -> next[enemy.target] = visible.values.toList()
            6 -> {
                val saved = previous[enemy.target].orEmpty().associateBy { it.name.substringBefore(" (x") }.toMutableMap()
                val delta = visible.maxOf { (key, effect) ->
                    val before = saved[key]?.duration?.toIntOrNull()
                    val now = effect.duration.toIntOrNull()
                    if (before == null || now == null) 0 else (before - now).coerceAtLeast(0)
                }
                saved.putAll(visible)
                val gained = "${enemy.name} gains the effect "
                val expired = " on ${enemy.name} has expired."
                val worn = " on ${enemy.name} has worn off."
                // A name-only log entry cannot be assigned to one of several identical monsters.
                val uniqueName = enemies.none { it.target != enemy.target && it.name == enemy.name }
                for (line in if (uniqueName) additions.asReversed() else emptyList()) {
                    val remove = when {
                        line.startsWith(gained) && line.endsWith('.') -> {
                            val name = line.removePrefix(gained).dropLast(1)
                            val key = name.substringBefore(" (x")
                            if (key !in visible) saved[key] = BattleEffect(name, "", "-", unknownStack = key == name)
                            null
                        }
                        line.startsWith("The effect ") && line.endsWith(expired) -> line.removePrefix("The effect ").removeSuffix(expired)
                        line.startsWith("The effect ") && line.endsWith(worn) -> line.removePrefix("The effect ").removeSuffix(worn)
                        line == "${enemy.name} has been roused from its sleep." -> "Asleep"
                        line == "${enemy.name} got knocked out of confuse." -> "Confused"
                        else -> null
                    }
                    val key = remove?.substringBefore(" (x")
                    if (key != null && key !in visible) saved.remove(key)
                }
                val elements = visible.keys.count(elementalEffects::contains)
                for (key in saved.keys - visible.keys) {
                    val effect = saved.getValue(key)
                    val remaining = effect.duration.toIntOrNull()?.minus(delta)
                    if (key == "Coalesced Mana" || key in elementalEffects && elements < 3 ||
                        remaining != null && remaining < 0) {
                        saved.remove(key)
                    } else if (delta > 0 && remaining != null) {
                        saved[key] = effect.copy(duration = remaining.toString())
                    }
                }
                next[enemy.target] = saved.values.toList()
            }
        }
    }
    return next
}
