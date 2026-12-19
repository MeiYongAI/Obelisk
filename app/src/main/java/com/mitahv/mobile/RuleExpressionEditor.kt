package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.i18n.LocalMessageTranslator
import com.mitahv.mobile.model.*

private val groups = linkedMapOf(
    "player" to listOf("hp", "mp", "sp", "oc", "health", "mana", "spirit", "maxHealth", "maxMana", "maxSpirit", "level", "stance", "buff", "timer", "stacks", "icon"),
    "monster" to listOf("family", "attackType", "power", "targetHP", "targetMP", "targetSP", "effect", "layers", "enemyLevel", "targetHealth", "targetMax", "slot", "age", "boss", "category", "name", "contains", "matches"),
    "battle" to listOf("alive", "enemies", "defeated", "round", "rounds", "left", "floor", "monsterLevel", "bosses", "activeBosses", "defeatedBosses", "world", "scene", "difficulty", "lastSlot"),
    "actions" to listOf("listed", "ready", "cooldown", "uses", "totalUses", "recent", "lastTimed", "lastCombat", "timed"),
    "gear" to listOf("damage", "mainHand", "offHand", "bonus", "element", "style", "build"),
    "logic" to listOf("true", "false", "number", "and", "or", "not", ">=", "<=", "<", ">", "==", "!=", "known", "if", "default"),
    "math" to listOf("+", "-", "*", "/", "%", "neg", "min", "max", "abs", "ceil", "floorOf", "between", "count", "sum", "at", "best", "area", "near", "spread", "areaSum", "areaMax", "coverOutside"),
    "memory" to listOf("prior", "percentile", "seenAt"),
)
internal val ruleTermKeys = groups.values.flatten()
private val categories = groups.keys.toList()
private val actionNames = Move.entries.flatMap { it.choices.ifEmpty { listOf(it.name) } }
private val commonEnemyEffects = listOf(
    "Stunned", "Asleep", "Penetrated Armor", "Bleeding Wound", "Weakened", "Imperiled", "Slowed", "Confused",
    "Blinded", "Silenced", "Immobilized", "Coalesced Mana",
)
private val enemyEffectNames = commonEnemyEffects + listOf(
    "Magically Snared", "Spreading Poison",
    "Vital Theft", "Ether Theft", "Spirit Theft", "Searing Skin", "Freezing Limbs", "Turbulent Air", "Deep Burns",
    "Breached Defense", "Blunted Attack", "Burning Soul", "Ripened Soul", "Fury of the Sisters",
    "Lamentations of the Future", "Screams of the Past", "Wails of the Present", "Absorbing Ward",
)
private val ruleEffectNames = (commonEnemyEffects + listOf("Channeling", "Cloak of the Fallen", "Spirit Stance") +
    Move.Spell.choices.map(::playerEffectName)).distinct()
private val zero = TacticExpr.Number(0.0)
private val comparisons = listOf(">=", "<", ">", "<=", "==", "!=")
private val booleanTerms = setOf("true","false","boss","stance","listed","ready","world","scene","difficulty","name","matches",
    "contains","family","attackType","category","style","build","element","mainHand","offHand","icon","and","or","not",
    "known","between") + comparisons

/**
 * Lists stored keys for one observation. Enemy status names and spell names can share a translated label.
 * @param key String observation function.
 * @param variables RuleVariables available to the expression.
 * @return List of selectable keys in display order.
 * Callers: ExpressionEditor, BattleRuleLabels.kt:namedLabel, BattleProgramScreenTest, OneHandedImperilTest.
 */
internal fun namedChoices(key: String, variables: RuleVariables): List<String> = when (key) {
    "damage","element" -> BattleEquipment.schools.toList()
    "mainHand","offHand" -> WeaponBases.all.toList() + "Empty"
    "family" -> BattleMonsterDatabase.classes.toList()
    "attackType" -> BattleMonsterDatabase.attacks.toList()
    "style" -> BattleEquipment.builds.filterNot { it.endsWith("Mage") }
    "build" -> BattleEquipment.builds
    "scene" -> BattleScene.entries.filterNot { it == BattleScene.General }.map { it.name }
    "world" -> HvWorld.entries.map { it.name }
    "difficulty" -> listOf("Normal","Hard","Nightmare","Hell","Nintendo","IWBTH","PFUDOR")
    "category" -> listOf("Normal","Rare","Legendary","Ultimate","Arena300","Arena400","Arena500")
    "effect", "layers" -> enemyEffectNames
    "buff", "timer", "stacks", "icon" -> ruleEffectNames
    "prior","percentile" -> variables.registers.toList()
    "name","contains","matches" -> emptyList()
    else -> actionNames
}

/** Labels a block [key] in the UI language. Returns its label or user-defined name. Callers: expression UI. */
@Composable
internal fun ruleTerm(key: String): String = stringArrayResource(R.array.rule_term_labels).getOrNull(ruleTermKeys.indexOf(key)) ?: key

/** Formats [expr] for the rule card without exposing storage syntax. Returns localized text. Callers: expression UI, RuleCanvas and RuleOrder. */
@Composable
internal fun expressionLabel(expr: TacticExpr): String = when (expr) {
    is TacticExpr.Number -> expr.source()
    is TacticExpr.Field -> if (expr.name in TacticSyntax.fields) ruleTerm(expr.name) else expr.name
    is TacticExpr.NamePattern -> ruleTerm("matches") + " · " + expr.regex.pattern
    is TacticExpr.Named -> (listOf(ruleTerm(expr.fn), namedLabel(expr.fn,expr.key)) + expr.args.map { expressionLabel(it) }).joinToString(" · ")
    is TacticExpr.Call -> if (expr.args.size == 2 && TacticSyntax.precedence.any { expr.op in it })
        expressionLabel(expr.args[0]) + " " + ruleTerm(expr.op) + " " + expressionLabel(expr.args[1])
    else ruleTerm(expr.op) + " · " + expr.args.map { expressionLabel(it) }.joinToString(" · ")
}

private val TacticExpr.inputs get() = when (this) {
    is TacticExpr.Call -> args
    is TacticExpr.Named -> args
    else -> emptyList()
}

/** Replaces the child at [path] with [value]. Returns a new tree. Callers: ExpressionEditor. */
private fun TacticExpr.replaceAt(path: List<Int>, value: TacticExpr): TacticExpr {
    if (path.isEmpty()) return value
    val args = inputs.toMutableList()
    args[path.first()] = args[path.first()].replaceAt(path.drop(1), value)
    return when (this) {
        is TacticExpr.Call -> copy(args = args)
        is TacticExpr.Named -> copy(args = args)
        else -> error("Expected a parent expression")
    }
}

/** Constructs the block chosen by [key], with [parameter] supplied from a list or literal name. Returns a tree.
 * Callers: ExpressionEditor.
 */
private fun newExpression(key: String, parameter: String): TacticExpr = when {
    key == "spread" -> TacticExpr.Call(key, listOf(TacticExpr.Number(3.0), zero, TacticExpr.Field("false"), always))
    key == "number" -> zero
    key == "matches" -> TacticExpr.NamePattern(parameter)
    key in TacticSyntax.named -> TacticExpr.Named(key, parameter, if (key in listOf("seenAt","percentile")) listOf(zero,zero) else emptyList())
    key in TacticSyntax.fields || key !in ruleTermKeys -> TacticExpr.Field(key)
    else -> TacticExpr.Call(key, List(TacticSyntax.arities[key] ?: if (key in listOf("neg","not")) 1 else 2) {
        if (key in listOf("and","or","not") || key == "if" && it == 0) always else zero
    })
}

/** Edits a nested [initial] (TacticExpr) in a scrollable inspector. [predicate] (Boolean)
 * enables conditions and [variables] (RuleVariables) supplies the available names. [close] (() -> Unit)
 * cancels the edit. [hiddenName] (String?) prevents direct self-reference. [globalCondition] (Boolean)
 * aggregates monster readings across targets. [sheetTitle] (Int?) enables the canvas sheet with a localized heading.
 * [spell] (String?) identifies the spell for a new status condition or target filter.
 * [apply] ((TacticExpr) -> Unit) accepts the confirmed root.
 * Returns Unit. Callers: RuleInspector, RulePriorityEditor and SharedExpression.
 */
@Composable
internal fun ExpressionEditor(initial: TacticExpr, predicate: Boolean, variables: RuleVariables, close: () -> Unit,
    hiddenName: String? = null, globalCondition: Boolean = false, sheetTitle: Int? = null, spell: String? = null,
    apply: (TacticExpr) -> Unit) {
    var saved by rememberSaveable { mutableStateOf(initial.source()) }
    val root = remember(saved,variables,initial) { if (saved == initial.source()) initial else variables.parse(saved) }
    var path by rememberSaveable { mutableStateOf(intArrayOf()) }
    val node = path.fold(root) { expr, i -> expr.inputs[i] }
    val inSheet = sheetTitle != null
    var menu by rememberSaveable { mutableStateOf(if (!inSheet && initial == always && predicate) "categories" else "") }
    var category by rememberSaveable { mutableStateOf("") }
    var pending by rememberSaveable { mutableStateOf("") }
    var literal by rememberSaveable { mutableStateOf("") }
    var numeric by rememberSaveable(path.toList(), saved) { mutableStateOf(if (node is TacticExpr.Number) node.source() else "") }
    val number = numeric.toDoubleOrNull()?.takeIf(Double::isFinite)
    var error by rememberSaveable { mutableStateOf(false) }
    val put: (TacticExpr) -> Unit = {
        val source = root.replaceAt(path.toList(), it).source()
        try {
            variables.parse(source)
            saved = source
            error = false
        } catch (_: IllegalArgumentException) {
            error = true
        }
        menu = ""
    }
    val choose: (String, String) -> Unit = { key, parameter ->
        val expr = newExpression(key, parameter)
        val selected = if (predicate && path.isEmpty() && key !in booleanTerms && key in (TacticSyntax.fields + TacticSyntax.named))
            initialReadingCondition(expr, spell.takeIf { node == always }) else expr
        if (globalCondition && path.isEmpty() && key in groups.getValue("monster")) {
            val knownMatch = TacticExpr.Call("default",listOf(selected,zero))
            put(TacticExpr.Call(">",listOf(TacticExpr.Call("count",listOf(knownMatch)),zero)))
        } else put(selected)
    }
    val up: () -> Unit = {
        if (node is TacticExpr.Number && number != null) put(TacticExpr.Number(number))
        if (path.isEmpty()) close() else path = path.dropLast(1).toIntArray()
    }
    val selectTerm: (String) -> Unit = { key ->
        if (key in TacticSyntax.named) { pending = key; menu = "parameter" } else choose(key, "")
    }
    val validNumber = node !is TacticExpr.Number || number != null
    val confirm: () -> Unit = {
        val result = if (node is TacticExpr.Number) root.replaceAt(path.toList(), TacticExpr.Number(requireNotNull(number))) else root
        if (path.isEmpty()) apply(result)
        else { saved = result.source(); path = path.dropLast(1).toIntArray() }
    }
    BackHandler(enabled = menu.isEmpty(), onBack = up)
    val body: @Composable ColumnScope.() -> Unit = {
        if (!inSheet && path.isNotEmpty()) Text(stringResource(if (predicate) R.string.block_condition else R.string.rule_value),
            style = MaterialTheme.typography.titleMedium)
        if (error) Text(stringResource(R.string.rule_structure_limit), color = MaterialTheme.colorScheme.error)
        val filter = sheetTitle == R.string.rule_filter && path.isEmpty()
        Surface(onClick = { menu = "categories" }, color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(stringResource(R.string.rule_replace), style = MaterialTheme.typography.labelLarge)
                Text(if (filter && node == always) stringResource(R.string.rule_all_targets) else expressionLabel(node),
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        if (inSheet && path.isEmpty() && (node == always || !predicate)) {
            val shortcuts = when {
                filter -> listOf("family", "targetHP", "boss", "effect")
                predicate -> listOf("stance", "buff", "ready", "round")
                else -> listOf("power", "targetHP", "enemyLevel", "slot")
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shortcuts.forEach { term -> AssistChip(onClick = { selectTerm(term) }, label = { Text(ruleTerm(term)) }) }
            }
        }
        if (node is TacticExpr.Number) OutlinedTextField(numeric, { numeric = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.rule_value)) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = number == null)
        if (node is TacticExpr.Named || node is TacticExpr.NamePattern) {
            val fn = (node as? TacticExpr.Named)?.fn ?: "matches"
            OutlinedButton(onClick = { pending = fn; menu = "parameter" }) {
                Text(namedLabel(fn, (node as? TacticExpr.Named)?.key ?: (node as TacticExpr.NamePattern).regex.pattern))
            }
        }
        node.inputs.forEachIndexed { index, child ->
            val parent = (node as? TacticExpr.Call)?.op ?: (node as? TacticExpr.Named)?.fn
            val label = when {
                parent in comparisons -> if (index == 0) R.string.rule_reading else R.string.block_threshold
                parent == "coverOutside" -> listOf(R.string.rule_exclude_width, R.string.rule_group_width, R.string.rule_eligible)[index]
                parent in listOf("area","areaSum","areaMax") -> if (index == 0) R.string.rule_group_width else R.string.rule_value
                parent == "spread" -> listOf(R.string.rule_width, R.string.rule_tail, R.string.rule_reverse, R.string.rule_eligible)[index]
                parent == "if" -> listOf(R.string.block_condition, R.string.rule_if_yes, R.string.rule_if_no)[index]
                else -> R.string.rule_argument
            }
            BlockSocket(label, expressionLabel(child), MaterialTheme.colorScheme.secondaryContainer, index + 1) {
                path = path + index
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { menu = "compare" }) { Text(stringResource(R.string.rule_compare)) }
            if (predicate) OutlinedButton(onClick = { menu = "logic" }) { Text(stringResource(R.string.rule_combine)) }
            if (filter && node != always) TextButton(onClick = { put(always) }) { Text(stringResource(R.string.rule_all_targets)) }
        }
    }
    if (sheetTitle == null) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = close) { Text(stringResource(R.string.app_cancel)) }
            Button(enabled = validNumber, onClick = confirm) { Text(stringResource(R.string.block_ok)) }
        }
    } else if (menu.isEmpty()) key(path.toList()) {
        RuleEditorPanel(sheetTitle, up, confirm, validNumber, nested = path.isNotEmpty() || !predicate, content = body)
    }
    when (menu) {
        "categories" -> ExpressionChoices(inSheet, R.string.rule_builder, categories,
            { stringArrayResource(R.array.rule_categories)[categories.indexOf(it)] }, { menu = "" }) { category = it; menu = "terms" }
        "terms" -> {
            val keys = groups.getValue(category).filterNot { it in listOf("prior","percentile") && variables.registers.isEmpty() } +
                if (category == "memory") variables.names.filterNot { it == hiddenName } else emptyList()
            ExpressionChoices(inSheet, R.string.rule_builder, keys, { ruleTerm(it) }, { menu = "categories" }, selectTerm)
        }
        "parameter" -> {
            val choices = namedChoices(pending,variables)
            val custom = pending in setOf("mainHand","offHand","name","contains","matches","effect","layers","buff","timer","stacks","icon","difficulty")
            ExpressionChoices(inSheet, R.string.rule_parameter, choices + if (custom) listOf("") else emptyList(),
                { if (it.isEmpty()) stringResource(R.string.rule_custom) else namedLabel(pending,it) }, { menu = "" }) {
                if (it.isEmpty()) { literal = ""; menu = "literal" }
                else if (node is TacticExpr.Named && node.fn == pending) put(node.copy(key = it)) else choose(pending,it)
            }
        }
        "literal" -> {
            val valid = literal.isNotBlank() && (pending != "matches" || runCatching { Regex(literal) }.isSuccess)
            val back = { menu = "parameter" }
            val accept = { choose(pending, literal.trim()) }
            val field = @Composable { OutlinedTextField(literal, { literal = it }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.rule_custom)) }, singleLine = true) }
            if (inSheet) {
                BackHandler(onBack = back)
                RuleEditorPanel(R.string.rule_parameter, back, accept, valid, nested = true) { field() }
            } else AlertDialog(onDismissRequest = back, title = { Text(ruleTerm(pending)) }, text = field,
                confirmButton = { TextButton(enabled = valid, onClick = accept) { Text(stringResource(R.string.block_ok)) } })
        }
        "compare","logic" -> ExpressionChoices(inSheet, if (menu == "compare") R.string.rule_compare else R.string.rule_combine,
            if (menu == "compare") comparisons else listOf("and","or","not"), { ruleTerm(it) }, { menu = "" }) {
            val left = if (node is TacticExpr.Number && number != null) TacticExpr.Number(number) else node
            val old = node as? TacticExpr.Call
            when {
                it in comparisons && old?.op in comparisons -> put(TacticExpr.Call(it,old!!.args))
                it == "not" -> put(TacticExpr.Call(it,listOf(left)))
                else -> put(TacticExpr.Call(it,listOf(left, if (it in comparisons) zero else always)))
            }
        }
    }
}

/** Offers searchable choices inside the current canvas sheet or in a dialog for shared definitions.
 * @param inSheet Boolean indicating that the editor owns a sheet.
 * @param title Int resource for the step heading.
 * @param options List of String keys to choose from.
 * @param label Composable mapping each String key to its localized String.
 * @param back () -> Unit returning to the previous step.
 * @param choose (String) -> Unit accepting the selected key.
 * @return Unit. Callers: ExpressionEditor.
 */
@Composable
private fun ExpressionChoices(inSheet: Boolean, title: Int, options: List<String>, label: @Composable (String) -> String,
    back: () -> Unit, choose: (String) -> Unit) {
    if (!inSheet) {
        BlockChoices(title, options, null, label, back, choose)
        return
    }
    BackHandler(onBack = back)
    var query by rememberSaveable { mutableStateOf("") }
    val translator = LocalMessageTranslator.current
    RuleEditorPanel(title, back, nested = true) {
        if (options.size > 12) OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            leadingIcon = { Icon(Icons.Default.Search, null) }, label = { Text(stringResource(R.string.game_ui_search)) })
        val filtered = options.map { it to label(it) }.filter { (key, text) ->
            query.isBlank() || listOf(key, text, translator.translate(text)).any { it.contains(query.trim(), ignoreCase = true) }
        }
        if (filtered.isEmpty()) Text(stringResource(R.string.game_ui_no_matches))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filtered.forEach { (key, text) -> AssistChip(onClick = { choose(key) }, label = { Text(text) }) }
        }
    }
}
