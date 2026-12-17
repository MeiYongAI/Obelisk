package com.mitahv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.BazaarSectionsPage
import com.mitahv.mobile.model.BazaarSectionsEntry
import com.mitahv.mobile.model.ShrineOrder
import com.mitahv.mobile.model.shrineField

/** 显示献祭物品、持有数量和可选奖励。
 * @param page BazaarSectionsPage，当前献祭页面。@param access PageInteraction，操作权限。
 * @param onOffer (ShrineOrder) -> Unit，提交献祭。@param responseRevision Int，响应版本。
 * @param progress String?，批量献祭进度。@param onStop (() -> Unit)?，停止批量操作。
 * @return Unit，无返回值。Callers: MainActivity.kt:GameShell。
 */
@Composable
internal fun ShrineScreen(page: BazaarSectionsPage, access: PageInteraction,
    onOffer: (ShrineOrder) -> Unit, responseRevision: Int, progress: String?, onStop: (() -> Unit)?) {
    val offerings = page.sections.firstOrNull { it.title == page.route.label }
    val rules = page.sections.firstNotNullOfOrNull { group -> group.entries.find { it.key == "shrine-rules" } }
    var rulesOpen by remember { mutableStateOf(false) }
    var rewardFor by rememberSaveable(responseRevision) { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp).withPageBottom()) {
        if (progress != null) item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(progress, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (onStop != null) TextButton(onClick = onStop) { Text(stringResource(R.string.shrine_stop)) }
            }
        }
        items(page.messages) { message ->
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.medium) {
                Text(messageText(message), Modifier.fillMaxWidth().padding(12.dp))
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                offerings?.facts.orEmpty().forEach { (label, value) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(messageText(label), style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(value, style = MaterialTheme.typography.titleMedium)
                    }
                }
                if (rules != null) IconButton(onClick = { rulesOpen = true }) {
                    Icon(Icons.Outlined.Info, messageText(rules.title))
                }
            }
        }
        if (!offerings?.emptyText.isNullOrBlank()) item {
            Text(messageText(offerings!!.emptyText), Modifier.padding(vertical = 16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!offerings?.entries.isNullOrEmpty()) item {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.shrine_offering), Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.labelLarge)
                Text(stringResource(R.string.shrine_count), style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.width(18.dp))
            }
            HorizontalDivider()
        }
        items(offerings?.entries.orEmpty(), key = { it.key }) { entry ->
            val enabled = entry.enabled && (access.allows(entry.action) || entry.choices.any(access::allows))
            Row(Modifier.fillMaxWidth().clickable(enabled = enabled) {
                rewardFor = entry.key
            }.heightIn(min = 52.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ItemArtwork(entry.title, entry.category, Modifier.size(32.dp))
                Text(messageText(entry.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                    color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(entry.details.firstOrNull()?.second.orEmpty(), style = MaterialTheme.typography.bodyMedium,
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                if (enabled) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary)
                else Spacer(Modifier.width(18.dp))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
    }
    if (rulesOpen && rules != null) BazaarDetailsDialog(rules.title, rules.moreDetails) { rulesOpen = false }
    offerings?.entries?.firstOrNull { it.key == rewardFor && it.enabled }?.let { entry ->
        ShrineOfferSheet(entry, access, onDismiss = { rewardFor = null }) { order ->
            rewardFor = null
            onOffer(order)
        }
    }
}

/** Shows category selection, the selected reward and the quantity editor.
 * @param entry BazaarSectionsEntry chosen offering. @param access PageInteraction permissions. @param onDismiss () -> Unit closing the sheet.
 * @param onOffer (ShrineOrder) -> Unit accepting the chosen reward. @return Unit. Callers: ShrineScreen.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ShrineOfferSheet(entry: BazaarSectionsEntry, access: PageInteraction,
    onDismiss: () -> Unit, onOffer: (ShrineOrder) -> Unit) {
    val stock = entry.offering ?: return
    val groups = remember(entry) {
        (entry.choices + listOfNotNull(entry.action)).groupBy { action ->
            when (action.shrineField("select_reward_type")) {
                "armor_cloth" -> R.string.shrine_cloth
                "armor_light" -> R.string.shrine_light
                "armor_heavy" -> R.string.shrine_heavy
                else -> R.string.shrine_weapons
            }
        }
    }
    if (groups.isEmpty()) return
    var category by rememberSaveable(entry.key) { mutableIntStateOf(groups.keys.first()) }
    val options = groups[category] ?: groups.values.first()
    var selectedIndex by rememberSaveable(entry.key, category) { mutableIntStateOf(0) }
    val selected = options.getOrNull(selectedIndex) ?: options.first()
    var quantity by rememberSaveable(entry.key) { mutableStateOf("1") }
    val count = quantity.toLongOrNull()?.takeIf { it in 1..stock.maximum }
    val title = messageText(entry.title)
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    PageBottomSheet(onDismissRequest = onDismiss, sheetState = sheet,
        modifier = Modifier.semantics { paneTitle = title }) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp).padding(bottom = pageBottom + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ItemArtwork(entry.title, entry.category, Modifier.size(36.dp))
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            }
            if (groups.size > 1) MotionSegments(groups.keys.map { stringResource(it) }, groups.keys.indexOf(category)) {
                category = groups.keys.elementAt(it)
            }
            if (options.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEachIndexed { index, action ->
                    FilterChip(selected = selected == action, onClick = { selectedIndex = index },
                        label = { Text(messageText(action.label)) })
                }
            } else Text(messageText(selected.label), style = MaterialTheme.typography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(quantity, { value -> if (value.all { it in '0'..'9' }) quantity = value },
                    modifier = Modifier.weight(1f), label = { Text(stringResource(R.string.shrine_times)) },
                    singleLine = true, isError = quantity.isNotBlank() && count == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                TextButton(onClick = { quantity = stock.maximum.toString() }) {
                    Text(stringResource(R.string.game_ui_maximum_quantity, stock.maximum))
                }
            }
            Button(enabled = count != null && access.allows(selected), onClick = {
                if (count != null) onOffer(ShrineOrder(entry.key, selected.shrineField("select_reward_type").orEmpty(),
                    selected.shrineField("select_reward_slot").orEmpty(), count))
            }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(if (count != null) stringResource(R.string.shrine_offer_cost, count, count * stock.perOffering)
                    else stringResource(R.string.shrine_offer))
            }
        }
    }
}
