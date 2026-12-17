package com.mitahv.mobile

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

// NumberFormat 会修改内部状态，各线程独立复用固定分组格式。
private val gameIntegerFormat = ThreadLocal.withInitial { NumberFormat.getIntegerInstance(Locale.US) }

/** Formats an integer [value] (Long) with the game's grouping separators.
 * @return String for display. Callers: displayAmount, CharacterScreen, AttributeGrid, AttributeDetails, AttributeTile, bonusLabel, LevelProgress, AssistantMaterials, EquipmentEstimates, DamageResults, ItemShopRow, ItemShopSheet, MailScreen, MailAttachmentPicker and MailAttachmentAmountEditor.
 */
internal fun gameNumber(value: Long): String = requireNotNull(gameIntegerFormat.get()).format(value)

/** Provides accessible positive-value text for the active surface. No parameters.
 * @return Color. Callers: AttributeTile and SourceRow.
 */
@Composable
internal fun bonusColor(): Color = MaterialTheme.colorScheme.bonusInk

/** 角色面板和装备变化共用的收益色，按页面明暗选择。
 * @receiver ColorScheme，当前配色。无参数。@return Color，正向收益文字颜色。Callers: bonusColor、equipmentDeltaColor。
 */
internal val ColorScheme.bonusInk: Color
    get() = if (surface.luminance() < .5f) Color(0xFF74DAB1) else Color(0xFF087252)

/** Fades only changed values and briefly accents the new reading.
 * @param value String already formatted for display. @param style TextStyle of the reading.
 * @param color Color for the resting value. @return Unit. Callers: AttributeTile, OverviewStatCell and LevelProgress.
 */
@Composable
internal fun OverviewValue(value: String, style: TextStyle, color: Color = MaterialTheme.colorScheme.onSurface) {
    val pulse = remember { Animatable(0f) }
    var previous by remember { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (previous != value) {
            previous = value
            pulse.snapTo(1f)
            pulse.animateTo(0f, tween(760))
        }
    }
    AnimatedContent(value, transitionSpec = { fadeIn(tween(155)) togetherWith fadeOut(tween(105)) }, label = "Reading") {
        Text(it, style = style, color = lerp(color, MaterialTheme.colorScheme.primary, pulse.value), maxLines = 1)
    }
}

/** Aligns a reading with its label, allowing large numbers to wrap onto their own line.
 * @param label Int localized string resource. @param value String formatted reading.
 * @param emphasized Boolean highlighting the main result. @return Unit. Callers: LevelProgress and AttributeDetails.
 */
@Composable
internal fun OverviewReading(label: Int, value: String, emphasized: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    FlowRow(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(label), Modifier.padding(end = 10.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
        Text(value, style = (if (emphasized) type.titleMedium else type.titleSmall).copy(fontFeatureSettings = "tnum"),
            color = if (emphasized) colors.primary else colors.onSurface)
    }
}

/** Displays the current level as an independent touch target with cumulative and per-level EXP details.
 * @param experience LevelExperience verified for this character snapshot. @return Unit. Callers: OverviewHeader.
 */
@Composable
internal fun LevelProgress(experience: LevelExperience) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val title = stringResource(R.string.overview_experience)
    val level = stringResource(R.string.overview_level, experience.level)
    val percent = remember(experience) { String.format(Locale.ROOT, "%.2f%%", experience.progress * 100) }
    var details by remember(experience) { mutableStateOf(false) }
    val progress by animateFloatAsState(experience.progress.toFloat(), tween(260), label = "Level progress")
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = title) { details = true }.heightIn(min = 48.dp)
        .padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(level, style = type.titleSmall)
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
            trackColor = colors.onSurface.copy(alpha = .12f))
        OverviewValue(percent, type.labelLarge, colors.primary)
        Icon(Icons.Default.ChevronRight, null, Modifier.padding(start = 6.dp).size(18.dp), tint = colors.onSurfaceVariant)
    }
    if (details) AlertDialog(onDismissRequest = { details = false },
        title = { Text("$level → ${experience.level + 1}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OverviewReading(R.string.overview_progress, percent, emphasized = true)
                LinearProgressIndicator(progress = { experience.progress.toFloat() }, modifier = Modifier.fillMaxWidth())
                OverviewReading(R.string.overview_to_next, gameNumber(experience.remaining), emphasized = true)
                HorizontalDivider()
                OverviewReading(R.string.overview_earned, gameNumber(experience.earned))
                OverviewReading(R.string.overview_required, gameNumber(experience.required))
                HorizontalDivider()
                OverviewReading(R.string.overview_total_exp, gameNumber(experience.total))
                OverviewReading(R.string.overview_next_total, gameNumber(experience.target))
            }
        }, confirmButton = { TextButton(onClick = { details = false }) { Text(stringResource(R.string.game_ui_close)) } })
}

/** Shows the section title and optional reading, with a chevron for either inline or sheet details.
 * @param icon ImageVector marking this section. @param title String localized heading. @param summary String? short reading.
 * @param expanded Boolean? indicating inline visibility, null for a sheet. @param enabled Boolean allowing disclosure.
 * @param toggle () -> Unit opening the sheet or toggling inline details. @return Unit. Callers: OverviewHeader and OverviewStats.
 */
@Composable
internal fun OverviewDisclosure(icon: ImageVector, title: String, summary: String?, expanded: Boolean? = null,
    enabled: Boolean = true, toggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val action = stringResource(if (expanded == true) R.string.game_ui_hide_details else R.string.game_ui_show_details)
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClickLabel = action, onClick = toggle)
        .heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(icon, null, Modifier.size(19.dp), tint = colors.primary)
        Text(title, style = MaterialTheme.typography.titleSmall, color = colors.onSurface)
        if (summary == null) Spacer(Modifier.weight(1f))
        else Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (enabled && expanded == null) {
            Icon(Icons.Default.ChevronRight, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        } else if (enabled) {
            Icon(Icons.Default.ExpandMore, null, Modifier.size(18.dp).disclosureArrow(expanded == true), tint = colors.onSurfaceVariant)
        }
    }
}

/** Opens the battle and proficiency lists from their section titles.
 * @param page CharacterPage with all server-defined groups.
 * @param compact Boolean using stacked values on narrow screens and with large fonts.
 * @param loadout OverviewLoadout? tied to the current response. @param reader OverviewReader bound to this world.
 * @return Unit. Callers: CharacterScreen.
 */
@Composable
internal fun OverviewStats(page: CharacterPage, compact: Boolean, loadout: OverviewLoadout?, reader: OverviewReader) {
    val sections = listOf(R.string.overview_stats to page.statGroups, R.string.overview_proficiency to page.proficiencyGroups)
        .filter { it.second.isNotEmpty() }
    if (sections.isEmpty()) return
    val cache = remember(page, loadout, reader) { SourceCache() }
    val colors = MaterialTheme.colorScheme
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerLow) {
        Column {
            sections.forEachIndexed { index, (section, groups) -> key(section) {
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = colors.outlineVariant.copy(alpha = .65f))
                var open by rememberSaveable { mutableStateOf(false) }
                val title = stringResource(section)
                val icon = if (section == R.string.overview_stats) Icons.Outlined.MonitorHeart else Icons.Outlined.School
                OverviewDisclosure(icon, title, summary = null) { open = true }
                if (open) OverviewStatSheet(title, groups, compact, page, loadout, reader, cache) { open = false }
            } }
        }
    }
}

/** Keeps the close control visible while the grouped two-column readings scroll inside the sheet.
 * @param title String localized section name. @param groups List<CharacterStatGroup> in server order.
 * @param compact Boolean using stacked values for the available width and font scale.
 * @param page CharacterPage containing effective readings. @param loadout OverviewLoadout? for identity checks.
 * @param reader OverviewReader for read-only queries. @param cache SourceCache for this character snapshot.
 * @param onDismiss () -> Unit returning to the overview. @return Unit. Callers: OverviewStats.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverviewStatSheet(title: String, groups: List<CharacterStatGroup>, compact: Boolean, page: CharacterPage,
    loadout: OverviewLoadout?, reader: OverviewReader, cache: SourceCache, onDismiss: () -> Unit) {
    var detail by remember(page, reader) { mutableStateOf<Pair<CharacterStatGroup, CharacterStat>?>(null) }
    val colors = MaterialTheme.colorScheme
    val state = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    PageBottomSheet(onDismiss, state, Modifier.semantics { paneTitle = title }, containerColor = colors.surface) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { scope.launch { state.hide(); if (!state.isVisible) onDismiss() } }) {
                Icon(Icons.Default.Close, stringResource(R.string.game_ui_close))
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp).withPageBottom()) {
            items(groups) { group ->
                Text(if (group.name == "Vitals") stringResource(R.string.overview_vitals) else messageText(group.name),
                    Modifier.padding(start = 8.dp, bottom = 6.dp).semantics { heading() },
                    color = colors.primary, style = MaterialTheme.typography.titleSmall)
                Surface(shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerLow) {
                    Column {
                        group.values.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                pair.forEachIndexed { column, stat ->
                                    if (column == 1) VerticalDivider(Modifier.height(28.dp), color = colors.outlineVariant)
                                    val inspectable = statSource(group.name, stat.label) != null ||
                                        group.name == "Effective Primary Stats" && page.attributes.any { it.name == stat.label }
                                    OverviewStatCell(stat, compact, Modifier.weight(1f),
                                        inspect = if (inspectable) ({ detail = group to stat }) else null)
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
        detail?.let { (group, stat) ->
            if (group.name == "Effective Primary Stats") {
                val attribute = page.attributes.first { it.name == stat.label }
                AttributeDetails(page, attribute, attribute.value, attribute.nextExperience) { detail = null }
            } else {
                StatBreakdown(page, stat, requireNotNull(statSource(group.name, stat.label)), loadout, reader, cache) { detail = null }
            }
        }
    }
}

/** Shows one reading in the shared grid and enables taps only when source details are available.
 * @param stat CharacterStat from the server. @param compact Boolean stacking values below their labels.
 * @param modifier Modifier for equal grid cells. @param inspect (() -> Unit)? opening the reading's details.
 * @return Unit. Callers: OverviewStatSheet.
 */
@Composable
private fun OverviewStatCell(stat: CharacterStat, compact: Boolean, modifier: Modifier, inspect: (() -> Unit)?) {
    val type = MaterialTheme.typography
    val cell = if (inspect == null) modifier else modifier.clickable(
        onClickLabel = stringResource(R.string.game_ui_show_details), onClick = inspect)
    FlowRow(cell.heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
        maxItemsInEachRow = if (compact) 1 else 2, horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(messageText(stat.label), Modifier.padding(end = 6.dp), style = type.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OverviewValue(messageText(stat.displayAmount()), type.titleSmall.copy(fontFeatureSettings = "tnum"))
    }
}
