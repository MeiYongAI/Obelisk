package com.mitahv.mobile.model

import java.io.Serializable

/** Weapon bases used by the equipment display and battle observations. */
internal object WeaponBases {
    val oneHand = setOf("Axe", "Club", "Rapier", "Shortsword", "Wakizashi", "Dagger")
    val twoHand = setOf("Estoc", "Longsword", "Katana", "Scythe", "Mace", "Great Mace", "Swordchucks")
    val shields = setOf("Buckler", "Kite Shield", "Tower Shield", "Force Shield")
    val staves = setOf("Staff", "Oak Staff", "Redwood Staff", "Willow Staff", "Katalox Staff", "Ebony Staff")
    val all = oneHand + twoHand + shields + staves
    private val byLength = all.sortedByDescending(String::length)

    /** Extracts the weapon base from the canonical equipment [name]. Returns null for unknown names.
     * Callers: EquippedHand.base.
     */
    fun of(name: String): String? {
        val stem = name.substringBefore(" of ").trim()
        return byLength.firstOrNull { stem == it || stem.endsWith(" $it") }
    }
}

/** A server equipment slot. Empty is an observed state, distinct from an absent slot. */
data class EquippedHand(val name: String, val id: String?, val empty: Boolean) : Serializable {
    val base = if (empty) "Empty" else WeaponBases.of(name)

    /** Matches [query] against a base, original name, or equipment ID. Returns null for an unknown base.
     * Callers: TacticFrame.named.
     */
    fun matches(query: String): Boolean? = when {
        query.equals("Empty", true) -> empty
        empty -> false
        WeaponBases.all.any { it.equals(query, true) } -> base?.equals(query, true)
        query.isNotEmpty() && query.all(Char::isDigit) -> id?.equals(query)
        else -> name.equals(query, true)
    }
}

/** Equipped hands and elemental damage percentages read from a character's equipment overview. */
data class BattleEquipment(val main: EquippedHand?, val off: EquippedHand?, val bonuses: Map<String, Double>) : Serializable {
    val style: String? get() = when {
        main?.empty == true && off?.empty == true -> "Unarmed"
        main?.base == "Katana" && off?.base == "Wakizashi" -> "Niten"
        main?.base in WeaponBases.staves && off?.empty == true -> "Staff"
        main?.base in WeaponBases.twoHand && off?.empty == true -> "TwoHanded"
        main?.base in WeaponBases.oneHand && (off?.empty == true || off?.base in WeaponBases.shields) -> "OneHanded"
        main?.base in WeaponBases.oneHand && off?.base in WeaponBases.oneHand -> "DualWield"
        else -> null
    }

    val maximum: Double? get() = bonuses.values.maxOrNull()?.takeIf { bonuses.keys == schools }
    val element: String? get() = maximum?.let { max -> bonuses.entries.first { it.value == max }.key }

    companion object {
        val schools = linkedSetOf("Fire", "Cold", "Elec", "Wind", "Holy", "Dark")
        val builds = listOf("OneHanded", "OneHandedMage", "TwoHanded", "TwoHandedMage", "DualWield", "DualWieldMage",
            "Niten", "NitenMage", "Staff", "Unarmed")
        private val signatureSkills = mapOf("Shield Bash" to "OneHanded", "Great Cleave" to "TwoHanded",
            "Iris Strike" to "DualWield", "Skyward Sword" to "Niten", "Concussive Strike" to "Staff")

        /** Identifies the current weapon family using [skills], including skills on cooldown.
         * Returns null if the current skill list does not identify a weapon. Callers: BattlePage.battleStyle.
         */
        fun skillStyle(skills: List<BattleActionOption>): String? =
            skills.mapNotNull { signatureSkills[it.name] }.distinct().singleOrNull()
    }
}
