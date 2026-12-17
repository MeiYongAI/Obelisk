package com.mitahv.mobile

import androidx.compose.ui.res.stringResource
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.model.BattleModesChallenge
import com.mitahv.mobile.model.BattleModesEquipment
import com.mitahv.mobile.model.BattleModesPage
import com.mitahv.mobile.model.NativeAction

/**
 * Renders the selected battlefield's challenges, rules, and entry controls.
 *
 * @param page Parsed [BattleModesPage] for the selected battlefield.
 * @param access [PageInteraction] permissions for navigation and submissions.
 * @param onAction Callback for page navigation and other [NativeAction] requests.
 * @param onStartBattle Callback for a confirmed battle entry [NativeAction].
 * @param responseRevision Response number used to reset the Tower rules disclosure.
 * @return [Unit].
 * Callers: MainActivity.kt:GameShell.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BattleModesScreen(
    page: BattleModesPage,
    access: PageInteraction,
    onAction: (NativeAction) -> Unit,
    onStartBattle: (NativeAction) -> Unit,
    responseRevision: Int = 0,
) {
    val world = page as? BattleModesPage.ItemWorld
    Column {
        if (world != null && world.filters.isNotEmpty()) {
            val selected = world.filters.indexOfFirst { it.selected }.coerceAtLeast(0)
            LazyRow(Modifier.fillMaxWidth(), state = rememberLazyListState(initialFirstVisibleItemIndex = selected),
                contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(world.filters) { filter ->
                    FilterChip(selected = filter.selected, enabled = access.allows(filter.action),
                        onClick = { if (!filter.selected) onAction(filter.action) },
                        label = { Text(messageText(filter.name)) },
                        leadingIcon = if (filter.selected) {
                            { Icon(Icons.Filled.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
                        } else null)
                }
            }
        }
        key(world?.filters?.firstOrNull { it.selected }?.name) {
            BattleModesGrid(page, access, onStartBattle, responseRevision)
        }
    }
}

/** 按模式显示挑战列表。道具界只在切换装备分类时重置滚动位置。
 * @param page 当前模式的数据。@param access 页面操作权限。
 * @param onStartBattle 提交已确认挑战。@param responseRevision 用于重置塔楼说明的响应编号。
 * @return Unit。Callers: BattleModesScreen。
 */
@Composable
private fun BattleModesGrid(page: BattleModesPage, access: PageInteraction, onStartBattle: (NativeAction) -> Unit,
    responseRevision: Int) {
    val busy = !access.canSubmit
    val equipment = (page as? BattleModesPage.ItemWorld)?.equipment
    val groups = remember(equipment) { equipment.orEmpty().groupBy { it.group } }
    val columns = if (page is BattleModesPage.RingOfBlood || equipment != null) challengeColumns else GridCells.Fixed(1)
    BattleEntryGrid(columns) {
        items(page.messages, span = { GridItemSpan(maxLineSpan) }) { message ->
            Text(messageText(message), color = MaterialTheme.colorScheme.primary)
        }
        when (page) {
            is BattleModesPage.RingOfBlood -> {
                if (page.tokenBalance.isNotBlank()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Toll, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(messageText(page.tokenBalance), style = MaterialTheme.typography.titleSmall)
                    }
                }
                if (page.challenges.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(if (page.emptyMessage.isBlank()) stringResource(R.string.game_ui_no_challenges) else messageText(page.emptyMessage),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                items(page.challenges) { challenge -> ChallengeRow(challenge, busy, onStartBattle) }
            }
            is BattleModesPage.GrindFest -> {
                item {
                    Box {
                        Column(Modifier.widthIn(max = 640.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BattleEntryMetrics(listOf(
                                        stringResource(R.string.game_ui_round_limit) to messageText(page.rounds),
                                        stringResource(R.string.game_ui_stamina) to messageText(page.staminaCost),
                                    ), modifier = Modifier.weight(1f))
                                    StartBattleButton(page.start, busy, stringResource(R.string.game_ui_start),
                                        onStartBattle, modifier = Modifier.widthIn(max = 160.dp))
                                }
                            }
                            page.rules.forEach { Text(messageText(it), style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                }
            }
            is BattleModesPage.Tower -> item {
                Box(contentAlignment = Alignment.TopCenter) {
                    TowerEntry(page, busy, responseRevision, onStartBattle)
                }
            }
            is BattleModesPage.ItemWorld -> {
                if (page.equipment.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(R.string.game_ui_no_equipment), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                for ((group, entries) in groups) {
                    if (group.isNotBlank()) item(key = "group:$group", span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).semantics(mergeDescendants = true) { heading() },
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(messageText(group), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            Text(entries.size.toString(), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    items(entries, key = { it.id }) { ItemWorldEquipmentRow(it, access, onStartBattle) }
                }
            }
        }
    }
}

/**
 * Displays one Blood Token challenge with its requirements and entry action.
 *
 * @param challenge Parsed challenge and entry action.
 * @param busy Whether the page currently blocks submissions.
 * @param onStartBattle Starts the confirmed challenge.
 * @return [Unit].
 * Callers: BattleModesGrid.
 */
@Composable
private fun ChallengeRow(challenge: BattleModesChallenge, busy: Boolean, onStartBattle: (NativeAction) -> Unit) {
    BattleChallengeEntry(
        title = challenge.name, minimumLevel = challenge.minimumLevel, rounds = challenge.rounds,
        highestClear = challenge.highestClear, experienceMultiplier = challenge.experienceMultiplier,
        entryCost = challenge.entryCost, clearBonus = challenge.clearBonus,
        status = if (challenge.start != null) challenge.status else "",
    ) {
        if (challenge.start == null) {
            ChallengeUnavailable(challenge.status)
        } else {
            StartBattleButton(challenge.start, busy, stringResource(R.string.game_ui_start), onStartBattle,
                confirmation = {
                    Text(listOf(challenge.name, messageText(challenge.entryCost)).filter { it.hasEntryValue() }.joinToString("\n"))
                })
        }
    }
}

/** 直接展示装备、挑战条件和消耗。查看属性与进入战前检查是两个独立操作。
 * @param equipment 当前装备及服务器提供的入场动作。@param access 页面操作权限。
 * @param onStartBattle 提交这件装备的已确认挑战。@return Unit。Callers: BattleModesGrid。
 */
@Composable
private fun ItemWorldEquipmentRow(equipment: BattleModesEquipment, access: PageInteraction,
    onStartBattle: (NativeAction) -> Unit) {
    var showEquipmentDetails by remember(equipment.id) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val hasDetails = equipment.equipmentDetails.isNotBlank()
    val details = if (hasDetails) Modifier.clickable(enabled = access.canNavigate,
        onClickLabel = stringResource(R.string.game_ui_equipment_stats)) { showEquipmentDetails = true } else Modifier
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
            Column(Modifier.fillMaxWidth().then(details).padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EquipmentNameText(equipment.name, Modifier.weight(1f), originalName = equipment.originalEquipmentName,
                        showOriginal = true, style = MaterialTheme.typography.titleSmall)
                    if (hasDetails) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null,
                        Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                }
                ItemWorldMetrics(equipment)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { ItemWorldMaterials(equipment) }
                if (equipment.start != null && equipment.selectable) {
                    StartBattleButton(equipment.start, !access.canSubmit, stringResource(R.string.game_ui_enter),
                        onStartBattle, confirmation = {
                            EquipmentNameText(equipment.name, originalName = equipment.originalEquipmentName,
                                showOriginal = true, style = MaterialTheme.typography.titleMedium)
                            ItemWorldMetrics(equipment)
                            ItemWorldMaterials(equipment)
                        })
                } else equipment.unavailableReason?.let {
                    Text(messageText(it), Modifier.widthIn(max = 144.dp), style = MaterialTheme.typography.labelMedium,
                        color = colors.error)
                }
            }
        }
    }
    if (showEquipmentDetails) BazaarDetailsDialog(equipment.name, listOf("" to equipment.equipmentDetails),
        equipmentName = true, readout = equipment.readout, originalEquipmentName = equipment.originalEquipmentName) { showEquipmentDetails = false }
}

/** 在装备列表和确认窗口使用同一份等级、场次与难度信息，窄屏按指标换行。
 * @param equipment 道具界装备。@return Unit。Callers: ItemWorldEquipmentRow。
 */
@Composable
private fun ItemWorldMetrics(equipment: BattleModesEquipment) {
    val levels = remember(equipment.tier) {
        equipment.tier.split('/').map { it.trim() }.takeIf { parts ->
            parts.size == 3 && parts.all { it.toUIntOrNull() != null }
        }
    }
    BattleEntryMetrics(buildList {
        if (levels != null) {
            val (forge, iw, cap) = levels
            add(stringResource(R.string.assist_forge) to "$forge/$cap")
            add("IW" to "$iw/$cap")
        } else if (equipment.tier.isNotBlank()) {
            add(gameText("Tier") to messageText(equipment.tier))
        }
        add(stringResource(R.string.game_ui_world_level) to equipment.worldLevel)
    })
    BattleEntryMetrics(listOf(
        stringResource(R.string.game_ui_rounds_label) to equipment.rounds,
        stringResource(R.string.game_ui_monster_level) to equipment.monsterLevel,
        stringResource(R.string.game_ui_difficulty) to messageText(equipment.difficulty),
    ))
}

/** 用道具图标和数量展示每种入场材料，库存不足时突出显示数量。
 * @param equipment 道具界装备。@return Unit。Callers: ItemWorldEquipmentRow。
 */
@Composable
private fun ItemWorldMaterials(equipment: BattleModesEquipment) {
    for (material in equipment.materials) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ItemArtwork(material.name, "", Modifier.size(20.dp))
            Text(gameText(material.name) + " " + stringResource(R.string.game_ui_material_count, material.required, material.owned),
                style = MaterialTheme.typography.bodySmall,
                color = if (material.required > material.owned) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        }
    }
}

/**
 * Shows the current Tower floor, its daily counters and the server's entry action together.
 *
 * @param page [BattleModesPage.Tower] snapshot for this response.
 * @param busy [Boolean] indicating that submissions are blocked.
 * @param responseRevision [Int] identifying a fresh response that closes the rules.
 * @param onStartBattle Callback receiving the confirmed [NativeAction].
 * @return [Unit].
 * Callers: BattleModesScreen.kt:BattleModesGrid.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TowerEntry(
    page: BattleModesPage.Tower, busy: Boolean, responseRevision: Int, onStartBattle: (NativeAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val floor = page.floorNumber?.let { stringResource(R.string.game_ui_battle_floor, it) }
        ?: if (page.floor.hasEntryValue()) stringResource(R.string.game_ui_floor) + " " + messageText(page.floor)
        else stringResource(R.string.game_ui_tower)
    val metrics = listOf(
        stringResource(R.string.game_ui_rounds_label) to page.rounds,
        stringResource(R.string.game_ui_difficulty) to messageText(page.difficultyName),
        stringResource(R.string.game_ui_monster_level) to page.monsterLevel,
    ).filter { it.second.hasEntryValue() }
    var expanded by remember(page.rules, responseRevision) { mutableStateOf(false) }
    Surface(Modifier.widthIn(max = 640.dp).fillMaxWidth(), shape = MaterialTheme.shapes.medium,
        color = colors.surfaceContainerLow) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                Text(floor, Modifier.semantics { heading() }, style = type.headlineSmall, color = colors.primary)
                if (page.ranking.hasEntryValue()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Outlined.EmojiEvents, null, Modifier.size(18.dp), tint = colors.secondary)
                        Text(stringResource(R.string.game_ui_ranking) + " " + messageText(page.ranking), style = type.titleSmall)
                    }
                }
            }
            BattleEntryMetrics(metrics)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                TowerCounter(stringResource(R.string.game_ui_daily_attempts), page.attempts, page.attemptProgress, Modifier.weight(1f))
                TowerCounter(stringResource(R.string.game_ui_daily_clears), page.clears, page.clearProgress, Modifier.weight(1f))
            }
            HorizontalDivider(color = colors.outlineVariant)
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically) {
                if (page.rules.isNotEmpty()) {
                    val state = stringResource(if (expanded) R.string.game_ui_menu_expanded else R.string.game_ui_menu_collapsed)
                    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.semantics { stateDescription = state }) {
                        Text(stringResource(R.string.game_ui_rules))
                        Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(20.dp))
                    }
                }
                if (page.start != null) {
                    StartBattleButton(page.start, busy, messageText(page.start.label), onStartBattle,
                        modifier = Modifier.heightIn(min = 48.dp), confirmation = {
                            Text((listOf(stringResource(R.string.game_ui_tower), floor) + metrics.map { (label, value) -> "$label $value" })
                                .joinToString("\n"))
                        })
                } else {
                    val status = when {
                        page.clearProgress == 1f -> R.string.game_ui_tower_clears_full
                        page.attemptProgress == 1f -> R.string.game_ui_tower_attempts_full
                        else -> R.string.game_ui_unavailable
                    }
                    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Outlined.Lock, null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                        Text(stringResource(status), style = type.labelLarge, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (expanded) page.rules.forEach { Text(messageText(it), style = type.bodyMedium) }
        }
    }
}

/**
 * Displays the daily count as text and illustrates it only when the server supplied a usable limit.
 *
 * @param label Localized [String] describing the counter.
 * @param value Server [String] containing the count and its limit.
 * @param progress [Float] fraction of the limit used, or null for a text-only reading.
 * @param modifier [Modifier] allocating space in the daily summary.
 * @return [Unit].
 * Callers: BattleModesScreen.kt:TowerEntry.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TowerCounter(label: String, value: String, progress: Float?, modifier: Modifier) {
    if (!value.hasEntryValue()) return
    Column(modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.padding(end = 4.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(messageText(value), style = MaterialTheme.typography.titleSmall)
        }
        if (progress != null) LinearProgressIndicator(progress = { progress },
            modifier = Modifier.fillMaxWidth().clearAndSetSemantics {})
    }
}

/**
 * Reviews the selected challenge and supplies before forwarding the original entry action.
 *
 * @param action Native action for starting the battle, if available.
 * @param busy Whether submissions are currently blocked.
 * @param label Visible label for the entry button.
 * @param onStartBattle Submits the selected native action.
 * @param confirmation Optional confirmation content for this entry.
 * @param modifier Layout modifier for the action button.
 * @return [Unit].
 * Callers: BattleModesScreen.kt:BattleModesGrid, ChallengeRow, ItemWorldEquipmentRow, TowerEntry.
 */
@Composable
private fun StartBattleButton(
    action: NativeAction?, busy: Boolean, label: String, onStartBattle: (NativeAction) -> Unit,
    modifier: Modifier = Modifier,
    confirmation: (@Composable () -> Unit)? = null,
) {
    var confirmStart by remember(action) { mutableStateOf(false) }
    Button(onClick = { confirmStart = true }, enabled = action != null && !busy, modifier = modifier) {
        Text(label)
    }
    if (confirmStart && action != null) {
        BattleStartSheet(title = messageText(action.label), enabled = !busy,
            startLabel = stringResource(R.string.app_confirm), secondaryLabel = stringResource(R.string.app_cancel),
            onDismiss = { confirmStart = false },
            onStart = {
                confirmStart = false
                onStartBattle(action)
            }) {
            if (confirmation != null) confirmation()
            else action.confirmation?.takeIf(String::isNotBlank)?.let { Text(messageText(it)) }
        }
    }
}
