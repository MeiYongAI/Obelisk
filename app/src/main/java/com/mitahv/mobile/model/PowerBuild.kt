package com.mitahv.mobile.model

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToLong

internal data class PowerBuild(val id: Int, val name: String, val count: Int, val ranks: List<Int>) {
    init {
        require(count in 0..200 && ranks.size == 12 && ranks.withIndex().all { (i, n) -> n in 0..if (i < 6) 25 else 50 })
    }
    val power get() = exactMonsterPower(ranks.take(6), ranks.drop(6))
    fun crystals(elemental: Boolean): Long {
        val group = if (elemental) ranks.drop(6) else ranks.take(6)
        return group.sumOf { rank -> (0 until rank).sumOf { monsterCrystalCost(elemental, it) } }
    }

    // Single steps balance the lowest/highest rank. A group step reaches the next/previous uniform rank.
    fun step(elemental: Boolean, amount: Int): PowerBuild {
        val start = if (elemental) 6 else 0
        val cap = if (elemental) 50 else 25
        val values = ranks.subList(start, start + 6)
        val changed = ranks.toMutableList()
        when (amount) {
            1 -> {
                val i = values.lastIndexOf(values.min())
                changed[start + i] = (values[i] + 1).coerceAtMost(cap)
            }
            -1 -> {
                val i = values.indexOf(values.max())
                changed[start + i] = (values[i] - 1).coerceAtLeast(0)
            }
            6, -6 -> {
                val uniform = values.max() == values.min()
                val next = if (amount > 0) values.min() + 1 else values.max() - 1
                for (i in values.indices) changed[start + i] = when {
                    amount > 0 -> maxOf(values[i], next)
                    uniform -> next
                    else -> minOf(values[i], next)
                }.coerceIn(0, cap)
            }
            else -> error("Unsupported rank step")
        }
        return copy(ranks = changed)
    }
}

internal val powerPresets = mapOf(
    250 to listOf(5, 4, 14, 0), 500 to listOf(9, 3, 21, 4), 750 to listOf(12, 3, 27, 1),
    1000 to listOf(15, 1, 32, 0), 1250 to listOf(17, 2, 36, 3), 1500 to listOf(19, 3, 40, 2),
    1750 to listOf(21, 2, 43, 5), 2250 to listOf(25, 0, 50, 0)
).mapValues { (_, values) ->
    val (primary, extraPrimary, elemental, extraElemental) = values
    List(6) { primary + if (it >= 6 - extraPrimary) 1 else 0 } +
        List(6) { elemental + if (it >= 6 - extraElemental) 1 else 0 }
}

internal fun averageCrystalCost(sum: Long) = (sum / 6.0).roundToLong()

internal fun encodePowerBuilds(builds: List<PowerBuild>) = JSONArray().apply {
    for (build in builds) put(JSONObject().put("id", build.id).put("name", build.name)
        .put("count", build.count).put("ranks", JSONArray(build.ranks)))
}.toString()

internal fun decodePowerBuilds(source: String?): List<PowerBuild> {
    if (source != null) runCatching {
        val array = JSONArray(source)
        return List(array.length()) { i ->
            val row = array.getJSONObject(i)
            val ranks = row.getJSONArray("ranks")
            PowerBuild(row.getInt("id"), row.getString("name"), row.getInt("count"), List(ranks.length()) { ranks.getInt(it) })
        }.also { list -> require(list.distinctBy { it.id }.size == list.size) }
    }
    return listOf(PowerBuild(1, "", 1, powerPresets.getValue(250)))
}
