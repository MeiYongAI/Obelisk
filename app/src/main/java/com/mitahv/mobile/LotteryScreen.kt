package com.mitahv.mobile

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import java.text.NumberFormat
import java.time.MonthDay
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import okhttp3.HttpUrl

private enum class LotteryDialog { Prize, Rules, Tickets, Jump, Search }
private val drawingDate = Regex("""Grand Prize for ([A-Za-z]+ \d{1,2})(?:st|nd|rd|th)?:?""")
private val rewardQuantity = Regex("""([\d,]+) (.+)""")

/** Shows the current draw or a historical draw with its applicable ticket actions.
 * @param page BazaarSectionsPage containing prize and ticket information.
 * @param access PageInteraction controlling navigation and submissions.
 * @param loadDraw Suspending (HttpUrl) -> LotteryDraw fetching a selected draw.
 * @param onAction (NativeAction) -> Unit dispatching an operation or navigation request.
 * @return Unit. Callers: MainActivity.kt:GameShell.
 */
@Composable
internal fun LotteryScreen(page: BazaarSectionsPage, access: PageInteraction, loadDraw: suspend (HttpUrl) -> LotteryDraw,
    onAction: (NativeAction) -> Unit) {
    val facts = page.sections.firstOrNull()?.facts.orEmpty()
    val entries = page.sections.flatMap { it.entries }
    val prize = entries.firstOrNull { it.key == "lottery-prize" }
    val rules = entries.firstOrNull { it.key == "lottery-rules" }
    val tickets = entries.firstOrNull { it.key == "tickets" }
    val golden = page.actions.firstOrNull { ("golden_tickets" to "1") in it.fields }
    val optOut = page.actions.firstOrNull { ("prize_optout" to "1") in it.fields }
    val date = facts.firstOrNull { it.second.startsWith("Grand Prize for ") }?.second
    val status = facts.firstOrNull { it.second.startsWith("Today's ") }?.second
    val counts = facts.firstOrNull { it.first == "持有 / 已售" }?.second?.split(" / ", limit = 2)
    val stock = facts.firstOrNull { it.first == "Golden Lottery Tickets" }?.second
    val hasWinner = prize?.details.orEmpty().any { it.first.isNotEmpty() && it.second.isNotBlank() && it.second != "TBD" }
    val history = hasWinner || page.links.any { it.label == "Current Drawing" }
    val draw = page.lottery
    var dialog by rememberSaveable(page.route, draw?.number, date, prize?.title, history) { mutableStateOf<LotteryDialog?>(null) }
    var query by rememberSaveable(draw?.base?.toString()) { mutableStateOf("") }
    fun openDraw(result: LotteryDraw) {
        dialog = null
        if (access.canNavigate && draw?.number != result.number) {
            onAction(NativeAction(if (result.historic) result.url(result.number) else result.base, "GET", label = result.number.toString()))
        }
    }
    if (dialog == LotteryDialog.Search && draw != null) {
        LotteryHistorySearch(draw, query, { query = it }, loadDraw, access.canNavigate, { dialog = null }, ::openDraw)
        return
    }
    val buyable = tickets?.enabled == true && access.allows(tickets.quantity?.action)
    val footer = !history || draw != null || counts != null || page.links.isNotEmpty()
    PageWithActions(showActions = footer, actions = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
            if (counts?.size == 2) Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.lottery_held, counts[0]), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.lottery_sold, counts[1]), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                if (draw != null) IconButton(onClick = { dialog = LotteryDialog.Search }, enabled = access.canNavigate) {
                    Icon(Icons.Default.Search, stringResource(R.string.lottery_search))
                }
                val previous = page.links.firstOrNull { it.label == "上一期" }
                if (draw != null) {
                    IconButton(onClick = { previous?.let { onAction(it.action) } }, enabled = access.allows(previous?.action)) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, messageText("上一期"))
                    }
                    TextButton(onClick = { dialog = LotteryDialog.Jump }, enabled = access.canNavigate,
                        contentPadding = PaddingValues(horizontal = 4.dp)) { Text(stringResource(R.string.lottery_period, draw.number)) }
                }
                for (link in page.links.filterNot { draw != null && it == previous }) {
                    if (draw != null && link.label == "下一期") {
                        IconButton(onClick = { onAction(link.action) }, enabled = access.allows(link.action)) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, messageText(link.label))
                        }
                        continue
                    }
                    TextButton(onClick = { onAction(link.action) }, enabled = access.allows(link.action),
                        modifier = if (history) Modifier.weight(1f) else Modifier) {
                        Text(if (link.label == "Current Drawing") stringResource(R.string.lottery_current) else messageText(link.label))
                    }
                }
                if (!history && (tickets != null || golden != null)) {
                    val unitCost = tickets?.quantity?.unitCost
                    val label = when {
                        unitCost == null -> stringResource(R.string.lottery_buy)
                        else -> stringResource(R.string.lottery_buy_price, NumberFormat.getIntegerInstance(LocalConfiguration.current.locales[0]).format(unitCost))
                    }
                    Button(onClick = { dialog = LotteryDialog.Tickets }, enabled = access.canNavigate,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(label) }
                }
            }
        }
    }) {
        key(page.route, date, prize?.title) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp).withPageBottom()) {
                items(page.messages) { Text(messageText(it), Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.primary) }
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                            if (date != null) Text(lotteryDateLabel(date), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                            if (status != null) {
                                val label = when {
                                    history && hasWinner -> stringResource(R.string.lottery_drawn)
                                    status == "Today's ticket sale is closed." -> stringResource(R.string.lottery_closed)
                                    else -> messageText(status).trimEnd('.', '。', ' ')
                                }
                                Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (rules != null) TextButton(onClick = { dialog = LotteryDialog.Rules }) { Text(messageText(rules.title)) }
                    }
                }
                if (prize != null) item {
                    val canInspect = prize.readout != null || prize.details.any { it.first.isEmpty() } || optOut != null
                    Surface(Modifier.fillMaxWidth().padding(vertical = 4.dp), shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.then(if (canInspect) Modifier.clickable(role = Role.Button) { dialog = LotteryDialog.Prize } else Modifier)
                            .padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(stringResource(R.string.lottery_grand), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                EquipmentNameText(prize.title, Modifier.weight(1f), originalName = prize.originalEquipmentName, style = MaterialTheme.typography.titleMedium)
                                if (canInspect) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp))
                            }
                            for ((label, winner) in prize.details.filter { it.first.isNotEmpty() }) {
                                Text("${messageText(label)}　${winnerText(winner)}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                val runners = entries.filter { it.key.startsWith("lottery-result-") }
                items(runners, key = { it.key }) { entry ->
                    val reward = entry.details.firstOrNull { it.first.isEmpty() }?.second.orEmpty()
                    val match = rewardQuantity.matchEntire(reward)
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 4.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(messageText(entry.title), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(messageText(match?.groupValues?.get(2) ?: reward), style = MaterialTheme.typography.bodyMedium)
                            entry.details.firstOrNull { it.first == "Winner" }?.let {
                                Text(winnerText(it.second), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (match != null) Text("× ${match.groupValues[1]}", style = MaterialTheme.typography.labelLarge)
                    }
                    if (entry != runners.last()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
    val dismiss = { dialog = null }
    val act: (NativeAction) -> Unit = { dismiss(); onAction(it) }
    when (dialog) {
        LotteryDialog.Jump -> draw?.let { LotteryJumpDialog(it, loadDraw, access.canNavigate, dismiss, ::openDraw) }
        LotteryDialog.Search -> Unit
        LotteryDialog.Rules -> rules?.let { BazaarDetailsDialog(it.title, it.moreDetails, onDismiss = dismiss) }
        LotteryDialog.Prize -> if (prize != null) LotteryPrizeDetails(prize, optOut, access, dismiss, act)
        LotteryDialog.Tickets -> {
            val quantity = tickets?.quantity
            val stockRow: @Composable () -> Unit = {
                HorizontalDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.lottery_golden_stock, stock ?: "—"), Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { golden?.let(act) }, enabled = access.allows(golden) && stock != "0") {
                        Text(messageText("使用 Golden Lottery Ticket"))
                    }
                }
            }
            if (quantity != null) {
                BazaarQuantityDialog(tickets, quantity, !buyable, onDismiss = dismiss, extraContent = stockRow) { act(quantity.submit(it)) }
            } else {
                AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.lottery_buy)) }, text = stockRow,
                    confirmButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.app_close)) } })
            }
        }
        null -> Unit
    }
}

@Composable
private fun winnerText(winner: String) = if (winner == "TBD") messageText(winner) else winner

@Composable
private fun lotteryDateLabel(title: String): String {
    val source = drawingDate.matchEntire(title)?.groupValues?.get(1) ?: return messageText(title)
    val locale = LocalConfiguration.current.locales[0]
    return remember(source, locale) {
        try {
            val date = MonthDay.parse(source, DateTimeFormatter.ofPattern("MMMM d", Locale.ENGLISH))
            date.format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "MMMMd"), locale))
        } catch (_: DateTimeParseException) { source }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LotteryPrizeDetails(prize: BazaarSectionsEntry, optOut: NativeAction?, access: PageInteraction,
    onDismiss: () -> Unit, onAction: (NativeAction) -> Unit) {
    val controls: @Composable () -> Unit = {
        Column {
            prize.details.filter { it.first.isEmpty() }.forEach { Text(messageText(it.second), style = MaterialTheme.typography.bodySmall) }
            if (optOut != null) TextButton(onClick = { onAction(optOut) }, enabled = access.allows(optOut)) { Text(messageText(optOut.label)) }
        }
    }
    if (prize.readout == null) {
        AlertDialog(onDismissRequest = onDismiss, title = { EquipmentNameText(prize.title) }, text = controls,
            confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_close)) } })
    } else {
        val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
        PageBottomSheet(onDismiss, sheet, containerColor = MaterialTheme.colorScheme.surface) {
            EquipmentReadoutContent(prize.title, prize.originalEquipmentName, prize.readout, onDismiss,
                extraContent = controls.takeIf { optOut != null || prize.details.any { it.first.isEmpty() } })
        }
    }
}
