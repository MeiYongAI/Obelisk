package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.abilityTreeName
import org.json.JSONArray
import org.json.JSONObject

private data class SimRank(val name: String, val tier: Int, val level: Int, val points: Int)
private data class SimSkill(val name: String, val treeId: String, val ranks: List<SimRank>)
private data class SimPreset(val name: String, val skills: List<String>)
private data class Milestone(val level: Int, val total: Int, val ranks: List<SimRank>)

private class SimulationData(json: JSONObject) {
    val skills = json.getJSONArray("skills").objects().map { skill ->
        val name = skill.getString("name")
        val levels = skill.getJSONArray("levels")
        val points = skill.getJSONArray("points")
        SimSkill(name, skill.getString("tree"), List(levels.length()) { i ->
            SimRank(name, i + 1, levels.getInt(i), points.getInt(i))
        })
    }
    val presets = json.getJSONArray("presets").objects().map { preset ->
        val list = preset.getJSONArray("skills")
        SimPreset(preset.getString("name"), List(list.length()) { list.getString(it) })
    }

    // HVUT compares the cumulative cost of all eligible ranks with one base point per character level.
    fun milestones(selected: List<String>): List<Milestone> {
        val ranks = skills.filter { it.name in selected }.flatMap { it.ranks }.groupBy { it.level }
        var total = 0
        return ranks.toSortedMap().map { (level, unlocked) ->
            total += unlocked.sumOf { it.points }
            Milestone(level, total, unlocked)
        }
    }
}

private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

/** Displays the selected skills and their level progression in separate panes.
 * @param equipped List<String> of initially selected names. @param onBack () -> Unit returning to skills.
 * @return Unit. Callers: AbilitiesScreen.
 */
@Composable
internal fun AbilitySimulator(equipped: List<String>, onBack: () -> Unit) {
    val context = LocalContext.current
    val data = remember { context.assets.open("ability_simulator.json").bufferedReader().use { SimulationData(JSONObject(it.readText())) } }
    var preset by rememberSaveable { mutableStateOf(data.presets.first().name) }
    var chosen by rememberSaveable { mutableStateOf(ArrayList(equipped.distinct())) }
    var custom by rememberSaveable { mutableStateOf(false) }
    var results by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val groups = remember(data) { data.skills.groupBy { it.treeId } }
    val table = remember(data, chosen) { data.milestones(chosen) }
    val gridState = rememberLazyGridState()
    val tableState = rememberLazyListState()
    var openLevel by rememberSaveable { mutableStateOf<Int?>(null) }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.ability_sim_back)) }
            Text(stringResource(R.string.ability_sim_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Box {
                val active = data.presets.first { it.name == preset }
                TextButton(onClick = { menu = true }) {
                    Text(if (custom) stringResource(R.string.ability_sim_custom) else messageText(active.name))
                    Icon(Icons.Default.ExpandMore, null)
                }
                DropdownMenu(menu, { menu = false }) {
                    data.presets.forEachIndexed { index, option ->
                        DropdownMenuItem(text = { Text(messageText(option.name)) },
                            trailingIcon = { if (!custom && option.name == preset) Icon(Icons.Default.Check, null) },
                            onClick = {
                                chosen = ArrayList(if (index == 0) equipped.distinct() else option.skills)
                                preset = option.name
                                custom = false
                                openLevel = null
                                menu = false
                            })
                    }
                }
            }
        }
        MotionSegments(listOf(stringResource(R.string.ability_sim_pick), stringResource(R.string.ability_sim_table)),
            if (results) 1 else 0, Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { results = it == 1 }
        Column(Modifier.fillMaxSize().pageArrival(results, position = if (results) 1 else 0)) {
            if (!results) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(80.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                    state = gridState,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp).withPageBottom(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    groups.forEach { (treeId, skills) ->
                        item(key = "category:$treeId", span = { GridItemSpan(maxLineSpan) }) {
                            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(messageText(abilityTreeName(treeId)),
                                    Modifier.semantics { heading() }, style = MaterialTheme.typography.titleSmall)
                                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                        items(skills, key = { it.name }) { skill ->
                            SimulationSkillTile(skill.name, selected = skill.name in chosen) {
                                chosen = ArrayList(if (it) chosen + skill.name else chosen - skill.name)
                                custom = true
                                openLevel = null
                            }
                        }
                    }
                }
            } else if (table.isEmpty()) {
                Text(stringResource(R.string.ability_sim_empty), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                val preview = LocalConfiguration.current.screenWidthDp >= 340 && LocalDensity.current.fontScale < 1.3f
                val levelWeight = if (preview) 1.8f else 1f
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 48.dp, top = 12.dp, bottom = 8.dp)) {
                    listOf(R.string.ability_sim_level, R.string.ability_sim_total, R.string.ability_sim_gap).forEachIndexed { i, label ->
                        Text(stringResource(label), Modifier.weight(if (i == 0) levelWeight else 1f), style = MaterialTheme.typography.labelLarge,
                            textAlign = if (i == 0) TextAlign.Start else TextAlign.End)
                    }
                }
                LazyColumn(state = tableState, contentPadding = PaddingValues(horizontal = 16.dp).withPageBottom()) {
                    items(table, key = { it.level }) { step ->
                        val expanded = openLevel == step.level
                        Row(Modifier.fillMaxWidth().clickable { openLevel = if (expanded) null else step.level }.heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(levelWeight), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(step.level.toString(), Modifier.widthIn(min = 32.dp))
                                if (preview) step.ranks.take(3).forEach { AbilityArtwork(it.name, size = 20.dp) }
                            }
                            Text(step.total.toString(), Modifier.weight(1f), textAlign = TextAlign.End)
                            val gap = step.total - step.level
                            Text(gap.toString(), Modifier.weight(1f), textAlign = TextAlign.End,
                                color = if (gap > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, Modifier.width(32.dp))
                        }
                        if (expanded) step.ranks.forEach { rank ->
                            Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                AbilityArtwork(rank.name, size = 24.dp)
                                Text(stringResource(R.string.ability_sim_rank, messageText(rank.name), rank.tier),
                                    Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(stringResource(R.string.ability_ui_point_cost, rank.points.toString()), style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SimulationSkillTile(name: String, selected: Boolean, onChange: (Boolean) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 64.dp).padding(horizontal = 2.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Top),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.width(52.dp).height(32.dp), contentAlignment = Alignment.Center) {
            AbilityArtwork(name, size = 32.dp, acquired = selected)
            if (selected) Icon(Icons.Default.Check, null,
                Modifier.align(Alignment.BottomEnd).size(16.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape).padding(2.dp),
                tint = MaterialTheme.colorScheme.onPrimary)
        }
        Text(messageText(name), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
    }
}
