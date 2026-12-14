package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.PageParseException
import com.mitahv.mobile.i18n.*
import com.mitahv.mobile.model.*
import java.io.IOException

/** Successful queries live only as long as the accepted character and gear snapshot. */
internal class SourceCache {
    var gear by mutableStateOf<CharacterSectionsPage?>(null)
    var slots by mutableStateOf<List<CharacterAbilitySlotInfo>?>(null)
    val armory = mutableStateMapOf<String, EquipmentReadout>()
}

/** Groups integer digits while preserving percentages, multipliers and fractional readings. No parameters.
 * @receiver CharacterStat from the character page. @return String for display. Callers: OverviewStatCell, StatBreakdown and CharacterOverviewTest.statAmounts.
 */
internal fun CharacterStat.displayAmount(): String = value.replace(",", "").toLongOrNull()?.let(::gameNumber) ?: value

/** Shows the reported stat and independently loads equipment and abilities without changing the game.
 * @param page CharacterPage with effective proficiencies. @param stat CharacterStat selected in the sheet.
 * @param source StatSource mapping the selected reading. @param loadout OverviewLoadout? from the overview.
 * @param reader OverviewReader for the current world. @param cache SourceCache shared by this snapshot.
 * @param close () -> Unit dismissing only the breakdown. @return Unit. Callers: OverviewStatSheet.
 */
@Composable
internal fun StatBreakdown(page: CharacterPage, stat: CharacterStat, source: StatSource, loadout: OverviewLoadout?,
    reader: OverviewReader, cache: SourceCache, close: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val context = LocalContext.current
    val readItem = LocalEquipmentReader.current
    var gearFailure by remember(cache, loadout) { mutableStateOf<IOException?>(null) }
    var skillFailure by remember(cache, source.skill) { mutableStateOf<IOException?>(null) }
    var checking by remember(cache, source) { mutableStateOf(false) }
    LaunchedEffect(cache, loadout) {
        if (cache.gear != null || loadout == null) return@LaunchedEffect
        try {
            if (loadout.activeSet == null) throw PageParseException()
            cache.gear = loadout.checkedEquipment(reader.equipment())
        } catch (error: IOException) {
            gearFailure = error
        }
    }
    LaunchedEffect(cache, source.skill) {
        if (cache.slots != null || source.skill == null) return@LaunchedEffect
        try {
            val slots = reader.abilities().groups.find { it.title == "Ability Slots" }?.rows.orEmpty().mapNotNull { it.abilitySlot }
            if (slots.isEmpty()) throw PageParseException()
            cache.slots = slots
        } catch (error: IOException) {
            skillFailure = error
        }
    }
    val items = remember(cache.gear, source) { cache.gear?.equipmentContributions(source).orEmpty() }
    LaunchedEffect(cache, items, readItem) {
        if (source.charmKey == null || readItem == null || items.isEmpty()) return@LaunchedEffect
        checking = true
        for ((slot) in items) {
            val id = requireNotNull(slot.equipmentId)
            if (id in cache.armory) continue
            try {
                val item = readItem(id, slot.originalEquipmentName ?: slot.detail)
                if (item != null) cache.armory[id] = item
            } catch (error: IOException) {
                gearFailure = error
                break
            }
        }
        checking = false
    }
    val skills = page.activeModifiers(source, cache.gear, cache.slots.orEmpty())
    val gearError = when {
        cache.gear == null && loadout == null -> stringResource(R.string.overview_unknown_gear)
        else -> gearFailure?.let { error ->
            when {
                cache.gear != null -> failureMessage(error, context)
                loadout?.error != null -> loadout.error
                error is PageParseException -> stringResource(R.string.overview_unknown_gear)
                else -> failureMessage(error, context)
            }
        }
    }
    val skillError = skillFailure?.let { error ->
        if (error is PageParseException) stringResource(R.string.overview_unknown_skills) else failureMessage(error, context)
    }
    val loading = cache.gear == null && gearError == null || source.skill != null && cache.slots == null && skillError == null
    AlertDialog(onDismissRequest = close, title = {
        Column {
            Text(messageText(stat.label), style = type.titleMedium, color = colors.onSurfaceVariant)
            Text(stat.displayAmount(), style = type.headlineMedium, fontWeight = FontWeight.Bold, color = colors.primary)
        }
    }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading || checking) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (skills.isNotEmpty()) {
                Text(stringResource(R.string.overview_abilities), style = type.titleSmall, color = colors.primary)
                val game = LocalGameTranslator.current
                val names = remember(game) { game.forPage(HvRoute.Abilities.url(HvWorld.Persistent).toString(), false) }
                skills.forEach { skill ->
                    val (name, effect, level) = skill
                    val rate = effect.proficiency?.let { stringResource(R.string.overview_rate, effect.value) }
                    val note = if (level != null) stringResource(R.string.overview_skill_level,
                        messageText(requireNotNull(effect.proficiency)), level) + " · $rate" else null
                    SourceRow(names.translate(name), skill.estimate() ?: rate ?: effect.value, note)
                }
            }
            if (items.isNotEmpty()) {
                if (skills.isNotEmpty()) HorizontalDivider()
                EquipmentSources(source, items, cache, checking)
            }
            if (!loading && items.isEmpty() && skills.isEmpty() && gearError == null && skillError == null) {
                Text(stringResource(R.string.overview_none), style = type.bodyMedium)
            }
            listOfNotNull(gearError, skillError).distinct().forEach { Text(it, style = type.bodySmall, color = colors.error) }
        }
    }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.app_back)) } })
}

/** Displays gear contributions with each verified charm counted only once, retaining uncertain amounts as combined.
 * @param source StatSource for the selected reading. @param items List<ItemContribution> per equipped slot.
 * @param cache SourceCache for verified armory panes. @param checking Boolean indicating pending charm requests.
 * @return Unit. Callers: StatBreakdown.
 */
@Composable
private fun EquipmentSources(source: StatSource, items: List<ItemContribution>, cache: SourceCache, checking: Boolean) {
    val colors = MaterialTheme.colorScheme
    val resources = source.resource && items.all { it.stat.unit == "%" && it.stat.amount != null }
    val parts = items.map { item -> item.itemSplit(source, cache.armory[item.slot.equipmentId]) }
    val verified = source.charmKey != null && parts.all { it != null }
    if (resources && verified) {
        val known = parts.filterNotNull()
        SourceRow(stringResource(R.string.overview_native), known.sumOf { it.native }.signed("%"))
        SourceRow(stringResource(R.string.overview_charms), known.sumOf { it.charms }.signed("%"))
    } else if (resources) {
        SourceRow(stringResource(R.string.overview_combined), items.sumOf { requireNotNull(it.stat.amount).toBigDecimal() }.signed("%"))
    } else {
        Text(stringResource(R.string.overview_terms), style = MaterialTheme.typography.titleSmall, color = colors.primary)
    }
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items.forEachIndexed { index, (slot, stat) ->
                val part = parts[index]
                val label = equipmentSlotLabel(slot.title)
                val amount = if (resources) requireNotNull(stat.amount).toBigDecimal().signed("%") else stat.value
                if (part == null || part.installed.isEmpty()) SourceRow(label, amount)
                else {
                    if (part.native.signum() != 0) SourceRow(label, part.native.signed(stat.unit))
                    part.installed.forEach { charm ->
                        val size = equipmentTerm(if (charm.greater) "Greater" else "Lesser")
                        val name = stringResource(R.string.overview_charm_name, size, equipmentTerm(charm.name))
                        SourceRow("$label · $name", charm.amount.toBigDecimal().setScale(2, java.math.RoundingMode.HALF_UP).signed(stat.unit))
                    }
                }
            }
        }
    }
    if (source.charmKey != null && !verified && !checking) Text(stringResource(R.string.overview_unknown_charms), style = MaterialTheme.typography.bodySmall)
}

/** Keeps a short origin next to its reading, allowing the amount to wrap in large text modes.
 * @param label String localized source. @param value String reported bonus. @param note String? proficiency basis.
 * @return Unit. Callers: StatBreakdown and EquipmentSources.
 */
@Composable
private fun SourceRow(label: String, value: String, note: String? = null) {
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.padding(end = 6.dp), style = type.bodyMedium)
            Text(value, style = type.titleSmall, color = if (value.startsWith('+') || value.startsWith("≈ +")) bonusColor() else MaterialTheme.colorScheme.onSurface)
        }
        if (note != null) Text(note, style = type.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
