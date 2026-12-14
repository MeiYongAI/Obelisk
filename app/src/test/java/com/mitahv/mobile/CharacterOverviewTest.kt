package com.mitahv.mobile

import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.*
import org.junit.Assert.*
import org.junit.Test

class CharacterOverviewTest {
    private val page = CharacterPageParser.parse(requireNotNull(javaClass.getResource("/character/persistent.html")).readText())
    private val equipment = CharacterSectionsParser.parse(requireNotNull(javaClass.getResource("/character-sections/equipment.html")).readText(),
        HvRoute.Equipment, HvWorld.Persistent)

    /** Counts each bonus once and keeps non-numeric server text intact. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun bonuses() {
        assertEquals(listOf("+51", "+52", "+551", "+48", "+781", "+803"), page.attributes.map { it.bonusLabel(page.isekaiBonus) })
        val attr = page.attributes.first()
        assertEquals("-5", attr.copy(equipmentBonus = "−50").bonusLabel(null))
        assertEquals("+45 / ? / +6", attr.copy(equipmentBonus = "?").bonusLabel(page.isekaiBonus))
        assertEquals("", attr.copy(artifactBonus = "", equipmentBonus = "").bonusLabel(null))
        assertEquals("1119", page.effectiveValue(page.attributes[2], 568))
        assertEquals("445.0", page.effectiveValue(attr, 394))
        assertEquals(61_239_627_475L, AttributeAllocation.remainingExperience(page, mapOf("str" to 1)))
    }

    /** Previews changes from the committed base while preserving fractional equipment stats.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun fractionalEffectiveStats() {
        val world = CharacterPageParser.parse(requireNotNull(javaClass.getResource("/character/isekai.html")).readText())
        val strength = world.attributes.first()
        assertEquals("+299", strength.bonusLabel(world.isekaiBonus))
        assertEquals("653.6", world.effectiveValue(strength, 355))
        assertEquals("654.6", world.effectiveValue(strength, 356))
        assertEquals("655.6", world.effectiveValue(strength.copy(value = 357, pendingDelta = 2), 357))
        assertNull(world.copy(statGroups = emptyList()).effectiveValue(strength, 356))
    }

    private val detailed = CharacterSectionsParser.parse(requireNotNull(javaClass.getResource("/character-sections/equipment.html")).readText(),
        HvRoute.Equipment, HvWorld.Persistent, supplementalScripts = listOf(requireNotNull(javaClass.getResource("/character-sections/equipment-data.js")).readText()))

    /** Checks direct item percentages and separates only confirmed active charms. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun resourceSources() {
        val hp = requireNotNull(statSource("Vitals", "Base Health"))
        val mp = requireNotNull(statSource("Vitals", "Base Mana"))
        val items = detailed.equipmentContributions(hp)
        assertEquals(listOf(10.0, 12.0, 9.0, 11.0, 8.0), items.map { it.stat.amount })
        assertEquals(listOf(10.0, 8.0), detailed.equipmentContributions(mp).map { it.stat.amount })
        assertNull(statSource("Vitals", "Mana Regen"))
        assertNotEquals(statSource("Spell Damage Bonus", "Wind"), statSource("Damage Mitigation", "Wind"))
        val body = items[1]
        val html = """<div class=eq><div class=eqt>Cloth Armor</div><div class=ex><div><div>HP Bonus</div>
            <div>+<span>12.00</span></div><div> %</div></div></div></div>
            <div class=eqcharm><table><tr><th>Juggernaut (Greater)</th></tr></table></div>
            <div class=eqcharm><table><tr><th>Juggernaut (Lesser)</th><td>Disabled</td></tr></table></div>"""
        val doc = org.jsoup.Jsoup.parse(html)
        val armory = requireNotNull(EquipmentReadoutParser.parse(doc, body.slot.detail, doc))
        val split = requireNotNull(body.itemSplit(hp, armory))
        assertEquals(12.0, split.charms.toDouble(), 0.0)
        assertEquals(0, split.native.signum())
        assertEquals("Juggernaut", split.installed.single().name)
        assertNull(body.itemSplit(hp, body.slot.readout))
        assertNull(items.first().itemSplit(hp, armory))
        assertNull(body.itemSplit(hp, armory.copy(charmBonuses = split.installed + split.installed)))
    }

    /** Verifies that a multiplicative charm does not enter an additive speed bonus. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun castingSpeedSources() {
        val speed = requireNotNull(statSource("Magic Attack", "Cast Speed Bonus"))
        val staff = detailed.equipmentContributions(speed).first { it.slot.title == "Main Hand" }
        val bonuses = EquipmentForge(staff.slot.detail, "Staff", true, listOf(
            EquipmentForge.Charm("spellweaver", true), EquipmentForge.Charm("archmage", true))).fixedCharms()
        val split = requireNotNull(staff.itemSplit(speed, staff.slot.readout?.copy(charmBonuses = bonuses)))
        assertEquals("Spellweaver", split.installed.single().name)
        assertEquals("+7.5%", split.charms.signed(staff.stat.unit))
        assertEquals(0, split.native.signum())
    }

    /** Checks the skill bar, not the next tier or unequipped abilities. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun currentSkillSources() {
        val html = requireNotNull(javaClass.getResource("/character-sections/abilities-cloth.html")).readText()
            .replaceFirst("+100% Maximum Health", "+80% Maximum Health").replaceFirst("'At Maximum'", "'<div>+90% Maximum Health</div>'")
        val slots = CharacterSectionsParser.parse(html, HvRoute.Abilities, HvWorld.Persistent).groups
            .single { it.title == "Ability Slots" }.rows.mapNotNull { it.abilitySlot }
        val hp = requireNotNull(statSource("Vitals", "Base Health"))
        val mp = requireNotNull(statSource("Vitals", "Base Mana"))
        assertEquals("+80%", page.activeModifiers(hp, detailed, slots).single().modifier.value)
        assertTrue(page.activeModifiers(hp, detailed, slots.map { it.copy(unlocked = false) }).isEmpty())
        assertEquals("MP Tank", page.activeModifiers(mp, null, slots).single().name)
        val cloth = page.activeModifiers(mp, detailed, slots).single { it.name == "Cloth MP" }
        assertEquals("+1%", cloth.modifier.value)
        assertEquals("525.9", cloth.proficiency)
        assertEquals("≈ +52.59%", cloth.estimate())
        assertNull(cloth.copy(proficiency = null).estimate())
        val other = detailed.copy(groups = detailed.groups.map { g -> g.copy(rows = g.rows.filterNot { it.title == "Feet" }) })
        assertEquals("MP Tank", page.activeModifiers(mp, other, slots).single().name)
    }

    /** Rejects stale gear, missing dictionaries and failed reads. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun currentGearOnly() {
        val loadout = OverviewLoadout(3, page.personaId, equipment)
        assertEquals(detailed, loadout.checkedEquipment(BattleEquipmentRead(detailed, null)))
        assertThrows(PageParseException::class.java) { loadout.checkedEquipment(BattleEquipmentRead(equipment, null)) }
        assertThrows(PageParseException::class.java) { loadout.checkedEquipment(BattleEquipmentRead(detailed.copy(navigation = emptyList()), null)) }
        val failure = java.io.IOException("missing")
        assertSame(failure, assertThrows(java.io.IOException::class.java) { loadout.checkedEquipment(BattleEquipmentRead(detailed, failure)) })
    }

    /** Verifies consistent integer grouping and preserves the server precision of other readings.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun statAmounts() {
        assertEquals("25,080", CharacterStat("Base Health", "25080").displayAmount())
        assertEquals("3,245", CharacterStat("Damage Bonus", "3245").displayAmount())
        assertEquals("70.6%", CharacterStat("Magical", "70.6%").displayAmount())
        assertEquals("1.50x", CharacterStat("Crit Multiplier", "1.50x").displayAmount())
        assertEquals("537.587", CharacterStat("Supportive", "537.587").displayAmount())
    }

    /** Rejects missing, ambiguous or mismatched slots. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun activeSlotRequiresServerSelection() {
        val current = OverviewLoadout(3, page.personaId, equipment)
        assertEquals(BattleSlot(2, 1), current.slot)
        assertNull(current.copy(personaId = "").slot)
        assertNull(current.copy(equipment = null).slot)
        assertNull(current.copy(equipment = equipment.copy(equipmentSelection = true)).slot)
        assertNull(current.copy(equipment = equipment.copy(navigation = equipment.navigation.map { it.copy(selected = true) })).slot)
        val action = CharacterAction.Equip(2)
        assertNull(action.verify(page, page, 2))
        assertNotNull(action.verify(page, page, 1))
        assertNotNull(action.verify(page, page.copy(personaId = "3"), 2))
        assertNotNull(action.verify(page, page, null))
    }
}
