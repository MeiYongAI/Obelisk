package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RuleGraphTest {
    private val rule = RuleBlock(conditions = listOf(Predicate(), Predicate(Reading.Mana)), move = Move.Wait)
    private val program = BattleProgram("test", "Graph", listOf(rule), worldTags = setOf(HvWorld.Isekai),
        buildTags = setOf("Staff"), sceneTags = setOf(BattleScene.General))
    private val page = BattlePage("token", listOf(BattleVital("Health", "60", .6f), BattleVital("Mana", "20", .2f)),
        listOf(BattleEnemy(7, "Dragon", "1", .8f, targetable = true)), emptyList(), emptyList(), emptyList(),
        emptyList(), emptyList(), "", 0f)

    /** Evaluates this graph against the fixture. No arguments. Returns RuleTurn. Callers: logicRespectsGrouping. */
    private fun RuleGraph.turn(): RuleTurn = program.copy(blocks = listOf(requireNotNull(compile(rule, emptyVariables).rule))).next(page)

    /** Evaluates AND, OR and both single-input and whole-group negation. No arguments. Returns Unit. Callers: JUnit. */
    @Test fun logicRespectsGrouping() {
        val graph = rule.graph()
        assertEquals(RuleTurn.NoAction, graph.wrap(0, NodeKind.All).turn())
        assertEquals(RuleTurn.Stop(1), graph.wrap(0, NodeKind.AnyOf).turn())
        assertEquals(RuleTurn.Stop(1), graph.wrap(0, NodeKind.Not).turn())
        assertEquals(RuleTurn.Stop(1), graph.negate(1).turn())
        assertEquals(RuleTurn.NoAction, graph.negate(2).turn())
    }

    /** Round-trips expressions, keeping a standalone formula as a formula and exact subtests editable.
     * No arguments. Returns Unit. Callers: JUnit.
     */
    @Test fun thresholdsWithinGatesKeepTheirQuickEditor() {
        val expr = emptyVariables.parse("((hp < 40) or ((mp >= 20) and (not (alive < 3))))")
        val block = rule.copy(fields = RuleFields(condition = expr))
        val graph = block.graph()
        assertEquals(block, graph.compile(block, emptyVariables).rule)
        assertEquals(listOf(Predicate(), Predicate(Reading.Mana, Comparison.AtLeast, 20), Predicate(Reading.Enemies, Comparison.Below, 3)),
            graph.nodes.filter { it.destination != 0 }.mapNotNull { it.test })
        for (source in listOf("(hp < 40)", "(health < 40)", "((hp < 40.5) or (round == 1))", "((hp >= 101) and (alive < (round + 2)))")) {
            val formula = RuleBlock(fields = RuleFields(condition = emptyVariables.parse(source)))
            assertTrue(formula.graph().nodes.none { it.test != null })
            assertEquals(formula, formula.graph().compile(formula, emptyVariables).rule)
        }
    }

    /** Checks invalid wiring, incomplete inputs, deletion and parser limits. No arguments. Returns Unit. Callers: JUnit. */
    @Test fun invalidGraphsCannotReplaceSavedRules() {
        val graph = rule.graph().wrap(0, NodeKind.AnyOf).wrap(0, NodeKind.Not)
        assertFalse(graph.canConnect(4, 3))
        assertFalse(graph.canConnect(1, 4))
        assertFalse(graph.canConnect(0, 3))
        assertFalse(graph.canConnect(3, 3))
        assertThrows(IllegalArgumentException::class.java) { graph.connect(4, 3) }
        assertEquals(GraphIssue.Detached, graph.connect(1, null).compile(rule, emptyVariables).issue)
        assertEquals(GraphIssue.MissingInput, graph.remove(1).compile(rule, emptyVariables).issue)
        assertEquals(GraphIssue.Detached, graph.remove(3).compile(rule, emptyVariables).issue)
        assertEquals(rule.graph(), graph.remove(4).remove(3))
        val deep = (1..50).fold(rule.graph()) { g, _ -> g.wrap(0, NodeKind.Not) }
        assertEquals(GraphIssue.Limit, deep.compile(rule, emptyVariables).issue)
        assertNull(deep.compile(rule, emptyVariables).rule)
    }

    /** Preserves separate offsets for duplicate comparisons through renumbering, but never shares local layout.
     * No arguments. Returns Unit. Callers: JUnit.
     */
    @Test fun layoutFollowsNodesAcrossSavingAndReopening() {
        val grouped = rule.graph().wrap(0, NodeKind.AnyOf)
        val a = NodeShift(10f, 40f)
        val b = NodeShift(55f, 33f)
        val graph = grouped.replace(grouped.node(1).copy(shift = a)).replace(grouped.node(2).copy(test = Predicate(), shift = b))
        val saved = requireNotNull(graph.compile(rule.copy(enabled = false), emptyVariables).rule)
        val draft = program.copy(blocks = listOf(saved))
        val reopened = readProgram(JSONObject(draft.record().toString())).blocks.single()
        assertEquals(saved, reopened)
        assertEquals(listOf(a, b), reopened.graph().nodes.mapNotNull { it.shift })
        assertEquals(saved, reopened.graph().compile(reopened, emptyVariables).rule)
        val imported = BattleProgramFile.decode(BattleProgramFile.encode(draft).inputStream()).blocks.single()
        assertTrue(imported.layout.isEmpty())
        assertFalse(imported.enabled)
        assertEquals(saved.fields, imported.fields)
    }
}
