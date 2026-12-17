package com.mitahv.mobile

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.*
import org.json.JSONArray

/** 按账号隔离的本机收件人记录，两个世界共用，不保存主题、正文或附件。 */
internal class MailRecipients(context: Context, account: String) {
    private val storage by lazy { context.getSharedPreferences("mail-recipients-$account", Context.MODE_PRIVATE) }

    /** 读取最近收件人。无参数。@return List<String> 最近使用的排在前面。Callers: record、RecipientDialog。 */
    fun names(): List<String> {
        val data = JSONArray(storage.getString("recent", "[]"))
        return List(data.length()) { data.getString(it) }
    }

    /** 写入已确认的收件人，不区分大小写去重。
     * @param recipient String 收件人。@return Unit。Callers: ObeliskApp.sendMail。
     */
    fun record(recipient: String) = save((listOf(recipient) + names().filterNot { it.equals(recipient, true) }).take(40))

    /** 更新本机列表。@param names List<String> 需保留的名称。@return Unit。Callers: record、RecipientDialog。 */
    fun save(names: List<String>) = storage.edit().putString("recent", JSONArray(names).toString()).apply()
}

internal class MailDesk(val world: HvWorld, val recipients: MailRecipients, val sentRevision: Int = 0, val send: (MailOrder) -> Unit)

/** 显示最近的收件人，可直接填入或单独删除。
 * @param history MailRecipients 当前账号历史。@param onPick 选中名称。@param dismiss 关闭回调。
 * @return Unit。Callers: MailComposeField。
 */
@Composable
internal fun RecipientDialog(history: MailRecipients, onPick: (String) -> Unit, dismiss: () -> Unit) {
    var names by remember(history) { mutableStateOf(history.names()) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.mail_recent)) }, text = {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
            if (names.isEmpty()) item { Text(stringResource(R.string.mail_empty_recent)) }
            items(names, key = { it }) { name ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f).clickable { onPick(name); dismiss() }.heightIn(min = 48.dp)
                        .padding(vertical = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    IconButton(onClick = { names = names - name; history.save(names) }) {
                        Icon(Icons.Default.Close, stringResource(R.string.mail_forget))
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.game_ui_close)) } })
}

/** 显示收件人、逐项小计、保护提示及真实收款世界。无服务器操作，确认后由调用方发送。
 * @param order MailOrder 已校验草稿。@param entries List<BazaarSectionsEntry> 已附加与选中的附件。
 * @param postage Long? 当前页面邮费。@param dismiss 取消回调。@param confirm 确认回调。
 * @return Unit。Callers: MailScreen。
 */
@Composable
internal fun MailReview(order: MailOrder, entries: List<BazaarSectionsEntry>, postage: Long?,
    dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.mail_review)) }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(order.recipient, style = MaterialTheme.typography.titleMedium)
            order.values["message_subject"]?.takeIf { it.isNotBlank() }?.let { Text(it) }
            if (entries.isNotEmpty()) {
                val amount = gameNumber(order.amount)
                Text(if (order.persistent) stringResource(R.string.mail_collect) + " · $amount C"
                    else stringResource(R.string.mail_cod_amount, amount),
                    style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                if (order.persistent) Text(stringResource(R.string.mail_two), style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
            }
            for (entry in entries) {
                val line = order.lines[entry.key]
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MailAttachmentName(entry)
                    if (line != null) Text(mailLineSummary(line), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (entry.mailProtected) Text(stringResource(R.string.mail_protected_item), color = MaterialTheme.colorScheme.error)
                }
            }
            if (postage != null) Text(stringResource(R.string.mail_postage, gameNumber(postage)),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }, confirmButton = { Button(onClick = confirm) { Text(stringResource(R.string.mail_send)) } },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.game_ui_cancel)) } })
}

/** 格式化选中数量和单价小计。@param line MailLine 已校验条目。@return String 显示文本。
 * Callers: MailReview、MailScreen、MailAttachmentPicker、MailAttachmentRow。
 */
@Composable
internal fun mailLineSummary(line: MailLine): String = if (line.price.isEmpty()) "× " + gameNumber(line.count)
    else gameNumber(line.count) + " × " + line.price + " C  =  " + gameNumber(requireNotNull(line.subtotal)) + " C"
