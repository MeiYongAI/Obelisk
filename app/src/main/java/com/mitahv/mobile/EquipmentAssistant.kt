package com.mitahv.mobile

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.ForgeSupply
import com.mitahv.mobile.data.PageParseException
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import java.io.IOException
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** Read-only queries scoped to the active account and world. */
internal class AssistantReader(val supply: suspend (Boolean, Set<String>) -> ForgeSupply, val abilities: suspend () -> CharacterSectionsPage)
internal val LocalAssistantReader = staticCompositionLocalOf<AssistantReader?> { null }

/** 同一预算内合并所有部位的材料。只有待购材料都有报价时才能计算总额。 */
internal class UpgradeBudget(steps: List<ForgeStep>, stock: Map<String, Int>?, prices: Map<String, ForgeQuote>, source: ForgePrice) {
    val fees = steps.sumOf { it.credits.toLong() }
    val purchases = steps.purchases(stock, prices, source)
    val total = purchases.mapNotNull { it.subtotal }.takeIf { it.isNotEmpty() && it.size == purchases.size }
        ?.let { fees + it.sum() }
}

/** One session per world and observed loadout. Neither form actions nor credentials are stored. */
internal class AssistantState(slots: List<CharacterSectionRow>) {
    val items = slots.mapNotNull { it.planItem() }.associate { it.slot.title to mutableStateOf(it) }
    val incomplete = slots.any { !it.emptyEquipmentSlot && it.title !in items }
    var simulating by mutableStateOf(false)
    val visibleItems by derivedStateOf {
        items.mapValues { (_, entry) ->
            val item = entry.value
            if (simulating || !item.changed) item else item.reset()
        }
    }
    val upgrades by derivedStateOf {
        visibleItems.mapNotNull { (slot, item) ->
            item.plan.steps().takeIf { it.isNotEmpty() }?.let { slot to it }
        }
    }
    val canMaximize by derivedStateOf { items.values.any { it.value.plan.target.forge < it.value.plan.limit } }
    val vitals = mutableStateMapOf<String, VitalBonus>()
    val changed by derivedStateOf { items.values.any { it.value.changed } || vitals.isNotEmpty() }
    var deductStock by mutableStateOf(true)
    var priceSource by mutableStateOf(ForgePrice.Ask)
    var stock by mutableStateOf<Map<String, Int>?>(null)
    var prices by mutableStateOf<Map<String, ForgeQuote>?>(null)
    var custom by mutableStateOf(ForgePlan(RollQuality.Legendary, ForgeMaterial.Weapon, EquipmentLevels(0, 0)))

    val budget by derivedStateOf { estimate(upgrades.flatMap { it.second }) }

    /** 按当前报价和库存选择计算单件或配装的费用。
     * @param steps List<ForgeStep>，此次升级需要的锻造和 IW 步骤。
     * @return UpgradeBudget，基础费用与材料清单。Callers: AssistantState.budget、AssistantMaterials。
     */
    fun estimate(steps: List<ForgeStep>) = UpgradeBudget(steps, stock.takeIf { deductStock }, prices.orEmpty(), priceSource)

    /** 将可模拟部位分别调到各自的锻造上限，保留护符选择。
     * 无参数。@return Unit。Callers: EquipmentOverview、EquipmentAssistantTest。
     */
    fun maximize() {
        items.values.forEach { it.value = it.value.maxForged() }
    }

    /** Restores the equipped set without discarding verified charm details or independent material estimates.
     * No parameters. @return Unit. Callers: EquipmentOverview and EquipmentAssistantTest.
     */
    fun reset() {
        vitals.clear()
        items.values.forEach { if (it.value.changed) it.value = it.value.reset() }
    }
}

/** Formats visible estimates to two decimals without displaying spurious precision.
 * @receiver Double estimate. No parameters. @return String rounded value. Callers: EquipmentStats, UpgradeControls, upgradeResult, DamageResults, probabilityText.
 */
internal fun Double.estimateText(): String = toBigDecimal().setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** 对预算的整数部分按千位分组，保留材料市价的有效小数。
 * @receiver Double，非负的信用点数。无参数。@return String，格式化金额。
 * Callers: EquipmentEstimates、AssistantMaterials、EquipmentAssistantTest。
 */
internal fun Double.creditText(): String = NumberFormat.getNumberInstance(Locale.US).apply {
    maximumFractionDigits = 2
    roundingMode = RoundingMode.HALF_UP
}.format(toBigDecimal())

/** 展示未分段的数值，材料和伤害明细可强调关键读数。
 * @param label String，属性名。@param value String，格式化读数。@param highlight Boolean，是否使用主题色。
 * @return Unit。Callers: AssistantMaterials、DamageResults、EquipmentStats。
 */
@Composable
internal fun EstimateRow(label: String, value: String, highlight: Boolean = false) {
    EstimateRow(label, AnnotatedString(value), highlight)
}

/** 并排展示属性及可分段着色的读数，窄屏允许两列分别换行。
 * @param label String，属性名。@param value AnnotatedString，含样式的读数。@param highlight Boolean，是否使用主题色。
 * @return Unit。Callers: EstimateRow(String, String, Boolean)、EquipmentStats、UpgradeControls。
 */
@Composable
internal fun EstimateRow(label: String, value: AnnotatedString, highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1.2f), textAlign = TextAlign.End, style = MaterialTheme.typography.titleSmall,
            color = if (highlight) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

/** Groups settings or results in the same surface as the equipment panel.
 * @param content ColumnScope composable. @return Unit. Callers: AssistantMaterials, EquipmentEstimates, EquipmentStats and DamageResults.
 */
@Composable
internal fun EstimateCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), content = content)
    }
}

/** Selects a discrete value by dragging or making one-step adjustments.
 * @param label String control name. @param value Int current selection. @param range IntRange permitted levels.
 * @param fineTune Boolean shows single-step buttons for equipment levels.
 * @param change Callback receiving a legal level. @return Unit. Callers: LevelControls, EquipmentEstimates and VitalSettings.
 */
@Composable
internal fun EstimateSlider(label: String, value: Int, range: IntRange, fineTune: Boolean = false, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (fineTune) 2.dp else 12.dp)) {
        Text(label, Modifier.widthIn(min = if (fineTune) 48.dp else 38.dp, max = 78.dp), style = MaterialTheme.typography.labelLarge)
        val slider = key(range) {
            rememberSliderState(value.toFloat(), (range.last - range.first - 1).coerceAtLeast(0),
                range.first.toFloat()..maxOf(range.last, range.first + 1).toFloat())
        }
        val colors = MaterialTheme.colorScheme
        val accent = if (fineTune) colors.upgradeAccent else colors.primary
        slider.value = value.toFloat()
        Slider(slider, { change(it.roundToInt()) }, Modifier.weight(1f).semantics { contentDescription = label },
            enabled = range.first < range.last, colors = if (fineTune) SliderDefaults.colors(
                thumbColor = accent, activeTrackColor = accent, activeTickColor = colors.surface.copy(alpha = .7f),
                inactiveTrackColor = colors.upgradeButton, inactiveTickColor = accent.copy(alpha = .6f)
            ) else SliderDefaults.colors())
        if (fineTune) IconButton({ change(value - 1) }, enabled = value > range.first) {
            Icon(Icons.Default.Remove, stringResource(R.string.game_ui_decrease_attribute, label), Modifier.size(18.dp))
        }
        Text("$value", style = MaterialTheme.typography.titleMedium,
            color = if (fineTune && value != range.first) accent else LocalContentColor.current,
            textAlign = if (fineTune) TextAlign.Center else TextAlign.End,
            modifier = Modifier.widthIn(min = 24.dp))
        if (fineTune) IconButton({ change(value + 1) }, enabled = value < range.last) {
            Icon(Icons.Default.Add, stringResource(R.string.game_ui_increase_attribute, label), Modifier.size(18.dp))
        }
    }
}

/** Adjusts a pair of levels without permitting a downgrade below the starting point.
 * @param levels EquipmentLevels edited values. @param lower EquipmentLevels actual levels. @param max Int quality cap.
 * @param change Callback for the adjusted pair. @return Unit. Callers: UpgradeControls and AssistantMaterials.
 */
@Composable
internal fun LevelControls(levels: EquipmentLevels, lower: EquipmentLevels, max: Int, change: (EquipmentLevels) -> Unit) {
    EstimateSlider(stringResource(R.string.assist_forge), levels.forge, lower.forge..max, fineTune = true) {
        change(EquipmentLevels(it, maxOf(it, levels.iw)))
    }
    EstimateSlider("IW", levels.iw, lower.iw..max, fineTune = true) { change(EquipmentLevels(minOf(it, levels.forge), it)) }
}

/** Lets the user set the three rank and perk assumptions for the resource calculation.
 * @param state AssistantState for the selected equipment set. @param online Boolean permits skill bar reads.
 * @return Unit. Callers: EquipmentStats.
 */
@Composable
internal fun VitalSettings(state: AssistantState, online: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    val reader = LocalAssistantReader.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    HorizontalDivider(Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
    TextButton({ open = !open }) {
        Text(stringResource(R.string.assist_vitals))
        Icon(Icons.Default.ExpandMore, null, Modifier.disclosureArrow(open))
    }
    if (!open) return
    if (reader != null) TextButton(enabled = online && !loading, onClick = {
        error = null
        loading = true
        scope.launch {
            try {
                val ranks = reader.abilities().tankRanks()
                for ((key, rank) in ranks) state.vitals[key] = VitalBonus(rank, state.vitals[key]?.perk == true)
            } catch (failure: IOException) {
                error = failureMessage(failure, context)
            } finally { loading = false }
        }
    }) { Text(stringResource(R.string.assist_read_ranks)) }
    if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    for ((key, label) in tankLabels) {
        val bonus = state.vitals[key] ?: VitalBonus()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { EstimateSlider(label, bonus.rank, 0..10) { state.vitals[key] = bonus.copy(rank = it) } }
            FilterChip(bonus.perk, { state.vitals[key] = bonus.copy(perk = !bonus.perk) }, label = { Text("+10%") })
        }
    }
}

/** Edits the local plan below the equipped item, including the item's individual stat changes.
 * @param item PlannedItem for this slot. @param online Boolean permits reads.
 * @param level Int? current player level. @param update Callback replacing the plan. @return Unit. Callers: LoadoutSlot.
 */
@Composable
internal fun UpgradeControls(item: PlannedItem, online: Boolean, level: Int?, update: (PlannedItem) -> Unit) {
    val plan = item.plan
    val preview = remember(item, level) { item.previewItem(level) }
    var charms by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val actions = ButtonDefaults.textButtonColors(contentColor = colors.upgradeAccent)
    Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 8.dp)) {
        HorizontalDivider(color = colors.upgradeAccent.copy(alpha = .2f))
        LevelControls(plan.target, plan.current, plan.limit) { update(item.copy(plan = plan.copy(target = it))) }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ charms = true }, colors = actions) { Text(stringResource(R.string.assist_charms_edit)) }
            TextButton({ update(item.reset()) }, enabled = item.changed,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.onSurfaceVariant)) {
                Text(stringResource(R.string.stats_reset))
            }
            TextButton({ update(item.maxForged()) }, enabled = plan.target.forge < plan.limit, colors = actions) {
                Text(stringResource(R.string.equipment_mode_forge))
            }
        }
        if (preview.approximate) Text(stringResource(R.string.assist_partial), style = MaterialTheme.typography.bodySmall)
        preview.changes.forEach { (key, delta) ->
            val label = if (key.label in BattleEquipment.schools) "${messageText(key.group)} · ${messageText(key.label)}" else messageText(key.label)
            val before = preview.before.getOrDefault(key, 0.0).estimateText()
            val after = preview.after.getValue(key).estimateText()
            EstimateRow(label, colors.upgradeResult(key.label, before, after, delta, showDelta = true))
        }
    }
    if (charms) CharmEditor(item, online, level, update) { charms = false }
}

/** Loads charm choices for one item and displays the editor in the active locale.
 * @param item PlannedItem to edit. @param online Boolean permits the request. @param level Int? player level.
 * @param update (PlannedItem) -> Unit receives the verified item or a new selection.
 * @param dismiss () -> Unit closes the dialog. @return Unit. Callers: EquipmentAssistant.kt:UpgradeControls.
 */
@Composable
private fun CharmEditor(item: PlannedItem, online: Boolean, level: Int?, update: (PlannedItem) -> Unit, dismiss: () -> Unit) {
    val reader = LocalEquipmentReader.current
    val context = LocalContext.current
    var failure by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val selected = item.selected
    val id = item.slot.equipmentId
    val available = online && reader != null && id != null
    LaunchedEffect(available, retry, id) {
        if (!online || selected != null || reader == null || id == null) return@LaunchedEffect
        failure = null
        try {
            val read = reader(id, item.name) ?: throw PageParseException()
            update(item.withCharmDetails(read))
        } catch (error: IOException) {
            failure = failureMessage(error, context)
        }
    }
    val labels = stringArrayResource(R.array.assist_charms)
    val options = stringArrayResource(R.array.assist_sizes).toList()
    // Resolve labels in the equipment screen's locale before the dialog creates its own window.
    val equippedSizes = options.map { stringResource(R.string.assist_equipped_charm, it) }
    val unavailable = stringResource(R.string.game_ui_unavailable)
    val retryLabel = stringResource(R.string.app_retry)
    val close = stringResource(R.string.game_ui_close)
    val restore = stringResource(R.string.assist_restore)
    val title = "${equipmentSlotLabel(item.slot.title)} · ${stringResource(R.string.assist_simulate_charms)}"
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) },
        text = {
            when {
                selected != null -> LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(item.choices) { key ->
                        val equipped = item.readout.installedCharms?.find { it.name == key }
                        val chosen = selected.find { it.name == key }
                        val index = when (chosen?.greater) { null -> 0; false -> 1; true -> 2 }
                        val current = if (equipped == null) "" else " · ${equippedSizes[if (equipped.greater) 2 else 1]}"
                        Text(labels[allCharms.indexOf(key)] + current, style = MaterialTheme.typography.labelLarge)
                        val canEdit = (key != "archmage" || !item.needsMagicLevel || level != null) &&
                            (key !in defenseCharms || item.supportsDefense)
                        MotionSegments(options, index, enabled = { canEdit && (it == 0 || index > 0 || selected.size < item.readout.charmCapacity) }) { size ->
                            val changed = selected.filterNot { it.name == key }
                            update(item.copy(selected = if (size == 0) changed else changed + EquipmentCharm(key, size == 2)))
                        }
                    }
                }
                !available -> Text(unavailable)
                failure != null -> Column { Text(failure.orEmpty()); TextButton({ retry++ }) { Text(retryLabel) } }
                else -> LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }, confirmButton = { TextButton(dismiss) { Text(close) } },
        dismissButton = { if (selected != null) TextButton({ update(item.copy(selected = item.readout.installedCharms)) }) {
            Text(restore)
        } })
}

/** Shows the combined shopping list or a separate custom single-item plan.
 * @param state AssistantState for the current world. @param online Boolean permits stock and price requests.
 * @param padding PaddingValues for system bars. @return Unit. Callers: EquipmentEstimates.
 */
@Composable
internal fun AssistantMaterials(state: AssistantState, online: Boolean, padding: PaddingValues) {
    val reader = LocalAssistantReader.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var custom by rememberSaveable { mutableStateOf(!state.simulating) }
    val source = state.priceSource
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val details = if (custom) listOf(stringResource(R.string.assist_custom) to remember(state.custom) { state.custom.steps() })
        else state.upgrades
    val budget = if (custom) state.estimate(details.single().second) else state.budget
    val purchases = budget.purchases
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.simulating) item {
            MotionSegments(listOf(stringResource(R.string.assist_from_set), stringResource(R.string.assist_custom)),
                if (custom) 1 else 0) { custom = it == 1 }
        }
        if (custom) item {
            val plan = state.custom
            val labels = stringArrayResource(R.array.assist_recipes)
            EstimateCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    CharacterChoiceMenu(forgeQualities, plan.quality, { messageText(it.name) }) {
                        state.custom = ForgePlan(it, plan.material, EquipmentLevels(0, 0))
                    }
                    CharacterChoiceMenu(ForgeMaterial.entries, plan.material, { labels[it.ordinal] }) {
                        state.custom = plan.copy(material = it)
                    }
                }
                Text(stringResource(R.string.assist_start), style = MaterialTheme.typography.labelLarge)
                LevelControls(plan.current, EquipmentLevels(0, 0), plan.limit) {
                    state.custom = plan.copy(current = it, target = EquipmentLevels(maxOf(it.forge, plan.target.forge), maxOf(it.iw, plan.target.iw)))
                }
                Text(stringResource(R.string.assist_target), style = MaterialTheme.typography.labelLarge)
                LevelControls(plan.target, plan.current, plan.limit) { state.custom = plan.copy(target = it) }
            }
        }
        if (purchases.isEmpty()) item {
            Text(stringResource(if (custom) R.string.assist_no_target else R.string.assist_no_plan), Modifier.padding(8.dp))
        }
        else {
            item {
                EstimateCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        for (market in listOf(false, true)) TextButton(enabled = online && reader != null && !busy, onClick = {
                            if (reader == null) return@TextButton
                            busy = true
                            error = null
                            scope.launch {
                                try {
                                    val history = if (market && source.historical) purchases.mapNotNullTo(mutableSetOf()) {
                                        it.name.takeUnless { name -> name.endsWith(" Core") }
                                    } else emptySet()
                                    val result = reader.supply(market, history)
                                    if (market) state.prices = result.prices else {
                                        state.stock = result.stock
                                        state.deductStock = true
                                    }
                                } catch (failure: IOException) {
                                    error = failureMessage(failure, context)
                                } finally { busy = false }
                            }
                        }) { Text(stringResource(if (market) R.string.assist_prices else R.string.assist_stock)) }
                    }
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        if (state.stock != null) FilterChip(state.deductStock, { state.deductStock = !state.deductStock },
                            label = { Text(stringResource(R.string.assist_deduct)) })
                        val modes = stringArrayResource(R.array.assist_price_sources)
                        CharacterChoiceMenu(ForgePrice.entries, source, { modes[it.ordinal] }, enabled = !busy) { state.priceSource = it }
                    }
                    EstimateRow(stringResource(R.string.assist_base), "${gameNumber(budget.fees)} C")
                    if (state.prices != null || budget.total != null) {
                        EstimateRow(stringResource(R.string.game_ui_market_total),
                            budget.total?.let { "${it.creditText()} C" } ?: stringResource(R.string.assist_missing_price), true)
                    }
                }
            }
            item {
                EstimateCard {
                    val stock = purchases.first().held != null
                    if (stock) Text(stringResource(R.string.assist_need), style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    purchases.forEachIndexed { i, part ->
                        if (i > 0) HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        val amount = if (stock) "${part.count} / ${part.held} / ${part.buy}" else "× ${gameNumber(part.count.toLong())}"
                        EstimateRow(messageText(part.name), amount)
                        if (part.buy > 0 && part.unitPrice != null && part.subtotal != null) {
                            Text("${part.unitPrice.creditText()} × ${part.buy} = ${part.subtotal.creditText()} C",
                                Modifier.align(Alignment.End), style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else if (part.buy > 0 && state.prices != null) {
                            Text(stringResource(R.string.assist_missing_price), Modifier.align(Alignment.End),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
            items(details) { (name, rows) ->
                var expanded by rememberSaveable { mutableStateOf(false) }
                EstimateCard {
                    TextButton({ expanded = !expanded }) {
                        Text("${if (custom) name else equipmentSlotLabel(name)} · ${stringResource(R.string.assist_steps)}")
                        Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                    }
                    if (expanded) rows.forEach { step ->
                        val type = if (step.iw) "IW" else stringResource(R.string.assist_forge)
                        Text("$type ${step.level}  ·  ${step.credits} C", style = MaterialTheme.typography.labelLarge)
                        for ((key, count) in step.items) EstimateRow(messageText(key), count.toString())
                    }
                }
            }
        }
    }
}
