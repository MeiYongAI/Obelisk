package com.mitahv.mobile.data

import com.mitahv.mobile.model.BattleEquipment
import com.mitahv.mobile.model.BattleScene

internal val always = TacticExpr.Field("true")

/** Resolves a player spell or effect to its combat tooltip name.
 * @param name String from a rule or spell selection.
 * @return String identifying the status on the player. Callers: TacticFrame.named, ruleEffectNames, initialReadingCondition.
 */
internal fun playerEffectName(name: String): String = when (name) {
    "Haste" -> "Hastened"
    "Absorb" -> "Absorbing Ward"
    else -> name
}

/** Resolves one-to-one enemy spell names without conflating damage spells with incidental effects.
 * @param name String containing the spell or combat status name.
 * @return String key for the enemy's effect list. Callers: TacticFrame.named, initialReadingCondition.
 */
internal fun enemyEffectName(name: String): String = when (name) {
    "Imperil" -> "Imperiled"
    "Weaken" -> "Weakened"
    "Slow" -> "Slowed"
    "Sleep" -> "Asleep"
    "Confuse" -> "Confused"
    "Blind" -> "Blinded"
    "Silence" -> "Silenced"
    "Immobilize" -> "Immobilized"
    "MagNet" -> "Magically Snared"
    else -> name
}

/** Defaults a spell's own status check to missing, and other numeric checks to nonnegative.
 * @param reading TacticExpr selected as a top-level condition.
 * @param spell String? spell selected for the new condition, or null for other contexts.
 * @return TacticExpr comparing the reading with zero. Callers: ExpressionEditor, BattleProgramTest.
 */
internal fun initialReadingCondition(reading: TacticExpr, spell: String?): TacticExpr {
    val maintain = spell != null && reading is TacticExpr.Named && when (reading.fn) {
        "buff" -> !Move.Spell.targets(spell) && playerEffectName(reading.key) == playerEffectName(spell)
        "effect" -> enemyEffectName(spell) != spell && enemyEffectName(reading.key) == enemyEffectName(spell)
        else -> false
    }
    return TacticExpr.Call(if (maintain) "<" else ">=", listOf(reading, TacticExpr.Number(0.0)))
}

/** Player selections for one ordinary action, including its scope and ordered target scores. */
internal data class RuleFields(
    val condition: TacticExpr = always, val target: TacticExpr? = null,
    val scores: List<TacticExpr> = emptyList(), val build: String? = null, val scene: BattleScene? = null,
    val reason: String = "",
) {
    init { require(build == null || build in BattleEquipment.builds) }
}

/** Observations and guards evaluated together once per decision, shared by rules in this group. */
internal data class RuleVariables(val values: List<TacticValue> = emptyList(), val guards: List<TacticExpr> = emptyList()) {
    val evaluator = RuleEvaluator(values, guards)
    val names = values.map { it.name }.toSet()
    val registers = values.filterNot { it.scope == "let" }.map { it.name }.toSet()

    /** Parses a stored [source] with this group's declared variables. Returns its expression tree.
     * Callers: readProgramDraft and the visual expression editor's saved-state restoration.
     */
    fun parse(source: String) = TacticFormula(source, names, registers).parse()
}

/** Returns the unambiguous storage spelling of this expression. No inputs.
 * Callers: battle program serialization and saved editor state.
 */
internal fun TacticExpr.source(): String = when (this) {
    is TacticExpr.Number -> java.math.BigDecimal.valueOf(number).stripTrailingZeros().toPlainString()
    is TacticExpr.Field -> name
    is TacticExpr.NamePattern -> TacticExpr.Named("matches", regex.pattern).source()
    is TacticExpr.Named -> (listOf("\"" + key.replace("\\", "\\\\").replace("\"", "\\\"") + "\"") + args.map { it.source() })
        .joinToString(", ", "$fn(", ")")
    is TacticExpr.Call -> when {
        op == "neg" -> "(-${args.single().source()})"
        op == "not" -> "(not ${args.single().source()})"
        TacticSyntax.precedence.any { op in it } -> "(${args[0].source()} $op ${args[1].source()})"
        else -> args.joinToString(", ", "$op(", ")") { it.source() }
    }
}

/** Returns whether the expression needs pre-battle equipment readings. No inputs.
 * Callers: BattleProgram resource detection.
 */
internal fun TacticExpr.usesEquipment(): Boolean = when (this) {
    is TacticExpr.Field -> name == "bonus"
    is TacticExpr.Named -> fn in setOf("mainHand","offHand","damage","element","style","build") ||
        key.startsWith("Elemental tier ") || args.any { it.usesEquipment() }
    is TacticExpr.Call -> args.any { it.usesEquipment() }
    else -> false
}

/** Tests whether this expression reads [name] (String). Returns Boolean. Callers: SharedRuleSettings and references. */
internal fun TacticExpr.references(name: String): Boolean = when (this) {
    is TacticExpr.Field -> this.name == name
    is TacticExpr.Named -> (fn == "prior" || fn == "percentile") && key == name || args.any { it.references(name) }
    is TacticExpr.Call -> args.any { it.references(name) }
    else -> false
}
