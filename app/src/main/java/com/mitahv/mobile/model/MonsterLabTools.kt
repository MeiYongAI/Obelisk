package com.mitahv.mobile.model

import okhttp3.HttpUrl
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal fun monsterPower(primary: List<Int>, elemental: List<Int>): Int =
    exactMonsterPower(primary, elemental).roundToInt()

internal fun exactMonsterPower(primary: List<Int>, elemental: List<Int>): Double =
    primary.sumOf { level -> (0 until level).sumOf { 3.0 + it * 0.5 } } +
        elemental.sumOf { level -> (0 until level).sumOf { 1 + it / 10 } }

internal fun monsterCrystalCost(elemental: Boolean, level: Int): Long =
    if (elemental) (10 * 1.26485522.pow(level)).roundToLong() else (50 * 1.555079154.pow(level)).roundToLong()

data class MonsterUpgrade(val key: String, val title: String, val rank: Int, val limit: Int,
    val material: String?, val nextCost: Long?, val stock: Long?, val actions: Map<Int, NativeAction>) {
    fun cost(count: Int): Long? {
        if (count !in 1..(limit - rank) || nextCost == null || material == null) return null
        fun at(level: Int) = if (key.startsWith("chaos-")) level + 1L else monsterCrystalCost(key.startsWith("crystal-1-"), level)
        if (count == 1) return nextCost
        if (at(rank) != nextCost) return null
        return (rank until rank + count).sumOf(::at)
    }
}

internal data class MonsterDetail(val name: String, val wins: String?, val kills: String?, val level: String?, val upgrades: List<MonsterUpgrade>)

internal fun BazaarSectionsPage.monsterDetail(): MonsterDetail {
    val header = sections.first { group -> group.facts.any { it.first == "Slot" } }
    val facts = sections.flatMap { it.facts }.toMap()
    val upgrades = sections.flatMap { it.entries }.mapNotNull { it.monsterUpgrade }
    return MonsterDetail(header.title, facts["Battles Won"] ?: facts["战斗胜利次数"],
        facts["Killing Blows"] ?: facts["怪物击杀数"], facts["Level"], upgrades)
}

internal data class UpgradeTarget(val url: HttpUrl, val name: String, val upgrade: MonsterUpgrade, val goal: Int) {
    val levels get() = goal - upgrade.rank
    val cost get() = upgrade.cost(levels)
}

internal data class MonsterMaterialBudget(val material: String, val cost: Long, val stock: Long)

internal fun monsterBudgets(plan: List<UpgradeTarget>): List<MonsterMaterialBudget> =
    plan.filter { it.cost != null && it.upgrade.stock != null }.groupBy { it.upgrade.material!! }.map { (material, targets) ->
        MonsterMaterialBudget(material, targets.sumOf { it.cost!! }, targets.minOf { it.upgrade.stock!! })
    }

internal fun canRunMonsterPlan(plan: List<UpgradeTarget>): Boolean =
    plan.isNotEmpty() && plan.all { it.cost != null && it.upgrade.stock != null && 1 in it.upgrade.actions } &&
        monsterBudgets(plan).all { it.cost <= it.stock }

internal suspend fun runMonsterUpgrades(plan: List<UpgradeTarget>,
    read: suspend (HttpUrl, NativeAction?) -> MonsterDetail, onProgress: (Int, String) -> Unit) {
    check(canRunMonsterPlan(plan))
    val remaining = monsterBudgets(plan).associate { it.material to it.cost }.toMutableMap()
    var done = 0
    for (target in plan) {
        val original = target.upgrade
        var detail = read(target.url, null)
        var rank = original.rank
        while (rank < target.goal) {
            onProgress(done, target.name)
            val fresh = detail.upgrades.singleOrNull { it.key == original.key }
            check(detail.name == target.name && fresh != null && fresh.rank == rank && fresh.title == original.title &&
                fresh.material == original.material && target.goal <= fresh.limit)
            val material = requireNotNull(fresh.material)
            check((fresh.stock ?: -1L) >= remaining.getValue(material))
            val count = fresh.actions.keys.filter { it in 1..(target.goal - rank) }.maxOrNull()
            check(count != null)
            val cost = fresh.cost(count)
            val spentBefore = if (rank == original.rank) 0L else original.cost(rank - original.rank)
            val spentAfter = original.cost(rank + count - original.rank)
            check(cost != null && spentBefore != null && spentAfter != null && cost == spentAfter - spentBefore)
            detail = read(target.url, fresh.actions.getValue(count))
            rank += count
            check(detail.name == target.name && detail.upgrades.singleOrNull { it.key == original.key && it.title == original.title }?.rank == rank)
            remaining[material] = remaining.getValue(material) - cost
            done += count
            onProgress(done, target.name)
        }
    }
}
