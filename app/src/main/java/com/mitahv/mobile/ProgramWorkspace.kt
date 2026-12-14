package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import java.io.Serializable

private enum class WorkspacePage { Canvas, Tags, Shared, Order }
internal enum class RulePart { Palette, Logic, Threshold, Formula, Action, Filter, Priority, Reason }
internal data class Inspector(val part: RulePart, val node: Int = 0, val reading: Reading = Reading.Health) : Serializable

/** Edits [program] (BattleProgram) through [change] (UpdateProgramDraft). [leave] ((Boolean) -> Unit)
 * receives the incomplete-graph flag. [save] (() -> Unit) stores a validated draft.
 * Returns Unit. Callers: BattleProgramScreen.
 */
@Composable
internal fun ProgramWorkspace(program: BattleProgram, change: UpdateProgramDraft, leave: (Boolean) -> Unit, save: () -> Unit) {
    val blocks = program.blocks
    var selected by rememberSaveable { mutableStateOf(blocks.firstOrNull()?.id) }
    val selectedIndex = blocks.indexOfFirst { it.id == selected }
    val block = blocks.getOrNull(selectedIndex)
    val vars = program.variables[block?.group] ?: emptyVariables
    var page by rememberSaveable { mutableStateOf(WorkspacePage.Canvas) }
    var shared by rememberSaveable { mutableStateOf<SharedEdit?>(null) }
    var inspector by rememberSaveable { mutableStateOf<Inspector?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var errors by rememberSaveable { mutableStateOf(arrayListOf<ProgramField>()) }
    var graph by rememberSaveable(selected, vars) { mutableStateOf(block?.graph()) }
    val history = remember(selected, vars) { mutableStateListOf<RuleGraph>() }
    val current = graph
    val result = remember(current, block, vars) { if (current != null && block != null) current.compile(block, vars) else null }
    val complete = result?.issue == null
    val close = { inspector = null }
    val back = {
        when {
            inspector != null -> close()
            shared != null -> shared = null
            page != WorkspacePage.Canvas -> page = WorkspacePage.Canvas
            else -> leave(!complete)
        }
    }
    BackHandler(enabled = LocalPageActive.current, onBack = back)
    val update: (RuleBlock) -> Unit = { updated ->
        change { draft -> draft.copy(blocks = draft.blocks.map { if (it.id == updated.id) updated else it }) }
    }
    val applyGraph: (RuleGraph) -> Unit = { next ->
        graph = next
        next.compile(requireNotNull(block), vars).rule?.let(update)
        close()
    }
    val editGraph: (RuleGraph) -> Unit = { next ->
        if (current != next) {
            if (history.size == 30) history.removeAt(0)
            history.add(requireNotNull(current))
            applyGraph(next)
        }
    }
    val move: (Int, Int) -> Unit = { from, to ->
        if (from != to) change { draft -> draft.copy(blocks = draft.blocks.toMutableList().apply { add(to, removeAt(from)) }) }
    }
    val remove: (Int) -> Unit = { index ->
        val remaining = blocks.toMutableList().apply { removeAt(index) }
        if (selected == blocks[index].id) selected = remaining.getOrNull(index.coerceAtMost(remaining.lastIndex))?.id
        change { it.copy(blocks = remaining) }
        if (remaining.isEmpty()) page = WorkspacePage.Canvas
    }
    val choose: (RuleBlock) -> Unit = { selected = it.id; page = WorkspacePage.Canvas }
    val section = when (page) {
        WorkspacePage.Canvas -> null
        WorkspacePage.Tags -> R.string.block_tags
        WorkspacePage.Shared -> R.string.flow_shared
        WorkspacePage.Order -> R.string.flow_order
    }
    Column(Modifier.widthIn(max = 900.dp).fillMaxSize().padding(bottom = pageBottom)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back)) }
            val title = section?.let { stringResource(it) } ?: program.name.ifBlank { stringResource(R.string.block_new) }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (shared == null) {
                if (page == WorkspacePage.Canvas) {
                    IconButton(enabled = complete, onClick = { page = WorkspacePage.Tags }) {
                        Icon(Icons.Default.Sell, stringResource(R.string.block_tags))
                    }
                    IconButton(enabled = complete, onClick = { page = WorkspacePage.Shared }) {
                        Icon(Icons.Default.Tune, stringResource(R.string.flow_shared))
                    }
                }
                TextButton(enabled = complete, onClick = {
                    if (program.canSave) save() else {
                        errors = ArrayList(program.missingFields)
                        page = WorkspacePage.Tags
                    }
                }) { Text(stringResource(R.string.block_save)) }
            }
        }
        PageStack(page, depth = { if (it == WorkspacePage.Canvas) 0 else 1 },
            modifier = Modifier.fillMaxWidth().weight(1f)) { panel ->
            when (panel) {
                WorkspacePage.Tags -> {
                    val list = rememberLazyListState()
                    LaunchedEffect(errors) { errors.firstOrNull()?.let { list.scrollToItem(it.ordinal) } }
                    LazyColumn(state = list, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(ProgramField.entries) { field ->
                            ProgramFieldEditor(program, field, field in errors) { transform ->
                                change { draft -> transform(draft).also { updated ->
                                    errors = ArrayList(errors.filter { it in updated.missingFields })
                                } }
                            }
                        }
                    }
                }
                WorkspacePage.Shared -> {
                    val groups = (listOf("") + program.variables.keys + blocks.map { it.group }).distinct()
                    Box(Modifier.fillMaxSize().pageArrival(shared, if (shared == null) 0 else 1)) {
                        key(shared) {
                            Column(Modifier.verticalScroll(rememberScrollState()).padding(12.dp)) {
                                SharedRuleSettings(program, groups, change, shared) { shared = it }
                            }
                        }
                    }
                }
                WorkspacePage.Order -> RuleOrder(blocks, choose, move, remove, update)
                WorkspacePage.Canvas -> if (block == null || current == null) {
                    Column(Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(Icons.Default.AccountTree, null, Modifier.size(42.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(stringResource(R.string.flow_first), style = MaterialTheme.typography.titleLarge)
                        Button(onClick = { adding = true }) {
                            Icon(Icons.Default.Add, null); Text(stringResource(R.string.block_add))
                        }
                        TextButton(onClick = { page = WorkspacePage.Tags }) { Text(stringResource(R.string.block_tags)) }
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        RuleStrip(blocks, block, complete, choose, { page = WorkspacePage.Order }, { adding = true }, move, remove)
                        Box(Modifier.weight(1f).fillMaxWidth().pageArrival(block.id, position = selectedIndex)) {
                            key(block.id) {
                                RuleCanvas(block, selectedIndex + 1, current, vars, requireNotNull(result), update, editGraph, { inspector = it },
                                    if (history.isEmpty()) null else { { applyGraph(history.removeAt(history.lastIndex)) } })
                            }
                        }
                    }
                    inspector?.let { request ->
                        key(request) {
                            RuleInspector(request, block, current, vars, { inspector = it }, update, editGraph)
                        }
                    }
                }
            }
        }
        if (section != null && page != WorkspacePage.Order && shared == null) {
            FilledTonalButton(onClick = back, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.flow_back_canvas))
            }
        }
    }
    if (adding) ActionDialog(null, { adding = false }) { added ->
        change { it.copy(blocks = it.blocks + added) }
        adding = false
        choose(added)
    }
}

/** Localizes this RuleBlock's action. No arguments. Returns String. Callers: rule strip, order and canvas. */
@Composable
internal fun RuleBlock.actionLabel() = if (choice.isEmpty()) stringResource(move.label) else battleRuleActionLabel(choice)

/** Shows [blocks] (List<RuleBlock>) with [selected] (RuleBlock) active. [enabled] (Boolean) locks switching during wiring.
 * [choose] ((RuleBlock) -> Unit), [order] and [add] (() -> Unit) navigate. [move] ((Int, Int) -> Unit) and
 * [remove] ((Int) -> Unit) manage priorities. Returns Unit. Callers: ProgramWorkspace.
 */
@Composable
private fun RuleStrip(blocks: List<RuleBlock>, selected: RuleBlock, enabled: Boolean, choose: (RuleBlock) -> Unit,
    order: () -> Unit, add: () -> Unit, move: (Int, Int) -> Unit, remove: (Int) -> Unit) {
    val list = rememberLazyListState()
    val index = blocks.indexOfFirst { it.id == selected.id }
    LaunchedEffect(index, selected.id) {
        val info = list.layoutInfo
        if (info.visibleItemsInfo.none { it.index == index && it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset })
            list.scrollToItem(index)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(enabled = enabled, onClick = order) { Icon(Icons.Default.FormatListNumbered, stringResource(R.string.flow_order)) }
        LazyRow(Modifier.weight(1f), state = list, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(blocks, key = { _, it -> it.id }) { i, rule ->
                val active = rule.id == selected.id
                val colors = MaterialTheme.colorScheme
                Surface(shape = MaterialTheme.shapes.medium, color = if (active) colors.primaryContainer else colors.surfaceContainer) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.clickable(enabled = enabled) { choose(rule) }.heightIn(min = 48.dp).padding(start = 10.dp, end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val label = stringResource(R.string.block_rule, i + 1)
                            Text((i + 1).toString(), Modifier.semantics { contentDescription = label }, style = MaterialTheme.typography.labelLarge)
                            if (!rule.enabled) Icon(Icons.Default.PauseCircle, stringResource(R.string.flow_disabled),
                                Modifier.size(17.dp), tint = colors.onSurfaceVariant)
                            Text(rule.actionLabel(), Modifier.widthIn(max = 114.dp), style = MaterialTheme.typography.titleSmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (active) OrderMenu(i, blocks.size, enabled, move, remove)
                    }
                }
            }
        }
        IconButton(enabled = enabled, onClick = add) { Icon(Icons.Default.Add, stringResource(R.string.block_add)) }
    }
}

/** Provides precise controls for [index] (Int) among [count] (Int) rules when [enabled] (Boolean).
 * [move] ((Int, Int) -> Unit) reorders and [remove] ((Int) -> Unit) deletes. [handle] (Boolean) shows the drag grip.
 * Returns Unit. Callers: RuleStrip and RuleOrderRow.
 */
@Composable
private fun OrderMenu(index: Int, count: Int, enabled: Boolean, move: (Int, Int) -> Unit, remove: (Int) -> Unit,
    handle: Boolean = false) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(enabled = enabled, onClick = { open = true }) {
            Icon(if (handle) Icons.Default.DragHandle else Icons.Default.MoreVert, stringResource(R.string.block_order, index + 1))
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.block_up)) }, enabled = index > 0,
                onClick = { open = false; move(index, index - 1) })
            DropdownMenuItem(text = { Text(stringResource(R.string.block_down)) }, enabled = index + 1 < count,
                onClick = { open = false; move(index, index + 1) })
            DropdownMenuItem(text = { Text(stringResource(R.string.block_remove_rule, index + 1), color = MaterialTheme.colorScheme.error) },
                onClick = { open = false; remove(index) })
        }
    }
}

/** Switches [rule] (RuleBlock) at [number] (Int) through [update] ((RuleBlock) -> Unit).
 * Returns Unit. Callers: RuleOrderRow and ActionTile.
 */
@Composable
internal fun RuleSwitch(rule: RuleBlock, number: Int, update: (RuleBlock) -> Unit) {
    val label = stringResource(R.string.flow_toggle, number)
    Switch(checked = rule.enabled, onCheckedChange = { update(rule.copy(enabled = it)) },
        modifier = Modifier.semantics { contentDescription = label })
}

/** Lists [blocks] (List<RuleBlock>) in priority order. [choose] ((RuleBlock) -> Unit) opens a canvas,
 * [move] ((Int, Int) -> Unit) and [remove] ((Int) -> Unit) edit the order. [update] ((RuleBlock) -> Unit)
 * changes one rule's enabled state. Returns Unit. Callers: ProgramWorkspace.
 */
@Composable
private fun RuleOrder(blocks: List<RuleBlock>, choose: (RuleBlock) -> Unit, move: (Int, Int) -> Unit,
    remove: (Int) -> Unit, update: (RuleBlock) -> Unit) {
    val list = rememberLazyListState()
    val active = rememberRuleDrag(list)
    val drag = active.value
    val slot = drag?.slot
    val preview = remember(blocks, drag, slot, drag?.settling) {
        if (drag == null || drag.settling || drag.from == slot) blocks
        else blocks.toMutableList().apply { add(drag.slot, removeAt(drag.from)) }
    }
    val type = MaterialTheme.typography
    val height = with(LocalDensity.current) {
        maxOf(76.dp, type.titleMedium.lineHeight.toDp() + type.bodyMedium.lineHeight.toDp() + 24.dp)
    }
    val rowShape = MaterialTheme.shapes.large
    Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 16.dp).ruleDrag(list, blocks, active, move)) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(preview, key = { _, rule -> rule.id }) { index, rule ->
                    if (rule.id == drag?.rule?.id) Spacer(Modifier.fillMaxWidth().height(height))
                    else RuleOrderRow(rule, index, blocks.size, choose, move, remove, update,
                        Modifier.height(height).animateItem(placementSpec = tween(210), fadeInSpec = null, fadeOutSpec = null))
                }
            }
            if (drag != null) {
                val lift = remember(drag) { Animatable(0f) }
                LaunchedEffect(drag, drag.settling) { lift.animateTo(if (drag.settling) 0f else 1f, tween(155)) }
                RuleOrderRow(drag.rule, drag.slot, blocks.size, choose, move, remove, update,
                    Modifier.height(height).clearAndSetSemantics {}.graphicsLayer {
                        translationY = drag.top
                        scaleX = 1f + .015f * lift.value
                        scaleY = scaleX
                        shadowElevation = 10.dp.toPx() * lift.value
                        shape = rowShape
                    }, lifted = true)
            }
        }
    }
}

/** Renders a fixed-height priority row with a single-line condition and a trailing drag/menu target.
 * @param rule RuleBlock displayed at [index] (Int, zero-based) among [count] (Int) rules.
 * @param choose (RuleBlock) -> Unit opening the editor.
 * @param move (Int, Int) -> Unit moving a rule via the menu. @param remove (Int) -> Unit deleting a rule.
 * @param update (RuleBlock) -> Unit changing the enabled state.
 * @param modifier Modifier controlling placement and height. @param lifted Boolean marking the floating copy.
 * @return Unit. Callers: RuleOrder.
 */
@Composable
private fun RuleOrderRow(rule: RuleBlock, index: Int, count: Int, choose: (RuleBlock) -> Unit,
    move: (Int, Int) -> Unit, remove: (Int) -> Unit, update: (RuleBlock) -> Unit, modifier: Modifier, lifted: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val summary = buildList {
        if (rule.fields.condition != always) add(expressionLabel(rule.fields.condition))
        rule.conditions.forEach { add(it.label()) }
    }.joinToString(" · ").ifEmpty { stringResource(R.string.block_always) }
    Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = if (lifted) colors.surfaceContainerHighest else colors.surfaceContainerLow,
        border = BorderStroke(1.dp, if (lifted) colors.primary else colors.outlineVariant.copy(alpha = .55f))) {
        Row(Modifier.clickable { choose(rule) }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = if (rule.enabled) colors.secondaryContainer else colors.surfaceContainerHighest,
                contentColor = if (rule.enabled) colors.onSecondaryContainer else colors.onSurfaceVariant) {
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    Text("${index + 1}", style = type.labelLarge, maxLines = 1)
                }
            }
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(rule.actionLabel(), style = type.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (rule.enabled) colors.onSurface else colors.onSurfaceVariant)
                Text(summary, style = type.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RuleSwitch(rule, index + 1, update)
            OrderMenu(index, count, true, move, remove, handle = true)
        }
    }
}
