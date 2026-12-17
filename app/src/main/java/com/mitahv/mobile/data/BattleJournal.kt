package com.mitahv.mobile.data

import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.google.gson.Gson
import com.mitahv.mobile.model.BattlePage

/** Owns one site's account and world. Only the current encounter goes into saved instance state. */
internal class BattleJournal(private val prefs: SharedPreferences, saved: String? = null,
    private val logs: BattleLogStore? = null,
    private val sessionLines: SnapshotStateList<String> = mutableStateListOf()) {
    private var progress = if (saved == null) BattleProgress() else json.fromJson(saved, BattleProgress::class.java)
    val current get() = progress.report

    init {
        // 进程重建时只能恢复已知的窗口；配置变更则直接沿用保留的整场记录。
        if (saved != null && sessionLines.isEmpty()) sessionLines.addAll(progress.previousLog.asReversed())
    }

    /** 按需取得最新在前的只读快照。底层共享未变更的数据，后续追加、清理不影响导出。
     * 无参数。@return List<String> 本场已确认的日志。Callers: BattleScreen、GiftStatisticsTest。
     */
    fun liveLog(): List<String> = sessionLines.toList().asReversed()

    /** Captures only the current encounter for activity recreation.
     * No parameters. @return String serialized progress. Callers: MainActivity.kt:ObeliskApp, GiftStatisticsTest.
     */
    fun snapshot(): String = json.toJson(progress)

    /** 保存挑战开始时的精力，答题和后续轮次共享同一个战斗进度。
     * @param stamina 服务器导航栏的精力读数。@return Unit。Callers: ObeliskApp.beginBattle。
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
        sessionLines.clear()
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
        val report = progress.accept(page, full, System.currentTimeMillis()) { id, lines ->
            sessionLines.addAll(lines)
            logs?.append(id, lines)
        } ?: return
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
