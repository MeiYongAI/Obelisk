package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.mitahv.mobile.data.*
import com.mitahv.mobile.i18n.rememberGalleryText
import kotlinx.coroutines.launch
import java.io.IOException
import java.math.BigDecimal
import java.text.NumberFormat

/** 读取钱包选中的图库账户页并处理显式确认的交易。
 * @param destination 所选功能。@param client 当前账号的图库客户端。
 * @param onBack 返回钱包。@return Unit。Callers: ObeliskApp。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GalleryAccountScreen(destination: GalleryDestination, client: GalleryAccountClient, onBack: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val translate = rememberGalleryText(destination.url.toString())
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) {
        NumberFormat.getNumberInstance(locale).apply {
            maximumFractionDigits = 2
            minimumFractionDigits = 0
        }
    }
    val scope = rememberCoroutineScope()
    var number by rememberSaveable { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    var page by remember(client, number, attempt) { mutableStateOf<GalleryPage?>(null) }
    var error by remember(client, number, attempt) { mutableStateOf<String?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var order by remember(page) { mutableStateOf<GalleryOrderForm?>(null) }
    var confirmation by remember(page) { mutableStateOf<GalleryConfirmation?>(null) }
    LaunchedEffect(client, number, attempt) {
        try {
            page = client.load(destination, number)
        } catch (failure: IOException) {
            error = failureMessage(failure, context)
        }
    }
    Dialog(onDismissRequest = { if (!submitting) onBack() }, properties = DialogProperties(
        usePlatformDefaultWidth = false, decorFitsSystemWindows = false, securePolicy = SecureFlagPolicy.SecureOn)) {
        val content = page?.content
        Scaffold(contentWindowInsets = pageFrameInsets, topBar = {
            TopAppBar(title = { Text(stringResource(destination.title)) }, navigationIcon = {
                IconButton(onClick = onBack, enabled = !submitting) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back))
                }
            }, actions = {
                IconButton(onClick = { attempt++ }, enabled = !submitting && (page != null || error != null)) {
                    Icon(Icons.Default.Refresh, stringResource(R.string.app_refresh_page))
                }
            })
        }, bottomBar = {
            if (content is GalleryContent.Exchange || content is GalleryContent.Log && (number > 0 || content.next != null)) {
                BottomAppBar(containerColor = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(
                            Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (content is GalleryContent.Exchange) {
                                FilledTonalButton(onClick = { order = content.sell },
                                    enabled = !submitting && error == null, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(R.string.gallery_sell))
                                }
                                Button(onClick = { order = content.buy }, enabled = !submitting && error == null,
                                    modifier = Modifier.weight(1f)) { Text(stringResource(R.string.gallery_buy)) }
                            } else if (content is GalleryContent.Log) {
                                TextButton(onClick = { number-- }, enabled = number > 0) {
                                    Text(stringResource(R.string.gallery_previous))
                                }
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    Text(stringResource(R.string.gallery_page, number + 1))
                                }
                                TextButton(onClick = { number++ }, enabled = content.next != null) {
                                    Text(stringResource(R.string.gallery_next))
                                }
                            }
                        }
                    }
                }
            }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (submitting || page == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                error?.let {
                    Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.app_refresh)) }
                }
                page?.notice?.takeIf(String::isNotBlank)?.let { Text(translate(it), Modifier.padding(12.dp)) }
                key(number) {
                    when (content) {
                        is GalleryContent.Log -> GalleryLog(content, destination == GalleryDestination.Karma, numbers, translate)
                        is GalleryContent.Exchange -> GalleryExchange(content, translate)
                        is GalleryContent.Perks -> GalleryPerks(content, !submitting && error == null, numbers, translate) { perk ->
                            val price = resources.getString(R.string.gallery_hath, numbers.format(perk.price))
                            val remaining = content.balance?.subtract(perk.price)?.let {
                                resources.getString(R.string.gallery_remaining_hath, numbers.format(it))
                            }
                            confirmation = GalleryConfirmation(resources.getString(R.string.gallery_purchase_confirm, translate(perk.name), price),
                                requireNotNull(perk.purchase), remaining)
                        }
                        null -> Unit
                    }
                }
            }
        }
        order?.let { form -> GalleryOrderDialog(form, destination.unit, translate, onDismiss = { order = null }) {
            order = null
            confirmation = it
        } }
        confirmation?.let { pending ->
            AlertDialog(onDismissRequest = { confirmation = null }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(pending.description, style = MaterialTheme.typography.bodyLarge)
                    pending.remaining?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            },
                confirmButton = { Button(onClick = {
                    if (!submitting && confirmation === pending) {
                        confirmation = null
                        submitting = true
                        scope.launch {
                            try {
                                page = client.load(destination, body = pending.body)
                            } catch (failure: IOException) {
                                error = resources.getString(R.string.app_submission_unconfirmed, failureMessage(failure, context))
                            } finally {
                                submitting = false
                            }
                        }
                    }
                }) { Text(stringResource(R.string.app_confirm)) } },
                dismissButton = { TextButton(onClick = { confirmation = null }) { Text(stringResource(R.string.app_cancel)) } })
        }
    }
}

private class GalleryConfirmation(val description: String, val body: okhttp3.FormBody, val remaining: String? = null)

/** 将账户余额和币种标签放在同一条背景内，空间不足时金额可换行。
 * @param label 余额所属币种。@param amount 当前账户的金额。@param icon 币种图标。
 * @return Unit。Callers: GalleryPerks、GalleryLog。
 */
@Composable
private fun GalleryBalance(label: String, amount: String, icon: ImageVector) {
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), color = colors.secondaryContainer, contentColor = colors.onSecondaryContainer,
        shape = MaterialTheme.shapes.large) {
        FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.padding(end = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(20.dp))
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
            Text(amount, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
        }
    }
}

/** 按服务器日期分组显示金额、时间和原始 Karma 附言。
 * @param log 当前页记录。@param karma 是否展示 Karma 字段。@param translate 系统明细翻译函数。
 * @return Unit。Callers: GalleryAccountScreen。
 */
@Composable
private fun GalleryLog(log: GalleryContent.Log, karma: Boolean, numbers: NumberFormat, translate: (String) -> String) {
    val colors = MaterialTheme.colorScheme
    LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxWidth(), contentPadding = PaddingValues(16.dp).withPageBottom()) {
        log.total?.let { total -> item {
            GalleryBalance(stringResource(R.string.gallery_karma_total), numbers.format(total), Icons.Filled.Star)
        } }
        if (log.rows.isEmpty()) item { Text(stringResource(R.string.gallery_empty), Modifier.padding(vertical = 16.dp)) }
        itemsIndexed(log.rows) { index, row ->
            val date = row[0].substringBeforeLast(' ', "")
            if (date.isNotEmpty() && date != log.rows.getOrNull(index - 1)?.first()?.substringBeforeLast(' ', "")) {
                Text(date, Modifier.padding(top = 16.dp, bottom = 4.dp), style = MaterialTheme.typography.titleSmall,
                    color = colors.primary)
            }
            val author = if (karma) stringResource(R.string.gallery_author, row[2]) else ""
            val subject = karma && row[3].isNotBlank() && row[3] != "-"
            val title = when {
                subject -> row[3]
                karma -> author
                else -> translate(row[2])
            }
            Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        row[1],
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        color = when {
                            row[1].startsWith("-") -> colors.error
                            row[1].startsWith("+") -> colors.primary
                            else -> colors.onSurface
                        },
                    )
                }
                if (karma && row[4].isNotBlank()) Text(row[4], style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (subject) Text(author, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                    Text(row[0].substringAfterLast(' '), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                }
            }
            if (index < log.rows.lastIndex) HorizontalDivider(color = colors.outlineVariant)
        }
    }
}

/** 用相同的行列顺序对照两个时间段的行情，保留服务器的行情说明。
 * @param periods 按页面顺序排列的 8 小时和 24 小时数据。@param translate 当前交易所的翻译函数。
 * @return Unit。Callers: GalleryExchange。
 */
@Composable
private fun GalleryMarketStats(periods: List<GalleryPeriod>, translate: (String) -> String) {
    val (short, long) = periods
    val comparable = short.metrics.isNotEmpty() && short.metrics.map { it.first } == long.metrics.map { it.first }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (comparable) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.weight(.8f))
                    for (hours in listOf(8, 24)) {
                        Text(pluralStringResource(R.plurals.gallery_period, hours, hours), Modifier.weight(1f),
                            textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge)
                    }
                }
                HorizontalDivider()
                short.metrics.forEachIndexed { index, (label, value) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(translate("$label:").trimEnd(':', '：'), Modifier.weight(.8f), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        for (amount in listOf(value, long.metrics[index].second)) {
                            Text(amount, Modifier.weight(1f), textAlign = TextAlign.End,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"))
                        }
                    }
                }
            } else {
                periods.forEachIndexed { index, period ->
                    val hours = if (index == 0) 8 else 24
                    Text(pluralStringResource(R.plurals.gallery_period, hours, hours), style = MaterialTheme.typography.labelLarge)
                    Text(translate(period.summary), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** 展示时间段对照、买卖盘和逐笔成交。
 * @param exchange 当前交易所行情。@param translate 翻译服务器行情字段。@return Unit。Callers: GalleryAccountScreen。
 */
@Composable
private fun GalleryExchange(exchange: GalleryContent.Exchange, translate: (String) -> String) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            listOf(R.string.gallery_market, R.string.gallery_trades).forEachIndexed { i, label ->
                Tab(selected = i == tab, onClick = { tab = i }, text = { Text(stringResource(label)) })
            }
        }
        val viewport = Modifier.pageArrival(tab, position = tab)
        key(tab) {
            LazyColumn(viewport, contentPadding = PaddingValues(16.dp)) {
                if (tab == 0) {
                    item { GalleryMarketStats(exchange.periods, translate) }
                    item {
                        Row(Modifier.padding(top = 20.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            listOf(R.string.gallery_bids, R.string.gallery_asks).forEach { label ->
                                Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                        HorizontalDivider()
                    }
                    if (exchange.bids.isEmpty() && exchange.asks.isEmpty()) item {
                        Text(stringResource(R.string.gallery_empty), Modifier.padding(vertical = 16.dp))
                    }
                    items(maxOf(exchange.bids.size, exchange.asks.size)) { i ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            listOf(exchange.bids.getOrNull(i), exchange.asks.getOrNull(i)).forEach { offer ->
                                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                                    if (offer != null) {
                                        Text(offer[2], style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
                                        Text(offer[0], style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                    }
                } else {
                    if (exchange.trades.isEmpty()) item { Text(stringResource(R.string.gallery_empty)) }
                    items(exchange.trades) { trade ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(trade[3], Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                Text(trade[4], style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"))
                            }
                            Text(stringResource(R.string.gallery_parties, trade[1], trade[2]), style = MaterialTheme.typography.bodyMedium)
                            Text(trade[0], style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                        HorizontalDivider(color = colors.outlineVariant)
                    }
                }
            }
        }
    }
}

/** 展示可用余额和筛选后的特权，购买按钮包含实际价格。
 * @param perks 实时目录和余额。@param enabled 当前是否允许购买。@param numbers 界面语言的金额格式。
 * @param translate 翻译特权名称与说明。@param onBuy 打开购买确认。
 * @return Unit。Callers: GalleryAccountScreen。
 */
@Composable
private fun GalleryPerks(perks: GalleryContent.Perks, enabled: Boolean, numbers: NumberFormat,
    translate: (String) -> String, onBuy: (GalleryPerk) -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val rows = remember(perks, tab) { when (tab) {
        1 -> perks.rows.filter { it.purchase != null }
        2 -> perks.rows.filter { it.status.isNotBlank() }
        else -> perks.rows
    } }
    val colors = MaterialTheme.colorScheme
    val viewport = Modifier.widthIn(max = 720.dp).fillMaxWidth().pageArrival(tab, position = tab)
    key(tab) {
        LazyColumn(viewport, contentPadding = PaddingValues(bottom = 16.dp).withPageBottom()) {
            perks.balance?.let { balance -> item {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    GalleryBalance(stringResource(R.string.gallery_hath_balance), numbers.format(balance), Icons.Filled.AccountBalanceWallet)
                }
            } }
            stickyHeader {
                PrimaryTabRow(selectedTabIndex = tab, containerColor = colors.surface) {
                    listOf(R.string.gallery_all, R.string.gallery_available, R.string.gallery_owned).forEachIndexed { i, label ->
                        Tab(selected = i == tab, onClick = { tab = i }, text = { Text(stringResource(label)) })
                    }
                }
            }
            if (rows.isEmpty()) item { Text(stringResource(R.string.gallery_empty), Modifier.padding(16.dp)) }
            items(rows, key = { it.name }) { perk ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(translate(perk.name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (perk.status.isNotBlank()) {
                            Icon(Icons.Filled.Check, stringResource(R.string.gallery_owned), Modifier.size(20.dp), tint = colors.primary)
                        }
                    }
                    Text(translate(perk.description), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    val price = stringResource(R.string.gallery_hath, numbers.format(perk.price))
                    if (perk.purchase != null) {
                        FilledTonalButton(onClick = { onBuy(perk) }, enabled = enabled, modifier = Modifier.align(Alignment.End)) {
                            Text(stringResource(R.string.gallery_purchase_price, price))
                        }
                    } else {
                        Text(price, style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                    }
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
            }
        }
    }
}

/** 编辑买卖数量与限价，核对时按对应货币单位显示总价。
 * @param form 当前服务端订单。@param unit 订单单位 Hath 或 kGP。
 * @param translate 翻译可用余额。
 * @param onDismiss 关闭编辑。@param onReview 打开最终确认。
 * @return Unit。Callers: GalleryAccountScreen。
 */
@Composable
private fun GalleryOrderDialog(form: GalleryOrderForm, unit: String, translate: (String) -> String, onDismiss: () -> Unit,
    onReview: (GalleryConfirmation) -> Unit) {
    var count by rememberSaveable { mutableStateOf(form.count.takeUnless { it == "0" }.orEmpty()) }
    var price by rememberSaveable { mutableStateOf(form.price.takeUnless { it == "0" }.orEmpty()) }
    val resources = LocalResources.current
    val buy = form.side == OrderSide.Buy
    val body = form.order(count, price)
    val total = if (body != null) count.toLong() * price.toLong() else null
    val totalText = total?.let { stringResource(R.string.gallery_total, NumberFormat.getIntegerInstance().format(it)) }
    val cancelLabel = stringResource(if (buy) R.string.gallery_cancel_bid else R.string.gallery_cancel_ask)
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(if (buy) R.string.gallery_buy_asset else R.string.gallery_sell_asset, unit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(translate(form.balance), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(count, { if (it.length <= form.countLimit && it.all { ch -> ch in '0'..'9' }) count = it },
                    singleLine = true, label = { Text(stringResource(R.string.gallery_quantity, unit)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(price, { if (it.length <= form.priceLimit && it.all { ch -> ch in '0'..'9' }) price = it },
                    singleLine = true, label = { Text(stringResource(R.string.gallery_price)) },
                supportingText = {
                    Text(pluralStringResource(R.plurals.gallery_minimum, form.side.minimum, form.side.minimum))
                },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                if (totalText != null && total > 0) Text(totalText, style = MaterialTheme.typography.titleSmall)
                TextButton(onClick = {
                    onReview(GalleryConfirmation(resources.getString(R.string.gallery_cancel_confirm, cancelLabel, unit),
                        requireNotNull(form.order("0", "0"))))
                }) { Text(cancelLabel) }
            }
        }, confirmButton = { Button(enabled = body != null && total != null && total > 0, onClick = {
            val message = resources.getString(if (buy) R.string.gallery_bid_confirm else R.string.gallery_ask_confirm, count, unit, price)
            onReview(GalleryConfirmation("$message\n$totalText", requireNotNull(body)))
        }) { Text(stringResource(R.string.gallery_review)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_cancel)) } })
}
