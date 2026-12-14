package com.mitahv.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.ui.Alignment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.BattleScene

internal val battleScenes = BattleScene.entries.filterNot { it == BattleScene.General }

/** Edits plain text [initial] under [title]. [close] cancels and [apply] saves the text. Returns Unit.
 * Callers: RuleInspector.
 */
@Composable
internal fun RuleNameDialog(title: Int, initial: String, close: () -> Unit, apply: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(title)) },
        text = { OutlinedTextField(text,{ text = it }, Modifier.fillMaxWidth(), singleLine = true) },
        confirmButton = { TextButton(onClick = { apply(text.trim()) }) { Text(stringResource(R.string.block_ok)) } },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.app_cancel)) } })
}

/** Separates the display value of a ranking metric from its sort direction. */
internal val TacticExpr.sortValue: TacticExpr get() = if (this is TacticExpr.Call && op == "neg") args.single() else this

/** Drafts a preset or ordered ranking metrics for [block] (RuleBlock) using [vars] (RuleVariables).
 * [close] (() -> Unit) cancels; [apply] ((RuleBlock) -> Unit) stores only the confirmed selection.
 * Returns Unit. Callers: RuleInspector.
 */
@Composable
internal fun RulePriorityEditor(block: RuleBlock, vars: RuleVariables, close: () -> Unit, apply: (RuleBlock) -> Unit) {
    var scores by rememberSaveable { mutableStateOf(ArrayList(block.fields.scores.map { it.source() })) }
    var preset by rememberSaveable { mutableStateOf(block.aim) }
    var custom by rememberSaveable { mutableStateOf(scores.isNotEmpty()) }
    var editing by rememberSaveable { mutableIntStateOf(-1) }
    val metrics = remember(scores, vars) { scores.map(vars::parse) }
    if (editing >= 0) {
        val index = editing
        val original = metrics.getOrNull(index)
        ExpressionEditor(original?.sortValue ?: TacticExpr.Field("power"), false, vars, { editing = -1 },
            sheetTitle = R.string.rule_choose_metric) { value ->
            val score = if (original?.sortValue !== original) TacticExpr.Call("neg", listOf(value)) else value
            scores = ArrayList(scores).apply { if (index == size) add(score.source()) else set(index, score.source()) }
            custom = true
            editing = -1
        }
        return
    }
    RuleEditorPanel(R.string.rule_sort, close, confirm = {
        apply(block.copy(aim = if (custom) block.aim else preset, fields = block.fields.copy(scores = if (custom) metrics else emptyList())))
    }) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Aim.entries.forEach { aim ->
                FilterChip(!custom && preset == aim, { preset = aim; custom = false }, label = { Text(stringResource(aim.label)) })
            }
            if (scores.isNotEmpty()) FilterChip(custom, { custom = true }, label = { Text(stringResource(R.string.rule_custom_order)) })
        }
        if (custom) metrics.forEachIndexed { i, expr ->
            val descending = expr.sortValue === expr
            val label = expressionLabel(expr.sortValue)
            HorizontalDivider()
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text((i + 1).toString(), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleMedium)
                Text(label, Modifier.weight(1f).clickable { editing = i }.padding(12.dp), style = MaterialTheme.typography.titleMedium)
                IconButton(onClick = {
                    scores = ArrayList(scores).apply { removeAt(i) }
                    if (scores.isEmpty()) custom = false
                }) { Icon(Icons.Default.Close, stringResource(R.string.block_named_action, stringResource(R.string.block_remove), label)) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    val next = if (descending) TacticExpr.Call("neg", listOf(expr)) else expr.sortValue
                    scores = ArrayList(scores).apply { set(i, next.source()) }
                }) {
                    Icon(if (descending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward, null, Modifier.size(18.dp))
                    Text(stringResource(if (descending) R.string.rule_highest else R.string.rule_low))
                }
                Spacer(Modifier.weight(1f))
                if (scores.size > 1) {
                    IconButton(enabled = i > 0, onClick = { scores = ArrayList(scores).apply { add(i - 1, removeAt(i)) } }) {
                        Icon(Icons.Default.ExpandLess, stringResource(R.string.block_named_action, stringResource(R.string.block_up), label))
                    }
                    IconButton(enabled = i < scores.lastIndex, onClick = { scores = ArrayList(scores).apply { add(i + 1, removeAt(i)) } }) {
                        Icon(Icons.Default.ExpandMore, stringResource(R.string.block_named_action, stringResource(R.string.block_down), label))
                    }
                }
            }
        }
        if (custom || scores.isEmpty()) OutlinedButton(onClick = { editing = scores.size }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null, Modifier.size(18.dp))
            Text(stringResource(if (scores.isEmpty()) R.string.rule_choose_metric else R.string.rule_more_score))
        }
    }
}

private val lifetimes = linkedMapOf("let" to R.string.rule_scope_let, "wave" to R.string.rule_scope_wave,
    "fight" to R.string.rule_scope_fight, "slotvar" to R.string.rule_scope_slotvar)

/** A shared definition being edited in the configuration workspace. */
internal data class SharedEdit(val group: String, val index: Int, val variable: Boolean) : java.io.Serializable

/** Displays [program] (BattleProgram) shared values and conditions for [groups] (List<String>).
 * [change] (UpdateProgramDraft) updates the draft. [editing] (SharedEdit?) locates the open fields and
 * [edit] ((SharedEdit?) -> Unit) selects or closes them. Returns Unit. Callers: ProgramWorkspace.
 */
@Composable
internal fun SharedRuleSettings(program: BattleProgram, groups: List<String>, change: UpdateProgramDraft,
    editing: SharedEdit?, edit: (SharedEdit?) -> Unit) {
    var selected by rememberSaveable { mutableStateOf("") }
    val group = editing?.group ?: selected.takeIf { it in groups }.orEmpty()
    val vars = program.variables[group] ?: emptyVariables
    var expanded by rememberSaveable(group) { mutableStateOf(vars.values.size <= 3) }
    val colors = MaterialTheme.colorScheme
    val save: (RuleVariables) -> Unit = { updated ->
        change { draft ->
            val next = if (updated.values.isEmpty() && updated.guards.isEmpty()) draft.variables - group
                else draft.variables + (group to updated)
            draft.copy(variables = next)
        }
        edit(null)
    }
    Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (groups.size == 1) {
                Text(stringResource(R.string.rule_shared), style = MaterialTheme.typography.titleSmall)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    groups.forEachIndexed { index, key ->
                        FilterChip(group == key, { selected = key }, enabled = editing == null,
                            label = { Text(stringResource(R.string.rule_group, index + 1)) })
                    }
                }
            }
            if (editing != null) {
                SharedExpression(vars, editing, { edit(null) }, save)
                return@Column
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { edit(SharedEdit(group, vars.values.size, variable = true)) }) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.rule_add_variable))
                }
                TextButton(onClick = { edit(SharedEdit(group, vars.guards.size, variable = false)) }) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.rule_add_guard))
                }
            }
            if (vars.guards.isNotEmpty()) {
                vars.guards.forEachIndexed { index, condition ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            BlockSocket(if (index == 0) R.string.rule_group_guard else R.string.block_and,
                                expressionLabel(condition), colors.secondaryContainer) {
                                edit(SharedEdit(group, index, variable = false))
                            }
                        }
                        IconButton(onClick = { save(vars.copy(guards = vars.guards.toMutableList().apply { removeAt(index) })) }) {
                            Icon(Icons.Default.Close, stringResource(R.string.block_remove_condition))
                        }
                    }
                }
            }
            if (vars.values.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.rule_variables, vars.values.size), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Icon(Icons.Default.ExpandMore, null, Modifier.disclosureArrow(expanded))
                }
                MotionReveal(expanded, spacing = 4.dp) {
                    vars.values.forEachIndexed { index, value ->
                        val used = remember(program, group, value.name) {
                            vars.guards.any { it.references(value.name) } ||
                                vars.values.any { it.name != value.name && it.expr.references(value.name) } ||
                                program.blocks.any { it.group == group && with(it.fields) {
                                    condition.references(value.name) || target?.references(value.name) == true ||
                                        scores.any { score -> score.references(value.name) }
                                } }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                BlockSocket(lifetimes.getValue(value.scope), value.name + " · " + expressionLabel(value.expr),
                                    colors.tertiaryContainer) { edit(SharedEdit(group, index, variable = true)) }
                            }
                            IconButton(enabled = !used, onClick = { save(vars.copy(values = vars.values - value)) }) {
                                val action = stringResource(if (used) R.string.rule_variable_used else R.string.block_remove)
                                Icon(if (used) Icons.Default.Lock else Icons.Default.Close,
                                    stringResource(R.string.block_named_action, action, value.name))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Edits [editing] (SharedEdit) within [vars] (RuleVariables) without opening a separate page.
 * [close] (() -> Unit) cancels, [save] ((RuleVariables) -> Unit) replaces this group after confirmation.
 * Returns Unit. Callers: SharedRuleSettings.
 */
@Composable
private fun SharedExpression(vars: RuleVariables, editing: SharedEdit, close: () -> Unit, save: (RuleVariables) -> Unit) {
    val index = editing.index
    if (!editing.variable) {
        Text(stringResource(R.string.rule_group_guard), style = MaterialTheme.typography.titleMedium)
        ExpressionEditor(vars.guards.getOrNull(index) ?: always, true, vars, close, globalCondition = true) { condition ->
            val guards = vars.guards.toMutableList()
            if (index < guards.size) guards.removeAt(index)
            if (condition != always) guards.add(index, condition)
            save(vars.copy(guards = guards))
        }
        return
    }
    val current = vars.values.getOrNull(index)
    var name by rememberSaveable { mutableStateOf(current?.name.orEmpty()) }
    var lifetime by rememberSaveable { mutableStateOf(current?.scope ?: "let") }
    var choosingValue by rememberSaveable { mutableStateOf(current != null) }
    if (!choosingValue) {
        val valid = name.length <= 64 && name.matches(variableNamePattern) && name !in vars.names && name !in ruleTermKeys
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.rule_var_name)) }, isError = name.isNotEmpty() && !valid)
        if (name.isNotEmpty() && !valid) Text(stringResource(R.string.rule_name_error), color = MaterialTheme.colorScheme.error)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            lifetimes.forEach { (key, label) ->
                FilterChip(lifetime == key, { lifetime = key }, label = { Text(stringResource(label)) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = close) { Text(stringResource(R.string.app_cancel)) }
            Button(enabled = valid, onClick = { choosingValue = true }) { Text(stringResource(R.string.rule_set_value)) }
        }
        return
    }
    Text(name + " · " + stringResource(lifetimes.getValue(lifetime)), style = MaterialTheme.typography.titleMedium)
    val choices = remember(vars, editing, lifetime, name) {
        val previous = vars.values.take(index)
        RuleVariables(if (lifetime == "let") previous else previous + TacticValue(lifetime, name, always))
    }
    ExpressionEditor(current?.expr ?: TacticExpr.Number(0.0), false, choices,
        close = close, hiddenName = name) { expression ->
        val values = vars.values.toMutableList()
        val value = TacticValue(lifetime, name, expression)
        if (index == values.size) values.add(value) else values[index] = value
        save(vars.copy(values = values))
    }
}
