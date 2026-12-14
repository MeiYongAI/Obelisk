package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.zIndex
import com.mitahv.mobile.data.*
import kotlin.math.*

private val NodeShift.offset get() = Offset(x, y)
private data class Tile(val center: Offset, val width: Float, val height: Float) {
    val input get() = center - Offset(0f, height / 2)
    val output get() = center + Offset(0f, height / 2)
    val corner get() = input - Offset(width / 2, 0f)
    /** Checks [pos] (Offset) in canvas coordinates. Returns Boolean. Callers: RuleCanvas gesture handler. */
    fun contains(pos: Offset) = abs(pos.x - center.x) < width / 2 && abs(pos.y - center.y) < height / 2
}

/** Reserves a lane per leaf and centers parents over their children, including unconnected subtrees.
 * [block] (RuleBlock) determines target rows. [font] (Float) sizes text space. Returns Map<Int, Tile>. Callers: RuleCanvas.
 */
private fun RuleGraph.arranged(block: RuleBlock, font: Float): Map<Int, Tile> {
    val children = nodes.groupBy { it.destination }
    val tiles = mutableMapOf<Int, Tile>()
    val extra = (font - 1f).coerceAtLeast(0f) * 48f
    val actionHeight = 94f + extra + when {
        block.hasTargetSelector -> 100f + extra
        block.move == Move.Wait -> 50f + extra
        else -> 0f
    }
    var lane = 0f
    /** Places [node] (RuleNode) at [level] (Int) and returns its horizontal center (Float). Callers: arranged and place. */
    fun place(node: RuleNode, level: Int): Float {
        val inputs = children[node.id].orEmpty().map { place(it, level + 1) }
        val x = if (inputs.isEmpty()) lane.also { lane += 206f } else (inputs.first() + inputs.last()) / 2
        tiles[node.id] = if (node.kind == NodeKind.Action) Tile(Offset(x, actionHeight / 2), 278f, actionHeight)
            else Tile(Offset(x, -(level - 1) * (156f + extra) - 116f - extra / 2), 184f, 88f + extra)
        return x
    }
    place(action, 0)
    children[null].orEmpty().drop(1).forEach { place(it, 1) }
    val center = Offset((tiles.values.minOf { it.corner.x } + tiles.values.maxOf { it.corner.x + it.width }) / 2,
        (tiles.values.minOf { it.input.y } + tiles.values.maxOf { it.output.y }) / 2)
    return tiles.mapValues { (_, tile) -> tile.copy(center = tile.center - center) }
}

/** Picks this art palette's contrast foreground. No arguments. Returns Color. Callers: ReadingIcon and RuleCanvas. */
@Composable
internal fun ArtPalette.accent(): Color = if (MaterialTheme.colorScheme.surface.luminance() < .5f) ink else ground

/** Draws [block] (RuleBlock) at [number] (Int) using [graph] (RuleGraph), [vars] (RuleVariables) and
 * [result] (GraphResult). [update] ((RuleBlock) -> Unit) changes the enabled state,
 * [wire] ((RuleGraph) -> Unit) commits a connection, [edit] ((Inspector) -> Unit) opens a node,
 * [undo] ((() -> Unit)?) restores a graph edit. Returns Unit. Callers: ProgramWorkspace.
 */
@Composable
internal fun RuleCanvas(block: RuleBlock, number: Int, graph: RuleGraph, vars: RuleVariables, result: GraphResult,
    update: (RuleBlock) -> Unit, wire: (RuleGraph) -> Unit, edit: (Inspector) -> Unit, undo: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val dp = density.density
    val layout = remember(graph, block.hasTargetSelector, block.move, density.fontScale) { graph.arranged(block, density.fontScale) }
    var dragDelta by remember(graph) { mutableStateOf(Offset.Zero) }
    var pan by rememberSaveable { mutableStateOf(NodeShift(0f, 0f)) }
    var zoom by rememberSaveable { mutableFloatStateOf(1f) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var moving by remember(graph) { mutableStateOf<Int?>(null) }
    val arrangedTiles = remember(layout, graph) {
        graph.nodes.associate { node ->
            val tile = layout.getValue(node.id)
            node.id to tile.copy(center = tile.center + (node.shift?.offset ?: Offset.Zero))
        }
    }
    val tiles = remember(arrangedTiles, moving, dragDelta) {
        arrangedTiles.mapValues { (id, tile) ->
            val delta = if (moving == id) dragDelta else Offset.Zero
            tile.copy(center = tile.center + delta)
        }
    }
    val extentX = max(abs(arrangedTiles.values.minOf { it.corner.x }), abs(arrangedTiles.values.maxOf { it.corner.x + it.width }))
    val extentY = max(abs(arrangedTiles.values.minOf { it.input.y }), abs(arrangedTiles.values.maxOf { it.output.y }))
    val width = (extentX + 20) * 2
    val height = (extentY + 34) * 2
    val fit = min(viewport.width / dp / width, viewport.height / dp / height).coerceIn(.12f, 1f)
    val scale = fit * zoom
    val origin = Offset(viewport.width / 2f, viewport.height / 2f) + pan.offset * dp
    var source by remember(graph) { mutableStateOf<Int?>(null) }
    var cursor by remember(graph) { mutableStateOf<Offset?>(null) }
    var rejected by remember(graph) { mutableStateOf(false) }
    val reset = {
        pan = NodeShift(0f, 0f)
        zoom = 1f
        if (graph.nodes.any { it.shift != null }) wire(graph.copy(nodes = graph.nodes.map { it.copy(shift = null) }))
    }
    val cancel = { source = null; cursor = null; rejected = false }
    val active = source
    val target = cursor?.let { pos -> graph.nodes.firstOrNull { node ->
        node.acceptsInput && (tiles.getValue(node.id).input - pos).getDistance() < 35f / scale
    }?.id }
    val connect: (Int, Int) -> Unit = { from, to ->
        if (graph.canConnect(from, to)) {
            wire(graph.connect(from, to)); cancel()
        } else rejected = true
    }
    val add: (Int) -> Unit = { id ->
        if (graph.node(id).kind == NodeKind.Not && graph.inputs(id).isNotEmpty()) rejected = true
        else edit(Inspector(RulePart.Palette, id))
    }
    val tint = ArtPalette.Gale.accent()
    val logic = ArtPalette.Storm.accent()
    val action = ArtPalette.Frost.accent()
    val pending = rememberUpdatedState(wire)
    val currentTiles = rememberUpdatedState(tiles)
    BackHandler(enabled = source != null, onBack = cancel)
    Column(Modifier.fillMaxSize()) {
        HorizontalDivider(color = colors.outlineVariant)
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().background(colors.surfaceContainerLow)
            .onSizeChanged { viewport = it }.pointerInput(graph, viewport, fit, dp) {
                val center = Offset(size.width / 2f, size.height / 2f)
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val initialScale = fit * zoom
                    val start = ((down.position - center) / dp - pan.offset) / initialScale
                    val positions = currentTiles.value
                    val output = graph.nodes.lastOrNull { it.kind != NodeKind.Action &&
                        (positions.getValue(it.id).output - start).getDistance() < 23f / initialScale }
                    val tile = graph.nodes.lastOrNull { positions.getValue(it.id).contains(start) }
                    val initialPan = pan.offset
                    var drag = false
                    var pinch = false
                    var completed = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val point = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (point.isConsumed) break
                        val delta = (point.position - down.position) / dp
                        if (event.changes.size > 1) {
                            pinch = true; drag = true; moving = null; cancel()
                            val pivot = (event.calculateCentroid(useCurrent = false) - center) / dp
                            if (pivot.isSpecified) {
                                val next = (zoom * event.calculateZoom()).coerceIn(.4f, 2.5f)
                                val shifted = pivot + event.calculatePan() / dp + (pan.offset - pivot) * (next / zoom)
                                zoom = next; pan = NodeShift(shifted.x, shifted.y)
                            }
                        }
                        if (!drag && delta.getDistance() * dp > viewConfiguration.touchSlop) drag = true
                        if (drag) event.changes.forEach { it.consume() }
                        if (!point.pressed) {
                            if (drag && !pinch && output != null) {
                                val end = start + delta / initialScale
                                val hit = graph.nodes.firstOrNull { it.acceptsInput &&
                                    (positions.getValue(it.id).input - end).getDistance() < 35f / initialScale }
                                if (hit == null) cancel() else if (graph.canConnect(output.id, hit.id)) {
                                    pending.value(graph.connect(output.id, hit.id)); cancel()
                                } else { cancel(); rejected = true }
                            }
                            if (drag && !pinch && output == null && tile != null) {
                                val shift = (tile.shift?.offset ?: Offset.Zero) + delta / initialScale
                                pending.value(graph.replace(tile.copy(shift = NodeShift(shift.x, shift.y))))
                            }
                            completed = true
                            break
                        }
                        if (!drag || pinch) continue
                        when {
                            output != null -> {
                                source = output.id; cursor = start + delta / initialScale; rejected = false
                            }
                            tile != null -> {
                                moving = tile.id
                                dragDelta = delta / initialScale
                            }
                            else -> pan = NodeShift(initialPan.x + delta.x, initialPan.y + delta.y)
                        }
                    } while (true)
                    if (!completed) cancel()
                    moving = null
                }
            }) {
            Canvas(Modifier.fillMaxSize()) {
                val spacing = 20.dp.toPx() * scale.coerceAtLeast(.7f)
                var x = origin.x % spacing
                while (x < size.width) {
                    var y = origin.y % spacing
                    while (y < size.height) {
                        drawCircle(colors.outline.copy(alpha = .24f), .9.dp.toPx(), Offset(x, y)); y += spacing
                    }
                    x += spacing
                }
                for (node in graph.nodes.drop(1)) {
                    val end = if (node.id == active && cursor != null) cursor else node.destination?.let { tiles.getValue(it).input }
                    if (end == null) continue
                    val a = origin + tiles.getValue(node.id).output * (dp * scale)
                    val b = origin + end * (dp * scale)
                    val bend = max(32 * dp * scale, abs(a.y - b.y) / 2)
                    val curve = Path().apply { moveTo(a.x, a.y); cubicTo(a.x, a.y + bend, b.x, b.y - bend, b.x, b.y) }
                    val color = if (node.kind.gate) logic else tint
                    drawPath(curve, if (node.id == active) colors.primary else color.copy(alpha = .8f),
                        style = Stroke((if (node.id == active) 3.5f else 2.4f) * dp, cap = StrokeCap.Round))
                }
            }
            graph.nodes.forEach { node -> key(node.id) {
                val tile = tiles.getValue(node.id)
                val label = when (node.kind) {
                    NodeKind.Action -> block.actionLabel()
                    NodeKind.Threshold -> requireNotNull(node.test).label()
                    NodeKind.Formula -> expressionLabel(remember(vars, node.formula) { vars.parse(node.formula) })
                    else -> node.kind.gateLabel()
                }
                val color = when {
                    result.node == node.id -> colors.error
                    node.id == active -> colors.primary
                    node.kind.gate -> logic
                    node.kind == NodeKind.Action -> action
                    else -> tint
                }
                val position = origin + (tile.corner - Offset(0f, 24f)) * (dp * scale)
                Box(Modifier.zIndex(if (moving == node.id) 1f else 0f)
                    .offset { IntOffset(position.x.roundToInt(), position.y.roundToInt()) }
                    .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = TransformOrigin(0f, 0f) }
                    .wrapContentSize(Alignment.TopStart, unbounded = true).size(tile.width.dp, (tile.height + 48).dp)) {
                    val inputs = graph.inputs(node.id).size
                    val open = {
                        edit(Inspector(when (node.kind) {
                            NodeKind.Action -> RulePart.Action
                            NodeKind.Threshold -> RulePart.Threshold
                            NodeKind.Formula -> RulePart.Formula
                            else -> RulePart.Logic
                        }, node.id))
                    }
                    Surface(Modifier.padding(vertical = 24.dp).fillMaxSize(), shape = RoundedCornerShape(16.dp),
                        shadowElevation = if (moving == node.id) 7.dp else 2.dp,
                        color = colors.surface, border = BorderStroke(if (node.id == active || result.node == node.id) 2.dp else 1.dp,
                            color.copy(alpha = if (node.id == active || result.node == node.id) 1f else .46f))) {
                        if (node.kind == NodeKind.Action) ActionTile(block, number, label, inputs, color, update, edit)
                        else Column(Modifier.fillMaxSize().clickable(onClick = open).padding(start = 14.dp, end = 6.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.Center) {
                            Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (node.test != null) ReadingIcon(node.test.reading)
                                else Icon(if (node.kind.gate) Icons.Default.AccountTree else Icons.Default.Functions, null,
                                    tint = color, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (node.kind.gate) label else stringResource(R.string.block_when), Modifier.weight(1f),
                                    style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                var menu by remember { mutableStateOf(false) }
                                Box {
                                    IconButton(onClick = { menu = true }) {
                                        Icon(Icons.Default.MoreHoriz, stringResource(R.string.flow_node_options, label), Modifier.size(20.dp))
                                    }
                                    DropdownMenu(menu, { menu = false }) {
                                        DropdownMenuItem(text = { Text(stringResource(R.string.flow_edit)) }, onClick = { menu = false; open() })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.flow_not)) },
                                            onClick = { menu = false; wire(graph.negate(node.id)) })
                                        if (node.destination != null) DropdownMenuItem(text = { Text(stringResource(R.string.flow_disconnect)) },
                                            onClick = { menu = false; wire(graph.connect(node.id, null)) })
                                        DropdownMenuItem(text = { Text(stringResource(R.string.block_remove), color = colors.error) },
                                            onClick = { menu = false; wire(graph.remove(node.id)) })
                                    }
                                }
                            }
                            Text(if (node.kind.gate) stringResource(R.string.flow_wired, inputs) else label, Modifier.padding(end = 8.dp),
                                style = if (node.kind.gate) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (node.acceptsInput) {
                        val valid = active != null && graph.canConnect(active, node.id)
                        Port(Modifier.align(Alignment.TopCenter), if (valid) colors.primary else color,
                            stringResource(if (active == null) R.string.flow_add_input else R.string.flow_input, label),
                            valid || target == node.id, inputs == 0) {
                            if (active == null) add(node.id) else connect(active, node.id)
                        }
                    }
                    if (node.kind != NodeKind.Action) Port(Modifier.align(Alignment.BottomCenter), color,
                        stringResource(R.string.flow_output, label), active == node.id, false) {
                        rejected = false; source = node.id.takeUnless { active == it }
                    }
                }
            } }
        }
        HorizontalDivider(color = colors.outlineVariant)
        val message = when {
            rejected -> R.string.flow_rejected
            active != null -> R.string.flow_connect
            result.issue == GraphIssue.Detached -> R.string.flow_detached
            result.issue == GraphIssue.MissingInput -> R.string.flow_missing
            result.issue == GraphIssue.Limit -> R.string.rule_structure_limit
            graph.nodes.size == 1 -> R.string.flow_action_hint
            else -> R.string.flow_hint
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(message), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = if (rejected || result.issue != null && active == null) colors.error else colors.onSurfaceVariant)
            if (active != null || rejected) IconButton(onClick = cancel) { Icon(Icons.Default.Close, stringResource(R.string.app_cancel)) }
            IconButton(onClick = { cancel(); undo?.invoke() }, enabled = undo != null) { Icon(Icons.AutoMirrored.Filled.Undo, stringResource(R.string.game_ui_undo)) }
            IconButton(onClick = reset) { Icon(Icons.Default.CenterFocusStrong, stringResource(R.string.flow_arrange)) }
        }
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = {
                cancel()
                val missing = result.node?.takeIf { result.issue == GraphIssue.MissingInput }
                add(missing ?: graph.action.id)
            }, modifier = Modifier.weight(1.3f).heightIn(min = 48.dp), contentPadding = PaddingValues(8.dp)) {
                Icon(Icons.Default.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.block_add_condition))
            }
            FilledTonalButton(onClick = { cancel(); edit(Inspector(RulePart.Logic)) }, modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(8.dp)) {
                Icon(Icons.Default.AccountTree, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.flow_add_logic))
            }
        }
    }
}

/** Creates one wire endpoint with [modifier] (Modifier), [color] (Color), [name] (String), [active] and [empty]
 * (Boolean) status and [click] (() -> Unit) interaction. Returns Unit. Callers: RuleCanvas.
 */
@Composable
private fun Port(modifier: Modifier, color: Color, name: String, active: Boolean, empty: Boolean, click: () -> Unit) {
    Box(modifier.size(48.dp).semantics { contentDescription = name }.clickable(onClick = click), contentAlignment = Alignment.Center) {
        Box(Modifier.size(if (active || empty) 23.dp else 16.dp).background(MaterialTheme.colorScheme.surface, CircleShape)
            .border(2.dp, color, CircleShape), contentAlignment = Alignment.Center) {
            if (empty) Icon(Icons.Default.Add, null, Modifier.size(16.dp), tint = color)
            else Box(Modifier.size(if (active) 13.dp else 8.dp).background(color, CircleShape))
        }
    }
}

/** Shows the action of [block] (RuleBlock), its [label] (String) and [inputs] (Int) with [color] (Color).
 * [number] (Int) identifies the switch, [update] ((RuleBlock) -> Unit) toggles the rule and
 * [edit] ((Inspector) -> Unit) opens action-specific properties. Returns Unit. Callers: RuleCanvas.
 */
@Composable
private fun ActionTile(block: RuleBlock, number: Int, label: String, inputs: Int, color: Color,
    update: (RuleBlock) -> Unit, edit: (Inspector) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().weight(1f).clickable { edit(Inspector(RulePart.Action)) }.background(color.copy(alpha = .08f))
            .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val icon = Modifier.size(38.dp)
            when (block.move) {
                Move.Item -> ItemArtwork(block.choice, "Items", icon)
                Move.Wait -> Icon(Icons.Default.PanTool, null, icon, tint = color)
                Move.Spirit -> Icon(Icons.Default.Bolt, null, icon, tint = color)
                Move.Defend -> Icon(Icons.Default.Shield, null, icon, tint = color)
                Move.Focus -> Icon(Icons.Default.CenterFocusStrong, null, icon, tint = color)
                Move.Attack -> Icon(Icons.Default.SportsMartialArts, null, icon, tint = color)
                Move.Skill, Move.Spell -> BattleIcon(battleActionKeys[block.choice], label, icon)
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(when {
                    !block.enabled -> R.string.flow_disabled
                    inputs == 0 -> R.string.block_always
                    inputs == 1 -> R.string.block_then
                    else -> R.string.flow_all_inputs
                }),
                    style = MaterialTheme.typography.labelMedium, color = color)
                Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            RuleSwitch(block, number, update)
        }
        val fields = block.fields
        if (block.hasTargetSelector) {
            ActionProperty(R.string.rule_filter, fields.target?.let { expressionLabel(it) } ?: stringResource(R.string.rule_all_targets)) {
                edit(Inspector(RulePart.Filter))
            }
            ActionProperty(R.string.rule_sort, if (fields.scores.isEmpty()) stringResource(block.aim.label)
                else fields.scores.map { expressionLabel(it.sortValue) + if (it.sortValue === it) " ↓" else " ↑" }
                    .joinToString(" → ")) { edit(Inspector(RulePart.Priority)) }
        }
        if (block.move == Move.Wait) ActionProperty(R.string.tactic_wait_reason, fields.reason) { edit(Inspector(RulePart.Reason)) }
    }
}

/** Shows property [title] (resource Int) and [value] (String). [open] (() -> Unit) edits it. Returns Unit. Callers: ActionTile. */
@Composable
private fun ActionProperty(title: Int, value: String, open: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().height(49.dp).clickable(onClick = open).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Default.ChevronRight, null, Modifier.size(16.dp))
    }
}
