package com.mitahv.mobile.data

import android.content.SharedPreferences
import com.mitahv.mobile.model.HvWorld
import org.json.JSONObject
import org.jsoup.Jsoup

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

internal typealias MonsterGifts = Map<String, Map<String, Long>>

internal data class MonsterNotices(val gifts: MonsterGifts, val messages: List<String>)

internal fun monsterNotices(lines: List<String>): MonsterNotices {
    val gifts = linkedMapOf<String, MutableMap<String, Long>>()
    val messages = mutableListOf<String>()
    var index = 0
    while (index < lines.size) {
        val line = lines[index++]
        val name = giftHeader.matchEntire(line)?.groupValues?.get(1)
        var found = false
        if (name != null) while (index < lines.size) {
            val item = giftItem.matchEntire(lines[index]) ?: break
            val count = item.groupValues[1].replace(",", "").toLongOrNull() ?: break
            val items = gifts.getOrPut(name) { linkedMapOf() }
            val material = item.groupValues[2]
            items[material] = items.getOrDefault(material, 0L) + count
            found = true
            index++
        }
        if (!found) messages += line
    }
    return MonsterNotices(gifts, messages)
}

private val giftHeader = Regex("""(.+) brought you (?:a gift|some gifts)!""")
private val giftItem = Regex("""Received ([\d,]+)x (.+)""")

internal class MonsterGiftStore(private val prefs: SharedPreferences) {
    private val receipts = mutableMapOf<HvWorld, MutableStateFlow<MonsterGifts>>()

    @Synchronized fun pending(world: HvWorld): StateFlow<MonsterGifts> = pendingState(world)

    private fun pendingState(world: HvWorld) = receipts.getOrPut(world) {
        MutableStateFlow(read("pending-${world.name}"))
    }

    private val cumulative = mutableMapOf<HvWorld, MutableStateFlow<MonsterGifts>>()

    /** Reads the cumulative gift stream for one world.
     * @param world HvWorld selected by the player.
     * @return StateFlow<MonsterGifts> updated on receipt and reset. Callers: MonsterOverview.kt:MonsterGiftStats, GiftStatisticsTest.
     */
    @Synchronized fun totals(world: HvWorld): StateFlow<MonsterGifts> = totalState(world)

    /** Gets the writable cumulative stream under the store lock.
     * @param world HvWorld whose data is needed.
     * @return MutableStateFlow<MonsterGifts> for that world. Callers: totals, record, reset.
     */
    private fun totalState(world: HvWorld) = cumulative.getOrPut(world) {
        MutableStateFlow(read("gifts-${world.name}"))
    }

    /** Clears cumulative counts without acknowledging outstanding receipts.
     * @param world HvWorld to reset.
     * @return Unit. Callers: MonsterOverview.kt:MonsterGiftStats, GiftStatisticsTest.
     */
    @Synchronized fun reset(world: HvWorld) {
        prefs.edit().remove("gifts-${world.name}").apply()
        totalState(world).value = emptyMap()
    }

    /** Replaces only the cumulative counts, leaving unread notices untouched.
     * @param world HvWorld selected for this import. @param gifts MonsterGifts validated totals.
     * @return Unit. Callers: BackupStore.restore.
     */
    @Synchronized fun replaceTotals(world: HvWorld, gifts: MonsterGifts) {
        prefs.edit().putString("gifts-${world.name}", JSONObject(gifts).toString()).apply()
        totalState(world).value = gifts
    }

    /** Adds newly received gifts to cumulative and unread counts together.
     * @param world HvWorld receiving the gifts. @param html String containing the response message box.
     * @return Unit. Callers: HentaiVerseClient, GiftStatisticsTest.
     */
    @Synchronized fun record(world: HvWorld, html: String) {
        if (!html.contains("brought you ")) return
        val gifts = monsterNotices(Jsoup.parse(html).select("#messagebox_inner > p").map { it.hvText() }).gifts
        if (gifts.isEmpty()) return
        val state = pendingState(world)
        val updated = merge(state.value, gifts)
        val totals = totalState(world)
        val counts = merge(totals.value, gifts)
        prefs.edit()
            .putString("gifts-${world.name}", JSONObject(counts).toString())
            .putString("pending-${world.name}", JSONObject(updated).toString())
            .apply()
        totals.value = counts
        state.value = updated
    }

    @Synchronized fun acknowledge(world: HvWorld, seen: MonsterGifts) {
        val state = pendingState(world)
        val remaining = state.value.mapValues { (name, items) ->
            items.mapValues { (item, n) -> n - (seen[name]?.get(item) ?: 0L) }.filterValues { it > 0 }
        }.filterValues { it.isNotEmpty() }
        prefs.edit().putString("pending-${world.name}", JSONObject(remaining).toString()).apply()
        state.value = remaining
    }

    private fun merge(previous: MonsterGifts, added: MonsterGifts): MonsterGifts =
        previous + added.mapValues { (name, items) ->
            val old = previous[name].orEmpty()
            old + items.mapValues { (item, n) -> n + (old[item] ?: 0L) }
        }

    private fun read(key: String): MonsterGifts {
        val data = JSONObject(prefs.getString(key, "{}")!!)
        return data.keys().asSequence().associateWith { name ->
            val items = data.getJSONObject(name)
            items.keys().asSequence().associateWith { items.getLong(it) }
        }
    }
}
