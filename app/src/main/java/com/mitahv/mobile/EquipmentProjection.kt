package com.mitahv.mobile

import com.mitahv.mobile.data.EquipmentForge
import com.mitahv.mobile.data.PageParseException
import com.mitahv.mobile.model.*
import kotlin.math.*

internal val strikeElements = listOf("fire", "cold", "lightning", "wind", "holy", "dark")
internal val meleeCharms = listOf("hollowforged", "voidseeker", "butcher", "swiftness", "fatality", "overpower") +
    strikeElements.map { "$it strike" }
internal val spellCharms = listOf("archmage", "annihilator", "economizer", "spellweaver", "penetrator", "aether")
internal val defenseCharms = listOf("juggernaut", "capacitor") + strikeElements.map { "$it-proof" }
internal val allCharms = listOf("featherweight") + meleeCharms + spellCharms + defenseCharms
internal val damageTypes = listOf("Crushing Damage", "Slashing Damage", "Piercing Damage", "Void Damage")
private val strikePattern = Regex("""(?i)(Fire|Cold|Lightning|Elec|Wind|Holy|Dark|Void) Strike\s*\(([\d.]+)%\)""")

internal data class PlannedItem(val slot: CharacterSectionRow, val readout: EquipmentReadout, val plan: ForgePlan,
    val selected: List<EquipmentCharm>? = readout.installedCharms) {
    val name = slot.originalEquipmentName ?: slot.detail
    val supportsDefense = EquipmentForge(name, readout.category, readout.levels != null, readout.installedCharms).supportsDefense
    val choices = listOf("featherweight") + when (plan.material) {
        ForgeMaterial.Staff -> spellCharms
        ForgeMaterial.Weapon -> meleeCharms + spellCharms
        else -> defenseCharms
    }
    val changed get() = plan.current != plan.target || selected?.toSet() != readout.installedCharms?.toSet()
    val equipmentLevel = readout.levelLabel?.toIntOrNull()
    val needsMagicLevel = plan.material == ForgeMaterial.Weapon && equipmentLevel == null &&
        readout.groups.none { group -> group.rows.any { it.label == "Magic Damage" && it.base != null } }

    /** 将本件装备的模拟锻造和 IW 调至上限。
     * 无参数。@return PlannedItem，保留护符的满锻方案。Callers: AssistantState.maximize、UpgradeControls。
     */
    fun maxForged(): PlannedItem = copy(plan = plan.copy(target = EquipmentLevels(plan.limit, plan.limit)))

    /** Restores observed levels and charms while retaining details fetched for the same item.
     * No parameters. @return PlannedItem with no simulated changes. Callers: AssistantState.reset, AssistantState.visibleItems, EquipmentEstimates and UpgradeControls.
     */
    fun reset(): PlannedItem = copy(plan = plan.copy(target = plan.current), selected = readout.installedCharms)

    /** Verifies the Armory response before attaching active charms to the observed slot.
     * @param detail EquipmentReadout for the same equipment ID, checked by the client.
     * @return PlannedItem with known charm sources. Throws PageParseException if the item changed.
     * Callers: CharmEditor and EquipmentAssistantTest.
     */
    fun withCharmDetails(detail: EquipmentReadout): PlannedItem {
        val installed = detail.installedCharms ?: throw PageParseException()
        if (detail.levels != readout.levels || detail.maxForge != readout.maxForge || detail.quality != readout.quality ||
            detail.numericAttributes() != readout.numericAttributes() || installed.any { it.name !in choices } ||
            installed.size > detail.charmCapacity || installed.distinctBy { it.name }.size != installed.size ||
            detail.charmBonuses == null) throw PageParseException()
        return copy(readout = detail, selected = installed)
    }
}

/** Creates a plan only for a known recipe and a valid observed level pair.
 * @receiver CharacterSectionRow in the active set. No parameters.
 * @return PlannedItem? Missing tooltips and erroneous levels remain unavailable. Callers: AssistantState, EquipmentAssistantTest.
 */
internal fun CharacterSectionRow.planItem(): PlannedItem? {
    if (emptyEquipmentSlot) return null
    val item = readout ?: return null
    val quality = item.quality?.takeIf { it in forgeQualities } ?: return null
    val limit = minOf(item.maxForge ?: return null, quality.forgeCap) / 2
    val current = item.levels ?: if (item.category.contains("Tradeable", true)) EquipmentLevels(0, 0) else return null
    if (item.groups.none { group -> group.rows.any { it.amount != null } }) return null
    if (limit <= 0 || current.forge !in 0..current.iw || current.iw > limit) return null
    return PlannedItem(this, item, ForgePlan(quality, forgeMaterial() ?: return null, current, limit))
}

internal data class StatKey(val group: String, val label: String)
internal data class Strike(val element: Int, val fraction: Double)
internal data class ItemPreview(val slot: String, val before: Map<StatKey, Double>, val after: Map<StatKey, Double>,
    val strikes: List<Strike>, val damageOverride: String?, val approximate: Boolean) {
    val changes = (before.keys + after.keys).mapNotNull { key ->
        val delta = after.getOrDefault(key, 0.0) - before.getOrDefault(key, 0.0)
        if (abs(delta) < .00001) null else key to delta
    }.toMap()
}

/** Converts a charm list into affine transforms, to undo installed effects before applying a new set.
 * @receiver PlannedItem operating on its own tooltip. @param charms Active or simulated slots.
 * @param level Int? player level for a bound item. @param attack Original physical damage label.
 * @return Map of stat to multiplier and offset. Callers: previewItem.
 */
private fun PlannedItem.effects(charms: List<EquipmentCharm>, level: Int?, attack: String?): Map<StatKey, Pair<Double, Double>> {
    val effects = mutableMapOf<StatKey, Pair<Double, Double>>()
    val fixed = requireNotNull(EquipmentForge(name, readout.category, true, charms).fixedCharms())
    val labels = listOf("HP Bonus", "MP Bonus", "Attack Speed", "Casting Speed", "Counter-resist", "Counter-parry",
        "Attack Crit Damage", "Magic Crit Damage")
    for (bonus in fixed) {
        val key = if (bonus.label.endsWith(" mitigation")) StatKey("Damage Mitigation", bonus.label.substringBefore(' ').replaceFirstChar(Char::uppercase))
            else StatKey("", labels.first { it.equals(bonus.label, true) })
        effects[key] = (if (bonus.label == "attack speed") 1 - bonus.amount / 100 else 1.0) to bonus.amount
    }
    val staff = plan.material == ForgeMaterial.Staff
    val twoHand = WeaponBases.of(name) in WeaponBases.twoHand || readout.category.startsWith("Two-handed", true)
    var mana = 0.0
    for ((kind, greater) in charms) {
        val boost = if (greater) 1.1 else 1.06
        when (kind) {
            "butcher" -> if (attack != null) effects[StatKey("", attack)] = boost to 0.0
            "archmage" -> if (!needsMagicLevel || level != null) {
                val effectiveLevel = equipmentLevel ?: level
                val native = readout.groups.any { group -> group.rows.any { it.label == "Magic Damage" && it.base != null } }
                val flat = if (staff || native) 0.0 else ceil(requireNotNull(effectiveLevel) / (if (greater) 3.0 else 5.0)) * (if (twoHand) 2 else 1)
                effects[StatKey("", "Magic Damage")] = boost to flat * boost
            }
            "voidseeker", "aether" -> {
                val label = if (kind == "aether") "Magic Accuracy" else "Attack Accuracy"
                effects[StatKey("", label)] = (if (greater) 1.3 else 1.2) to 10.0
                if (kind == "aether") mana += (if (greater) 5.0 else 3.0) * (if (staff) 2 else 1)
            }
            "economizer" -> mana += if ((staff || twoHand) && !name.endsWith(" of Focus") && !name.endsWith(" of Battlecaster")) {
                if (greater) 25.0 else 15.0
            } else if (greater) 15.0 else 10.0
        }
    }
    if (mana > 0) effects[StatKey("", "Mana Conservation")] = 1.0 to mana
    return effects
}

/** Projects tooltip terms and replaces installed charms without changing the observed equipment.
 * @receiver PlannedItem with requested levels and charm choices. @param level Int? player level.
 * @return ItemPreview with scoped deltas and elemental strikes. Callers: EquipmentOverview, EquipmentEstimates, UpgradeControls and EquipmentAssistantTest.
 */
internal fun PlannedItem.previewItem(level: Int?): ItemPreview {
    val before = mutableMapOf<StatKey, Double>()
    val after = mutableMapOf<StatKey, Double>()
    var approximate = false
    val actual = readout.installedCharms
    val forge = EquipmentForge(name, readout.category, readout.levels != null, actual)
    for (group in readout.groups) for (row in group.rows) {
        val amount = row.amount ?: continue
        val key = StatKey(group.name, row.label)
        before[key] = amount
        val projected = forge.project(row.label, group.name, amount, plan.current.total, plan.target.total)
        after[key] = projected.value
        approximate = approximate || projected.estimated
    }
    val attack = before.keys.firstOrNull { it.label in damageTypes }?.label
    val strikes = readout.metadata.flatMap { line -> strikePattern.findAll(line).map { match ->
        val element = match.groupValues[1].lowercase().replace("elec", "lightning")
        Strike((strikeElements + "void").indexOf(element), match.groupValues[2].toDouble() / 100)
    } }.groupBy { it.element }.mapValues { (_, values) -> values.sumOf { it.fraction } }.toMutableMap()
    var damageOverride: String? = null
    if (actual != null && selected != null && actual.toSet() != selected.toSet()) {
        val old = effects(actual, level, attack)
        val new = effects(selected, level, attack)
        for (key in old.keys + new.keys) {
            if (old[key] == new[key]) continue
            val (scale, offset) = old[key] ?: (1.0 to 0.0)
            val (nextScale, nextOffset) = new[key] ?: (1.0 to 0.0)
            val native = ((after.getOrDefault(key, 0.0) - offset) / scale).coerceAtLeast(0.0)
            after[key] = native * nextScale + nextOffset
        }
        val feather = actual.find { it.name == "featherweight" }
        val next = selected.find { it.name == "featherweight" }
        if (feather != next) for (label in listOf("Burden", "Interference")) {
            val key = StatKey("", label)
            val value = before[key] ?: 0.0
            if (feather != null && value == 0.0 && next?.greater != true) {
                approximate = true
                continue
            }
            val base = when (feather?.greater) { true -> max(value + 10, value * 2); false -> max(value + 5, value / .7); null -> value }
            after[key] = when (next?.greater) { true -> min(base - 10, base * .5); false -> min(base - 5, base * .7); null -> base }.coerceAtLeast(0.0)
        }
        val voidCharms = setOf("voidseeker", "hollowforged")
        for ((list, sign) in listOf(actual to -1, selected to 1)) for (charm in list) {
            val index = when {
                charm.name in voidCharms -> 6
                charm.name.endsWith(" strike") -> strikeElements.indexOf(charm.name.substringBefore(' '))
                else -> continue
            }
            val amount = if (charm.greater) .5 else .3
            strikes[index] = max(0.0, strikes.getOrDefault(index, 0.0) + sign * amount)
        }
        if (selected.any { it.name in voidCharms }) damageOverride = "Void Damage"
        else if (attack == "Void Damage" && actual.any { it.name in voidCharms } && !name.contains("Ethereal")) {
            damageOverride = when (WeaponBases.of(name)) {
                "Club", "Mace", "Great Mace" -> "Crushing Damage"
                "Axe", "Shortsword", "Longsword", "Katana", "Wakizashi" -> "Slashing Damage"
                "Rapier", "Estoc", "Dagger" -> "Piercing Damage"
                else -> null
            }
            if (damageOverride == null) approximate = true
        }
    }
    return ItemPreview(slot.title, before, after, strikes.filterValues { it > .000001 }.map { Strike(it.key, it.value) },
        damageOverride, approximate)
}

/** Assumed rank and perk of each resource tank. These only affect preview deltas. */
internal data class VitalBonus(val rank: Int = 0, val perk: Boolean = false) {
    val tank = 1 + rank * .1
    val factor = tank * if (perk) 1.1 else 1.0
}

internal val tankLabels = mapOf("Base Health" to "HP", "Base Mana" to "MP", "Base Spirit" to "SP")

/** Reads the three currently active tank bonuses, excluding preview tiers and other sources.
 * @receiver CharacterSectionsPage with the active ability bar. No parameters.
 * @return Map of resource names to ranks. Throws PageParseException for an incomplete bar or an unknown effect.
 * Callers: VitalSettings and EquipmentAssistantTest.
 */
internal fun CharacterSectionsPage.tankRanks(): Map<String, Int> {
    val slots = groups.singleOrNull { it.title == "Ability Slots" }?.rows?.mapNotNull { it.abilitySlot }
        ?.takeIf { it.isNotEmpty() } ?: throw PageParseException()
    return tankLabels.mapValues { (resource, label) ->
        val slot = slots.singleOrNull { it.equippedName == "$label Tank" && it.unlocked } ?: throw PageParseException()
        val skill = statSource("Vitals", resource)?.skill ?: throw PageParseException()
        val modifier = slot.modifiers.singleOrNull { it.target == skill && it.proficiency == null } ?: throw PageParseException()
        val bonus = modifier.value.takeIf { it.endsWith('%') }?.dropLast(1)?.toIntOrNull()
            ?.takeIf { it in 0..100 && it % 10 == 0 } ?: throw PageParseException()
        bonus / 10
    }
}

/** Provides the known points of the burden curve without interpolating unverified values.
 * @param burden Double observed or simulated burden. @param speed Boolean attack speed instead of evasion.
 * @return Double? multiplier, null for an unknown point. Callers: projectPanel.
 */
private fun burdenMultiplier(burden: Double, speed: Boolean): Double? = when {
    speed && burden <= 40 || burden <= 0 -> 1.0
    speed && burden >= 130 || !speed && burden >= 100 -> 0.0
    !speed && abs(burden - 50) < .00001 -> .75
    else -> null
}

internal data class PanelValue(val key: StatKey, val current: Double, val target: Double, val unit: String)
internal data class EquipmentPanel(val rows: List<PanelValue>, val items: List<ItemPreview>,
    val approximate: Boolean = items.any { it.approximate }) {
    val counterResist = get("Magic Attack", "Counter-resist") ?: items.sumOf { it.after.getOrDefault(StatKey("", "Counter-resist"), 0.0) }
    /** Looks up a projected stat without confusing element bonus and mitigation.
     * @param group String panel heading. @param label String row title. @return Double? projected value.
     * Callers: EquipmentPanel.counterResist, spellEstimate, physicalEstimate, supportEstimate, EquipmentAssistantTest.
     */
    operator fun get(group: String, label: String): Double? = rows.firstOrNull { it.key == StatKey(group, label) }?.target
}

/** Applies item deltas to observed panel values. The starting totals already include skills and charms.
 * @receiver CharacterSectionsPage for the active set. @param items List of projected slot readings.
 * @param vitals Map of base resource names to chosen tank ranks and perk states.
 * @return EquipmentPanel with item and derived changes. Callers: EquipmentOverview, EquipmentEstimates and EquipmentAssistantTest.
 */
internal fun CharacterSectionsPage.projectPanel(items: List<ItemPreview>, vitals: Map<String, VitalBonus> = emptyMap()): EquipmentPanel {
    val observed = groups.filterNot { it.title == "Equipment Slots" }.flatMap { group -> group.rows.mapNotNull { row ->
        val text = row.value.replace(",", "").replace('−', '-').trim()
        val unit = text.takeLastWhile { it in "%x×" }
        val n = text.removeSuffix(unit).trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
        PanelValue(StatKey(group.title, row.title), n, n, unit)
    } }
    if (items.none { it.changes.isNotEmpty() }) return EquipmentPanel(observed, items)
    val primary = observed.filter { it.key.group == "Effective Primary Stats" }.associate { it.key.label to it.current }
    val gain = primary.mapValues { (key, _) -> items.sumOf { it.changes.getOrDefault(StatKey("Primary Attributes", key), 0.0) } }
    val dex = gain["Dexterity"] ?: 0.0
    val wis = gain["Wisdom"] ?: 0.0
    val agi = gain["Agility"] ?: 0.0
    val end = gain["Endurance"] ?: 0.0
    val penalties = observed.filter { it.key.group == "Compromise" }.associate { it.key.label to it.current }
    val burden = penalties["Burden"]
    val burdenDelta = items.sumOf { it.changes.getOrDefault(StatKey("", "Burden"), 0.0) }
    val interferenceDelta = items.sumOf { it.changes.getOrDefault(StatKey("", "Interference"), 0.0) }
    var approximate = items.any { it.approximate }
    val projected = observed.map { row ->
        val (group, label) = row.key
        val hand = group == "Mainhand Attack" || group == "Offhand Attack"
        val magic = group == "Magic Attack"
        val source = when {
            group == "Effective Primary Stats" -> StatSource(label, group = "Primary Attributes")
            hand && label == "Counter-parry" || magic && label == "Counter-resist" -> StatSource(label)
            else -> statSource(if (hand) "Mainhand Attack" else group, label)
        } ?: return@map row
        val key = StatKey(source.group, source.equipment)
        val relevant = if (hand && label != "Attack Speed Bonus") items.filter { item ->
            item.slot != (if (group == "Mainhand Attack") "Off Hand" else "Main Hand") ||
                item.slot == "Off Hand" && item.after.keys.none { it.label in damageTypes }
        } else items
        val direct = relevant.sumOf { it.changes.getOrDefault(key, 0.0) }
        val derived = when {
            hand && label in damageTypes || magic && label == "Damage Bonus" -> {
                val main = if (magic) "Intelligence" else "Strength"
                val minor = if (magic) "Wisdom" else "Dexterity"
                val base = 3330 + 2 * (primary[main] ?: return@map row.copy(target = row.current + direct)) +
                    (primary[minor] ?: return@map row.copy(target = row.current + direct))
                val diff = 2 * gain.getValue(main) + gain.getValue(minor)
                val attack = if (magic) 0.0 else relevant.sumOf { it.changes.getOrDefault(StatKey("", "Attack Damage"), 0.0) }
                ln1p(diff / base) / ln1p(.0003) + attack
            }
            label == "Accuracy" -> (if (magic) wis else dex) * .5
            group == "Avoidance" -> when (label) { "Evade" -> agi; "Parry" -> dex; "Resist" -> wis; else -> 0.0 } * .4
            group == "Damage Mitigation" && label in listOf("Physical", "Magical") -> {
                val second = if (label == "Physical") "Agility" else "Wisdom"
                val denominator = 900 + (primary["Endurance"] ?: 0.0) + (primary[second] ?: 0.0) / 2
                90000 / denominator - 90000 / (denominator + end + (gain[second] ?: 0.0) / 2)
            }
            else -> 0.0
        }
        val target = when {
            group == "Vitals" -> {
                val settings = vitals[label] ?: VitalBonus()
                val base = when (label) {
                    "Base Health" -> primary["Endurance"]?.times(6)
                    "Base Mana" -> primary["Wisdom"]
                    else -> primary.values.sum() / 5
                }
                val delta = when (label) { "Base Health" -> end * 6; "Base Mana" -> wis; else -> gain.values.sum() / 5 }
                val gainFromStats = if (base == null) 0.0 else
                    floor((base + delta) * settings.factor) - floor(base * settings.factor)
                val installed = items.sumOf { it.before.getOrDefault(key, 0.0) }
                (row.current + gainFromStats) * (1 + direct / (100 * settings.tank + installed))
            }
            label == "Mana Cost Modifier" -> {
                val interference = penalties["Interference"] ?: return@map row.also { approximate = true }
                val before = items.map { it.before.getOrDefault(key, 0.0) }
                val after = items.map { it.after.getOrDefault(key, 0.0) }
                row.current + manaCost(after, interference + interferenceDelta) - manaCost(before, interference)
            }
            label == "Attack Speed Bonus" || group == "Avoidance" && label == "Evade" -> {
                val speed = label == "Attack Speed Bonus"
                val agility = primary["Agility"]
                val level = equipmentPlayerLevel
                val speedRatio = if (!speed) 1.0 else relevant.remainingRatio(key) *
                    if (agi != 0.0 && agility != null && level != null && level > 0)
                        agilitySpeed(agility + agi, level) / agilitySpeed(agility, level) else 1.0
                if (burdenDelta == 0.0 && speedRatio == 1.0) return@map row.copy(target = row.current + direct + derived)
                val old = burden?.let { burdenMultiplier(it, speed) }
                val next = burden?.let { burdenMultiplier(it + burdenDelta, speed) }
                when {
                    next == 0.0 -> 0.0
                    old == null || old == 0.0 || next == null -> return@map row.also { approximate = true }
                    speed -> (100 - (100 - row.current / old) * speedRatio) * next
                    else -> ((row.current + direct + derived) / old) * next
                }
            }
            group == "Damage Mitigation" -> 100 - (100 - row.current) * relevant.remainingRatio(key) + derived
            else -> row.current + direct + derived
        }
        row.copy(target = target)
    }
    return EquipmentPanel(projected, items, approximate)
}

/** Multiplies changes to the portion not covered by a speed or mitigation bonus.
 * @receiver List of participating items. @param key StatKey for the item value.
 * @return Double ratio of remaining fractions. Callers: projectPanel.
 */
private fun List<ItemPreview>.remainingRatio(key: StatKey): Double = fold(1.0) { factor, item ->
    val current = item.before.getOrDefault(key, 0.0)
    if (current >= 100.0) factor else factor * (100 - item.after.getOrDefault(key, 0.0)) / (100 - current)
}

/** Computes the capped attack interval factor from agility above the player level.
 * @param agility Double effective agility. @param level Int positive player level.
 * @return Double interval multiplier. Callers: projectPanel.
 */
private fun agilitySpeed(agility: Double, level: Int): Double = 1 - ((agility / level - 1) * .1).coerceIn(0.0, .1)

/** Computes the interference penalty and per-item mana cost reductions before comparison with the live panel.
 * @param reductions List of percentage reductions. @param interference Double total interference.
 * @return Double capped cost modifier in percentage points. Callers: projectPanel.
 */
private fun manaCost(reductions: List<Double>, interference: Double): Double {
    val remaining = reductions.fold(1.0) { cost, amount -> cost * (1 - amount.coerceIn(0.0, 100.0) / 100) }
    return max(-50.0, ((1 + max(0.0, interference) * .005) * remaining - 1) * 100)
}
