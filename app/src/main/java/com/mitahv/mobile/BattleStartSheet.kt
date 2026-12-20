package com.mitahv.mobile

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.i18n.gameActionText
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.model.NativeAction
import kotlinx.coroutines.launch
import java.io.IOException

internal val LocalBattleCheck = staticCompositionLocalOf<BattleCheckReader?> { null }

/** 同一窗口核对入场条件、补给和装备。读取状态不阻塞开战，交易提交期间锁定窗口。
 * @param title String 挑战标题。@param enabled Boolean 宿主是否允许入场。
 * @param startLabel String 主操作文字。@param onStart () -> Unit 提交当前挑战。
 * @param onDismiss () -> Unit 关闭窗口。@param world HvWorld? 待进入的世界，暂无遭遇时为空。
 * @param locked Boolean 宿主正在检查遭遇或入场。@param secondaryLabel String 次操作文字。
 * @param onSecondary () -> Unit 取消或重新查询遭遇。@param details 可组合函数，显示挑战条件与提示。
 * @return Unit。Callers: ArenaScreen、StartBattleButton、EncounterDialog。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BattleStartSheet(
    title: String, enabled: Boolean, startLabel: String, onStart: () -> Unit, onDismiss: () -> Unit,
    world: HvWorld? = LocalBattleCheck.current?.world, locked: Boolean = false,
    secondaryLabel: String = stringResource(R.string.game_ui_cancel), onSecondary: () -> Unit = onDismiss,
    details: @Composable () -> Unit,
) {
    val reader = LocalBattleCheck.current
    val submitting = remember { mutableStateOf(false) }
    val blocked by rememberUpdatedState(locked || submitting.value)
    val state = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { it != SheetValue.Hidden || !blocked })
    PageBottomSheet(onDismissRequest = { if (!blocked) onDismiss() }, sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface) {
        PageWithActions(modifier = Modifier.fillMaxWidth(), actions = {
            HorizontalDivider()
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onSecondary, enabled = !blocked) { Text(secondaryLabel) }
                Button(onClick = { if (!submitting.value && !locked) onStart() }, enabled = enabled && !blocked,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text(startLabel) }
            }
        }) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                if (world != null) Text(gameText(world.label), style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary)
            }
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                details()
                if (reader != null && world != null) key(reader, world) {
                    BattlePreparation(reader, world, locked, submitting)
                }
            }
        }
    }
}

/** 在入场窗口内读取装备和药品，按用户确认的表单交易并刷新。
 * @param reader BattleCheckReader 本账号读取器。@param world HvWorld 战斗所属世界。
 * @param locked Boolean 宿主是否禁止交易。@param submitting MutableState<Boolean> 与开战操作共享的交易状态。
 * @return Unit。Callers: BattleStartSheet。
 */
@Composable
private fun BattlePreparation(reader: BattleCheckReader, world: HvWorld, locked: Boolean, submitting: MutableState<Boolean>) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    var supplies by remember(refresh) { mutableStateOf<List<Supply>?>(null) }
    var equipment by remember(refresh) { mutableStateOf<List<CheckedSlot>?>(null) }
    var check by remember(refresh) { mutableStateOf<BattleCheck?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var messages by remember { mutableStateOf(emptyList<String>()) }
    var pricing by remember { mutableStateOf(false) }
    var offer by remember { mutableStateOf<SupplyOffer?>(null) }
    val busy = locked || submitting.value || pricing
    LaunchedEffect(refresh) {
        error = null
        try {
            check = reader.load(world, onSlots = { equipment = it }) { supplies = it }
        } catch (failure: IOException) {
            error = failureMessage(failure, context)
        }
    }
    val submit: (NativeAction) -> Unit = { action ->
        if (!locked && !submitting.value && !pricing) {
            val uncertain = if (offer != null) R.string.check_purchase_uncertain else R.string.check_uncertain
            submitting.value = true
            offer = null
            messages = emptyList()
            error = null
            scope.launch {
                try {
                    messages = reader.submit(world, action)
                    refresh++
                } catch (failure: IOException) {
                    error = resources.getString(uncertain) + " " + failureMessage(failure, context)
                } finally {
                    supplies = null
                    equipment = null
                    check = null
                    submitting.value = false
                }
            }
        }
    }
    messages.forEach { Text(messageText(it)) }
    if ((check == null && error == null) || submitting.value || pricing) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (error != null || supplies != null) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (supplies != null) Text(stringResource(R.string.check_stock), style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { messages = emptyList(); refresh++ }, enabled = !busy && (check != null || error != null)) {
            Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
            Text(stringResource(R.string.app_refresh))
        }
    }
    supplies?.let { stock ->
        BattleSupplyGrid(stock, busy || check == null) { item ->
            if (!locked && !pricing && !submitting.value && offer == null) {
                pricing = true
                error = null
                messages = emptyList()
                scope.launch {
                    try {
                        offer = reader.offer(world, item)
                        if (offer == null) error = resources.getString(R.string.shop_out_of_stock)
                    } catch (failure: IOException) {
                        error = failureMessage(failure, context)
                    } finally {
                        pricing = false
                    }
                }
            }
        }
    }
    (check?.slots ?: equipment)?.let { BattleCheckContent(it, check, busy, repair = submit) }
    offer?.let { quote ->
        ItemShopSheet(quote.entry, buying = true, busy = busy, balance = quote.balance,
            onDismiss = { offer = null }, onSubmit = submit)
    }
}

private val supplyStats = mapOf("Health" to R.string.game_ui_hp, "Mana" to R.string.game_ui_mp, "Spirit" to R.string.game_ui_sp)
private val supplyKinds = mapOf("Draught" to R.string.check_draught_short, "Potion" to R.string.check_potion_short,
    "Elixir" to R.string.check_elixir_short)

/** 按补给类型显示三列库存。仅网格使用短名，读屏和购买保留完整物品名称。
 * @param supplies List<Supply> 战前检查按药品类型排列的补给。@param busy Boolean 是否禁止购买。
 * @param buy (Supply) -> Unit 查询所选药品的报价。@return Unit。Callers: BattlePreparation、BattleProgramScreenTest。
 */
@Composable
internal fun BattleSupplyGrid(supplies: List<Supply>, busy: Boolean, buy: (Supply) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Column(Modifier.padding(8.dp)) {
            for (tier in supplies.chunked(3)) Row(Modifier.fillMaxWidth()) {
                for (item in tier) Column(Modifier.weight(1f)
                    .clickable(enabled = !busy, onClickLabel = stringResource(R.string.game_ui_shop_buy)) { buy(item) }
                    .padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Image(painterResource(itemSprites.getValue(item.name)), null, Modifier.size(20.dp))
                        Text(item.owned.toString(), style = type.titleMedium, fontWeight = FontWeight.Bold,
                            color = if (item.owned < item.minimum) colors.error else colors.onSurface)
                    }
                    val fullName = gameActionText(item.name)
                    val stat = supplyStats.getValue(item.name.substringBefore(' '))
                    val kind = supplyKinds.getValue(item.name.substringAfter(' '))
                    Text(stringResource(kind, stringResource(stat)), Modifier.semantics { contentDescription = fullName },
                        style = type.labelMedium, color = colors.primary, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** 显示穿戴状态、单件和整套修理用量。
 * @param slots List<CheckedSlot> 本次已读取的槽位。
 * @param check BattleCheck? 完整检查结果，到齐后才显示修理报价。@param busy Boolean 正在报价或交易。
 * @param repair (NativeAction) -> Unit 执行已确认的修理。
 * @return Unit。Callers: BattlePreparation。
 */
@Composable
private fun BattleCheckContent(slots: List<CheckedSlot>, check: BattleCheck?, busy: Boolean, repair: (NativeAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var selected by remember(check) { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.check_gear), Modifier.weight(1f), style = type.titleMedium)
        Text(stringResource(R.string.check_status), style = type.labelMedium, color = colors.onSurfaceVariant)
    }
    if (check?.incomplete == true) Text(stringResource(R.string.check_incomplete), color = colors.error)
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
        Column {
            for ((index, slot) in slots.withIndex()) {
                if (index > 0) HorizontalDivider(color = colors.outlineVariant)
                val id = slot.equipmentId
                val active = id != null && id == selected
                Surface(color = if (active) colors.secondaryContainer else colors.surfaceContainer) {
                    Column(Modifier.fillMaxWidth().clickable(enabled = check != null && !busy && id != null && !slot.emptyEquipmentSlot) {
                        selected = if (active) null else id
                    }.padding(horizontal = 12.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(equipmentSlotLabel(slot.title), Modifier.weight(1f), style = type.labelLarge, color = colors.onSurfaceVariant)
                            if (slot.emptyEquipmentSlot) Text(stringResource(R.string.check_empty), style = type.bodyMedium)
                            else {
                                val warning = when {
                                    slot.condition?.toDouble() == 0.0 || slot.energy?.toDouble() == 0.0 -> R.string.check_unusable
                                    slot.damagedCharm -> R.string.check_damage
                                    else -> null
                                }
                                if (warning != null) Text(stringResource(warning), style = type.labelSmall, color = colors.error)
                                for ((column, value) in listOf(slot.condition, slot.energy).withIndex()) {
                                    if (column == 1) Text("/")
                                    if (value != null) Text("$value%", style = type.labelLarge,
                                        color = if (value.toDouble() <= 20.0) colors.error else colors.onSurface)
                                    else Text("—", style = type.labelLarge)
                                }
                            }
                        }
                        if (!slot.emptyEquipmentSlot) EquipmentNameText(slot.detail, originalName = slot.originalEquipmentName, style = type.bodySmall)
                    }
                }
            }
        }
    }
    if (check == null) return
    val quote = remember(check, selected) { check.quote(selected) }
    var confirm by remember(quote) { mutableStateOf(false) }
    val label = stringResource(if (selected == null) R.string.check_all else R.string.check_one)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.check_cost), Modifier.weight(1f), style = type.titleSmall)
        if (selected != null) IconButton(onClick = { selected = null }, enabled = !busy) {
            Icon(Icons.Default.Close, stringResource(R.string.app_cancel))
        }
    }
    if (quote.materials.isEmpty() && !check.incomplete) Text(stringResource(R.string.check_healthy), color = colors.onSurfaceVariant)
    for (item in quote.materials) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(gameText(item.name), Modifier.weight(1f), style = type.bodyMedium)
        Text("${item.minimum} / ${item.owned}", style = type.titleSmall,
            color = if (item.owned < item.minimum) colors.error else colors.onSurface)
    }
    if (quote.materials.isNotEmpty()) {
        val short = quote.materials.any { it.owned < it.minimum }
        OutlinedButton(onClick = { confirm = true }, enabled = !busy && quote.action != null, modifier = Modifier.fillMaxWidth()) {
            Text(if (short) stringResource(R.string.check_short) else label)
        }
    }
    if (confirm && quote.action != null) AlertDialog(onDismissRequest = { confirm = false }, title = { Text(label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.check_confirm))
                val ids = quote.action.fields.filter { it.first == "eqids[]" }.map { it.second }
                check.slots.filter { it.equipmentId in ids }.forEach {
                    EquipmentNameText(it.detail, originalName = it.originalEquipmentName, style = type.bodySmall)
                }
                HorizontalDivider()
                quote.materials.forEach { Text("${it.minimum} × ${gameText(it.name)}") }
            }
        }, confirmButton = { TextButton(onClick = { confirm = false; repair(quote.action) }) { Text(stringResource(R.string.app_confirm)) } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.app_cancel)) } })
}
