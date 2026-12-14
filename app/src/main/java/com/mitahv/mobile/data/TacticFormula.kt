package com.mitahv.mobile.data

/** Numeric expressions in the native battle rule editor. A missing observation evaluates to null. */
internal sealed interface TacticExpr {
    data class Number(val number: Double) : TacticExpr
    data class NamePattern(val pattern: String) : TacticExpr {
        val regex = Regex(pattern, RegexOption.IGNORE_CASE)
    }
    data class Field(val name: String) : TacticExpr
    data class Named(val fn: String, val key: String, val args: List<TacticExpr> = emptyList()) : TacticExpr
    data class Call(val op: String, val args: List<TacticExpr>) : TacticExpr

    val readsMonsterData: Boolean get() = when (this) {
        is Field -> name == "power" || name == "age"
        is Named -> fn == "family" || fn == "attackType" || args.any { it.readsMonsterData }
        is Call -> args.any { it.readsMonsterData }
        else -> false
    }
}

/** Native expression vocabulary shared by the parser, evaluator and in-app reference. */
internal object TacticSyntax {
    val fields = ("hp mp sp oc health mana spirit maxHealth maxMana maxSpirit alive enemies defeated level " +
        "round rounds left floor stance slot enemyLevel targetHP targetMP targetSP targetHealth targetMax " +
        "power age boss bosses activeBosses defeatedBosses lastSlot timed monsterLevel bonus true false").split(' ').toSet()
    val named = ("buff timer stacks icon effect layers listed cooldown ready uses totalUses recent world scene difficulty " +
        "name contains matches family attackType category prior element style build mainHand offHand damage seenAt percentile lastTimed lastCombat").split(' ').toSet()
    val arities = mapOf("min" to 2, "max" to 2, "abs" to 1, "ceil" to 1, "floorOf" to 1,
        "between" to 3, "if" to 3, "default" to 2, "known" to 1, "count" to 1, "sum" to 1,
        "at" to 2, "best" to 2, "area" to 2, "near" to 3, "spread" to 4, "areaSum" to 2, "areaMax" to 2, "coverOutside" to 3)
    val precedence = listOf(listOf("or"), listOf("and"), listOf("==", "!=", "<=", ">=", "<", ">"),
        listOf("+", "-"), listOf("*", "/", "%"))
}

/** Parses a single formula with the already declared [variables]. Callers: RuleVariables.parse and readProgramDraft. */
internal class TacticFormula(private val source: String, private val variables: Set<String>, private val registers: Set<String>) {
    private val tokens = Regex("""\s+|"(?:[^"\\]|\\["\\])*"|[\p{L}_][\p{L}\p{N}_]*|(?:\d+(?:\.\d*)?|\.\d+)|<=|>=|==|!=|.""")
        .findAll(source).map { it.value }.filterNot(String::isBlank).toList()
    private var pos = 0
    private var depth = 0

    /** Consumes the full input. Returns its expression tree. Callers: RuleVariables.parse and readProgramDraft. */
    fun parse(): TacticExpr {
        require(tokens.size in 1..256) { "Expected 1–256 tokens" }
        val root = expression(0)
        require(pos == tokens.size) { "Unexpected " + tokens[pos] }
        return root
    }

    /** Returns the next token, reporting a truncated formula. Callers: expression, atom and expect. */
    private fun take(): String = tokens.getOrNull(pos++) ?: throw IllegalArgumentException("Incomplete expression")

    /** Consumes [expected] or identifies the missing delimiter. Returns Unit. Callers: atom. */
    private fun expect(expected: String) { require(take() == expected) { "Expected $expected" } }

    /** Parses operators with binding power of at least [minimum]. Returns a tree. Callers: parse, atom, expression. */
    private fun expression(minimum: Int): TacticExpr {
        require(++depth <= 40) { "Expression nested too deeply" }
        var result = atom()
        while (true) {
            val op = tokens.getOrNull(pos) ?: break
            val power = TacticSyntax.precedence.indexOfFirst { op in it }
            if (power < minimum) break
            pos++
            result = TacticExpr.Call(op, listOf(result, expression(power + 1)))
        }
        depth--
        return result
    }

    /** Reads one operand including named observations and bounded aggregate calls. Callers: expression. */
    private fun atom(): TacticExpr {
        val token = take()
        token.toDoubleOrNull()?.let { require(it.isFinite()); return TacticExpr.Number(it) }
        if (token == "(") return expression(0).also { expect(")") }
        if (token == "-" || token == "not") return TacticExpr.Call(if (token == "-") "neg" else token, listOf(expression(5)))
        if (tokens.getOrNull(pos) != "(") {
            require(token in TacticSyntax.fields || token in variables) { "Unknown field $token" }
            return TacticExpr.Field(token)
        }
        pos++
        if (token in TacticSyntax.named) {
            val literal = take()
            require(literal.length >= 2 && literal.first() == '"' && literal.last() == '"') { "$token(\"name\")" }
            val key = literal.substring(1, literal.lastIndex).replace("\\\"", "\"").replace("\\\\", "\\")
            if (token == "matches") {
                expect(")")
                return TacticExpr.NamePattern(key)
            }
            if (token == "prior" || token == "percentile") require(key in registers) { "Unknown state $key" }
            val args = if (token == "seenAt" || token == "percentile") List(2) { expect(","); expression(0) } else emptyList()
            expect(")")
            return TacticExpr.Named(token, key, args)
        }
        val arity = TacticSyntax.arities[token] ?: throw IllegalArgumentException("Unknown function $token")
        val args = List(arity) { index -> if (index > 0) expect(","); expression(0) }
        expect(")")
        return TacticExpr.Call(token, args)
    }
}
