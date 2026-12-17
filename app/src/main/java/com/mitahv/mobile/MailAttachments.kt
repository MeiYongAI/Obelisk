package com.mitahv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import com.mitahv.mobile.data.MailLine
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.LocalGameTranslator
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*

/** 展示已附加条目的图标、说明及可用操作。
 * @param entry BazaarSectionsEntry 邮件附件。@param busy Boolean 是否禁止提交。@param composing Boolean 写信状态。
 * @param line MailLine? 单价明细。@param price 单价编辑回调。@param onAction 提交领取或移除操作。
 * @return Unit。Callers: MailScreen。
 */
@Composable
internal fun MailAttachmentRow(entry: BazaarSectionsEntry, busy: Boolean, composing: Boolean,
    line: MailLine?, price: (() -> Unit)?, onAction: (NativeAction) -> Unit) {
    var detailsOpen by rememberSaveable(entry.key) { mutableStateOf(false) }
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).then(if (entry.moreDetails.isNotEmpty()) Modifier.clickable { detailsOpen = true } else Modifier)
                .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    MailAttachmentName(entry)
                    if (line != null) Text(mailLineSummary(line), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary)
                }
                if (entry.moreDetails.isNotEmpty()) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    stringResource(R.string.game_ui_show_details), Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (price != null) IconButton(onClick = price) {
                Icon(Icons.Default.Edit, stringResource(R.string.mail_unit))
            }
            entry.action?.let { action ->
                IconButton(onClick = { onAction(action) }, enabled = !busy && entry.enabled,
                    modifier = Modifier.padding(end = 4.dp)) {
                    Icon(if (composing) Icons.Default.Close else Icons.Default.Download,
                        stringResource(if (composing) R.string.mail_attach_remove else R.string.mail_attach_take))
                }
            }
        }
    }
    if (detailsOpen) BazaarDetailsDialog(entry.title, entry.moreDetails, itemName = entry.mailItemName,
        readout = entry.readout, equipmentName = entry.mailEquipment, originalEquipmentName = entry.originalEquipmentName,
        preserveTitle = entry.originalEquipmentName != null && entry.originalEquipmentName != entry.title) { detailsOpen = false }
}

/** Displays attachment categories and keeps search edits within the current category.
 * @param form BazaarSectionsForm listing candidates. @param busy Boolean disabling actions.
 * @param lines Map of local attachment keys to quantities and prices. @param editKey String? initial item to edit.
 * @param full Boolean blocking new rows at the server limit. @param onDismiss () -> Unit closing the picker.
 * @param select Receives the selected key and validated line.
 * @return Unit. Callers: MailScreen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MailAttachmentPicker(form: BazaarSectionsForm, busy: Boolean, lines: Map<String, MailLine>,
    editKey: String?, full: Boolean, onDismiss: () -> Unit, select: (String, MailLine) -> Unit) {
    val candidates = remember(form) { form.attachments.filter { entry ->
        entry.quantity?.action?.fields?.any { it.first == "action" && it.second == "attach_add" } == true
    } }
    val categories = listOf("道具", "装备", "货币").filter { category -> candidates.any { it.category == category } }
    var category by rememberSaveable { mutableStateOf(categories.firstOrNull().orEmpty()) }
    val activeCategory = category.takeIf { it in categories } ?: categories.firstOrNull().orEmpty()
    var selectedKey by rememberSaveable { mutableStateOf(editKey) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(activeCategory) { mutableStateOf("") }
    val selected = candidates.firstOrNull { it.key == selectedKey }
    val translator = LocalGameTranslator.current
    val categoryItems = remember(candidates, activeCategory) { candidates.filter { it.category == activeCategory } }
    val groups = remember(categoryItems) {
        if (activeCategory == "道具") categoryItems.groupBy { rewardGroup(it.title) }.toSortedMap() else emptyMap()
    }
    var group by rememberSaveable(activeCategory) { mutableStateOf<RewardGroup?>(null) }
    val visible = (group?.let { groups[it] } ?: categoryItems).filter { query.isBlank() || it.title.contains(query, true) ||
        (it.mailItemName?.let(translator::itemTerm) ?: translator.translate(it.title)).contains(query, true) }
    val title = stringResource(R.string.mail_attach_add)
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    PageBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.semantics { paneTitle = title }) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = if (selected == null) 24.dp else 8.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (selected != null) IconButton(onClick = { selectedKey = null }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back))
                }
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                if (selected == null && categoryItems.size > 5) IconButton(onClick = { searchOpen = !searchOpen; query = "" }) {
                    Icon(Icons.Default.Search, stringResource(R.string.game_ui_search))
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.game_ui_close)) }
            }
            if (selected == null) {
                if (categories.size > 1) SecondaryTabRow(selectedTabIndex = categories.indexOf(activeCategory)) {
                    categories.forEach { option ->
                        Tab(selected = option == activeCategory, onClick = { category = option; searchOpen = false },
                            text = { Text(stringResource(mailAttachmentCategoryLabel(option))) })
                    }
                }
                if (groups.size > 1) LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(group == null, { group = null }, label = { Text(stringResource(R.string.mail_all_items)) }) }
                    items(groups.keys.toList()) { option ->
                        FilterChip(group == option, { group = option }, label = { Text(stringResource(option.title)) })
                    }
                }
                if (searchOpen) OutlinedTextField(query, { query = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    singleLine = true, label = { Text(stringResource(R.string.game_ui_search)) },
                    trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) {
                        Icon(Icons.Default.Close, stringResource(R.string.game_ui_clear_search))
                    } })
                val viewport = Modifier.fillMaxWidth().weight(1f, fill = false)
                    .pageArrival(activeCategory, position = categories.indexOf(activeCategory))
                key(activeCategory, group, query) {
                    LazyColumn(viewport, contentPadding = PaddingValues(16.dp).withPageBottom(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (visible.isEmpty()) item {
                            Text(stringResource(if (query.isBlank()) R.string.game_ui_no_items else R.string.game_ui_no_matching_items),
                                Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(visible, key = { it.key }) { entry ->
                            val chosen = lines[entry.key]
                            Surface(onClick = { selectedKey = entry.key }, enabled = !busy && entry.enabled && (!full || chosen != null),
                                shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainer) {
                                Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f)) {
                                        MailAttachmentName(entry)
                                        if (chosen != null) Text(mailLineSummary(chosen), color = MaterialTheme.colorScheme.primary,
                                            style = MaterialTheme.typography.labelMedium)
                                    }
                                    if (!entry.mailEquipment) Text("× ${gameNumber(entry.quantity!!.maximum)}",
                                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                val chosenCount = candidates.count { it.key in lines }
                if (chosenCount > 0) Button(onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.mail_finish, chosenCount))
                }
            } else key(selected.key) {
                MailAttachmentQuantityPage(selected, busy, lines[selected.key]) {
                    select(selected.key, it)
                    if (editKey == null) selectedKey = null else onDismiss()
                }
            }
        }
    }
}

/** 在底部面板编辑数量、单价及小计。@receiver ColumnScope 面板内容区。
 * @param entry BazaarSectionsEntry 当前候选。@param busy Boolean 提交中。@param previous MailLine? 已选值。
 * @param select 接收校验后的本地条目。@return Unit。Callers: MailAttachmentPicker。
 */
@Composable
private fun ColumnScope.MailAttachmentQuantityPage(entry: BazaarSectionsEntry, busy: Boolean,
    previous: MailLine?, select: (MailLine) -> Unit) {
    val quantity = entry.quantity ?: return
    var value by rememberSaveable(entry.key) { mutableStateOf((previous?.count ?: quantity.initial).toString()) }
    var price by rememberSaveable(entry.key) { mutableStateOf(previous?.price.orEmpty()) }
    val count = value.toLongOrNull()
    val line = count?.let { MailLine(it, price) }
    val valid = count != null && count in quantity.minimum..quantity.maximum && line?.subtotal != null
    PageWithActions(modifier = Modifier.fillMaxWidth(), containerColor = MaterialTheme.colorScheme.surfaceContainerLow, actions = {
        Button(onClick = { if (valid && !busy) select(requireNotNull(line)) }, enabled = !busy && entry.enabled && valid,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp).heightIn(min = 52.dp)) {
            Text(stringResource(if (previous == null) R.string.mail_attach_add else R.string.mail_attach_apply))
        }
    }) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = pageBottom).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            MailAttachmentName(entry)
            if (entry.details.isNotEmpty()) BazaarFacts(entry.details)
            if (!entry.mailEquipment) MailAttachmentAmountEditor(value, { value = it }, quantity.minimum..quantity.maximum, busy)
            if (entry.key != "attach-credits") MailUnitPrice(price, line, busy) { price = it }
            if (entry.mailProtected) Text(stringResource(R.string.mail_protected_item), color = MaterialTheme.colorScheme.error)
            if (entry.moreDetails.isNotEmpty()) BazaarFacts(entry.moreDetails)
        }
    }
}

/** 输入可选十进制单价，并显示当前行小计。
 * @param price String 原始输入。@param line MailLine? 当前数量与单价。@param busy Boolean 提交中。
 * @param update 单价编辑回调。@return Unit。Callers: MailAttachmentQuantityPage、MailScreen。
 */
@Composable
internal fun MailUnitPrice(price: String, line: MailLine?, busy: Boolean, update: (String) -> Unit) {
    val subtotal = line?.subtotal
    OutlinedTextField(price, update, Modifier.fillMaxWidth(), enabled = !busy,
        singleLine = true, label = { Text(stringResource(R.string.mail_unit)) },
        isError = line != null && subtotal == null,
        supportingText = {
            if (subtotal != null) Text(stringResource(R.string.mail_subtotal, gameNumber(subtotal)))
            else if (line != null) Text(stringResource(R.string.mail_price_error))
        }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done))
}

/** 编辑整封邮件的手动收款金额，确认发信时再提交。
 * @param initial Long 当前金额。@param maximum Long 服务器金额上限。@param busy Boolean 提交中。
 * @param onDismiss 关闭回调。@param apply 更新金额回调。@return Unit。Callers: MailScreen。
 */
@Composable
internal fun MailAttachmentAmountDialog(initial: Long, maximum: Long, busy: Boolean, onDismiss: () -> Unit,
    apply: (Long) -> Unit) {
    var value by rememberSaveable(initial) { mutableStateOf(initial.toString()) }
    val count = value.toLongOrNull()
    val valid = count != null && (count == 0L || count in 10..maximum)
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mail_attach_cod)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MailAttachmentAmountEditor(value, { value = it }, 0L..maximum, busy, cod = true)
                if (!valid) Text(stringResource(R.string.mail_invalid_due, gameNumber(maximum)), color = MaterialTheme.colorScheme.error)
                else Text(stringResource(R.string.mail_attach_cod_zero),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = { if (valid && !busy) apply(count!!) }, enabled = !busy && valid) {
            Text(stringResource(R.string.mail_attach_apply))
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.game_ui_cancel)) } },
    )
}

/** 编辑附件数量或整封邮件的收款金额。
 * @param value String 当前输入。@param onValueChange 输入回调。@param range LongRange 允许范围。
 * @param busy Boolean 是否提交中。@param cod Boolean 是否为收款金额。
 * @return Unit。Callers: MailAttachmentAmountDialog、MailAttachmentQuantityPage。
 */
@Composable
private fun MailAttachmentAmountEditor(value: String, onValueChange: (String) -> Unit,
    range: LongRange, busy: Boolean, cod: Boolean = false) {
    val count = value.toLongOrNull()
    val valid = count != null && count in range
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!cod) FilledTonalIconButton(onClick = { onValueChange(((count ?: range.first) - 1).coerceAtLeast(range.first).toString()) },
                enabled = !busy && (count ?: range.first) > range.first, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Remove, stringResource(R.string.game_ui_decrease_quantity))
            }
            OutlinedTextField(value, { if (it.all(Char::isDigit)) onValueChange(it) }, modifier = Modifier.weight(1f),
                label = { Text(stringResource(if (cod) R.string.mail_attach_credits else R.string.game_ui_quantity)) },
                singleLine = true, enabled = !busy, isError = value.isNotBlank() && !valid,
                textStyle = MaterialTheme.typography.titleMedium.copy(textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }))
            if (!cod) FilledTonalIconButton(onClick = { onValueChange(((count ?: 0).coerceAtMost(range.last - 1) + 1).toString()) },
                enabled = !busy && (count ?: 0) < range.last, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Default.Add, stringResource(R.string.game_ui_increase_quantity))
            }
        }
        if (range.last != Long.MAX_VALUE) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.mail_attach_maximum, gameNumber(range.last)), Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (!cod) TextButton(onClick = { onValueChange(range.last.toString()); focus.clearFocus() }, enabled = !busy) {
                Text(stringResource(R.string.mail_attach_all))
            }
        }
    }
}

private val BazaarSectionsEntry.mailEquipment: Boolean
    get() = category == "装备" || originalEquipmentName != null

/** 将堆叠数量和道具译名组合为附件标题。
 * @param title String 附件全名。@param name String 道具原名。
 * @return String 本地化标题。Callers: MailAttachmentName、BazaarDetailsDialog。
 */
@Composable
internal fun mailItemTitle(title: String, name: String): String =
    title.removeSuffix(name) + LocalGameTranslator.current.itemTerm(name)

/** 以原始道具名选择图标，保留附件数量和装备专用排版。
 * @param entry BazaarSectionsEntry，已附加条目或候选条目。@param modifier Modifier，外层布局约束。
 * @return Unit。Callers: MailAttachmentRow、MailAttachmentPicker、MailAttachmentQuantityPage、MailScreen、MailReview。
 */
@Composable
internal fun MailAttachmentName(entry: BazaarSectionsEntry, modifier: Modifier = Modifier) {
    if (entry.mailEquipment) EquipmentNameText(entry.title, modifier, originalName = entry.originalEquipmentName,
        style = MaterialTheme.typography.bodyLarge)
    else if (entry.mailItemName != null) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ItemArtwork(entry.mailItemName, entry.category, Modifier.size(28.dp))
            Text(mailItemTitle(entry.title, entry.mailItemName), style = MaterialTheme.typography.bodyLarge)
        }
    } else Text(gameText(entry.title), modifier, style = MaterialTheme.typography.bodyLarge)
}

private fun mailAttachmentCategoryLabel(category: String): Int = when (category) {
    "装备" -> R.string.mail_attach_equipment
    "货币" -> R.string.mail_attach_currency
    else -> R.string.mail_attach_items
}
