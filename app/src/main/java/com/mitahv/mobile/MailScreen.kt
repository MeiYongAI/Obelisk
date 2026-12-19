package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Close
import com.mitahv.mobile.data.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import okhttp3.HttpUrl

/** Displays the selected mail folder, message or draft.
 * @param page BazaarSectionsPage containing mail. @param access PageInteraction permissions. @param responseRevision Int page revision.
 * @param loadList suspend (HttpUrl) -> MailPageInfo reading an archive page. @param onAction (NativeAction) -> Unit applying an action.
 * @param onBack (NativeAction) -> Unit returning to the list. @param onDraftChanged (Boolean) -> Unit reporting unsaved edits.
 * @param desk MailDesk binding the current world, recipient history and send callback.
 * @return Unit. Callers: GameShell, FirstRenderActivity and PageFrameTest.
 */
@Composable
internal fun MailScreen(page: BazaarSectionsPage, access: PageInteraction, responseRevision: Int,
    loadList: suspend (HttpUrl) -> MailPageInfo,
    onAction: (NativeAction) -> Unit, onBack: (NativeAction) -> Unit, onDraftChanged: (Boolean) -> Unit, desk: MailDesk) {
    val busy = !access.canSubmit
    val mail = page.mail ?: return
    val folders = mail.folders.filter { it.action.url.queryParameter("filter") in setOf("inbox", "read", "sent") }
    val form = page.draftSource.form
    val initialValues = page.draftSource.initialValues
    val snapshot = page.draftSource.snapshot
    var savedDraft by rememberSaveable(snapshot, stateSaver = BazaarDraftSaver) {
        mutableStateOf(BazaarDraft(snapshot, "", initialValues))
    }
    val draft = if (savedDraft.snapshot == snapshot) savedDraft else remember(snapshot) { BazaarDraft(snapshot, "", initialValues) }
    SideEffect { if (savedDraft !== draft) savedDraft = draft }
    val values = draft.values.toMap()
    var lines by rememberSaveable(snapshot) { mutableStateOf<Map<String, MailLine>>(emptyMap()) }
    var manual by rememberSaveable(snapshot) { mutableStateOf<Long?>(null) }
    var persistent by rememberSaveable(snapshot) { mutableStateOf(false) }
    var editing by rememberSaveable(snapshot) { mutableStateOf<String?>(null) }
    var pricing by rememberSaveable(snapshot) { mutableStateOf<String?>(null) }
    var review by remember(snapshot) { mutableStateOf(false) }
    val priced = lines.values.any { it.price.isNotEmpty() }
    val planned = lines.isNotEmpty() || manual != null || persistent
    val dirty = mail.mode == MailViewMode.Compose && (values != initialValues || planned)
    val draftCallback by rememberUpdatedState(onDraftChanged)
    LaunchedEffect(dirty, responseRevision) { draftCallback(dirty) }
    DisposableEffect(Unit) { onDispose { draftCallback(false) } }
    var attachmentsOpen by rememberSaveable(snapshot) { mutableStateOf(false) }
    var codOpen by remember { mutableStateOf(false) }
    var moreOpen by remember { mutableStateOf(false) }
    val attached = page.mailAttached
    val additions = remember(form, lines) { form?.attachments.orEmpty().filter { it.key in lines } }
    val count = attached.size + additions.size
    val full = mail.attachmentLimit?.let { count >= it } == true
    val total = lines.values.sumOf { requireNotNull(it.subtotal) }
    val due = if (priced) total else manual ?: mail.cod ?: 0L
    if (due == 0L && persistent) SideEffect { persistent = false }
    val cross = desk.world == HvWorld.Isekai && persistent && due > 0 && count > 0
    val send = form?.actions?.firstOrNull { it.mailOperation == "send" }
    val codEntry = form?.attachments?.firstOrNull { it.key == "mail-cod" }
    val maximum = minOf(MAIL_MAX_COD, codEntry?.quantity?.maximum ?: MAIL_MAX_COD)
    val valid = (due == 0L || count > 0 && due in 10..maximum) && (mail.attachmentLimit == null || count <= mail.attachmentLimit)
    val claimAll = page.actions.firstOrNull { it.mailOperation == "attach_remove" && it.fields.toMap()["action_value"] == "0" }
    val otherActions = if (mail.mode == MailViewMode.Compose) form?.actions.orEmpty().filterNot { it == send }
        else page.actions.filterNot { it.mailOperation == "attach_remove" }
    val removeAll = form?.attachments?.firstOrNull {
        it.action?.mailOperation == "attach_remove" && it.action.fields.toMap()["action_value"] == "0"
    }?.action
    val listStates = rememberSaveableStateHolder()
    /** 将本次编辑的正文和地址一并提交到当前表单。
     * @param action NativeAction 页面操作。@return Unit。Callers: MailScreen 的附件和草稿菜单。
     */
    fun submit(action: NativeAction) { if (!busy) onAction(if (form != null) form.submit(action, values) else action) }
    BackHandler(enabled = LocalPageActive.current && mail.mode != MailViewMode.List && mail.listAction != null) {
        if (access.canNavigate) onBack(mail.listAction!!)
    }

    val composeActions = mail.mode == MailViewMode.Compose && form != null
    val hasActions = mail.mode != MailViewMode.List && (composeActions || claimAll != null || mail.replyAction != null)
    PageWithActions(showActions = hasActions, tonalElevation = 3.dp, actions = {
        if (composeActions) {
            if (desk.world == HvWorld.Isekai && count > 0 && due > 0) {
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(persistent, enabled = !busy, role = Role.Switch) { persistent = it }
                    .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.mail_collect), Modifier.weight(1f))
                    Switch(persistent, onCheckedChange = null, enabled = !busy)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (form.attachments.any { it.quantity?.action?.mailOperation == "attach_add" }) IconButton(
                    onClick = { editing = null; attachmentsOpen = true }, enabled = !busy && !full) {
                    Icon(Icons.Default.AttachFile, stringResource(R.string.mail_add_attachment))
                }
                Column(Modifier.weight(1f)) {
                    if (due > 0) Text(stringResource(R.string.mail_cod_amount, gameNumber(due)),
                        style = MaterialTheme.typography.labelLarge, color = if (valid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                    if (mail.postage != null) Text(stringResource(R.string.mail_postage, gameNumber(mail.postage)),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                send?.let { action -> Button(onClick = { review = true }, enabled = !busy && valid && form.validationError(action, values) == null,
                    modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.mail_send))
                } }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                mail.replyAction?.let { action ->
                    OutlinedButton(onClick = { onAction(action) }, enabled = access.allows(action),
                        modifier = if (claimAll == null) Modifier.weight(1f).heightIn(min = 48.dp) else Modifier.heightIn(min = 48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.Reply, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.mail_reply))
                    }
                }
                claimAll?.let { action -> Button(onClick = { onAction(action) }, enabled = !busy,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                    Text(if ((mail.cod ?: 0) > 0) stringResource(R.string.mail_pay_and_claim, gameNumber(mail.cod!!))
                        else stringResource(R.string.mail_claim_all))
                } }
            }
        }
    }) {
        if (mail.mode == MailViewMode.List) {
            if (folders.isNotEmpty()) {
                val filters = folders.map { it.action.url.queryParameter("filter").orEmpty() }
                MotionSegments(filters.map { mailFolderLabel(it) }, filters.indexOf(mail.folder),
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    enabled = { access.allows(folders[it].action) }) {
                    if (filters[it] != mail.folder) onAction(folders[it].action)
                }
            }
            listStates.SaveableStateProvider("mail-folder:${mail.folder}") {
                MailFolderBrowser(mail, access, loadList, onAction) {
                    Box(Modifier.fillMaxSize()) {
                        listStates.SaveableStateProvider("${mail.folder}:${mail.rows.firstOrNull()?.action?.url}") {
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = if (mail.composeAction != null) 96.dp else 16.dp).withPageBottom()) {
                                if (page.messages.isNotEmpty()) item { MailNotices(page.messages) }
                                if (mail.rows.isEmpty()) item {
                                    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 64.dp), contentAlignment = Alignment.Center) {
                                        Text(stringResource(R.string.mail_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                items(mail.rows, key = { it.id }) { row ->
                                    MailListItem(row, mail.folder == "sent", !access.allows(row.action)) { onAction(row.action) }
                                }
                            }
                        }
                        mail.composeAction?.let { action ->
                            ExtendedFloatingActionButton(onClick = { if (access.allows(action)) onAction(action) },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = pageBottom).padding(16.dp),
                                icon = { Icon(Icons.Default.Edit, null) }, text = { Text(stringResource(R.string.mail_compose)) })
                        }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                PageBackButton(onClick = { mail.listAction?.let(onBack) }, enabled = access.allows(mail.listAction))
                if (mail.mode == MailViewMode.Compose) Text(stringResource(R.string.mail_compose), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge)
                else Spacer(Modifier.weight(1f))
                if (otherActions.isNotEmpty() || removeAll != null) Box {
                    IconButton(onClick = { moreOpen = true }, enabled = !busy) {
                        Icon(Icons.Default.MoreVert, stringResource(R.string.game_ui_more_actions))
                    }
                    DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                        (otherActions + listOfNotNull(removeAll)).forEach { action ->
                            DropdownMenuItem(text = { Text(messageText(action.label)) },
                                onClick = { moreOpen = false; submit(action) },
                                enabled = !busy && !planned && (form == null || form.validationError(action, values) == null))
                        }
                    }
                }
            }
            listStates.SaveableStateProvider("${mail.mode}:${mail.listAction?.url}:${mail.detail?.subject}") {
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp).withPageBottom(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (page.messages.isNotEmpty()) item { MailNotices(page.messages) }
                    if (mail.mode == MailViewMode.Compose && form != null) {
                        items(form.fields, key = { it.key }) { field ->
                            MailComposeField(field, values[field.key].orEmpty(), busy, desk.recipients) { draft.values[field.key] = it }
                        }
                    } else mail.detail?.let { detail ->
                        item {
                            Text(detail.subject.ifBlank { stringResource(R.string.mail_no_subject) },
                                Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                        }
                        item {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (detail.from.isNotBlank()) MailAddress(stringResource(R.string.mail_from), detail.from)
                                if (detail.to.isNotBlank()) MailAddress(stringResource(R.string.mail_to), detail.to)
                            }
                        }
                        item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
                        if (detail.body.isNotBlank()) item {
                            SelectionContainer { Text(detail.body, Modifier.fillMaxWidth().padding(vertical = 8.dp), style = MaterialTheme.typography.bodyLarge) }
                        }
                    }
                    if (count > 0) {
                        item {
                            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(stringResource(R.string.game_ui_attachments), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                                Text(if (mail.attachmentLimit != null) "$count / ${mail.attachmentLimit}"
                                    else count.toString(),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (planned) {
                                    Spacer(Modifier.weight(1f))
                                    TextButton(enabled = !busy, onClick = { lines = emptyMap(); manual = null; persistent = false }) {
                                        Text(stringResource(R.string.mail_reset))
                                    }
                                }
                            }
                        }
                        items(attached, key = { it.key }) { entry ->
                            MailAttachmentRow(entry, busy || planned, composeActions, lines[entry.key],
                                if (composeActions && !busy && entry.mailStockKey != "attach-credits") ({ pricing = entry.key }) else null, ::submit)
                        }
                        items(additions, key = { it.key }) { entry ->
                            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).clickable(enabled = !busy) { editing = entry.key; attachmentsOpen = true }
                                        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        MailAttachmentName(entry)
                                        Text(mailLineSummary(lines.getValue(entry.key)), style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.primary)
                                    }
                                    IconButton(onClick = { lines = lines - entry.key; if (count == 1) { manual = null; persistent = false } }, enabled = !busy) {
                                        Icon(Icons.Default.Close, stringResource(R.string.mail_attach_remove))
                                    }
                                }
                            }
                        }
                        if (additions.isNotEmpty()) item {
                            Text(stringResource(R.string.mail_local), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if ((composeActions && count > 0 && !priced) || (!composeActions && due > 0)) item {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.mail_cod_amount, gameNumber(due)), Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (composeActions && !priced && (codEntry != null || additions.isNotEmpty())) TextButton(onClick = { codOpen = true }, enabled = !busy) {
                                Text(stringResource(R.string.mail_edit))
                            }
                        }
                    }
                    if (composeActions && !valid) item {
                        Text(stringResource(R.string.mail_invalid_due, gameNumber(maximum)), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    if (attachmentsOpen && form != null) MailAttachmentPicker(form, busy, lines, editing, full,
        onDismiss = { attachmentsOpen = false }) { key, line ->
        lines = lines + (key to line)
        if (line.price.isNotEmpty()) manual = null
    }
    if (codOpen && send != null) MailAttachmentAmountDialog(due, maximum, busy, onDismiss = { codOpen = false }) { manual = it; codOpen = false }
    attached.firstOrNull { it.key == pricing }?.let { entry ->
        var price by rememberSaveable(entry.key) { mutableStateOf(lines[entry.key]?.price.orEmpty()) }
        val line = MailLine(entry.mailCount, price)
        AlertDialog(onDismissRequest = { pricing = null }, title = { MailAttachmentName(entry) },
            text = { MailUnitPrice(price, line, busy) { price = it } },
            confirmButton = { TextButton(enabled = !busy && line.subtotal != null, onClick = {
                lines = if (price.isEmpty()) lines - entry.key else lines + (entry.key to line)
                manual = null
                pricing = null
            }) { Text(stringResource(R.string.mail_attach_apply)) } },
            dismissButton = { TextButton(onClick = { pricing = null }) { Text(stringResource(R.string.game_ui_cancel)) } })
    }
    if (review && !busy && valid) {
        val order = MailOrder(values, lines, due, cross)
        MailReview(order, attached + additions, mail.postage, { review = false }) { review = false; desk.send(order) }
    }
}

@Composable
private fun mailFolderLabel(folder: String): String = stringResource(when (folder) {
    "read" -> R.string.mail_folder_read
    "sent" -> R.string.mail_folder_sent
    else -> R.string.mail_folder_inbox
})

@Composable
private fun MailNotices(messages: List<String>) {
    Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        messages.forEach { message -> Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
            Text(messageText(message), Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
        } }
    }
}

@Composable
internal fun MailListItem(row: MailListRow, sent: Boolean, busy: Boolean, onClick: () -> Unit) {
    Surface(onClick = onClick, enabled = !busy, color = MaterialTheme.colorScheme.surface) {
        Column {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (row.unread && !sent) {
                        val unread = stringResource(R.string.mail_unread)
                        Box(Modifier.size(7.dp).background(MaterialTheme.colorScheme.primary, CircleShape).semantics { contentDescription = unread })
                    }
                    Text(row.correspondent, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall, fontWeight = if (row.unread) FontWeight.SemiBold else FontWeight.Normal)
                    Text(row.sentAt, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(row.subject.ifBlank { stringResource(R.string.mail_no_subject) }, Modifier.weight(1f),
                        maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    if (sent) Text(stringResource(if (row.unread) R.string.mail_unread else R.string.mail_read),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.semantics { if (!row.unread) contentDescription = row.readAt })
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
}

@Composable
private fun MailAddress(label: String, address: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SelectionContainer { Text(address, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** 编辑邮件字段并在收件人栏提供本机历史。
 * @param field BazaarSectionsField 服务器控件。@param value String 当前内容。@param busy Boolean 是否提交中。
 * @param history MailRecipients 当前账号历史。@param onChange 字段编辑回调。@return Unit。Callers: MailScreen。
 */
@Composable
private fun MailComposeField(field: BazaarSectionsField, value: String, busy: Boolean, history: MailRecipients, onChange: (String) -> Unit) {
    var showRecent by remember { mutableStateOf(false) }
    if (showRecent) RecipientDialog(history, onChange) { showRecent = false }
    val body = field.name == "message_body"
    val label = when (field.name) {
        "message_to_name" -> stringResource(R.string.mail_to)
        "message_subject" -> stringResource(R.string.mail_subject)
        "message_body" -> stringResource(R.string.mail_body)
        else -> messageText(field.label)
    }
    OutlinedTextField(value, { if (field.maxLength == null || it.length <= field.maxLength) onChange(it) },
        Modifier.fillMaxWidth(), label = { Text(label) }, enabled = !busy,
        trailingIcon = if (field.name == "message_to_name") ({ IconButton(enabled = !busy, onClick = { showRecent = true }) {
            Icon(Icons.Default.History, stringResource(R.string.mail_recent))
        } }) else null,
        singleLine = !body, minLines = if (body) 4 else 1,
        keyboardOptions = KeyboardOptions(capitalization = if (body) KeyboardCapitalization.Sentences else KeyboardCapitalization.None,
            imeAction = if (body) ImeAction.Default else ImeAction.Next))
}

/** 邮局列表及加载、失败状态的独立顶栏。详情和写信页使用各自的返回按钮。
 * @param canLeave 是否可退出。@param canRefresh 是否可刷新。
 * @param onBack 返回来源页。@param onRefresh 重新读取当前文件夹。@return Unit。Callers: GameShell。
 */
@Composable
internal fun MailToolbar(canLeave: Boolean, canRefresh: Boolean, onBack: () -> Unit, onRefresh: () -> Unit) {
    Row(Modifier.fillMaxWidth().windowInsetsPadding(pageFrameInsets).heightIn(min = 56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PageBackButton(onClick = onBack, enabled = canLeave)
        Text(stringResource(R.string.notice_inbox), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        IconButton(onClick = onRefresh, enabled = canRefresh) {
            Icon(Icons.Filled.Refresh, stringResource(R.string.app_refresh))
        }
    }
}
