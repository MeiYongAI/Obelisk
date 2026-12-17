package com.mitahv.mobile.data

import android.util.Log
import com.google.gson.Gson
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/** 每个账号和世界一个目录。按提交顺序读写，避免战斗线程等待磁盘或详情抢先读取末回合。 */
internal class BattleLogStore(private val directory: File, private val enabled: () -> Boolean) {
    /** 追加一轮原文；每行用 JSON 转义，保留多行消息。关闭时不创建文件。
     * @param id 战斗 UUID。@param lines 已去重的正序日志。@return Unit。Callers: BattleJournal.accept。
     */
    fun append(id: String, lines: List<String>) {
        if (!enabled() || lines.isEmpty()) return
        write(id) { file ->
            if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create log directory")
            java.io.FileOutputStream(file, true).bufferedWriter().use { out ->
                for (line in lines) {
                    out.write(json.toJson(line))
                    out.newLine()
                }
            }
        }
    }

    /** 在写入队列中检查日志是否存在，无需读取日志正文。
     * @param id String 战斗 UUID。@return Boolean 是否有已保存的记录。Callers: BattleJournal.hasLog。
     */
    suspend fun hasLog(id: String): Boolean = withContext(dispatcher) { file(id).length() > 0L }

    /** 按当前战斗日志的倒序返回，未保存的旧记录没有日志入口。
     * @param id 战斗 UUID。@return 最新在前的原文。Callers: BattleJournal.log。
     */
    suspend fun read(id: String): List<String> = withContext(dispatcher) {
        val file = file(id)
        if (!file.isFile) return@withContext emptyList()
        try {
            file.useLines { rows -> rows.map { json.fromJson(it, String::class.java) }.toList().asReversed() }
        } catch (error: IOException) {
            Log.e("BattleLog", "Cannot read battle log", error)
            emptyList()
        } catch (error: com.google.gson.JsonParseException) {
            Log.e("BattleLog", "Invalid battle log", error)
            emptyList()
        }
    }

    /** 清理选中场次或未结算的临时记录。
     * @param id 战斗 UUID。@return Unit。Callers: BattleJournal.delete、BattleJournal.leave。
     */
    fun delete(id: String) = write(id) { file ->
        if (file.exists() && !file.delete()) throw IOException("Cannot remove battle log")
    }

    /** 将写入与清理排在同一个后台队列，磁盘失败不影响结算。
     * @param id 战斗 UUID。@param action 对该文件的操作。@return Unit。Callers: append、delete。
     */
    private fun write(id: String, action: (File) -> Unit) = worker.execute {
        try {
            action(file(id))
        } catch (error: IOException) {
            Log.e("BattleLog", "Cannot update battle log", error)
        }
    }

    /** 限制文件名为战斗标识符。
     * @param id 战斗 UUID。@return 应用私有文件。Callers: hasLog、read、write。
     */
    private fun file(id: String) = File(directory, "${UUID.fromString(id)}.jsonl")

    private companion object {
        val json = Gson()
        val worker = Executors.newSingleThreadExecutor()
        val dispatcher = worker.asCoroutineDispatcher()
    }
}
