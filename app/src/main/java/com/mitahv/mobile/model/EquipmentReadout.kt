package com.mitahv.mobile.model

import java.math.BigDecimal
import okhttp3.HttpUrl

/** Quality intervals and total forge caps from Percentage Ranges 1.4.2_k. */
enum class RollQuality(val minimum: Int, val maximum: Int, val forgeCap: Int) {
    Ultimate(200, 250, 66), Peerless(200, 200, 60), Legendary(170, 200, 50),
    Magnificent(150, 180, 40), Exquisite(120, 160, 30), Superior(90, 130, 20),
    Average(60, 100, 20), Fair(30, 70, 20), Crude(0, 40, 20);

    /** Locates a base roll on this quality's scale, including values outside its range.
     * @param base Unrounded base value from the server.
     * @return Percentage on this scale. Callers: EquipmentReadoutSheet and equipment range tests.
     */
    fun percentage(base: Double): Double {
        val width = if (minimum == maximum) 30 else maximum - minimum
        return (base - (maximum - width)) / width * 100
    }
}

enum class EquipmentView { Current, Percent, Base, Forge }

data class EquipmentStat(val label: String, val value: String, val base: Double? = null,
    val forged: Double? = null, val estimated: Boolean = false, val unit: String = "", val amount: Double? = null)

data class EquipmentStatGroup(val name: String, val rows: List<EquipmentStat>)

internal data class EquipmentAttribute(val group: String, val label: String, val unit: String)
internal data class EquipmentStatChange(val attribute: EquipmentAttribute, val current: BigDecimal?, val candidate: BigDecimal?) {
    val delta = ((candidate ?: BigDecimal.ZERO) - (current ?: BigDecimal.ZERO)).stripTrailingZeros()
}

/** Compares displayed numeric attributes of two items for the same slot, including gained and lost attributes.
 * @param slot Current slot. Only an explicitly empty slot counts as a zero baseline.
 * @param candidate Candidate tooltip as parsed from the same page.
 * @return Changed attributes in display order, or null when either required tooltip lacks numeric data.
 * Callers: EquipmentComparisonDialog and equipment comparison tests.
 */
internal fun equipmentChanges(slot: CharacterSectionRow?, candidate: EquipmentReadout?): List<EquipmentStatChange>? {
    val after = candidate?.numericAttributes()?.takeIf { it.isNotEmpty() } ?: return null
    val before = if (slot?.emptyEquipmentSlot == true) emptyMap()
        else slot?.readout?.numericAttributes()?.takeIf { it.isNotEmpty() } ?: return null
    return (after.keys + before.keys).mapNotNull { attribute ->
        EquipmentStatChange(attribute, before[attribute], after[attribute]).takeIf { it.delta.signum() != 0 }
    }
}

/** Indexes current values by untranslated group, label and unit to distinguish overlapping elemental names.
 * @receiver EquipmentReadout containing server tooltip groups. No parameters.
 * @return Current amounts in their displayed units. Callers: equipmentChanges and PlannedItem.withCharmDetails.
 */
internal fun EquipmentReadout.numericAttributes(): Map<EquipmentAttribute, BigDecimal> = buildMap {
    for (group in groups) for (row in group.rows) {
        val amount = row.amount ?: continue
        put(EquipmentAttribute(group.name, row.label, row.unit), BigDecimal.valueOf(amount).stripTrailingZeros())
    }
}

internal data class EquipmentDetail(val name: String, val readout: EquipmentReadout, val originalName: String?)

/** Fixed additions in the original stat units verified from the item's active charm slots. */
data class EquipmentCharmBonus(val label: String, val name: String, val greater: Boolean, val amount: Double)

data class EquipmentCharm(val name: String, val greater: Boolean)

data class EquipmentLevels(val forge: Int, val iw: Int) {
    val total get() = forge + iw
}

private val itemLevel = Regex("""\bLevel\s+([0-9]+|Unassigned)\b""")

data class EquipmentReadout(
    val quality: RollQuality?,
    val metadata: List<String>,
    val groups: List<EquipmentStatGroup>,
    val currentForge: Int,
    val maxForge: Int?,
    val sourceLines: List<String>,
    val equipmentId: String? = null,
    val charmBonuses: List<EquipmentCharmBonus>? = null,
    val levels: EquipmentLevels? = null,
    val installedCharms: List<EquipmentCharm>? = null,
    val charmCapacity: Int = 0,
    val category: String = "",
    val canonicalName: String = "",
    val publicUrl: HttpUrl? = null,
) {
    val levelLabel = itemLevel.find(category)?.groupValues?.get(1)
    val averageBase = groups.flatMap { group -> group.rows.mapNotNull { it.base } }
        .takeIf { it.isNotEmpty() }?.average()
    val facts get() = sourceLines.map { "" to it }
    val text get() = sourceLines.joinToString("\n")
}
