package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.AttributeAllocation
import com.mitahv.mobile.data.BattleProgramStore
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.CharacterAttribute
import com.mitahv.mobile.model.CharacterPage
import java.math.BigDecimal

private data class AllocationDraft(val snapshot: String, val deltas: Map<String, Int>)

private val AllocationSaver = mapSaver<AllocationDraft>(
    save = { mapOf("snapshot" to it.snapshot) + it.deltas },
    restore = { saved -> AllocationDraft(saved.getValue("snapshot") as String,
        saved.filterKeys { it != "snapshot" }.mapValues { it.value as Int }) },
)

/** Sums the displayed contributions without rounding the server's effective attribute.
 * @receiver CharacterAttribute with its two signed columns. @param isekaiBonus String? shared by all attributes.
 * @return String showing the sum or the individual non-numeric modifiers. Callers: AttributeTile and CharacterOverviewTest.
 */
internal fun CharacterAttribute.bonusLabel(isekaiBonus: String?): String {
    val parts = listOfNotNull(artifactBonus, equipmentBonus, isekaiBonus).filter(String::isNotBlank)
    if (parts.isEmpty()) return ""
    val sum = parts.sumOf { it.trim().replace(",", "").replace('−', '-').toIntOrNull()?.toLong()
        ?: return parts.joinToString(" / ") }
    return (if (sum >= 0) "+" else "") + gameNumber(sum)
}

/** Retains the server's fractional equipment contribution, adding only the draft's change from the committed base.
 * @receiver CharacterPage with the server's effective primary stats. @param attribute CharacterAttribute being inspected.
 * @param current Int displayed base including the draft. @return String? effective reading when the server supplies it.
 * Callers: AttributeDetails and CharacterOverviewTest.
 */
internal fun CharacterPage.effectiveValue(attribute: CharacterAttribute, current: Int): String? {
    val reading = statGroups.firstOrNull { it.name.equals("Effective Primary Stats", ignoreCase = true) }
        ?.values?.firstOrNull { it.label.equals(attribute.name, ignoreCase = true) }?.value ?: return null
    val delta = current.toLong() - attribute.value + attribute.pendingDelta
    if (delta == 0L) return reading
    return reading.replace(",", "").toBigDecimalOrNull()?.add(BigDecimal.valueOf(delta))?.toPlainString()
}

/** Displays player progress and edits the six attributes directly on the current overview snapshot.
 * @param page CharacterPage with the active persona. @param worldKey String identifying its world.
 * @param busy Boolean locking actions during a request. @param actionError String? for an unconfirmed operation.
 * @param revision Int identifying the accepted response. @param library BattleProgramStore? for the shared collection and current account and world selection.
 * @param reader OverviewReader for the current world and account.
 * @param loadout OverviewLoadout? from the equipment form. @param onSetSelected (Int) -> Unit for switching sets.
 * @param onRefresh () -> Unit requesting fresh data. @param onDraftChanged (Boolean) -> Unit guarding shell navigation.
 * @param onPersonaSelected (String) -> Unit for switching. @param onRenamePersona (String) -> Unit saving a name.
 * @param onCreatePersona (String) -> Unit creating a persona. @param onApplyAttributes (Map<String, Int>) -> Unit submitting deltas.
 * @return Unit. Callers: GameShell.
 */
@Composable
internal fun CharacterScreen(page: CharacterPage, worldKey: String, busy: Boolean, actionError: String?, revision: Int,
    library: BattleProgramStore?, loadout: OverviewLoadout?, reader: OverviewReader,
    onSetSelected: (Int) -> Unit, onRefresh: () -> Unit,
    onDraftChanged: (Boolean) -> Unit, onPersonaSelected: (String) -> Unit, onRenamePersona: (String) -> Unit,
    onCreatePersona: (String) -> Unit, onApplyAttributes: (Map<String, Int>) -> Unit) {
    val snapshotKey = "$worldKey:${page.personaId}:${page.attributes}:${page.availableExperience}"
    val initial = remember(page.attributes) { page.attributes.associate { it.key to it.pendingDelta } }
    var draft by rememberSaveable(snapshotKey, revision, stateSaver = AllocationSaver) {
        mutableStateOf(AllocationDraft(snapshotKey, initial))
    }
    val deltas = if (draft.snapshot == snapshotKey) draft.deltas else initial
    val dirty = deltas != initial
    val enabled = !busy && actionError == null
    val remaining = remember(page, deltas) { AttributeAllocation.remainingExperience(page, deltas) }
    val current = loadout?.takeIf { it.revision == revision && it.personaId == page.personaId }
    var discard by remember(snapshotKey, revision) { mutableStateOf<(() -> Unit)?>(null) }
    val cancel = { draft = AllocationDraft(snapshotKey, initial) }
    /** Asks before a character change can replace an unsaved allocation.
     * @param action () -> Unit fetching or submitting a replacement snapshot.
     * @return Unit. Callers: CharacterScreen refresh and OverviewHeader callbacks.
     */
    fun replaceCharacter(action: () -> Unit) {
        if (dirty) discard = { cancel(); action() } else action()
    }
    LaunchedEffect(dirty, revision) { onDraftChanged(dirty) }
    BackHandler(enabled = dirty && !busy && LocalPageActive.current) { discard = cancel }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val fontScale = LocalDensity.current.fontScale
        val compact = maxWidth < 365.dp * fontScale
        val padding = if (compact) 12.dp else 16.dp
        val columns = if (maxWidth - padding * 2 >= 200.dp + 100.dp * fontScale) 2 else 1
        PageWithActions(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(), showActions = dirty,
            actions = {
                Row(Modifier.fillMaxWidth().padding(start = padding, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        val cost = page.availableExperience - remaining
                        Text(stringResource(if (cost < 0) R.string.overview_refund else R.string.overview_spent),
                            style = type.labelMedium, color = colors.onSurfaceVariant)
                        Text(gameNumber(kotlin.math.abs(cost)), style = type.titleSmall, color = colors.primary)
                    }
                    TextButton(enabled = !busy, onClick = cancel, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(R.string.game_ui_cancel))
                    }
                    Button(enabled = enabled && page.canEditAttributes && remaining >= 0,
                        modifier = Modifier.heightIn(min = 48.dp), onClick = { onApplyAttributes(deltas) }) {
                        Text(stringResource(R.string.game_ui_apply))
                    }
                }
            }) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = padding)
                .padding(top = 8.dp, bottom = pageBottom + 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (actionError != null) Surface(shape = MaterialTheme.shapes.large, color = colors.errorContainer) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(messageText(actionError), color = colors.onErrorContainer)
                        TextButton(onClick = { replaceCharacter(onRefresh) }) { Text(stringResource(R.string.game_ui_refresh_status)) }
                    }
                }
                OverviewHeader(page, current, library, compact, enabled,
                    onPersonaSelected = { id -> replaceCharacter { onPersonaSelected(id) } },
                    onSetSelected = { set -> replaceCharacter { onSetSelected(set) } },
                    onRenamePersona = { name -> replaceCharacter { onRenamePersona(name) } },
                    onCreatePersona = { kind -> replaceCharacter { onCreatePersona(kind) } })
                AttributeGrid(page, deltas, remaining, dirty, columns, enabled) { draft = AllocationDraft(snapshotKey, it) }
                OverviewStats(page, compact, current, reader)
            }
        }
    }
    discard?.let { action ->
        AlertDialog(onDismissRequest = { discard = null }, title = { Text(stringResource(R.string.game_ui_discard_attributes)) },
            confirmButton = { TextButton(onClick = { discard = null; action() }) {
                Text(stringResource(R.string.game_ui_discard)) } },
            dismissButton = { TextButton(onClick = { discard = null }) { Text(stringResource(R.string.game_ui_continue_editing)) } })
    }
}

/** Groups base attributes with a shared step selector and the experience available after all edits.
 * @param page CharacterPage containing the form and all-stat bonus. @param deltas Map<String, Int> of pending changes.
 * @param remaining Long budget after the draft. @param dirty Boolean indicating locally edited values.
 * @param columns Int number of tiles per row. @param enabled Boolean permitting edits to this snapshot.
 * @param change (Map<String, Int>) -> Unit updating the local allocation. @return Unit. Callers: CharacterScreen.
 */
@Composable
private fun AttributeGrid(page: CharacterPage, deltas: Map<String, Int>, remaining: Long, dirty: Boolean, columns: Int,
    enabled: Boolean, change: (Map<String, Int>) -> Unit) {
    var step by rememberSaveable(page.personaId) { mutableIntStateOf(1) }
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FlowRow(Modifier.fillMaxWidth().padding(start = 4.dp), horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.game_ui_attributes), style = type.titleMedium, fontWeight = FontWeight.Bold)
                    page.isekaiBonus?.let { bonus ->
                        Text("${stringResource(R.string.overview_isekai_bonus)} $bonus", style = type.labelMedium, color = colors.onSurfaceVariant)
                    }
                }
                val label = stringResource(if (dirty) R.string.overview_remaining else R.string.game_ui_available_exp)
                Text("$label ${gameNumber(remaining)}", style = type.bodySmall, color = if (dirty) colors.primary else colors.onSurfaceVariant)
            }
            if (page.canEditAttributes) {
                val steps = listOf(1, 10, 100)
                val width = 48.dp.coerceAtLeast(34.dp * LocalDensity.current.fontScale) * steps.size
                MotionSegments(steps.map { it.toString() }, steps.indexOf(step), Modifier.width(width),
                    enabled = { enabled }, description = { pluralStringResource(R.plurals.game_ui_adjust_step, steps[it], steps[it]) }) {
                    step = steps[it]
                }
            }
        }
        page.attributes.chunked(columns).forEach { row ->
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { attribute ->
                    AttributeTile(page, attribute, deltas, columns == 1, enabled, Modifier.weight(1f).fillMaxHeight()) { direction ->
                        change(AttributeAllocation.adjustBatch(page, attribute, deltas, direction, step))
                    }
                }
                if (row.size < columns) Spacer(Modifier.weight(1f))
            }
        }
        if (!page.canEditAttributes) Text(stringResource(R.string.game_ui_attributes_unavailable), color = colors.error)
    }
}

/** Shows one base value with separate bonus and draft amounts. Only the stepper edits the draft.
 * @param page CharacterPage providing experience and bonuses. @param attribute CharacterAttribute to display.
 * @param deltas Map<String, Int> for the entire draft. @param inline Boolean placing controls beside the label.
 * @param enabled Boolean permitting edits. @param modifier Modifier sizing equal grid tiles.
 * @param adjust (Int) -> Unit changing the draft by one signed step. @return Unit. Callers: AttributeGrid.
 */
@Composable
private fun AttributeTile(page: CharacterPage, attribute: CharacterAttribute, deltas: Map<String, Int>, inline: Boolean,
    enabled: Boolean, modifier: Modifier, adjust: (Int) -> Unit) {
    val type = MaterialTheme.typography
    val colors = MaterialTheme.colorScheme
    val name = gameText(attribute.name)
    val description = stringResource(R.string.game_ui_named_details, name)
    val bonus = remember(attribute, page.isekaiBonus) { attribute.bonusLabel(page.isekaiBonus) }
    val current = AttributeAllocation.currentValue(attribute, deltas)
    val delta = current - attribute.value
    var details by remember(attribute.key) { mutableStateOf(false) }
    val label: @Composable (Modifier) -> Unit = { layout ->
        Row(layout, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), maxItemsInEachRow = if (inline) 1 else 2,
                horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                Text(name, style = type.titleSmall)
                if (bonus.isNotEmpty()) OverviewValue(bonus, type.labelMedium, if (bonus.startsWith('-')) colors.error else bonusColor())
            }
            if (delta != 0) Text(if (delta > 0) "+$delta" else "$delta", style = type.labelLarge, color = colors.primary)
        }
    }
    val controls: @Composable (Modifier) -> Unit = { layout ->
        Row(layout, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            if (page.canEditAttributes) IconButton(onClick = { adjust(-1) }, enabled = enabled && AttributeAllocation.canDecrease(attribute, deltas)) {
                Icon(Icons.Default.Remove, stringResource(R.string.game_ui_decrease_attribute, name), Modifier.size(20.dp))
            }
            OverviewValue(gameNumber(current.toLong()), type.titleMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                if (delta == 0) colors.onSurface else colors.primary)
            if (page.canEditAttributes) IconButton(onClick = { adjust(1) }, enabled = enabled && AttributeAllocation.canIncrease(page, attribute, deltas)) {
                Icon(Icons.Default.Add, stringResource(R.string.game_ui_increase_attribute, name), Modifier.size(20.dp))
            }
        }
    }
    val tileColor by animateColorAsState(
        if (delta == 0) colors.surfaceContainerLow else colors.primaryContainer.copy(alpha = .5f),
        tween(220), label = "Draft attribute")
    Surface(onClick = { details = true }, shape = RoundedCornerShape(16.dp), color = tileColor,
        modifier = modifier.semantics { contentDescription = description }) {
        if (inline || !page.canEditAttributes) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                label(Modifier.weight(1f))
                controls(Modifier.widthIn(min = if (page.canEditAttributes) 156.dp else 48.dp))
            }
        } else {
            Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                label(Modifier.fillMaxWidth().padding(horizontal = 14.dp))
                controls(Modifier.fillMaxWidth())
            }
        }
    }
    if (details) {
        val next = if (delta == 0) attribute.nextExperience else AttributeAllocation.nextExperienceCost(current)
        AttributeDetails(page, attribute, current, next) { details = false }
    }
}

/** Displays the base, each source of bonus, the effective reading and the next point cost.
 * @param page CharacterPage providing the all-stat bonus and effective values. @param attribute CharacterAttribute being inspected.
 * @param current Int previewed base. @param next Long cost of the next point. @param close () -> Unit dismissing details.
 * @return Unit. Callers: AttributeTile and OverviewStatSheet.
 */
@Composable
internal fun AttributeDetails(page: CharacterPage, attribute: CharacterAttribute, current: Int, next: Long, close: () -> Unit) {
    AlertDialog(onDismissRequest = close, title = { Text(gameText(attribute.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OverviewReading(R.string.game_ui_base_attribute, gameNumber(current.toLong()))
                OverviewReading(R.string.overview_artifact_bonus, attribute.artifactBonus.ifBlank { "—" })
                OverviewReading(R.string.overview_equipment_bonus, attribute.equipmentBonus.ifBlank { "—" })
                page.isekaiBonus?.let { OverviewReading(R.string.overview_isekai_bonus, it) }
                HorizontalDivider()
                page.effectiveValue(attribute, current)?.let { value ->
                    val preview = current != attribute.value - attribute.pendingDelta
                    OverviewReading(if (preview) R.string.overview_projected else R.string.overview_effective, value, emphasized = true)
                }
                OverviewReading(R.string.game_ui_next_attribute, stringResource(R.string.game_ui_exp_amount, gameNumber(next)))
            }
        }, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.game_ui_close)) } })
}
