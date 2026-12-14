package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*

/** Presents [options] with [label] under [title], marking [selected]. [close] cancels and [choose] applies
 * an option. Returns Unit. Callers: RuleInspector, ActionDialog, PredicateDialog and ExpressionEditor.
 */
@Composable
internal fun <T> BlockChoices(title: Int, options: List<T>, selected: T?, label: @Composable (T) -> String,
    close: () -> Unit, choose: (T) -> Unit) {
    if (options.size > 12) {
        MobileChoiceSheet(stringResource(title), options.mapIndexed { i, item -> MobileChoice(i.toString(), label(item)) },
            selected?.let { options.indexOf(it).toString() }, onSelect = { choose(options[it.toInt()]) }, onDismiss = close)
        return
    }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(title)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                items(options) { option ->
                    Row(Modifier.fillMaxWidth().selectable(option == selected, role = Role.RadioButton) { choose(option) }
                        .heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(label(option), Modifier.weight(1f))
                        if (option == selected) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.app_cancel)) } })
}

/** Chooses an action and, when needed, its in-game name. A null [block] creates a rule. [close] cancels and [apply] replaces
 * the block. Returns Unit. Callers: ProgramWorkspace and RuleInspector.
 */
@Composable
internal fun ActionDialog(block: RuleBlock?, close: () -> Unit, apply: (RuleBlock) -> Unit) {
    var kind by rememberSaveable { mutableStateOf<Move?>(null) }
    val move = kind
    val select: (Move, String) -> Unit = { selected, name ->
        val original = block ?: RuleBlock()
        var fields = original.fields
        if (!selected.targets(name)) fields = fields.copy(target = null, scores = emptyList())
        if (selected != Move.Wait) fields = fields.copy(reason = "")
        apply(original.copy(move = selected, choice = name, fields = fields))
    }
    if (move == null) BlockChoices(R.string.block_action, Move.entries, block?.move, { stringResource(it.label) }, close) {
        if (it.choices.isEmpty()) select(it, "")
        else kind = it
    } else MobileChoiceSheet(stringResource(move.label), move.choices.map { MobileChoice(it, battleRuleActionLabel(it)) },
        block?.choice, onSelect = { select(move, it) }, onDismiss = { kind = null }, searchable = false, compact = true)
}

/** Adds or edits [initial]. [close] cancels; [apply] receives the confirmed predicate or null for removal.
 * [readingChoice] (Reading) preselects the new input. Returns Unit. Callers: RuleInspector.
 */
@Composable
internal fun PredicateDialog(initial: Predicate?, close: () -> Unit, apply: (Predicate?) -> Unit, readingChoice: Reading = Reading.Health) {
    var reading by rememberSaveable { mutableStateOf(initial?.reading ?: readingChoice) }
    var relation by rememberSaveable { mutableStateOf(initial?.comparison ?: Comparison.Below) }
    var text by rememberSaveable { mutableStateOf((initial?.value ?: if (readingChoice.vital == null) 1 else 40).toString()) }
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking) {
        BlockChoices(R.string.block_condition, Reading.entries, reading, { stringResource(it.label) }, { picking = false }) {
            if ((reading.vital == null) != (it.vital == null)) text = if (it.vital == null) "1" else "40"
            reading = it
            picking = false
        }
        return
    }
    val value = text.toIntOrNull()?.takeIf { it >= 0 && (reading.vital == null || it <= 100) }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.block_condition)) }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(reading.label)) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Comparison.entries.forEach { comparison ->
                    FilterChip(relation == comparison, { relation = comparison }, label = { Text(stringResource(comparison.label)) })
                }
            }
            OutlinedTextField(text, { if (it.all(Char::isDigit)) text = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.block_threshold)) }, suffix = { if (reading.vital != null) Text("%") },
                isError = text.isNotEmpty() && value == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            if (initial != null) TextButton(onClick = { apply(null) }) { Text(stringResource(R.string.block_remove_condition)) }
        }
    }, confirmButton = { Button(onClick = { value?.let { apply(Predicate(reading, relation, it)) } }, enabled = value != null) {
        Text(stringResource(R.string.block_ok))
    } }, dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.app_cancel)) } })
}
