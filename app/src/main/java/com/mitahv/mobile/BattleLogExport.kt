package com.mitahv.mobile

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.retain.retain
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.mitahv.mobile.i18n.LocalGameTranslator
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 按战斗发生顺序逐条写入 UTF-8 文本并关闭输出流，保留重复事件和多行消息。
 * @param output OutputStream 系统文件选择器提供的输出流。
 * @param lines List<String> 最新在前的原文。@param translate (String) -> String 当前语言的日志翻译。
 * @return Unit。Callers: BattleLogExport、BattleJournalTest.savedLogBeyondServerWindow。
 */
internal fun writeBattleLog(output: OutputStream, lines: List<String>, translate: (String) -> String) {
    output.bufferedWriter(Charsets.UTF_8).use { writer ->
        for (line in lines.asReversed()) {
            writer.write(translate(line))
            writer.newLine()
        }
    }
}

/** 使用系统文件选择器保存单场记录。仅为会随战斗推进的实时列表保留点击时的快照。
 * @param lines List<String> 按页面顺序显示的非空日志。@param live Boolean 是否来自实时日志窗口。
 * @return Unit。Callers: BattleHistoryScreen、BattleLogSheet。
 */
@Composable
internal fun BattleLogExport(lines: List<String>, live: Boolean) {
    val context = LocalContext.current
    val game = LocalGameTranslator.current
    val scope = rememberCoroutineScope()
    var writing by remember { mutableStateOf(false) }
    // 文件选择期间只保留不可变快照的引用，不复制列表，也不把整场日志写入 Bundle。
    var snapshot by retain { mutableStateOf<List<String>?>(null) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val entries = snapshot ?: lines
        snapshot = null
        if (uri != null) scope.launch {
            writing = true
            val message = try {
                withContext(Dispatchers.IO) {
                    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
                    writeBattleLog(stream, entries, game::battleLog)
                }
                R.string.battle_log_exported
            } catch (_: IOException) {
                R.string.block_file_io
            } catch (_: SecurityException) {
                R.string.block_file_io
            } finally {
                writing = false
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
    TextButton(enabled = !writing, onClick = {
        if (live) snapshot = lines
        val date = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        create.launch("Obelisk-battle-$date.txt")
    }) {
        Text(if (live) stringResource(R.string.battle_log_export_recent, lines.size) else stringResource(R.string.block_export))
    }
}
