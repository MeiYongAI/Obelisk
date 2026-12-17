package com.mitahv.mobile.data

import android.content.SharedPreferences
import com.google.gson.Gson
import com.mitahv.mobile.model.BattlePage

/** Owns one site's account and world. Only the current encounter goes into saved instance state. */
internal class BattleJournal(private val prefs: SharedPreferences, saved: String? = null,
    private val logs: BattleLogStore? = null) {
    private var progress = if (saved == null) BattleProgress() else json.fromJson(saved, BattleProgress::class.java)
    val current get() = progress.report

    /** Captures only the current encounter for activity recreation.
     * No parameters. @return String serialized progress. Callers: MainActivity.kt:ObeliskApp, GiftStatisticsTest.
     */
    fun snapshot(): String = json.toJson(progress)

    /** 保存挑战开始时的精力，答题和后续轮次共享同一个战斗进度。
     * @param stamina 服务器导航栏的精力读数。@return Unit。Callers: ObeliskApp.prepareBattleEquipment。
     */
    fun begin(stamina: String?) {
        leave()
        val value = stamina?.substringAfter(':')?.substringAfter('：')?.trim()?.toBigDecimalOrNull()
        progress = BattleProgress(value?.movePointRight(2)?.toInt())
    }

    /** Ends tracking when the server has returned to a non-combat page.
     * No parameters. @return Unit. Callers: accept, MainActivity.kt:displayPage, GiftStatisticsTest.
     */
    fun leave() {
        current?.takeIf { it.finished == null }?.let { logs?.delete(it.id) }
        progress = BattleProgress()
    }

    /** 检查当前账号与世界的场次是否有日志。
     * @param report BattleReport 已结算场次。@return Boolean 是否可查看。Callers: BattleHistoryScreen。
     */
    suspend fun hasLog(report: BattleReport): Boolean = logs?.hasLog(report.id) == true

    /** 按需读取单场战斗的本地原始日志。
     * @param report 已结算场次。@return 倒序日志。Callers: BattleHistoryScreen。
     */
    suspend fun log(report: BattleReport): List<String> = logs?.read(report.id).orEmpty()

    /** Persists one finished encounter by unique identifier, independently of UI composition.
     * @param page BattlePage confirmed for this journal. @param full Boolean indicating a full page response.
     * @return Unit. Callers: MainActivity.kt:displayPage, submitBattleAction, GiftStatisticsTest.
     */
    fun accept(page: BattlePage, full: Boolean) {
        if (current?.finished != null && !page.isComplete) leave()
        val report = progress.accept(page, full, System.currentTimeMillis(), logs?.let { it::append }) ?: return
        val key = "${report.finished}-${report.id}"
        prefs.edit().putString(key, json.toJson(report)).apply()
    }

    /** Reads saved encounters in reverse chronological order on the caller's worker thread.
     * No parameters. @return List<BattleReport> for this world. Callers: BattleHistoryScreen, GiftStatisticsTest.
     */
    fun history(): List<BattleReport> = prefs.all.toSortedMap(reverseOrder()).values.map {
        json.fromJson(it as String, BattleReport::class.java)
    }

    /** Removes only the confirmed history entries, independently of the active battle.
     * @param reports List of completed BattleReport records selected in this journal.
     * @return Unit. Callers: BattleHistoryScreen.
     */
    fun delete(reports: List<BattleReport>) {
        val changes = prefs.edit()
        for (report in reports) {
            changes.remove("${requireNotNull(report.finished)}-${report.id}")
            logs?.delete(report.id)
        }
        changes.apply()
    }

    /** Imports missing battles without replacing local records with the same ID.
     * @param reports List of validated BattleReport records for this scope.
     * @return Int number added. Callers: BackupStore.restore.
     */
    fun merge(reports: List<BattleReport>): Int {
        val existing = prefs.all.keys.mapTo(mutableSetOf()) { it.substringAfter('-') }
        val changes = prefs.edit()
        var count = 0
        for (report in reports) if (existing.add(report.id)) {
            changes.putString("${requireNotNull(report.finished)}-${report.id}", json.toJson(report))
            count++
        }
        changes.apply()
        return count
    }

    private companion object { val json = Gson() }
}
