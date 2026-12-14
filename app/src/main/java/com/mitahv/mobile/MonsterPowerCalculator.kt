package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import kotlinx.coroutines.launch
import java.text.NumberFormat

private val buildSaver = Saver<List<PowerBuild>, String>(save = { encodePowerBuilds(it) }, restore = ::decodePowerBuilds)
private val attributes = listOf("Strength", "Dexterity", "Agility", "Endurance", "Intelligence", "Wisdom",
    "Fire", "Cold", "Elec", "Wind", "Holy", "Dark")

/** Lists editable builds with independently expandable level milestones.
 * @param monsters List<BazaarSectionsEntry> available monsters. @param lab MonsterLabSession backing the calculator.
 * @param back () -> Unit leaving the calculator. @return Unit. Callers: MonsterOverview.
 */
@Composable
internal fun MonsterPowerCalculator(monsters: List<BazaarSectionsEntry>, lab: MonsterLabSession, back: () -> Unit) {
    val prefs = lab.calculatorPrefs
    fun saved() = decodePowerBuilds(prefs.getString("builds", null))
    var builds by rememberSaveable(stateSaver = buildSaver) { mutableStateOf(saved()) }
    var baseline by remember { mutableStateOf(saved()) }
    var selected by rememberSaveable { mutableIntStateOf(builds.firstOrNull()?.id ?: -1) }
    var addMenu by remember { mutableStateOf(false) }
    var milestones by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val locale = LocalConfiguration.current.locales[0]
    val number = remember(locale) { NumberFormat.getNumberInstance(locale) }
    val totals = remember(builds) { listOf(false, true).map { elemental -> builds.sumOf { it.crystals(elemental) * it.count } } }
    fun append(name: String, ranks: List<Int>) {
        val id = (builds.maxOfOrNull { it.id } ?: 0) + 1
        builds = builds + PowerBuild(id, name, 1, ranks)
        selected = id
        addMenu = false
        scope.launch { list.scrollToItem(builds.lastIndex) }
    }
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().padding(bottom = pageBottom)) {
        ArmorySubpageHeader(stringResource(R.string.lab_power_calc), back)
        HorizontalDivider()
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.calc_quantity_total, builds.sumOf { it.count }), Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium)
                Box {
                    TextButton(onClick = { addMenu = true }) {
                        Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                        Text(stringResource(R.string.calc_add))
                    }
                    DropdownMenu(addMenu, { addMenu = false }, modifier = Modifier.heightIn(max = 430.dp)) {
                        monsters.forEach { entry ->
                            val detail = lab.details[entry.action?.url]?.takeIf { it.name == entry.title }
                            val byKey = detail?.upgrades.orEmpty().associateBy { it.key }
                            val ranks = (0 until 12).mapNotNull { byKey["crystal-${it / 6}-${it % 6}"]?.rank }
                            if (ranks.size == 12) DropdownMenuItem(text = { Text(entry.title) }, onClick = { append(entry.title, ranks) })
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.lab_custom)) }, onClick = { append("", List(12) { 0 }) })
                        powerPresets.forEach { (level, ranks) ->
                            DropdownMenuItem(text = { Text("PL $level") }, onClick = { append("", ranks) })
                        }
                    }
                }
            }
            Text(stringResource(R.string.calc_mean), style = MaterialTheme.typography.labelMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                totals.forEachIndexed { i, cost ->
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(if (i == 0) R.string.lab_primary else R.string.lab_elemental),
                            style = MaterialTheme.typography.bodySmall)
                        val diff = cost - totals[1 - i]
                        Text(number.format(averageCrystalCost(cost)), style = MaterialTheme.typography.titleMedium)
                        if (diff > 0) Text(stringResource(R.string.calc_diff, number.format(averageCrystalCost(diff))),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        HorizontalDivider()
        LazyColumn(Modifier.weight(1f), state = list, contentPadding = PaddingValues(horizontal = 16.dp)) {
            items(builds, key = { it.id }) { build ->
                fun update(new: PowerBuild) { builds = builds.map { if (it.id == build.id) new else it } }
                val title = build.name.ifEmpty { stringResource(R.string.calc_build, build.id) }
                val expanded = selected == build.id
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { selected = if (expanded) -1 else build.id },
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.ExpandMore, null, Modifier.disclosureArrow(expanded))
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text("PL ${number.format(build.power)}", style = MaterialTheme.typography.titleMedium)
                    Text("×${build.count}", Modifier.padding(start = 12.dp), style = MaterialTheme.typography.labelLarge)
                }
                MotionReveal(expanded) {
                    PowerBuildEditor(build, ::update, number) {
                        builds = builds.filter { it.id != build.id }
                        selected = -1
                    }
                }
                HorizontalDivider()
            }
            item {
                TextButton(onClick = { milestones = !milestones }) {
                    Text(stringResource(R.string.calc_milestones))
                    Icon(Icons.Default.ExpandMore, null, Modifier.disclosureArrow(milestones))
                }
                MotionReveal(milestones) {
                    val levels = listOf(25, 200, 250, 251, 400, 499, 750, 751, 1000, 1005, 1250, 1499, 1750, 2250)
                    levels.zip(stringArrayResource(R.array.calc_effects).asList()).forEach { (level, label) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(level.toString(), Modifier.width(52.dp), style = MaterialTheme.typography.labelLarge)
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.End) {
            TextButton(enabled = builds != baseline, onClick = {
                builds = baseline
                selected = builds.firstOrNull()?.id ?: -1
            }) { Text(stringResource(R.string.calc_revert)) }
            Button(enabled = builds != baseline, onClick = {
                prefs.edit().putString("builds", encodePowerBuilds(builds)).apply()
                baseline = builds
            }) { Text(stringResource(R.string.calc_save)) }
        }
    }
}

/** Edits the monster count and attribute ranks for one power calculation.
 * @param build PowerBuild containing the current values.
 * @param update (PowerBuild) -> Unit storing the edited values.
 * @param number NumberFormat for displaying resource costs.
 * @param remove () -> Unit removing this build from the calculator.
 * @return Unit. Callers: MonsterPowerCalculator.
 */
@Composable
private fun PowerBuildEditor(build: PowerBuild, update: (PowerBuild) -> Unit, number: NumberFormat, remove: () -> Unit) {
    var editIndex by rememberSaveable { mutableIntStateOf(-1) }
    var draft by rememberSaveable { mutableStateOf("") }
    fun edit(index: Int, value: Int) { editIndex = index; draft = value.toString() }
    if (editIndex >= 0) {
        val count = editIndex == 12
        val max = if (count) 200 else if (editIndex < 6) 25 else 50
        val value = draft.toIntOrNull()?.takeIf { it in 0..max }
        BazaarDialog(onDismissRequest = { editIndex = -1 }, title = {
            Text(if (count) stringResource(R.string.calc_quantity) else messageText(attributes[editIndex]))
        }, text = {
            OutlinedTextField(draft, { if (it.length <= 3 && it.all(Char::isDigit)) draft = it }, singleLine = true,
                label = { Text("0–$max") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }, confirmButton = { TextButton(enabled = value != null, onClick = {
            if (value != null) update(if (count) build.copy(count = value) else build.copy(ranks = build.ranks.toMutableList().apply { set(editIndex, value) }))
            editIndex = -1
        }) { Text(stringResource(R.string.app_confirm)) } },
            dismissButton = { TextButton(onClick = { editIndex = -1 }) { Text(stringResource(R.string.app_cancel)) } })
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { edit(12, build.count) }) { Text(stringResource(R.string.calc_count_edit, build.count)) }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = remove) { Icon(Icons.Default.Delete, stringResource(R.string.calc_remove)) }
    }
    val costs = listOf(build.crystals(false), build.crystals(true))
    for (group in 0..1) {
        val elem = group == 1
        val cost = costs[group]
        val diff = cost - costs[1 - group]
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(if (elem) R.string.lab_elemental else R.string.lab_primary), Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall)
            val extra = if (diff > 0) "  (+${number.format(averageCrystalCost(diff))})" else ""
            Text(number.format(averageCrystalCost(cost)) + extra, style = MaterialTheme.typography.labelLarge)
        }
        Row {
            repeat(6) { column ->
                val i = group * 6 + column
                val label = messageText(attributes[i])
                Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable { edit(i, build.ranks[i]) },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text(if (label.length > 5 && label.all { it.code < 128 }) label.take(3) else label, style = MaterialTheme.typography.labelSmall)
                    Text(build.ranks[i].toString(), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (step in listOf(-6, -1, 1, 6)) {
                TextButton(onClick = { update(build.step(elem, step)) }, enabled = build.step(elem, step) != build,
                    modifier = Modifier.weight(1f)) { Text(if (step > 0) "+$step" else step.toString()) }
            }
        }
    }
    Text(stringResource(R.string.lab_crystals, costs.sum()), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodySmall)
}
