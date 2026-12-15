package com.mitahv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToLong

private enum class EstimateDetail(val label: Int) { Materials(R.string.assist_materials), Damage(R.string.assist_damage) }

/** 在配装和属性下方共用同一套估算条件，打开明细不改变装备列表位置。
 * @param page CharacterSectionsPage，实装属性和角色等级。@param panel EquipmentPanel，当前可见方案。
 * @param state AssistantState，当前套装的本地调整和材料报价。@param world HvWorld，当前世界。
 * @param online Boolean，是否允许主动查询库存和报价。@return Unit。Callers: EquipmentOverview。
 */
@Composable
internal fun EquipmentEstimates(page: CharacterSectionsPage, panel: EquipmentPanel, state: AssistantState, world: HvWorld, online: Boolean) {
    var detail by rememberSaveable { mutableStateOf<EstimateDetail?>(null) }
    val equipment = remember(page) { page.battleEquipment }
    val player = page.equipmentPlayerLevel
    val isekai = world == HvWorld.Isekai
    var mage by rememberSaveable { mutableStateOf(equipment?.style == "Staff" || (equipment?.maximum ?: 0.0) >= 150) }
    var race by rememberSaveable { mutableStateOf(MonsterProfile.Arthropod) }
    var level by rememberSaveable(player) { mutableStateOf(player?.toString().orEmpty()) }
    var dd by rememberSaveable(world) { mutableIntStateOf(0) }
    var tower by rememberSaveable(world) { mutableIntStateOf(0) }
    var armor by rememberSaveable { mutableIntStateOf(0) }
    var element by rememberSaveable { mutableStateOf(equipment?.element ?: BattleEquipment.schools.first()) }
    var imp by rememberSaveable { mutableStateOf(false) }
    var spirit by rememberSaveable { mutableStateOf(false) }
    var critical by rememberSaveable { mutableStateOf(false) }
    val targetLevel = level.toIntOrNull()?.takeIf { it in 1..9999 }
    val target = if (targetLevel != null && player != null && player > 0) DamageTarget(player, targetLevel, race,
        isekai, dd, tower, imp, if (mage) 0 else armor, !mage && spirit) else null
    val school = element.takeIf { mage }
    val preview = remember(panel, target, school, equipment?.style) {
        target?.let { DamagePreview(panel, it, equipment?.style, school) }
    }
    val actual by remember(state) { derivedStateOf { state.items.values.map { it.value.reset() } } }
    val amount = preview?.amount
    val baseline = if (state.simulating && state.changed && target != null && amount != null) {
        val observed = remember(page, actual) { page.projectPanel(actual.map { it.previewItem(player) }) }
        remember(observed, target, school) { DamagePreview(observed, target, equipment?.style, school).amount }
    } else null
    val colors = MaterialTheme.colorScheme
    val damage = when {
        amount == null -> null
        baseline == null || baseline == amount -> AnnotatedString(gameNumber(amount))
        else -> colors.upgradeResult("Damage", gameNumber(baseline), gameNumber(amount), (amount - baseline).toDouble(), false)
    }
    val damageLabel = when {
        amount == null -> stringResource(R.string.assist_damage)
        school != null -> "${messageText(school)} · ${stringResource(R.string.assist_score)}"
        else -> stringResource(R.string.assist_expected)
    }
    val budget = if (state.simulating) state.budget else null
    val costLabel = when {
        budget == null -> R.string.assist_materials
        budget.total != null -> R.string.game_ui_market_total
        else -> R.string.assist_base
    }
    val cost = budget?.let { AnnotatedString("${it.total?.creditText() ?: gameNumber(it.fees)} C") }
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        EstimateButton(EstimateDetail.Materials, stringResource(costLabel), cost, Modifier.weight(.9f)) { detail = EstimateDetail.Materials }
        VerticalDivider(Modifier.height(30.dp))
        EstimateButton(EstimateDetail.Damage, damageLabel, damage, Modifier.weight(1.1f)) { detail = EstimateDetail.Damage }
    }
    val selected = detail ?: return
    EstimateSheet(selected, { detail = null }) { padding ->
        if (selected == EstimateDetail.Materials) {
            AssistantMaterials(state, online, padding)
            return@EstimateSheet
        }
        if (player == null || player <= 0) {
            Text(stringResource(R.string.assist_missing_player), Modifier.padding(padding))
            return@EstimateSheet
        }
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                MotionSegments(stringArrayResource(R.array.assist_builds).toList(), if (mage) 1 else 0) { mage = it == 1 }
            }
            item {
                EstimateCard {
                    val monsters = stringArrayResource(R.array.assist_monsters)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        CharacterChoiceMenu(MonsterProfile.entries, race, { monsters[it.ordinal] }) { race = it }
                        OutlinedTextField(level, { if (it.length <= 4 && it.all(Char::isDigit)) level = it },
                            Modifier.weight(1f), label = { Text(stringResource(R.string.game_ui_monster_level)) }, singleLine = true,
                            isError = targetLevel == null, supportingText = if (targetLevel == null) {
                                { Text("1–9999") }
                            } else null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (mage) CharacterChoiceMenu(BattleEquipment.schools.toList(), element, { messageText(it) }) { element = it }
                        else FilterChip(spirit, { spirit = !spirit }, label = { Text(stringResource(R.string.game_ui_spirit_stance)) })
                        FilterChip(imp, { imp = !imp }, label = { Text(stringResource(R.string.assist_imperil)) })
                        FilterChip(critical, { critical = !critical }, label = { Text(stringResource(R.string.assist_crit)) })
                    }
                    if (!isekai) Row(verticalAlignment = Alignment.CenterVertically) {
                        CharacterChoiceMenu(ddBonuses, dd, { "DD $it%" }) { dd = it }
                        Box(Modifier.weight(1f)) { EstimateSlider(stringResource(R.string.assist_tower), tower, 0..100) { tower = it } }
                    }
                    if (!mage) EstimateSlider(stringResource(R.string.assist_break), armor, 0..3) { armor = it }
                }
            }
            if (state.incomplete || panel.approximate) item { Text(stringResource(R.string.assist_partial)) }
            if (preview != null) item { DamageResults(panel, preview, critical) }
        }
    }
}

/** 可展开的费用或伤害读数。
 * @param detail EstimateDetail，对应的明细类型。@param label String，当前数值名称。
 * @param value AnnotatedString?，本次读数和可用的实装对照。@param modifier Modifier，分栏尺寸。
 * @param open () -> Unit，打开该项明细。@return Unit。Callers: EquipmentEstimates。
 */
@Composable
private fun EstimateButton(detail: EstimateDetail, label: String, value: AnnotatedString?, modifier: Modifier, open: () -> Unit) {
    val description = stringResource(detail.label)
    Row(modifier.clickable(onClick = open).heightIn(min = 52.dp).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = if (value == null) MaterialTheme.typography.labelLarge else MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (value != null) Text(value, style = MaterialTheme.typography.titleSmall)
        }
        Icon(Icons.Default.ExpandLess, if (description != label) description else null, Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 在当前装备上方展示可收起、独立滚动的明细。
 * @param detail EstimateDetail，选中的读数。@param close () -> Unit，关闭明细。
 * @param content @Composable (PaddingValues) -> Unit，带安全边距的明细内容。
 * @return Unit。Callers: EquipmentEstimates。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EstimateSheet(detail: EstimateDetail, close: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    PageBottomSheet(onDismissRequest = close, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
        CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides config) {
            Column(Modifier.fillMaxWidth().heightIn(max = config.screenHeightDp.dp * .70f)) {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(detail.label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = close) { Icon(Icons.Default.Close, stringResource(R.string.game_ui_close)) }
                }
                content(PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp).withPageBottom())
            }
        }
    }
}

/** Formats probability as a percentage.
 * @receiver Double probability. No parameters. @return String percent. Callers: DamageResults.
 */
private fun Double.probabilityText(): String = when {
    this > 0 && this < .00005 -> "<0.01%"
    this >= .99995 && this < 1 -> ">99.99%"
    else -> "${(100 * this).estimateText()}%"
}

/** Displays mitigated full hits separately from crit probabilities and actual kill odds.
 * @param panel EquipmentPanel projected readings. @param preview DamagePreview selected target and computed results.
 * @param critical Boolean toggles the critical preview. @return Unit. Callers: EquipmentEstimates.
 */
@Composable
private fun DamageResults(panel: EquipmentPanel, preview: DamagePreview, critical: Boolean) {
    val target = preview.target
    val style = preview.style
    val element = preview.element
    val support = remember(panel, target) { panel.supportEstimate(target) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EstimateCard {
            EstimateRow(stringResource(R.string.assist_hp), target.health.roundToLong().toString())
            support.heal?.let { EstimateRow(stringResource(R.string.assist_heal), "${it.estimateText()}%") }
            support.deprecating?.let { chances ->
                EstimateRow(stringResource(R.string.assist_debuff), (1 - chances.last()).probabilityText())
                var open by rememberSaveable { mutableStateOf(false) }
                TextButton({ open = !open }) { Text(stringResource(R.string.assist_resists)) }
                if (open) chances.forEachIndexed { i, value -> EstimateRow(listOf("100%", "75%", "50%", "0%")[i], value.probabilityText()) }
            }
        }
        if (element != null) {
            val spell = preview.spell
            if (spell == null) Text(stringResource(R.string.assist_missing_spell, messageText(element))) else EstimateCard {
                EstimateRow("${messageText(element)} · ${stringResource(R.string.assist_score)}", gameNumber(spell.score.roundToLong()), true)
                EstimateRow(stringResource(R.string.assist_penetration), "${(50 * spell.pf.pow(1.5)).estimateText()}%")
                EstimateRow(messageText("Counter-resist"), "${(panel.counterResist + 50 * spell.pf).estimateText()}%")
                EstimateRow(stringResource(R.string.assist_macc), (ceil(spell.neededAccuracy * 100) / 100).estimateText(), spell.resistChance <= .01)
                EstimateRow(stringResource(R.string.assist_resist), spell.resistChance.probabilityText())
                EstimateRow(stringResource(R.string.assist_magic_mitigation), target.magic.probabilityText())
                EstimateRow(stringResource(R.string.assist_element_mitigation, messageText(element)), "${spell.mitigation.estimateText()}%")
                HorizontalDivider()
                Text(stringResource(R.string.assist_kill), style = MaterialTheme.typography.labelLarge)
                spell.damage.forEachIndexed { i, value ->
                    val amount = if (critical) value * spell.crit else value
                    EstimateRow("T${i + 1}", "${amount.roundToLong()} / ${spell.kill[i].probabilityText()}", true)
                }
                HorizontalDivider()
                spell.rolls.forEachIndexed { i, chance -> EstimateRow("${messageText("Resist")} × $i", chance.probabilityText()) }
            }
        } else {
            preview.amount?.let { expected ->
                EstimateCard { EstimateRow(stringResource(R.string.assist_expected), gameNumber(expected), true) }
            }
            for (off in if (preview.dual) listOf(false, true) else listOf(false)) {
                val result = if (off) preview.second else preview.main
                val hand = equipmentSlotLabel(if (off) "Off Hand" else "Main Hand")
                if (result == null) EstimateRow(hand, stringResource(R.string.assist_missing_attack)) else EstimateCard {
                    EstimateRow(hand, messageText(result.damageType), true)
                    EstimateRow(stringResource(R.string.assist_physical_mitigation), target.physical.probabilityText())
                    EstimateRow(stringResource(R.string.assist_element_mitigation, messageText(result.damageType)), result.typeMitigation.probabilityText())
                    EstimateRow(stringResource(R.string.assist_hit), result.landChance.probabilityText())
                    EstimateRow(stringResource(R.string.assist_crit_chance), result.critChance.probabilityText())
                    val hitLabels = stringArrayResource(R.array.assist_hits)
                    var open by rememberSaveable { mutableStateOf(false) }
                    TextButton({ open = !open }) { Text(stringResource(R.string.assist_hit_details)) }
                    if (open) result.hitRates.forEachIndexed { i, chance -> EstimateRow(hitLabels[i], chance.probabilityText()) }
                    HorizontalDivider()
                    if (critical) result.criticals.forEachIndexed { i, (value, chance) ->
                        EstimateRow("${stringResource(R.string.assist_crit)} × $i", "${value.roundToLong()} / ${chance.probabilityText()}")
                    } else {
                        EstimateRow(stringResource(R.string.assist_attack), result.criticals.first().first.roundToLong().toString(), true)
                        if (result.strikes.isNotEmpty()) EstimateRow(messageText(result.damageType), result.body.roundToLong().toString())
                        result.strikes.forEach { (index, value) ->
                            EstimateRow(messageText(BattleEquipment.schools.elementAtOrNull(index) ?: "Void"), value.roundToLong().toString())
                        }
                    }
                    result.skills.forEachIndexed { i, (normal, extra) ->
                        val scale = if (critical && !(style == "TwoHanded" && i == 0)) result.critMultiplier else 1.0
                        val enhanced = extra?.let { " / ${(it * scale).roundToLong()}" }.orEmpty()
                        EstimateRow("T${i + 1}", "${(normal * scale).roundToLong()}$enhanced", true)
                    }
                }
            }
        }
        Text(stringResource(R.string.assist_assumptions), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
