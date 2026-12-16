package com.mitahv.mobile.data

import com.mitahv.mobile.model.BattleActionOption

/** Each server separator delimits an action, not an individual log line. */
internal object BattleCooldowns {
    private val cast = Regex("""You (?:cast|use) (.+?)\.?""")
    private val zeroTurnItems = Move.Item.choices.toSet()
    private val attack = Regex("""^(?:You (?:hit|crit|glance|miss|strike)\b|Arcane Blow\b|.+ (?:dodges|parries|evades) your attack\b|You gain the effect (?:Defending|Focusing)\b)""")

    /** 按服务器日志分组更新冷却，初始化、生成怪物和冷却结束通知本身不消耗回合。
     * @param previous Map<String, Int> 本场战斗已知的剩余回合数，新战斗传空表。
     * @param turns List<List<String>> 按执行顺序排列的日志组，每组内最早的消息在前。
     * @param options List<BattleActionOption> 各动作列表，依次查找基础冷却。
     * @return Map<String, Int> 当前轮次的剩余冷却。
     * Callers: BattlePageParser.kt:parseBattle、parseActionResponse、afterRoundContinuation。
     */
    fun observe(previous: Map<String, Int>, turns: List<List<String>>, vararg options: List<BattleActionOption>): Map<String, Int> {
        if (turns.isEmpty()) return previous
        val remaining = previous.toMutableMap()
        for (oldestFirst in turns) {
            val used = oldestFirst.firstNotNullOfOrNull { cast.matchEntire(it)?.groupValues?.get(1) }
                ?: "Scan".takeIf { oldestFirst.any { line -> line.startsWith("Scanning ") } }
            if (used !in zeroTurnItems && (used != null || oldestFirst.any(attack::containsMatchIn))) {
                val entries = remaining.entries.iterator()
                while (entries.hasNext()) {
                    val entry = entries.next()
                    if (entry.value <= 1) entries.remove() else entry.setValue(entry.value - 1)
                }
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
        }
        return remaining
    }

    /** 移除服务器已明确恢复可用的动作。
     * @param remaining Map<String, Int> 根据战斗记录计算的冷却。
     * @param panes List<BattleActionOption>? 本次实际返回的动作列表，未返回的列表为 null。
     * @return Map<String, Int> 扣除可用动作后的剩余冷却。
     * Callers: BattlePageParser.kt:parseBattle、afterRoundContinuation、parseActionResponse。
     */
    fun withoutReady(remaining: Map<String, Int>, vararg panes: List<BattleActionOption>?): Map<String, Int> {
        if (remaining.isEmpty()) return remaining
        return remaining.filterKeys { name -> panes.none { pane -> pane?.any { it.name == name && it.enabled } == true } }
    }
}
