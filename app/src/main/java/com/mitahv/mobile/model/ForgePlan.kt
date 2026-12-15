package com.mitahv.mobile.model

/** Forge recipes and IW costs follow joucho1209/HVEA 1.6.3, equipment upgrade planner. */
internal enum class ForgeMaterial(val base: String, val core: String, val rare: String? = null) {
    Weapon("Metals", "Weapon"), Staff("Wood", "Staff"), Shield("Wood", "Armor"),
    Cloth("Cloth", "Armor"), Leather("Leather", "Armor"), Plate("Metals", "Armor"),
    Phase("Cloth", "Armor", "Crystallized Phazon"), Shade("Leather", "Armor", "Shade Fragment"),
    Power("Metals", "Armor", "Repurposed Actuator"), Force("Metals", "Armor", "Defense Matrix Modulator")
}

/** Identifies the recipe from the original name before a suffix and the equipment category.
 * @receiver CharacterSectionRow for a nonempty slot. No parameters.
 * @return ForgeMaterial? Unknown equipment cannot be priced. Callers: planItem.
 */
internal fun CharacterSectionRow.forgeMaterial(): ForgeMaterial? {
    val name = (originalEquipmentName ?: detail).substringBefore(" of ")
    val parts = name.split(' ')
    val base = WeaponBases.of(name)
    val kind = readout?.category.orEmpty()
    return when {
        base == "Force Shield" -> ForgeMaterial.Force
        base in WeaponBases.shields || kind.startsWith("Shield") -> ForgeMaterial.Shield
        base in WeaponBases.staves || kind.startsWith("Staff") -> ForgeMaterial.Staff
        base in WeaponBases.oneHand || base in WeaponBases.twoHand || kind.contains("handed", true) -> ForgeMaterial.Weapon
        "Phase" in parts -> ForgeMaterial.Phase
        "Shade" in parts -> ForgeMaterial.Shade
        "Power" in parts -> ForgeMaterial.Power
        kind.startsWith("Cloth Armor") -> ForgeMaterial.Cloth
        kind.startsWith("Light Armor") -> ForgeMaterial.Leather
        kind.startsWith("Heavy Armor") || "Reactive" in parts -> ForgeMaterial.Plate
        else -> null
    }
}

internal val forgeQualities = RollQuality.entries.takeWhile { it != RollQuality.Average }
internal data class ForgePlan(val quality: RollQuality, val material: ForgeMaterial, val current: EquipmentLevels,
    val limit: Int = quality.forgeCap / 2, val target: EquipmentLevels = current) {
    init {
        require(quality in forgeQualities && limit in 1..quality.forgeCap / 2)
        require(current.forge in 0..current.iw && current.iw <= limit)
        require(target.forge in current.forge..limit && target.iw in maxOf(current.iw, target.forge)..limit)
    }

    /** Calculates individual forge and IW purchases without charging for completed levels.
     * No parameters. @return List<ForgeStep> in purchase order. Callers: AssistantState.upgrades, AssistantMaterials, EquipmentAssistantTest.
     */
    fun steps(): List<ForgeStep> = buildList {
        val seeds = when (quality) {
            RollQuality.Superior, RollQuality.Exquisite -> 1
            RollQuality.Magnificent -> 2
            else -> 3
        }
        for (level in current.iw + 1..target.iw) add(ForgeStep(level, true, 0, mapOf("World Seed" to seeds)))
        for (level in current.forge + 1..target.forge) {
            val tier = minOf(5, (level + 4) / 5)
            val parts = linkedMapOf<String, Int>()
            val credits = when (quality) {
                RollQuality.Superior -> {
                    parts["Low-Grade ${material.base}"] = 50
                    1000
                }
                RollQuality.Exquisite -> {
                    parts["Low-Grade ${material.base}"] = 100
                    if (level <= 10) 5000 else 10000
                }
                RollQuality.Magnificent -> {
                    parts["Low-Grade ${material.base}"] = 100
                    parts["Mid-Grade ${material.base}"] = minOf(level * 5, 50)
                    if (level <= 10) 10000 else 25000
                }
                else -> {
                    parts["Mid-Grade ${material.base}"] = 100
                    parts["High-Grade ${material.base}"] = minOf(level * 5, 50)
                    val grade = if (level > 25) "Peerless" else "Legendary"
                    parts["$grade ${material.core} Core"] = tier
                    when (level) { in 1..10 -> 25000; in 11..20 -> 50000; else -> 100000 }
                }
            }
            material.rare?.let { parts[it] = tier }
            add(ForgeStep(level, false, credits, parts))
        }
    }
}

internal data class ForgeStep(val level: Int, val iw: Boolean, val credits: Int, val items: Map<String, Int>)
internal enum class ForgePrice { Ask, Bid, Day, Week, Month, Year;
    val historical get() = this != Bid && this != Ask
}
internal data class ForgeQuote(val bid: Double?, val ask: Double?, val itemId: String? = null,
    val history: Map<ForgePrice, Double> = emptyMap())
internal data class ForgePurchase(val name: String, val count: Int, val held: Int?, val unitPrice: Double?) {
    val buy = (count - (held ?: 0)).coerceAtLeast(0)
    val subtotal = if (buy == 0) 0.0 else unitPrice?.times(buy)
}

/** Deducts stock once across the whole loadout. Missing quotes remain visibly unknown.
 * @receiver List<ForgeStep> from every included plan. @param stock Inventory or null when disabled.
 * @param prices Market quotes keyed by material. @param source ForgePrice quote or average period.
 * @return List<ForgePurchase> with purchase quantities. Callers: UpgradeBudget, EquipmentAssistantTest.
 */
internal fun List<ForgeStep>.purchases(stock: Map<String, Int>?, prices: Map<String, ForgeQuote>, source: ForgePrice): List<ForgePurchase> {
    val totals = linkedMapOf<String, Int>()
    for (step in this) for ((key, amount) in step.items) totals[key] = totals.getOrDefault(key, 0) + amount
    return totals.map { (name, count) ->
        val price = when {
            name.endsWith(" Core") -> if (name.startsWith("Peerless")) 500000.0 else 20000.0
            source == ForgePrice.Ask -> prices[name]?.ask
            source == ForgePrice.Bid -> prices[name]?.bid
            else -> prices[name]?.history?.get(source)
        }
        ForgePurchase(name, count, stock?.getOrDefault(name, 0), price)
    }
}
