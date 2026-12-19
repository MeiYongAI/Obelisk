package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Renders the active [request] (Inspector) for [block] (RuleBlock) and [graph] (RuleGraph) with [vars] (RuleVariables).
 * [edit] ((Inspector?) -> Unit) navigates, [update] ((RuleBlock) -> Unit) edits the action, and [wire]
 * ((RuleGraph) -> Unit) replaces the graph. Returns Unit. Callers: ProgramWorkspace.
 */
@Composable
internal fun RuleInspector(request: Inspector, block: RuleBlock, graph: RuleGraph, vars: RuleVariables,
    edit: (Inspector?) -> Unit, update: (RuleBlock) -> Unit, wire: (RuleGraph) -> Unit) {
    val close = { edit(null) }
    val node = graph.node(request.node)
    val fields = block.fields
    val apply: (RuleBlock) -> Unit = { update(it); close() }
    val put: (RuleNode) -> Unit = { next ->
        if (node.acceptsInput) wire(graph.copy(nodes = graph.nodes + next.copy(id = graph.nextId, destination = node.id, shift = null)))
        else wire(graph.replace(next))
        close()
    }
    when (request.part) {
        RulePart.Palette -> TitledDialog(stringResource(R.string.block_add_condition), close) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Reading.entries.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { reading ->
                            Surface(onClick = { edit(request.copy(part = RulePart.Threshold, reading = reading)) }, modifier = Modifier.weight(1f),
                                shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                                Row(Modifier.heightIn(min = 58.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ReadingIcon(reading)
                                    Text(stringResource(reading.label), style = MaterialTheme.typography.titleSmall)
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = { edit(request.copy(part = RulePart.Formula)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.flow_more)); Icon(Icons.Default.ChevronRight, null)
                }
            }
        }
        RulePart.Logic -> {
            val gates = NodeKind.entries.filter { it.gate && (it != NodeKind.Not || !node.kind.gate || graph.inputs(node.id).size <= 1) }
            BlockChoices(R.string.rule_combine, gates, node.kind, { it.gateLabel() }, close) { kind ->
                wire(if (node.kind.gate) graph.replace(node.copy(kind = kind)) else graph.wrap(node.id, kind))
                close()
            }
        }
        RulePart.Threshold -> PredicateDialog(node.test, close, { test ->
            if (test == null) wire(graph.remove(node.id)) else put(node.copy(kind = NodeKind.Threshold, test = test))
        }, request.reading)
        RulePart.Formula -> RuleEditorSheet(R.string.block_condition, close) { finish ->
            val initial = if (node.kind == NodeKind.Formula) vars.parse(node.formula) else always
            ExpressionEditor(initial, true, vars, { finish(close) }, globalCondition = true,
                sheetTitle = R.string.block_condition, spell = block.choice.takeIf { block.move == Move.Spell }) { expr ->
                finish { put(node.copy(kind = NodeKind.Formula, formula = expr.source())) }
            }
        }
        RulePart.Action -> ActionDialog(block, close, apply)
        RulePart.Filter -> RuleEditorSheet(R.string.rule_filter, close) { finish ->
            ExpressionEditor(fields.target ?: always, true, vars, { finish(close) }, sheetTitle = R.string.rule_filter,
                spell = block.choice.takeIf { block.move == Move.Spell }) { expr ->
                finish { apply(block.copy(fields = fields.copy(target = expr.takeUnless { it == always }))) }
            }
        }
        RulePart.Priority -> RuleEditorSheet(R.string.rule_sort, close) { finish ->
            RulePriorityEditor(block, vars, { finish(close) }) { updated -> finish { apply(updated) } }
        }
        RulePart.Reason -> RuleNameDialog(R.string.tactic_wait_reason, fields.reason, close) {
            apply(block.copy(fields = fields.copy(reason = it)))
        }
    }
}

/** Keeps the canvas mounted and runs a single cancellation or commit after the sheet hides.
 * @param title Int resource identifying the property for accessibility.
 * @param close () -> Unit discards the local draft on outside dismissal.
 * @param content Composable receiving a finish callback that accepts a () -> Unit action.
 * @return Unit. Callers: RuleInspector.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleEditorSheet(title: Int, close: () -> Unit, content: @Composable (finish: (() -> Unit) -> Unit) -> Unit) {
    val state = rememberBottomSheetState(initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf<Job?>(null) }
    val label = stringResource(title)
    PageBottomSheet(close, state, Modifier.semantics { paneTitle = label },
        containerColor = MaterialTheme.colorScheme.surface, scrimColor = Color.Transparent) {
        Column(Modifier.fillMaxWidth().heightIn(max = 640.dp).padding(bottom = pageBottom)) {
            content { action ->
                if (closing?.isActive != true) closing = scope.launch {
                    state.hide()
                    if (!state.isVisible) action()
                }
            }
        }
    }
}

/** Pins navigation and confirmation above a scrollable body, including in the half-open sheet.
 * @param title Int resource for the active step.
 * @param close () -> Unit cancels the step or returns to the parent.
 * @param confirm Optional () -> Unit action for editable steps.
 * @param enabled Boolean indicating whether the pending value is valid.
 * @param nested Boolean selecting the return arrow instead of the cancel icon.
 * @param content Composable ColumnScope body for the active step.
 * @return Unit. Callers: RulePriorityEditor, ExpressionEditor and ExpressionChoices.
 */
@Composable
internal fun RuleEditorPanel(title: Int, close: () -> Unit, confirm: (() -> Unit)? = null, enabled: Boolean = true,
    nested: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(onClick = close) {
            if (nested) Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back))
            else Icon(Icons.Default.Close, stringResource(R.string.app_cancel))
        }
        Text(stringResource(title), Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
        if (confirm != null) Button(onClick = confirm, enabled = enabled) { Text(stringResource(R.string.block_ok)) }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** Returns this gate's localized String. No arguments. Callers: RuleInspector and RuleCanvas. */
@Composable
internal fun NodeKind.gateLabel() = if (this == NodeKind.Not) stringResource(R.string.flow_not) else ruleTerm(op)

/** Displays the game reading [reading] (Reading). Returns Unit. Callers: RuleInspector and RuleCanvas. */
@Composable
internal fun ReadingIcon(reading: Reading) {
    val (icon, palette) = when (reading) {
        Reading.Health -> Icons.Default.Favorite to ArtPalette.Life
        Reading.Mana -> Icons.Default.WaterDrop to ArtPalette.Frost
        Reading.Spirit -> Icons.Default.AutoAwesome to ArtPalette.Spirit
        Reading.Charge -> Icons.Default.Bolt to ArtPalette.Light
        Reading.Enemies -> Icons.Default.Groups to ArtPalette.Ember
        Reading.Round -> Icons.Default.Repeat to ArtPalette.Storm
    }
    Icon(icon, null, modifier = Modifier.size(20.dp), tint = palette.accent())
}
