package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import kotlin.math.*

/** Immutable game input plus the named numeric observations computed during one evaluation. */
internal class TacticFrame(private val page: BattlePage, private val metadata: Map<Int, MonsterRecord>,
    private val prior: Map<TacticCell, Double>, history: Map<TacticCell, List<Double>>) {
    val living = page.enemies.filter { it.targetable }
    val saved = mutableMapOf<TacticCell, Double>()
    private val variables = mutableMapOf<Pair<String, Int?>, Double?>()
    private val cache = java.util.IdentityHashMap<TacticExpr, MutableMap<Int?, Double?>>()
    private val vitals = page.playerVitals.associateBy { it.name }
    private val options = (page.spells + page.skills + page.items + page.quickActions).groupBy { it.name }
    private val itemNames = Move.Item.choices.toHashSet()
    private val timedActions = page.round.history.filterNot(itemNames::contains)
    private val playerEffects = indexedEffects(page.playerEffects)
    private val effects = page.enemies.associate { it.target to indexedEffects(page.effectsOf(it)) }
    private val slots = page.enemies.mapIndexed { i, e -> e.target to i + 1 }.toMap()
    private val samples = history.mapKeys { (cell, _) -> cell.name to cell.target }
    private val previous = prior.mapKeys { (cell, _) -> cell.name to cell.target }

    /** Computes [value] for the relevant target scopes and retains stateful observations. Callers: RuleEvaluator.prepare. */
    fun define(value: TacticValue) {
        val targets = when (value.scope) {
            "let" -> listOf(null) + living
            "slotvar" -> living
            else -> listOf(null)
        }
        for (target in targets) {
            val result = read(value.expr, target)
            variables[value.name to target?.target] = result
            if (value.scope != "let" && result != null) saved[TacticCell(value.scope, value.name, target?.target)] = result
        }
    }

    /** Evaluates [expr] against [enemy], or against the player for a null enemy. Returns null for missing facts.
     * Callers: define, RuleEvaluator.select and aggregate expressions.
     */
    fun read(expr: TacticExpr, enemy: BattleEnemy?): Double? {
        val results = cache.getOrPut(expr) { mutableMapOf() }
        val slot = enemy?.target
        if (results.containsKey(slot)) return results[slot]
        val result = when (expr) {
            is TacticExpr.Number -> expr.number
            is TacticExpr.NamePattern -> enemy?.let { expr.regex.containsMatchIn(it.name).bit() }
            is TacticExpr.Field -> if (expr.name in TacticSyntax.fields) field(expr.name, enemy)
                else if (variables.containsKey(expr.name to slot)) variables[expr.name to slot] else variables[expr.name to null]
            is TacticExpr.Named -> when (expr.fn) {
                "seenAt", "percentile" -> sample(expr, enemy)
                else -> named(expr.fn, expr.key, enemy)
            }
            is TacticExpr.Call -> operation(expr, enemy)
        }?.takeIf(Double::isFinite)
        results[slot] = result
        return result
    }

    /** Reads action history or a percentile of recent retained [expr] samples for [enemy]. Callers: read. */
    private fun sample(expr: TacticExpr.Named, enemy: BattleEnemy?): Double? {
        val a = read(expr.args[0], enemy) ?: return null
        val b = read(expr.args[1], enemy) ?: return null
        if (expr.fn == "seenAt") {
            val matched = page.round.history.withIndex().any { (i, name) -> (i + 1).toDouble() in a..b && name == page.actionName(expr.key) }
            return if (matched || page.round.sawStart || page.round.history.size >= b) matched.bit() else null
        }
        if (a !in 1.0..24.0 || b !in 0.0..100.0) return null
        val values = (samples[expr.key to enemy?.target] ?: samples[expr.key to null])?.takeLast(a.toInt())?.sorted().orEmpty()
        if (values.isEmpty()) return null
        return values[(ceil(values.size * b / 100).toInt() - 1).coerceAtLeast(0)]
    }

    /** Returns the numeric or boolean reading named [key] for [enemy]. Callers: read. */
    private fun field(key: String, enemy: BattleEnemy?): Double? {
        val vital = when (key) {
            "hp", "health", "maxHealth" -> vitals["Health"]
            "mp", "mana", "maxMana" -> vitals["Mana"]
            "sp", "spirit", "maxSpirit" -> vitals["Spirit"]
            "oc" -> vitals["Overcharge"]
            else -> null
        }
        val current = vital?.value?.substringBefore('/')?.replace(",", "")?.trim()?.toDoubleOrNull()
        val fraction = vital?.takeIf { it.measured }?.fraction?.toString()?.toDouble()
        val position = enemy?.let { slots[it.target] }
        val targetMax = position?.let { page.round.maxHealth[it - 1] }
        return when (key) {
            "hp", "sp", "mp", "oc" -> fraction?.times(100)
            "health", "mana", "spirit" -> current
            "maxHealth", "maxMana", "maxSpirit" -> vital?.value?.substringAfter('/', "")?.trim()?.replace(",", "")?.toDoubleOrNull()
                ?: fraction?.takeIf { it > 0 }?.let { current?.div(it) }
            "true" -> 1
            "false" -> 0
            "alive" -> living.size
            "enemies" -> page.enemies.size
            "defeated" -> page.enemies.size - living.size
            "floor" -> page.round.floor
            "round" -> page.round.current
            "rounds" -> page.round.total
            "left" -> page.round.current?.let { page.round.total?.minus(it) }
            "level" -> page.playerLevel
            "stance" -> page.controls.find { it.mode == "spirit" }?.selected?.bit()
            "timed" -> timedActions.size.takeIf { page.round.sawStart }
            "lastSlot" -> page.lastTarget?.let(slots::get)
            "slot" -> position
            "monsterLevel", "enemyLevel" -> (if (key == "monsterLevel") page.enemies.firstOrNull() else enemy ?: page.enemies.firstOrNull())
                ?.level?.let { digits.find(it)?.value?.toIntOrNull() }
            "bonus" -> page.currentEquipment?.maximum
            "targetHP" -> enemy?.takeIf { it.healthMeasured }?.healthFraction?.times(100)
            "targetMP" -> enemy?.magicFraction?.times(100)
            "targetSP" -> enemy?.spiritFraction?.times(100)
            "targetMax" -> targetMax
            "targetHealth" -> enemy?.takeIf { it.healthMeasured }?.healthFraction?.let { targetMax?.times(it) }
            "power" -> metadata[enemy?.target]?.plvl
            "age" -> metadata[enemy?.target]?.lastUpdate?.let { ChronoUnit.DAYS.between(LocalDate.parse(it.take(10)), LocalDate.now(ZoneOffset.UTC)) }
            "boss" -> enemy?.let { (it.name in bossCategory).bit() }
            "bosses" -> page.enemies.count { it.name in bossCategory }
            "activeBosses" -> living.count { it.name in bossCategory }
            "defeatedBosses" -> page.enemies.count { !it.targetable && it.name in bossCategory }
            else -> null
        }?.toDouble()
    }

    /** Returns a parameterized reading [fn] for game name [parameter] and optional [enemy]. Callers: read. */
    private fun named(fn: String, parameter: String, enemy: BattleEnemy?): Double? {
        val key = if (fn in actionQueries) page.actionName(parameter) ?: return null else parameter
        val target = enemy?.target
        return when (fn) {
            "buff" -> turns(playerEffects[playerEffectName(key)])
            "timer" -> playerEffects[playerEffectName(key)]?.duration?.toIntOrNull() ?: -1
            "effect" -> if (enemy == null) null else turns(effects[target]?.get(enemyEffectName(key)))
            "stacks" -> stacks(playerEffects[playerEffectName(key)])
            "layers" -> if (enemy == null) null else stacks(effects[target]?.get(enemyEffectName(key)))
            "icon" -> page.playerEffects.any { it.iconKey == key }.bit()
            "listed" -> (key in options || page.controls.any { it.mode == key.lowercase() }).bit()
            "ready" -> (options[key]?.any { it.enabled && it.skill > 0 } == true ||
                page.controls.any { it.mode == key.lowercase() && it.enabled }).bit()
            "cooldown" -> if (options[key]?.any { it.enabled } == true) 0 else page.remainingCooldowns[key]
            "lastTimed" -> timedActions.firstOrNull()?.let { (it == key).bit() } ?: if (page.round.sawStart) 0 else null
            "lastCombat" -> page.round.history.firstOrNull { it == key || it !in itemNames }?.let { (it == key).bit() } ?: if (page.round.sawStart) 0 else null
            "uses" -> page.round.casts[key] ?: if (page.round.sawStart) 0 else null
            "totalUses" -> page.round.totalCasts(key).takeIf { page.round.priorRoundsKnown || page.round.sawStart && page.round.current == 1 }
            "recent" -> page.round.history.indexOf(key).let { if (it >= 0) it + 1 else if (page.round.sawStart) -1 else null }
            "world" -> (page.world.name == key).bit()
            "scene" -> page.scene?.let { (it.name == key).bit() }
            "difficulty" -> page.difficulty?.let { it.equals(key, true).bit() }
            "element" -> page.currentEquipment?.element?.let { it.equals(key, true).bit() }
            "damage" -> page.currentEquipment?.bonuses?.get(key)
            "mainHand" -> page.currentEquipment?.main?.matches(key)?.bit()
            "offHand" -> page.currentEquipment?.off?.matches(key)?.bit()
            "style" -> page.battleStyle?.let { it.equals(key, true).bit() }
            "build" -> page.battleBuild?.let { it.equals(key, true).bit() }
            "family" -> metadata[target]?.monsterClass?.let { it.equals(key, true).bit() }
            "attackType" -> metadata[target]?.attack?.let { it.equals(key, true).bit() }
            "category" -> enemy?.let { ((bossCategory[it.name] ?: "Normal") == key).bit() }
            "name" -> enemy?.name?.equals(key, ignoreCase = true)?.bit()
            "contains" -> enemy?.name?.contains(key, ignoreCase = true)?.bit()
            "prior" -> previous[key to target] ?: previous[key to null]
            else -> null
        }?.toDouble()
    }

    /** Applies native arithmetic, three-valued logic or a target aggregate [expr] around [enemy]. Callers: read. */
    private fun operation(expr: TacticExpr.Call, enemy: BattleEnemy?): Double? {
        val args = expr.args
        val op = expr.op
        if (op == "count" || op == "sum") {
            val values = living.map { read(args[0], it) }
            if (values.any { it == null }) return null
            return if (op == "count") values.count { it != 0.0 }.toDouble() else values.filterNotNull().sum()
        }
        if (op == "spread") return spread(args, enemy)?.toDouble()
        if (op == "best") return living.mapNotNull { target ->
            if (read(args[0], target)?.let { it != 0.0 } == true) read(args[1], target)?.let { slots.getValue(target.target) to it } else null
        }.maxByOrNull { it.second }?.first?.toDouble()
        val a = read(args[0], enemy)
        if (op == "known") return (a != null).bit()
        if (op == "default") return a ?: read(args[1], enemy)
        if (op == "and" && a == 0.0) return 0.0
        if (op == "or" && a != null && a != 0.0) return 1.0
        if (op == "if") return a?.let { read(args[if (it != 0.0) 1 else 2], enemy) }
        if (op == "and" || op == "or") {
            val b = read(args[1], enemy)
            if (op == "and" && b == 0.0) return 0.0
            if (op == "or" && b != null && b != 0.0) return 1.0
            return if (a == null || b == null) null else (b != 0.0).bit()
        }
        a ?: return null
        when (op) {
            "not" -> return (a == 0.0).bit()
            "neg" -> return -a
            "abs" -> return abs(a)
            "ceil" -> return ceil(a)
            "floorOf" -> return floor(a)
        }
        if (op == "at") {
            val target = living.firstOrNull { slots.getValue(it.target).toDouble() == a } ?: return null
            return read(args[1], target)
        }
        if (op in areaOperations) {
            val width = a.toInt().takeIf { it in 1..10 } ?: return null
            val center = slots[enemy?.target] ?: return null
            val values = area(center, width).map { read(args[1], it) ?: return null }
            return when (op) {
                "areaSum" -> values.sum()
                "areaMax" -> values.maxOrNull()
                else -> values.count { it != 0.0 }.toDouble()
            }
        }
        if (op == "coverOutside") {
            val center = slots[enemy?.target] ?: return null
            val width = a.toInt().takeIf { it in 0..10 } ?: return null
            val group = read(args[1], enemy)?.toInt()?.takeIf { it in 1..10 } ?: return null
            val outside = living - area(center, width).toSet()
            val remaining = outside.filter { (read(args[2], it) ?: return null) != 0.0 }.toMutableSet()
            var casts = 0
            while (remaining.isNotEmpty()) {
                val hits = living.map { area(slots.getValue(it.target), group).filter(remaining::contains) }.maxBy { it.size }
                remaining.removeAll(hits.toSet())
                casts++
            }
            return casts.toDouble()
        }
        val b = read(args[1], enemy) ?: return null
        return when (op) {
            "near" -> {
                val center = slots[enemy?.target] ?: return null
                val neighbors = living.filter { (slots.getValue(it.target) - center).toDouble() in a..b }
                val results = neighbors.map { read(args[2], it) }
                if (results.any { it == null }) null else results.count { it != 0.0 }.toDouble()
            }
            "between" -> read(args[2], enemy)?.let { (a in b..it).bit() }
            "+" -> a + b
            "-" -> a - b
            "*" -> a * b
            "/" -> a / b
            "%" -> a % b
            "min" -> min(a, b)
            "max" -> max(a, b)
            "==" -> (a == b).bit()
            "!=" -> (a != b).bit()
            "<" -> (a < b).bit()
            "<=" -> (a <= b).bit()
            ">" -> (a > b).bit()
            ">=" -> (a >= b).bit()
            else -> null
        }
    }

    /** Lists living enemies hit by a [width]-slot cast centered at [center]. Returns them in server order.
     * Callers: operation.
     */
    private fun area(center: Int, width: Int): List<BattleEnemy> {
        val start = max(1, center - width / 2)
        return living.filter { slots.getValue(it.target) in start until start + width }
    }

    /** Chooses a casting position for adjacent targets. [args] specify affected slots (1–3), tail exclusion,
     * reverse order, and eligibility. A negative tail limits the search to that many leading slots.
     * [enemy] scopes numeric inputs. Returns the one-based cast slot, or null. Callers: operation.
     */
    private fun spread(args: List<TacticExpr>, enemy: BattleEnemy?): Int? {
        val width = read(args[0], enemy)?.toInt()?.takeIf { it in 1..3 } ?: return null
        val tail = read(args[1], enemy)?.toInt() ?: return null
        val reverse = read(args[2], enemy)?.let { it != 0.0 } ?: return null
        val order = if (reverse) page.enemies.asReversed() else page.enemies
        val start = order.indexOfFirst { it.targetable }
        val end = order.indexOfLast { it.targetable } + 1
        if (start < 0) return null
        val limit = (if (tail < 0) start.toLong() - tail else end.toLong() - tail).coerceIn(0, order.size.toLong()).toInt()
        val range = start until limit
        val eligible = order.map { it.targetable && read(args[3], it)?.let { n -> n != 0.0 } == true }
        val interior = start + 1 until limit - 1
        val triple = if (width == 3) interior.firstOrNull { eligible[it - 1] && eligible[it] && eligible[it + 1] } else null
        val casting = if (triple != null) triple else {
            val pair = if (width >= 2) range.firstOrNull { eligible[it] && eligible.getOrNull(it + if (reverse) 1 else -1) == true } else null
            val gap = if (pair == null && width == 3) interior.firstOrNull { eligible[it - 1] && order[it].targetable && eligible[it + 1] } else null
            if (gap != null) gap else {
                val hit = pair ?: range.firstOrNull { eligible[it] } ?: return null
                when {
                    hit == start && (width == 3 || width == 2 && !reverse) && order.getOrNull(hit + 1)?.targetable == true -> hit + 1
                    hit == limit - 1 && (width == 3 || width == 2 && reverse) && order.getOrNull(hit - 1)?.targetable == true -> hit - 1
                    else -> hit
                }
            }
        }
        return slots[order[casting].target]
    }

    companion object {
        private val areaOperations = setOf("area", "areaSum", "areaMax")
        private val actionQueries = setOf("listed", "ready", "cooldown", "uses", "totalUses", "recent", "lastTimed", "lastCombat")
        private val digits = Regex("""\d+""")
        private val stack = Regex(""" \(x(\d+)\)$""")
        private val bossCategory = mapOf(
            "Rare" to "Manbearpig|White Bunneh|Mithra|Dalek",
            "Legendary" to "Konata|Mikuru Asahina|Ryouko Asakura|Yuki Nagato",
            "Ultimate" to "Skuld|Urd|Verdandi|Yggdrasil|Real Life|Invisible Pink Unicorn|Flying Spaghetti Monster",
            "Arena300" to "Drogon|Rhaegal|Viserion", "Arena400" to "New Game +|Bottomless Dungeon|Recycled Boss Rush|Time Trial Mode|Achievement Grind|Hardcore Mode",
            "Arena500" to "Angel Bunny|Applejack|Fluttershy|Gummy|Pinkie Pie|Rarity|Spike|Rainbow Dash|Twilight Sparkle"
        ).flatMap { (category, names) -> names.split('|').map { it to category } }.toMap()

        /** Converts a logical observation to a numeric predicate. Callers: field, named and operation. */
        private fun Boolean.bit() = if (this) 1.0 else 0.0

        /** Indexes [list] by effect name, retaining the stack suffix in the value. Callers: TacticFrame. */
        private fun indexedEffects(list: List<BattleEffect>) = list.associateBy { it.name.replace(stack, "") }

        /** Reads the remaining duration of [effect]. Absent effects have duration -1. Callers: named. */
        private fun turns(effect: BattleEffect?): Double? = when {
            effect == null -> -1.0
            effect.duration.lowercase() in setOf("permanent", "autocast") -> 9999.0
            else -> effect.duration.toDoubleOrNull()
        }

        /** Reads the displayed stack count of [effect]. Callers: named. */
        private fun stacks(effect: BattleEffect?): Int? = when {
            effect == null -> -1
            effect.unknownStack -> null
            else -> stack.find(effect.name)?.groupValues?.get(1)?.toIntOrNull() ?: 1
        }
    }
}
