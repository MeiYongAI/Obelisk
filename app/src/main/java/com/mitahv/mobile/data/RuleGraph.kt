package com.mitahv.mobile.data

import java.io.Serializable
import java.util.IdentityHashMap

/** Local position relative to the automatically arranged center, in density-independent pixels. */
internal data class NodeShift(val x: Float, val y: Float) : Serializable {
    init { require(x.isFinite() && y.isFinite()) }
}

private val readingFields = mapOf(Reading.Health to "hp", Reading.Mana to "mp", Reading.Spirit to "sp",
    Reading.Charge to "oc", Reading.Enemies to "alive", Reading.Round to "round")

/** An output can feed one downstream node. The action is the sink, with implicit conjunction. */
internal enum class NodeKind(val op: String = "") {
    Action, Threshold, Formula, All("and"), AnyOf("or"), Not("not");
    val gate get() = op.isNotEmpty()
}

/** Editor identifiers and edges are scoped to one rule. Null destinations mark disconnected outputs. */
internal data class RuleNode(
    val id: Int,
    val kind: NodeKind,
    val destination: Int?,
    val test: Predicate? = null,
    val formula: String = "",
    val shift: NodeShift? = null,
) : Serializable {
    val acceptsInput get() = kind.gate || kind == NodeKind.Action
}

internal enum class GraphIssue { Detached, MissingInput, Limit }
internal data class GraphResult(val rule: RuleBlock?, val issue: GraphIssue? = null, val node: Int? = null)

/** Editable expression forest. Only complete trees can replace the executable condition. */
internal data class RuleGraph(val nodes: List<RuleNode>) : Serializable {
    val action get() = nodes.first()
    val nextId get() = nodes.maxOf { it.id } + 1

    /** Finds the [id] (Int) node in this rule. Returns RuleNode. Callers: graph editing and RuleCanvas. */
    fun node(id: Int) = nodes.first { it.id == id }

    /** Lists immediate inputs of [id] (Int) in evaluation order. Returns List<RuleNode>. Callers: graph and canvas. */
    fun inputs(id: Int) = nodes.filter { it.destination == id }

    /** Tests an edge from [source] (Int) to [target] (Int), excluding cycles and occupied NOT inputs.
     * Returns Boolean. Callers: connect and RuleCanvas.
     */
    fun canConnect(source: Int, target: Int): Boolean {
        val sink = node(target)
        if (source == action.id || !sink.acceptsInput) return false
        if (sink.kind == NodeKind.Not && inputs(target).any { it.id != source }) return false
        var cursor: Int? = target
        while (cursor != null) {
            if (cursor == source) return false
            cursor = node(cursor).destination
        }
        return true
    }

    /** Moves [source] (Int) to [target] (Int?), disconnecting on null. Returns RuleGraph.
     * Callers: RuleCanvas, ProgramWorkspace and graph tests.
     */
    fun connect(source: Int, target: Int?): RuleGraph {
        require(source != action.id && (target == null || canConnect(source, target)))
        return replace(node(source).copy(destination = target))
    }

    /** Substitutes [updated] (RuleNode) with the same identity. Returns RuleGraph. Callers: connect and ProgramWorkspace. */
    fun replace(updated: RuleNode) = copy(nodes = nodes.map { if (it.id == updated.id) updated else it })

    /** Inserts NOT after [id] (Int), retaining the outgoing edge. Returns RuleGraph. Callers: RuleCanvas and graph tests. */
    fun negate(id: Int): RuleGraph {
        val source = node(id)
        require(source.kind != NodeKind.Action)
        return copy(nodes = nodes.map { if (it.id == id) it.copy(destination = nextId) else it } +
            RuleNode(nextId, NodeKind.Not, source.destination))
    }

    /** Wraps inputs of [target] (Int) in [kind] (NodeKind). NOT negates the combined inputs.
     * Returns RuleGraph. Callers: ProgramWorkspace and graph tests.
     */
    fun wrap(target: Int, kind: NodeKind): RuleGraph {
        require(kind.gate && node(target).acceptsInput)
        if (kind == NodeKind.Not && inputs(target).size > 1) return wrap(target, NodeKind.All).negate(nextId)
        val inserted = RuleNode(nextId, kind, target)
        return copy(nodes = nodes.map { if (it.destination == target) it.copy(destination = inserted.id) else it } + inserted)
    }

    /** Deletes [id] (Int) without deleting its inputs. A single-input parent cannot inherit multiple edges.
     * Returns RuleGraph. Callers: ProgramWorkspace and graph tests.
     */
    fun remove(id: Int): RuleGraph {
        require(id != action.id)
        val target = node(id).destination?.takeUnless { node(it).kind == NodeKind.Not && inputs(id).size > 1 }
        return copy(nodes = nodes.filterNot { it.id == id }.map { if (it.destination == id) it.copy(destination = target) else it })
    }

    /** Produces an executable copy of [rule] (RuleBlock) in [vars] (RuleVariables), or a specific editing issue.
     * Returns GraphResult. Callers: ProgramWorkspace and graph tests.
     */
    fun compile(rule: RuleBlock, vars: RuleVariables): GraphResult {
        val children = nodes.groupBy { it.destination }
        for (node in nodes.drop(1)) {
            if (node.destination == null) return GraphResult(null, GraphIssue.Detached, node.id)
            val count = children[node.id].orEmpty().size
            if (node.kind.gate && count < if (node.kind == NodeKind.Not) 1 else 2)
                return GraphResult(null, GraphIssue.MissingInput, node.id)
            if (node.kind == NodeKind.Not) require(count == 1)
        }
        val direct = children[action.id].orEmpty()
        val (simple, expressions) = direct.partition { it.test != null }
        val tests = simple.map { requireNotNull(it.test) }
        // Equal subexpressions can have different positions. Follow the actual instances until serialization.
        val shifts = IdentityHashMap<TacticExpr, NodeShift>()
        val condition = if (expressions.isEmpty()) always else {
            if (nodes.size - tests.size > 257) return GraphResult(null, GraphIssue.Limit)
            val compiled = expressions.map { it.expression(children, vars, shifts) }.reduce { a, b ->
                TacticExpr.Call("and", listOf(a, b))
            }
            try {
                vars.parse(compiled.source())
            } catch (_: IllegalArgumentException) {
                // Individually valid terms can exceed the parser's token or nesting budget when joined.
                return GraphResult(null, GraphIssue.Limit)
            }
            compiled
        }
        val layout = buildMap {
            action.shift?.let { put(0, it) }
            simple.forEachIndexed { index, node -> node.shift?.let { put(index + 1, it) } }
            if (shifts.isNotEmpty() && condition != always) {
                var index = tests.size
                condition.visitLogic(0) { expr, _ ->
                    index++
                    shifts[expr]?.let { put(index, it) }
                    index
                }
            }
        }
        return GraphResult(rule.copy(conditions = tests, fields = rule.fields.copy(condition = condition), layout = layout))
    }

    /** Compiles this input with [children] (Map<Int?, List<RuleNode>>) in [vars] (RuleVariables), recording
     * [shifts] (IdentityHashMap<TacticExpr, NodeShift>). Returns TacticExpr. Callers: compile and recursive traversal.
     */
    private fun RuleNode.expression(children: Map<Int?, List<RuleNode>>, vars: RuleVariables,
        shifts: IdentityHashMap<TacticExpr, NodeShift>): TacticExpr {
        val expr = when {
            test != null -> TacticExpr.Call(if (test.comparison == Comparison.Below) "<" else ">=",
                listOf(TacticExpr.Field(readingFields.getValue(test.reading)), TacticExpr.Number(test.value.toDouble())))
            kind == NodeKind.Formula -> vars.parse(formula)
            else -> {
                val args = children.getValue(id).map { it.expression(children, vars, shifts) }
                if (kind == NodeKind.Not) TacticExpr.Call(kind.op, args)
                else args.reduce { a, b -> TacticExpr.Call(kind.op, listOf(a, b)) }
            }
        }
        shift?.let { shifts[expr] = it }
        return expr
    }
}

/** Visits only visible logic nodes in canonical order. [parent] (Int) is the destination and [add]
 * ((TacticExpr, Int) -> Int) assigns each node its index. Returns Unit. Callers: compile, graph and recursive traversal.
 */
private fun TacticExpr.visitLogic(parent: Int, add: (TacticExpr, Int) -> Int) {
    val id = add(this, parent)
    if (this is TacticExpr.Call && gate != null) args.forEach { it.visitLogic(id, add) }
}

private val TacticExpr.gate: NodeKind?
    get() = if (this is TacticExpr.Call) NodeKind.entries.find { it.gate && it.op == op } else null

/** Recognizes exact integer comparisons available in the quick editor. No arguments.
 * Returns Predicate?; unsupported expressions keep their full editor. Callers: RuleBlock.graph.
 */
private fun TacticExpr.threshold(): Predicate? {
    if (this !is TacticExpr.Call || args.size != 2) return null
    val comparison = when (op) { "<" -> Comparison.Below; ">=" -> Comparison.AtLeast; else -> return null }
    val field = args[0] as? TacticExpr.Field ?: return null
    val reading = readingFields.entries.find { it.value == field.name }?.key ?: return null
    if (field.name != readingFields.getValue(reading)) return null
    val number = (args[1] as? TacticExpr.Number)?.number ?: return null
    val value = number.toInt()
    if (value.toDouble() != number || value < 0 || reading.vital != null && value > 100) return null
    return Predicate(reading, comparison, value)
}

/** Expands the logical operators of this RuleBlock without changing root formula semantics. No arguments.
 * Returns RuleGraph. Callers: ProgramWorkspace and graph tests.
 */
internal fun RuleBlock.graph(): RuleGraph {
    val nodes = mutableListOf(RuleNode(0, NodeKind.Action, null, shift = layout[0]))
    for (test in conditions) nodes += RuleNode(nodes.size, NodeKind.Threshold, 0, test, shift = layout[nodes.size])
    if (fields.condition != always) fields.condition.visitLogic(0) { expr, parent ->
        val id = nodes.size
        val test = if (parent != 0) expr.threshold() else null
        val kind = expr.gate ?: if (test != null) NodeKind.Threshold else NodeKind.Formula
        val formula = if (kind == NodeKind.Formula) expr.source() else ""
        nodes += RuleNode(id, kind, parent, test, formula, layout[id])
        id
    }
    return RuleGraph(nodes)
}
