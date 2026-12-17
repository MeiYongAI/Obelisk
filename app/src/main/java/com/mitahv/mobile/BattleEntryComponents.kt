package com.mitahv.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.messageText

/** Challenge entries gain a second column when there is room for two readable cards. */
internal val challengeColumns = GridCells.Adaptive(320.dp)

/** 按可用宽度排列各战斗模式的挑战卡片。
 * @param columns GridCells 挑战列布局。@param content LazyGridScope.() -> Unit 当前模式的挑战内容。
 * @return Unit。Callers: ArenaScreen、BattleModesScreen。
 */
@Composable
internal fun BattleEntryGrid(columns: GridCells, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = columns,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp).withPageBottom(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Shows each label and its value together, wrapping between metrics where possible. */
@Composable
internal fun BattleEntryMetrics(metrics: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val visible = metrics.filter { it.second.hasEntryValue() }
    if (visible.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        visible.forEach { (label, value) ->
            EntryMetric(label, value)
        }
    }
}

@Composable
private fun EntryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Text(
        buildAnnotatedString {
            append(label)
            append(" ")
            withStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.Medium)) { append(value) }
        },
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
    )
}

@Composable
private fun ChallengeMetricPair(firstLabel: String, first: String, secondLabel: String, second: String) {
    if (!first.hasEntryValue() && !second.hasEntryValue()) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (first.hasEntryValue()) EntryMetric(firstLabel, first, Modifier.weight(1f))
        if (second.hasEntryValue()) EntryMetric(secondLabel, second, Modifier.weight(1f))
    }
}

private val emptyEntryValues = setOf("", "-", "–", "—")

internal fun String.hasEntryValue(): Boolean = trim() !in emptyEntryValues

private val cooldownTime = Regex("""Cooldown:\s*(?:(\d+)H\s*)?(?:(\d+)M)?""", RegexOption.IGNORE_CASE)

@Composable
internal fun ChallengeUnavailable(reason: String) {
    val description = if (reason.hasEntryValue()) messageText(reason) else stringResource(R.string.game_ui_unavailable)
    val match = cooldownTime.matchEntire(reason.trim())
    val hours = match?.groups?.get(1)?.value
    val minutes = match?.groups?.get(2)?.value
    if (hours == null && minutes == null) {
        Text(description, Modifier.widthIn(max = 160.dp), style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val time = when {
        hours == null -> stringResource(R.string.game_ui_cd_minutes, requireNotNull(minutes))
        minutes == null -> stringResource(R.string.game_ui_cd_hours, hours)
        else -> stringResource(R.string.game_ui_cd_hours_minutes, hours, minutes)
    }
    Row(Modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(Icons.Outlined.Schedule, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(time, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Shared entry layout for Arena and Ring of Blood. The caller owns the start confirmation. */
@Composable
internal fun BattleChallengeEntry(
    title: String,
    minimumLevel: String,
    rounds: String,
    highestClear: String,
    experienceMultiplier: String,
    entryCost: String,
    clearBonus: String,
    status: String,
    action: @Composable () -> Unit,
) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                action()
            }
            ChallengeMetricPair(stringResource(R.string.game_ui_minimum_level), messageText(minimumLevel.removePrefix("Lv.").trim()),
                stringResource(R.string.game_ui_rounds_label), messageText(rounds))
            ChallengeMetricPair(stringResource(R.string.game_ui_highest_clear), messageText(highestClear),
                stringResource(R.string.game_ui_experience_multiplier), messageText(experienceMultiplier))
            ChallengeMetricPair(stringResource(R.string.game_ui_entry_cost_label), messageText(entryCost),
                stringResource(R.string.game_ui_clear_bonus), messageText(clearBonus))
            if (status.isNotBlank()) Text(messageText(status), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
