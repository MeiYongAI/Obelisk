package com.mitahv.mobile.data

import com.mitahv.mobile.model.EquipmentCharmBonus
import com.mitahv.mobile.model.EquipmentCharm
import org.jsoup.nodes.Element

/** Projects only the forgeable part of a stat using the rules of Percentage Ranges 1.4.2_k. */
internal class EquipmentForge(title: String, category: String, private val bound: Boolean,
    private val charms: List<EquipmentCharm>?) {
    data class Projection(val value: Double, val estimated: Boolean)

    private val stem = title.lowercase().substringBefore(" of ")
    private val suffix = title.lowercase().substringAfter(" of ", "").removePrefix("the ")
    private val prefix = stem.split(' ').getOrNull(1).orEmpty()
    private val material = materials.find(stem)?.value.let { aliases[it] ?: it.orEmpty() }
    private val staff = material.endsWith(" staff")
    private val melee = material in oneHand || material in twoHand
    private val shield = material in shields
    private val armor = material in armors
    private val weaponCategory = category.contains(Regex("""(?i)one.hand|two.hand|staff"""))
    private val defenseCategory = category.contains(Regex("""(?i)shield|(?:cloth|light|heavy) armor"""))
    private val historical = historicalPrefix.matches(prefix) || suffix in setOf("hulk", "shielding aura", "priestess", "stone-skinned")
    private val slotFactor = when {
        shield || category.startsWith("Shield", true) -> 1.0
        Regex("""\b(cap|helmet)\b""").containsMatchIn(stem) -> 1.0
        Regex("""\b(robe|breastplate|cuirass|armor)\b""").containsMatchIn(stem) -> 1.2
        Regex("""\b(gloves|gauntlets)\b""").containsMatchIn(stem) -> 0.9
        Regex("""\b(pants|leggings|greaves)\b""").containsMatchIn(stem) -> 1.1
        Regex("""\b(shoes|boots|sabatons)\b""").containsMatchIn(stem) -> 0.8
        else -> null
    }
    val supportsDefense = slotFactor != null
    private val staffCategory = category.contains("Staff", true)
    private val oneHandCategory = category.contains(Regex("""(?i)one.hand"""))
    private val twoHandCategory = category.contains(Regex("""(?i)two.hand"""))

    /** Separates charm bonuses from the stat before applying the remaining forge tiers.
     * @param label English stat name. @param group Server stat group.
     * @param value Displayed numeric value. @param current Combined current tiers. @param target Combined maximum tiers.
     * @return Projected total and whether missing charm provenance requires an approximation.
     * Callers: EquipmentReadoutParser.stat, PlannedItem.previewItem.
     */
    fun project(label: String, group: String, value: Double, current: Int, target: Int): Projection {
        val title = label.lowercase()
        val element = title.removeSuffix(" mitigation").let { if (it == "lightning") "elec" else it }
        val key = when {
            title in damage && title != "magic damage" -> "attack damage"
            element in elements && (title.endsWith(" mitigation") || group.contains("mitigation", true)) -> "$element mitigation"
            else -> statAliases[title] ?: title
        }
        val rate = if (title in damage) 0.02 else 0.01
        val ratio = (1 + target * rate) / (1 + current * rate)
        val native = nativeSource(key)
        if (current == target || native == false) return Projection(value, false)
        val scaled = value * ratio
        val weapon = staff || melee || weaponCategory
        val defense = armor || shield || defenseCategory
        val charmPossible = when (key) {
            in mitigationKeys -> defense || !weapon
            in weaponKeys -> weapon || !defense
            else -> false
        }
        if (!bound || !charmPossible || key == "attack damage" || key == "magic damage" && native == true)
            return Projection(scaled, false)
        val addition = charmAddition(key, native) ?: return Projection(scaled, true)
        // For T(x) = m*x + a, T(T^-1(value)*ratio) = (value-a)*ratio + a.
        return Projection((value - addition) * ratio + addition, false)
    }

    /** Identifies whether the named equipment can supply a forgeable part of a stat.
     * @param key Normalized English stat name.
     * @return True for a native source, false for fixed bonuses, null for uncertain provenance. Callers: project.
     */
    private fun nativeSource(key: String): Boolean? {
        if (key in fixed || key.endsWith(" strike")) return false
        if (material.isEmpty() || historical) return null
        elements[key.removeSuffix(" mitigation")]?.takeIf { key in mitigationKeys }?.let { (gem, ending) ->
            return (armor || material == "force shield") && prefix == gem ||
                material in mitigationArmor && suffix == ending
        }
        return when (key) {
            "attack accuracy" -> if (material == "swordchucks") null else !staff
            "attack speed" -> material == "wakizashi" || prefix == "agile" && material in agile ||
                suffix == "swiftness" && material in oneHand && material != "axe"
            "casting speed" -> prefix == "charged" && material in setOf("cotton", "phase")
            "counter-resist" -> material in setOf("oak staff", "willow staff")
            "magic damage" -> if (melee && suffix == "battlecaster") null else staff || prefix == "radiant" && material == "phase"
            "magic accuracy" -> !melee || suffix in setOf("focus", "battlecaster")
            "attack crit damage" -> melee || prefix == "savage" && material in setOf("shade", "power") ||
                suffix == "balance" && material == "power" || suffix == "shadowdancer" && material == "shade"
            "magic crit damage" -> staff || prefix == "mystic" && material == "phase" || suffix == "focus" && melee
            "mana conservation" -> prefix == "frugal" && material in setOf("cotton", "phase") ||
                suffix == "focus" && (staff || melee) || suffix == "battlecaster" && (melee || material in battlecaster)
            else -> true
        }
    }

    /** Composes the additive part of the installed charms in slot order.
     * @param key Normalized stat name. @param native Whether the stat has a verified native source.
     * @return Total additive offset, or null when the installed sources are unknown. Callers: project.
     */
    private fun charmAddition(key: String, native: Boolean?): Double? {
        var addition = 0.0
        for ((name, greater) in charms ?: return null) {
            val effect = effects[name]
            when {
                effect != null && key == effect.key -> {
                    if (native == null) return null
                    val amount = if (greater) effect.greater else effect.lesser
                    if (name == "butcher" || name == "archmage") addition *= 1 + amount
                    else addition += amount * (if (key in mitigationKeys) slotFactor ?: return null else 1.0)
                }
                name == "aether" && key == "magic accuracy" || name == "voidseeker" && key == "attack accuracy" -> {
                    if (native == null) return null
                    addition = addition * (if (greater) 1.3 else 1.2) + 10
                }
                name == "aether" && key == "mana conservation" -> {
                    if (native == null || !staffCategory && !staff && !melee && !oneHandCategory && !twoHandCategory) return null
                    addition += (if (greater) 5 else 3) * (if (staff || staffCategory) 2 else 1)
                }
                name == "economizer" && key == "mana conservation" -> {
                    if (native == null) return null
                    addition += when {
                        suffix in setOf("focus", "battlecaster") || material in oneHand || oneHandCategory -> if (greater) 15 else 10
                        staff || staffCategory || material in twoHand || twoHandCategory -> if (greater) 25 else 15
                        else -> return null
                    }
                }
                effect == null && name !in otherCharms -> return null
            }
        }
        return addition
    }

    /** Retrieves fixed additive bonuses already included in the displayed item terms.
     * No parameters. @return List<EquipmentCharmBonus>? null if slots or their factor cannot be verified.
     * Callers: EquipmentReadoutParser.parse, PlannedItem.effects.
     */
    fun fixedCharms(): List<EquipmentCharmBonus>? {
        val installed = charms ?: return null
        val bonuses = mutableListOf<EquipmentCharmBonus>()
        for ((name, greater) in installed) {
            if (name !in effects && name !in otherCharms) return null
            val effect = effects[name] ?: continue
            if (name == "butcher" || name == "archmage") continue
            val scaled = effect.key in mitigationKeys || name == "juggernaut" || name == "capacitor"
            val amount = (if (greater) effect.greater else effect.lesser) * (if (scaled) slotFactor ?: return null else 1.0)
            bonuses += EquipmentCharmBonus(effect.key, name.replaceFirstChar { it.uppercase() }, greater, amount)
        }
        return bonuses
    }

    private data class Effect(val key: String, val lesser: Double, val greater: Double)

    companion object {
        private val damage = setOf("magic damage", "attack damage", "void damage", "crushing damage", "piercing damage", "slashing damage")
        private val oneHand = setOf("axe", "club", "dagger", "rapier", "shortsword", "wakizashi")
        private val twoHand = setOf("estoc", "katana", "longsword", "mace", "scythe", "swordchucks")
        private val shields = setOf("force shield", "kite shield", "tower shield", "buckler")
        private val armors = setOf("cotton", "gossamer", "phase", "ironsilk", "leather", "drakehide", "kevlar", "shade", "plate", "chain", "reactive", "power")
        private val mitigationArmor = setOf("cotton", "leather", "drakehide", "kevlar", "plate", "chain", "reactive")
        private val agile = setOf("buckler", "kite shield", "leather", "shade")
        private val battlecaster = setOf("buckler", "kite shield", "drakehide", "kevlar")
        private val aliases = mapOf("silk" to "ironsilk", "dragon hide" to "drakehide", "chainmail" to "chain", "shield" to "reactive", "great mace" to "mace", "sword chucks" to "swordchucks")
        private val materials = Regex("""\b(?:oak staff|willow staff|redwood staff|ebony staff|katalox staff|""" +
            (oneHand + twoHand + shields + armors + aliases.keys).sortedByDescending { it.length }.joinToString("|") + """)\b""")
        private val historicalPrefix = Regex("""(?:bronze|iron|silver|steel|gold|platinum|titanium|emerald|sapphire|diamond|prism|astral|quintessential)(?:-(?:trimmed|adorned|tipped))?""")
        private val elements = mapOf("fire" to ("ruby" to "fire-eater"), "cold" to ("cobalt" to "frost-born"),
            "elec" to ("amber" to "thunder-child"), "wind" to ("jade" to "wind-waker"),
            "holy" to ("zircon" to "thrice-blessed"), "dark" to ("onyx" to "spirit-ward"))
        private val mitigationKeys = elements.keys.map { "$it mitigation" }.toSet()
        private val fixed = setOf("hp bonus", "mp bonus", "counter-parry", "burden", "interference")
        private val weaponKeys = setOf("attack damage", "magic damage", "attack accuracy", "magic accuracy", "attack speed",
            "casting speed", "attack crit damage", "magic crit damage", "mana conservation", "counter-resist")
        private val statAliases = mapOf("magical accuracy" to "magic accuracy", "cast speed" to "casting speed",
            "physical accuracy" to "attack accuracy", "physical crit damage" to "attack crit damage",
            "magical crit damage" to "magic crit damage", "mana cost" to "mana conservation",
            "attack damage bonus" to "attack damage", "physical damage" to "attack damage")
        private val effects = mapOf("butcher" to Effect("attack damage", .06, .1), "archmage" to Effect("magic damage", .06, .1),
            "swiftness" to Effect("attack speed", 5.0, 7.5), "spellweaver" to Effect("casting speed", 5.0, 7.5),
            "fatality" to Effect("attack crit damage", .06, .1), "annihilator" to Effect("magic crit damage", .06, .1),
            "overpower" to Effect("counter-parry", 12.0, 20.0), "penetrator" to Effect("counter-resist", 12.0, 20.0),
            "juggernaut" to Effect("hp bonus", 6.0, 10.0), "capacitor" to Effect("mp bonus", 6.0, 10.0)) +
            elements.keys.associate { (if (it == "elec") "lightning" else it) + "-proof" to Effect("$it mitigation", 12.0, 20.0) }
        private val otherCharms = setOf("aether", "economizer", "voidseeker", "featherweight", "hollowforged",
            "fire strike", "cold strike", "lightning strike", "wind strike", "holy strike", "dark strike")
        private val prefixCharm = Regex("""(?i)\b(Lesser|Greater)\s+([a-z -]+?)(?:\s+Charm\b|$)""")
        private val suffixCharm = Regex("""(?i)^([a-z -]+?)(?:\s+Charm)?\s*\((Greater|Lesser)\)""")
        private val inactive = Regex("""(?i)\b(torn|broken|inactive|disabled|depleted|destroyed)\b|(?:charm\s+)?condition\s*:?\s*0(?:\.0+)?%""")

        /** Reads installed charms from the current equipment's own slot list.
         * @param container Element containing the authoritative equipment slots, if supplied.
         * @return Ordered active charms, or null for absent or unrecognized slots. Callers: EquipmentReadoutParser.parse.
         */
        fun installed(container: Element?): List<EquipmentCharm>? {
            val slots = container?.select(".eqcharm")?.takeIf { it.isNotEmpty() } ?: return null
            val result = mutableListOf<EquipmentCharm>()
            for (slot in slots) {
                if (slot.selectFirst(".eqce") != null) continue
                val headings = slot.select("th")
                if (headings.isEmpty()) return null
                for (heading in headings) {
                    val text = heading.text().trim()
                    if (text.lowercase() in setOf("empty", "unused", "no charm", "none")) continue
                    val match = prefixCharm.find(text)
                    val suffix = suffixCharm.find(text)
                    val name = match?.groupValues?.get(2) ?: suffix?.groupValues?.get(1) ?: return null
                    val strength = match?.groupValues?.get(1) ?: requireNotNull(suffix).groupValues[2]
                    val scope = if (headings.size == 1) slot else heading.closest("tr") ?: return null
                    val status = scope.select("th, td, [title]").filterNot { it.closest("tr").hvText().contains("pouch", true) }
                        .joinToString(" ") { it.text() + " " + it.attr("title") }
                    if (inactive.containsMatchIn(status) || scope.attr("data-active") == "0" || heading.attr("data-active") == "0") continue
                    result += EquipmentCharm(name.lowercase().trim(), strength.equals("greater", true))
                }
            }
            return result
        }
    }
}
