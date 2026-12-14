package com.mitahv.mobile.data

import android.content.SharedPreferences
import com.google.gson.Gson
import com.mitahv.mobile.model.BattlePage

/** Owns one site's account and world. Only the current encounter goes into saved instance state. */
internal class BattleJournal(private val prefs: SharedPreferences, saved: String? = null) {
    private var progress = if (saved == null) BattleProgress() else json.fromJson(saved, BattleProgress::class.java)
    val current get() = progress.report

    /** Captures only the current encounter for activity recreation.
     * No parameters. @return String serialized progress. Callers: MainActivity.kt:ObeliskApp, GiftStatisticsTest.
     */
    fun snapshot(): String = json.toJson(progress)

    /** Ends tracking when the server has returned to a non-combat page.
     * No parameters. @return Unit. Callers: accept, MainActivity.kt:displayPage, GiftStatisticsTest.
     */
    fun leave() { progress = BattleProgress() }

    /** Persists one finished encounter by unique identifier, independently of UI composition.
     * @param page BattlePage confirmed for this journal. @param full Boolean indicating a full page response.
     * @return Unit. Callers: MainActivity.kt:displayPage, submitBattleAction, GiftStatisticsTest.
     */
    fun accept(page: BattlePage, full: Boolean) {
        if (current?.finished != null && !page.isComplete) leave()
        val report = progress.accept(page, full, System.currentTimeMillis()) ?: return
        val key = "${report.finished}-${report.id}"
        prefs.edit().putString(key, json.toJson(report)).apply()
    }

    /** Reads saved encounters in reverse chronological order on the caller's worker thread.
     * No parameters. @return List<BattleReport> for this world. Callers: BattleHistorySheet, GiftStatisticsTest.
     */
    fun history(): List<BattleReport> = prefs.all.toSortedMap(reverseOrder()).values.map {
        json.fromJson(it as String, BattleReport::class.java)
    }

    private companion object { val json = Gson() }
}
