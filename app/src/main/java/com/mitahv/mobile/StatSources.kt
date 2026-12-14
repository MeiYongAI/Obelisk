package com.mitahv.mobile

import com.mitahv.mobile.data.BattleEquipmentRead
import com.mitahv.mobile.data.PageParseException
import com.mitahv.mobile.model.*
import java.math.BigDecimal
import java.math.RoundingMode

/** Read-only requests bound to one account, server and world. */
internal class OverviewReader(val equipment: suspend () -> BattleEquipmentRead?, val abilities: suspend () -> CharacterSectionsPage)

/** The source names can differ from the character labels and between similarly named groups. */
internal data class StatSource(val equipment: String, val skill: String? = null, val group: String = "", val resource: Boolean = false) {
    val charmKey = when {
        group == "Damage Mitigation" && equipment in BattleEquipment.schools -> "$equipment Mitigation"
        equipment in setOf("HP Bonus", "MP Bonus", "Casting Speed", "Attack Speed", "Attack Crit Damage", "Magic Crit Damage") -> equipment
        else -> null
    }
}

/** Matches one server reading to direct item and current ability effects, preserving units.
 * @param group String original section. @param label String original reading name.
 * @return StatSource? null for readings with no known correspondence. Callers: OverviewStatSheet and CharacterOverviewTest.
 */
internal fun statSource(group: String, label: String): StatSource? = when (group) {
    "Vitals" -> when (label) {
        "Base Health" -> StatSource("HP Bonus", "Maximum Health", resource = true)
        "Base Mana" -> StatSource("MP Bonus", "Maximum Magic", resource = true)
        "Base Spirit" -> StatSource("SP Bonus", "Maximum Spirit", resource = true)
        else -> null
    }
    "Mainhand Attack" -> when (label) {
        "Accuracy" -> StatSource("Attack Accuracy", "Attack Accuracy")
        "Crit Multiplier" -> StatSource("Attack Crit Damage", "Attack Crit Multiplier")
        "Attack Speed Bonus" -> StatSource("Attack Speed", "Attack Speed")
        else -> if (label.endsWith(" Damage")) StatSource(label, "Attack Base Damage") else null
    }
    "Magic Attack" -> when (label) {
        "Damage Bonus" -> StatSource("Magic Damage", "Magic Base Damage")
        "Accuracy" -> StatSource("Magic Accuracy", "Magic Accuracy")
        "Crit Multiplier" -> StatSource("Magic Crit Damage", "Spell Crit Multiplier")
        "Mana Cost Modifier" -> StatSource("Mana Conservation")
        "Cast Speed Bonus" -> StatSource("Casting Speed", "Magic Cast Speed")
        else -> null
    }
    "Avoidance" -> StatSource(label, "$label Chance")
    "Compromise" -> StatSource(label)
    "Damage Mitigation" -> when (label) {
        "Physical", "Magical" -> StatSource("$label Mitigation")
        else -> StatSource(label, "$label Mitigation", group)
    }
    "Spell Damage Bonus" -> StatSource(label, group = "Spell Damage")
    "Effective Proficiency" -> StatSource(label, group = "Proficiency")
    else -> null
}

internal data class ItemContribution(val slot: CharacterSectionRow, val stat: EquipmentStat)
internal data class SkillContribution(val name: String, val modifier: AbilityModifier, val proficiency: String?)
/** Calculates a proportional estimate from the effective proficiency. The game may round separately.
 * @receiver SkillContribution with its current per-ten rate. No parameters.
 * @return String? signed estimate in the original unit, absent for direct or unquantified skills.
 * Callers: StatBreakdown and CharacterOverviewTest.
 */
internal fun SkillContribution.estimate(): String? {
    val level = proficiency?.replace(",", "")?.toBigDecimalOrNull() ?: return null
    val rate = modifier.value.removeSuffix("%").replace('−', '-').toBigDecimalOrNull() ?: return null
    val value = (level * rate).movePointLeft(1).setScale(2, RoundingMode.HALF_UP)
    return "≈ " + value.signed(if (modifier.value.endsWith('%')) "%" else "")
}

/** Formats a quantity without discarding its original unit.
 * @receiver BigDecimal in the displayed unit. @param unit String suffix.
 * @return String with a positive sign where applicable. Callers: estimate and EquipmentSources.
 */
internal fun BigDecimal.signed(unit: String): String = (if (signum() > 0) "+" else "") + stripTrailingZeros().toPlainString() + unit

internal data class ItemSplit(val native: BigDecimal, val charms: BigDecimal, val installed: List<EquipmentCharmBonus>)

/** Matches a current tooltip by both attribute and group, including element names shared across groups.
 * @receiver EquipmentReadout of the equipped item. @param source StatSource under inspection.
 * @return EquipmentStat? matching the requested item term. Callers: equipmentContributions and itemSplit.
 */
private fun EquipmentReadout.term(source: StatSource): EquipmentStat? = groups.firstOrNull { it.name == source.group }
    ?.rows?.firstOrNull { it.label.equals(source.equipment, true) }

/** Extracts individual displayed item values without combining ratings, percentages or multipliers.
 * @receiver CharacterSectionsPage from the equipment view. @param source StatSource for the selected stat.
 * @return List<ItemContribution> ordered by slot. Callers: StatBreakdown and CharacterOverviewTest.
 */
internal fun CharacterSectionsPage.equipmentContributions(source: StatSource): List<ItemContribution> =
    groups.firstOrNull { it.title == "Equipment Slots" }?.rows.orEmpty().mapNotNull { slot ->
        val stat = slot.readout?.term(source) ?: return@mapNotNull null
        if (slot.emptyEquipmentSlot || stat.amount == 0.0) null else ItemContribution(slot, stat)
    }

/** Verifies that the armory and equipped tooltip refer to the same value and unit before separating charm points.
 * @receiver ItemContribution from the dictionary. @param source StatSource being inspected.
 * @param armory EquipmentReadout? from the matching item ID. @return ItemSplit? null if unverifiable.
 * Callers: EquipmentSources and CharacterOverviewTest.
 */
internal fun ItemContribution.itemSplit(source: StatSource, armory: EquipmentReadout?): ItemSplit? {
    val key = source.charmKey ?: return null
    val amount = stat.amount ?: return null
    val actual = armory?.term(source) ?: return null
    if (actual.amount != amount || actual.unit != stat.unit || source.resource && stat.unit != "%") return null
    val installed = armory.charmBonuses?.filter { it.label.equals(key, true) } ?: return null
    val charms = installed.sumOf { it.amount.toBigDecimal() }.setScale(2, RoundingMode.HALF_UP)
    val native = amount.toBigDecimal() - charms
    return if (native.signum() < 0) null else ItemSplit(native, charms, installed)
}

/** Applies weapon and armor restrictions to current slot modifiers. Rates retain their original denominator.
 * @receiver CharacterPage for the effective proficiency readings. @param source StatSource under inspection.
 * @param equipment CharacterSectionsPage? validated against the current loadout. @param slots List<CharacterAbilitySlotInfo> from the skill bar.
 * @return List<SkillContribution> confirmed for this loadout. Callers: StatBreakdown and CharacterOverviewTest.
 */
internal fun CharacterPage.activeModifiers(source: StatSource, equipment: CharacterSectionsPage?,
    slots: List<CharacterAbilitySlotInfo>): List<SkillContribution> {
    val armor = equipment?.groups?.find { it.title == "Equipment Slots" }?.rows.orEmpty()
        .filter { it.title in setOf("Helmet", "Body", "Hands", "Legs", "Feet") }
    val style = equipment?.battleEquipment?.style
    val effective = statGroups.find { it.name == "Effective Proficiency" }?.values.orEmpty()
    return slots.filter { it.unlocked && it.equippedName.isNotBlank() }.flatMap { slot ->
        slot.modifiers.filter { it.target == source.skill }.mapNotNull { effect ->
            val skill = effect.proficiency
            val active = when (skill) {
                null -> true
                "Cloth Armor", "Light Armor", "Heavy Armor" -> {
                    val count = armor.count { it.readout?.metadata?.firstOrNull()?.startsWith(skill) == true }
                    if (skill == "Cloth Armor") count == 5 else count >= 3
                }
                "Staff" -> style == "Staff"
                "One-Handed" -> style == "OneHanded"
                "Two-Handed" -> style == "TwoHanded" || effect.niten && style == "Niten"
                "Dual-Wielding" -> style == "DualWield" || effect.niten && style == "Niten"
                else -> false
            }
            if (active) SkillContribution(slot.equippedName, effect, effective.find { it.label.equals(skill, true) }?.value) else null
        }
    }
}

/** Verifies set and slot identity before combining a second read with the character snapshot.
 * @receiver OverviewLoadout observed when opening the overview. @param read BattleEquipmentRead? with item tooltips.
 * @return CharacterSectionsPage with complete item data. Throws IOException on a failed or stale read.
 * Callers: StatBreakdown and CharacterOverviewTest.
 */
internal fun OverviewLoadout.checkedEquipment(read: BattleEquipmentRead?): CharacterSectionsPage {
    val current = read?.page ?: throw PageParseException()
    read.detailFailure?.let { throw it }
    val expected = equipment?.groups?.find { it.title == "Equipment Slots" }?.rows ?: throw PageParseException()
    val actual = current.groups.find { it.title == "Equipment Slots" }?.rows ?: throw PageParseException()
    if (activeSet == null || activeSet != current.activeEquipmentSet || current.equipmentSelection || actual.isEmpty() ||
        expected.map { it.title to it.equipmentId } != actual.map { it.title to it.equipmentId } ||
        actual.any { !it.emptyEquipmentSlot && (it.equipmentId == null || it.readout?.groups.isNullOrEmpty()) }) throw PageParseException()
    return current
}
