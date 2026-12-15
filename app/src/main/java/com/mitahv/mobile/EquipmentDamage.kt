package com.mitahv.mobile

import com.mitahv.mobile.model.BattleEquipment
import kotlin.math.*

/** Max-upgrade monster coefficients used by HVEA 1.6.3. Element order follows BattleEquipment.schools. */
internal enum class MonsterProfile(val end: Int, val agi: Int, val wis: Int, val physical: List<Int>, val elemental: List<Int>) {
    Arthropod(100,70,40, listOf(-25,25,0), listOf(25,-25,25,25,0,0)),
    Avian(40,150,50, listOf(0,0,25), listOf(-25,0,25,-50,0,0)),
    Beast(70,90,20, listOf(25,0,0), listOf(-25,25,0,25,0,0)),
    Celestial(50,50,80, listOf(-25,-25,-25), listOf(25,25,25,25,25,-50)),
    Daimon(40,90,50, listOf(-25,-25,-25), listOf(25,25,25,25,-50,25)),
    Dragonkin(90,70,60, listOf(25,25,0), listOf(25,-50,25,-25,0,0)),
    Elemental(40,90,120, listOf(-25,0,-25), List(6) { 25 }),
    Giant(120,20,10, listOf(25,0,-25), listOf(25,25,-25,-25,0,0)),
    Humanoid(50,70,70, listOf(0,0,0), listOf(0,0,0,0,0,-25)),
    Mechanoid(70,80,30, listOf(0,25,25), listOf(25,25,-50,25,25,0)),
    Reptilian(80,60,40, listOf(25,25,0), listOf(25,-50,25,0,0,0)),
    Sprite(20,120,60, listOf(-25,0,25), listOf(25,25,25,25,25,-50)),
    Undead(100,20,20, listOf(25,0,25), listOf(-50,25,25,25,-50,25))
}

internal val ddBonuses = listOf(0,10,15,20,25,30,35,40,45,50)
internal data class DamageTarget(val player: Int, val level: Int, val monster: MonsterProfile,
    val isekai: Boolean = false, val dd: Int = 0, val tower: Int = 0, val imperil: Boolean = false,
    val armorBreak: Int = 0, val spirit: Boolean = false) {
    init {
        require(player > 0 && level in 1..9999 && dd in ddBonuses && tower in 0..100 && armorBreak in 0..3)
        require(!isekai || dd == 0 && tower == 0)
    }
    /** Scales one fully trained monster attribute.
     * @param base Int racial value. @return Double rounded stat. Callers: DamageTarget initialization.
     */
    private fun scale(base: Int): Double = floor((base + (base * .1).coerceIn(6.0, 10.0) * 25) * level * .01 +
        level.toDouble().pow(1.076675) * .3325)
    private val endurance = scale(monster.end)
    val health = (5100 + endurance * 5) * 4 * max(1.0, (level - 100) * .01)
    val physical = (1 - 800 / (1000 + endurance + scale(monster.agi) / 2)) * (if (imperil) .5 else 1.0) * (1 - .25 * armorBreak)
    val magic = (1 - 800 / (1000 + endurance + scale(monster.wis) / 2)) * (if (imperil) .5 else 1.0)
    val boost = (1 + dd * .01) * (1 + tower * .001)
    val resist = level * 2.5

    /** Applies proficiency and Imperil to elemental defense.
     * @param index Int element index, 6 for void. @param pf Double proficiency factor.
     * @return Double percentage points. Callers: spellEstimate, physicalEstimate.
     */
    fun mitigation(index: Int, pf: Double): Double {
        if (index == 6) return 0.0
        val base = monster.elemental[index]
        // For every race, base + 50 × growth is 75, 62.5, 50 or 37.5 at full training.
        val value = 62.5 + base / 2.0 - 50 * pf.pow(1.5)
        return if (imperil) max(0.0, value - if (index < 4) 40 else 25) else value
    }
}

/** Converts remaining defense relative to accuracy into resistance per roll.
 * @param ratio Double normalized defense. @return Double chance in 0.01..1. Callers: supportEstimate, spellEstimate, physicalEstimate.
 */
private fun resistance(ratio: Double): Double = when {
    ratio <= 1.0 / 3 -> .01
    ratio < 1 -> .37 - .12 / ratio
    ratio < 2 -> ratio * .25
    else -> min(1.0, .5 + ln(ratio - 1) * .1004)
}

/** Expands three independent resistance rolls.
 * @param chance Double probability per roll. @return List of zero through three resist probabilities.
 * Callers: supportEstimate, spellEstimate.
 */
private fun resistRolls(chance: Double): List<Double> {
    val pass = 1 - chance
    return listOf(pass.pow(3), 3 * chance * pass * pass, 3 * chance * chance * pass, chance.pow(3))
}

/** Computes hit probability before parry for one roll.
 * @param accuracy Double effective accuracy. @param level Int monster level.
 * @return Double probability. Callers: spellEstimate, physicalEstimate.
 */
private fun hit(accuracy: Double, level: Int): Double {
    val evade = 2.0 * level
    return if (accuracy >= evade) min(.99, .8 + .1 * (accuracy - evade) / (evade + 100))
        else max(.2, .8 - .3 * (evade - accuracy) / (accuracy + 100))
}

internal data class SupportEstimate(val heal: Double?, val deprecating: List<Double>?)
/** Estimates cure bonus and the four debuff duration outcomes.
 * @receiver EquipmentPanel with effective proficiency. @param target DamageTarget for this preview.
 * @return SupportEstimate with null for missing inputs. Callers: DamageResults.
 */
internal fun EquipmentPanel.supportEstimate(target: DamageTarget): SupportEstimate {
    val support = get("Effective Proficiency", "Supportive")?.let { min(1.0, it / target.player - 1) }
    val dep = get("Effective Proficiency", "Deprecating")?.let { (it / target.level - 1).coerceIn(0.0, 1.0) }
    val acc = get("Magic Attack", "Accuracy")
    val chances = if (dep == null || acc == null || acc < 0) null else
        resistRolls(resistance(target.resist * (1 - counterResist / 100 - dep / 2) / (acc + 100)))
    return SupportEstimate(support?.let { it * if (it > 0) 50 else 20 }, chances)
}

internal data class SpellEstimate(val score: Double, val pf: Double, val mitigation: Double, val neededAccuracy: Double,
    val resistChance: Double, val rolls: List<Double>, val crit: Double, val damage: List<Double>, val kill: List<Double>)

/** Calculates mitigation, penetration and single-cast kills over 41 damage rolls. Preview crit never affects kill odds.
 * @receiver EquipmentPanel projected stats. @param target DamageTarget. @param element String canonical school.
 * @return SpellEstimate? Null when required readings are absent. Callers: DamagePreview, EquipmentAssistantTest.
 */
internal fun EquipmentPanel.spellEstimate(target: DamageTarget, element: String): SpellEstimate? {
    val index = BattleEquipment.schools.indexOf(element)
    if (index < 0) return null
    val school = when (element) { "Holy" -> "Divine"; "Dark" -> "Forbidden"; else -> "Elemental" }
    val proficiency = get("Effective Proficiency", school) ?: return null
    val pf = (proficiency / target.level - 1).coerceIn(0.0, 1.0)
    val accuracy = get("Magic Attack", "Accuracy")?.takeIf { it >= 0 } ?: return null
    val mdb = get("Magic Attack", "Damage Bonus") ?: return null
    val bonus = get("Spell Damage Bonus", element) ?: return null
    val crit = (get("Magic Attack", "Crit Multiplier") ?: return null) +
        listOf(.25,.28,.31,.33,.35,.37,.39,.40)[listOf(175,205,245,285,325,365,405).count { target.player >= it }]
    val effective = max(0.0, target.resist * (1 - counterResist / 100 - pf / 2))
    val chance = resistance(effective / (accuracy + 100))
    val rolls = resistRolls(chance)
    val mitigation = target.mitigation(index, pf)
    val score = mdb * (1 + bonus * .01)
    val multipliers = if (index >= 4) listOf(4.5,6.0,7.5) else listOf(
        listOf(4.0,4.1,4.15,4.2,4.23,4.25)[min(5, target.player / 70)],
        listOf(5.5,5.63,5.71,5.78,5.82,5.85)[min(5, target.player / 85)],
        listOf(7.0,7.15,7.25,7.35,7.42,7.5)[min(5, target.player / 90)])
    val damage = multipliers.map { it * score * target.boost * 1.25 * (1 - target.magic) * (1 - mitigation * .01) }
    val full = hit(accuracy, target.level).pow(2)
    val critical = full * min(.5, hit(accuracy / 2, target.level))
    val kill = damage.mapIndexed { tier, amount ->
        val graze = if (tier == 0) 1 - full else 0.0
        val outcomes = listOf(1.0 to 1 - graze - critical, .5 to graze, crit to critical)
        listOf(1.0, .5, .25, .1).mapIndexed { i, weight ->
            rolls[i] * outcomes.sumOf { (factor, probability) ->
                val lethal = (80..120).count { (amount * weight * factor * it / 100).roundToLong() >= target.health.roundToLong() }
                probability * lethal / 41
            }
        }.sum().coerceIn(0.0, 1.0)
    }
    return SpellEstimate(score, pf, mitigation, max(0.0, 3 * effective - 100), chance, rolls, crit, damage, kill)
}

internal data class PhysicalEstimate(val damageType: String, val typeMitigation: Double, val body: Double,
    val strikes: List<Pair<Int, Double>>, val hitRates: List<Double>, val critChance: Double,
    val expected: Double, val critMultiplier: Double, val criticals: List<Pair<Double, Double>>, val skills: List<Pair<Double, Double?>>) {
    val landChance = 1 - hitRates.last()

    /** Counts an offhand attempt only after a nonzero main-hand hit, including grazes.
     * @param offhand PhysicalEstimate? for the other hand in a dual attack, null for a single weapon.
     * @return Double mean damage per attack. Callers: DamagePreview, EquipmentAssistantTest.
     */
    fun expectedAttack(offhand: PhysicalEstimate?): Double = expected + landChance * (offhand?.expected ?: 0.0)
}

/** Estimates one attack after mitigation, and main-hand skills for the recognized style.
 * @receiver EquipmentPanel with current or simulated readings. @param target DamageTarget for the monster.
 * @param style String? battle style. @param off Boolean true for a triggered offhand attack.
 * @return PhysicalEstimate? Null for incomplete attack readings. Callers: DamagePreview, EquipmentAssistantTest.
 */
internal fun EquipmentPanel.physicalEstimate(target: DamageTarget, style: String?, off: Boolean): PhysicalEstimate? {
    val group = if (off) "Offhand Attack" else "Mainhand Attack"
    val weapon = items.find { it.slot == if (off) "Off Hand" else "Main Hand" }
    val label = damageTypes.firstOrNull { get(group, it) != null } ?: return null
    val damage = get(group, label)?.takeIf { it >= 0 } ?: return null
    val accuracy = get(group, "Accuracy")?.takeIf { it >= 0 } ?: return null
    val multiplier = get(group, "Crit Multiplier")?.takeIf { it >= 1 } ?: return null
    val counter = get(group, "Counter-parry") ?: weapon?.after?.get(StatKey("", "Counter-parry")) ?: 0.0
    val type = damageTypes.indexOf(weapon?.damageOverride ?: label)
    val mitigation = if (type == 3) 0.0 else target.monster.physical[type] / 100.0
    val title = when {
        target.isekai -> 0.0
        target.player >= 500 -> .12
        target.player >= 200 -> .1
        target.player >= 140 -> .08
        target.player >= 100 -> .06
        else -> (target.player / 10 + 1) * .005
    }
    val heart = listOf(.25,.28,.31,.34,.36,.38,.39,.40)[listOf(140,185,225,265,305,345,385).count { target.player >= it }]
    // Heartseeker boosts the body once and adds a level-dependent critical bonus.
    val base = damage * target.boost * 1.25 * (1 + title) * (if (target.spirit) 2 else 1)
    val reduced = base * (1 - target.physical)
    val body = reduced * (1 - mitigation)
    val strikes = weapon?.strikes.orEmpty().map { it.element to reduced * it.fraction * (1 - target.mitigation(it.element, 0.0) / 100) }
    val total = body + strikes.sumOf { it.second }
    val hit = hit(accuracy, target.level)
    val full = hit * hit
    val graze = 2 * hit * (1 - hit)
    val crit = full * min(.5, hit(accuracy / 2, target.level))
    val repeat = min(.25, hit(accuracy / 4, target.level))
    val parry = if (counter >= 100) 0.0 else resistance(target.level * 2.5 * (1 - counter * .01) / (accuracy + 100))
    val pass = (1 - parry).pow(2)
    val partial = 2 * parry * (1 - parry)
    val rates = listOf(full * pass, graze * pass + full * partial, graze * partial, (1 - hit).pow(2) + (full + graze) * parry.pow(2))
    val critMultiplier = multiplier + heart
    val expectedCrits = crit * (0..8).sumOf { repeat.pow(it) }
    val expected = (total * (full + graze * .5) + body * (critMultiplier - 1) * expectedCrits) * (1 - parry)
    val criticals = (0..9).map { n ->
        val chance = if (n == 0) full - crit else crit * repeat.pow(n - 1) * (if (n == 9) 1.0 else 1 - repeat)
        total + n * body * (critMultiplier - 1) to chance * pass
    }
    val bypass = base * (1 - mitigation)
    val skills: List<Pair<Double, Double?>> = if (off) emptyList() else when (style) {
        "OneHanded" -> listOf(4 * reduced * (1 - target.monster.physical.first() * .01) to null, body * 4 to body * 20, body * 10 to null)
        "TwoHanded" -> listOf(body * 10 to null, bypass * 4 to null, body * 3 to null)
        "DualWield" -> listOf(body * 6 to null, body * 10 to body * 20, body * 3 to null)
        "Niten" -> listOf(bypass * 4 to null)
        else -> emptyList()
    }
    return PhysicalEstimate(damageTypes[type], mitigation, body, strikes, rates, crit, expected, critMultiplier, criticals, skills.mapIndexed { i, (normal, enhanced) ->
        val factor = if (style == "TwoHanded" && i == 0) critMultiplier else 1.0
        normal * factor to enhanced?.times(factor)
    })
}

/** 同一目标下的法术或双手攻击估算，缺少副手数据时不展示双持总伤害。 */
internal class DamagePreview(panel: EquipmentPanel, val target: DamageTarget, val style: String?, val element: String?) {
    val dual = element == null && (style == "DualWield" || style == "Niten")
    val spell = element?.let { panel.spellEstimate(target, it) }
    val main = if (element == null) panel.physicalEstimate(target, style, off = false) else null
    val second = if (dual) panel.physicalEstimate(target, style, off = true) else null
    val amount = when {
        element != null -> spell?.score
        dual && second == null -> null
        else -> main?.expectedAttack(second)
    }?.roundToLong()
}
