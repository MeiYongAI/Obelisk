package com.mitahv.mobile.data

import com.mitahv.mobile.model.BattleEquipment
import com.mitahv.mobile.model.BattleScene

/** Reads the offline scenario notation into the same blocks available in the editor. */
internal object ScenarioBlocks {
    private val declaration = Regex("""(let|wave|fight|slotvar)\s+([\p{L}_][\p{L}\p{N}_]*)\s*=\s*(.+)""")
    private val separators = Regex(""""(?:[^"\\]|\\.)*"|->|\|""")

    /** Splits one action [line] at the arrow and unquoted column separators.
     * Returns the original line alone for a declaration or incomplete row. Callers: parse.
     */
    fun columns(line: String): List<String> {
        val marks = separators.findAll(line).filterNot { it.value.startsWith('"') }.toList()
        if (marks.isEmpty() || marks.first().value != "->" || marks.drop(1).any { it.value != "|" }) return listOf(line)
        return listOf(line.take(marks.first().range.first).trim()) + marks.mapIndexed { i, mark ->
            line.substring(mark.range.last + 1, marks.getOrNull(i + 1)?.range?.first ?: line.length).trim()
        }
    }

    /** Compiles editable [source] and reports invalid input at its original line. Returns a native program. Callers: TacticTableTest.program and CatalogBattleReplayTest. */
    fun parse(source: String): BattleProgram {
        if (source.length > 64000) throw TacticInputError(1, "64000 characters maximum")
        val guards = mutableListOf<TacticExpr>()
        val names = mutableSetOf<String>()
        val registers = mutableSetOf<String>()
        val values = mutableListOf<TacticValue>()
        val rows = mutableListOf<TacticRow>()
        var scoped = false
        var build: String? = null
        var scene: BattleScene? = null
        for ((index, raw) in source.lineSequence().withIndex()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            try {
                require(values.size + rows.size + guards.size < 512) { "512 entries maximum" }
                if (line.startsWith("scope ")) {
                    require(!scoped && rows.isEmpty()) { "Place one scope before actions" }
                    val scope = line.split(Regex("""\s+"""))
                    require(scope.size == 3 && (scope[1] == "Any" || scope[1] in BattleEquipment.builds) &&
                        (scope[2] == "Any" || BattleScene.entries.any { it != BattleScene.General && it.name == scope[2] })) { "scope build scene" }
                    build = scope[1].takeUnless { it == "Any" }
                    scene = scope[2].takeUnless { it == "Any" }?.let(BattleScene::valueOf)
                    scoped = true
                    continue
                }
                if (line.startsWith("guard ")) {
                    require(rows.isEmpty()) { "Place guards before actions" }
                    guards += TacticFormula(line.removePrefix("guard "), names, registers).parse()
                    continue
                }
                val match = declaration.matchEntire(line)
                if (match != null) {
                    val (scope, name, formula) = match.destructured
                    require(rows.isEmpty()) { "Place declarations before actions" }
                    require(name !in names && name !in TacticSyntax.fields && name !in setOf("not", "or", "and")) { "Duplicate field $name" }
                    if (scope != "let") registers += name
                    values += TacticValue(scope, name, TacticFormula(formula, names, registers).parse())
                    names += name
                } else {
                    val fields = columns(line)
                    require(fields.size in 2..9) { "condition -> action | targets | priority" }
                    val condition = TacticFormula(fields.first(), names, registers).parse()
                    val parts = fields.drop(1)
                    val action = parts.first()
                    val name = action.substringBefore(":").trim()
                    val move = Move.entries.firstOrNull { name in it.choices || it.choices.isEmpty() && name == it.name }
                        ?: throw IllegalArgumentException("Unknown action $name")
                    require(':' !in action || move == Move.Wait) { "Only Wait accepts a message" }
                    val filter = parts.getOrNull(1)?.let { TacticFormula(it, names, registers).parse() }
                    val scores = parts.drop(2).map { TacticFormula(it, names, registers).parse() }
                    require(filter == null || move.targets(name)) { "$name has no enemy target" }
                    rows += TacticRow(condition, move, name, filter, scores, action.substringAfter(':', "").trim())
                }
            } catch (e: IllegalArgumentException) {
                throw TacticInputError(index + 1, e.message ?: "Invalid rule")
            }
        }
        if (rows.isEmpty()) throw TacticInputError(1, "condition -> action")
        return BattleProgram("plan", "Plan", rows.map { row ->
            RuleBlock(move = row.move, choice = row.name.takeIf { row.move.choices.isNotEmpty() }.orEmpty(),
                fields = RuleFields(row.condition, row.filter, row.rank, build, scene, row.message))
        }, variables = mapOf("" to RuleVariables(values, guards)))
    }
}

internal class TacticInputError(val line: Int, detail: String) : IllegalArgumentException(detail)
