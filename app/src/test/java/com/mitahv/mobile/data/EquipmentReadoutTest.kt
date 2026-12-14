package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class EquipmentReadoutTest {
    /** Compares a saved staff and sword, including lost stats, multipliers, penalties and empty slots.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun candidateChangesUseCurrentValuesAndRequireAValidBaseline() {
        val html = requireNotNull(javaClass.getResource("/character-sections/equipment-candidates-mainhand.html")).readText()
        val script = requireNotNull(javaClass.getResource("/character-sections/equipment-candidates-data.js")).readText()
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, supplementalScripts = listOf(script))
        val slot = page.groups.first().rows.single()
        val candidate = page.forms.single().fields.single().options.first().readout
        val comparison = requireNotNull(equipmentChanges(slot, candidate))
        val slashing = comparison.single { it.attribute.label == "Slashing Damage" }
        assertNull(slashing.current)
        assertEquals("1208", slashing.candidate?.toPlainString())
        assertNull(comparison.single { it.attribute.label == "Crushing Damage" }.candidate)
        assertEquals("0", comparison.single { it.attribute.label == "Interference" }.current?.toPlainString())
        val changes = comparison.associate { it.attribute to it.delta.toPlainString() }
        assertEquals("1208", changes[EquipmentAttribute("", "Slashing Damage", "")])
        assertEquals("-1858", changes[EquipmentAttribute("", "Crushing Damage", "")])
        assertEquals("0.42", changes[EquipmentAttribute("", "Attack Crit Damage", "x")])
        assertEquals("-37.3", changes[EquipmentAttribute("", "Counter-resist", "%")])
        assertEquals("3.8", changes[EquipmentAttribute("", "Interference", "")])
        assertFalse(EquipmentAttribute("", "Burden", "") in changes)
        assertEquals(emptyList<EquipmentStatChange>(), equipmentChanges(slot, slot.readout))
        assertNull(equipmentChanges(slot, null))
        assertNull(equipmentChanges(slot.copy(readout = null), candidate))
        val empty = slot.copy(emptyEquipmentSlot = true, readout = null)
        assertTrue(requireNotNull(equipmentChanges(empty, candidate)).all { it.delta.signum() > 0 })
    }

    /** Retains the sign outside a value span and compares elemental entries only within matching groups.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun elementalGroupsAndSignedAmountsStaySeparate() {
        val html = """<div class="eq"><div class="ep"><div>Spell Damage</div>
            <div><div>Fire</div><div>-<span>4.5</span></div></div></div>
            <div class="ep"><div>Mitigation</div><div><div>Fire</div><div>+<span>2.1</span></div><div> %</div></div></div></div>"""
        val before = EquipmentReadoutParser.parse(html, "Test robe")
        val after = EquipmentReadoutParser.parse(html.replace("-<span>4.5", "+<span>1.2").replace("2.1", "1.1"), "Test robe")
        val changes = equipmentChanges(CharacterSectionRow("Body", readout = before), after)
        assertEquals(listOf("5.7", "-1"), changes?.map { it.delta.toPlainString() })
        assertEquals(listOf("Spell Damage", "Mitigation"), changes?.map { it.attribute.group })
    }

    /** Checks saved game markup, out-of-range rolls and grouping before localization.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun savedStaffPreservesBaseRollsAndUnrolledStats() {
        val script = requireNotNull(javaClass.getResource("/character-sections/equipment-data.js")).readText()
        val item = requireNotNull(HvScriptObjectParser.parse(script, "dynjs_equip")).getJSONObject("303429104")
        val detail = requireNotNull(EquipmentReadoutParser.parse(item.getString("d"), item.getString("t")))
        val rows = detail.groups.first().rows.associateBy { it.label }
        assertEquals("+1858", rows.getValue("Crushing Damage").value)
        assertEquals(180.0, rows.getValue("Crushing Damage").base!!, 0.0)
        assertNull(rows.getValue("Casting Speed").base)
        assertEquals(13, detail.groups.sumOf { it.rows.count { it.base != null } })
        assertEquals(184.076923076923, detail.averageBase!!, 1e-8)
        assertEquals(50, detail.currentForge)
        assertEquals(50, detail.maxForge)
        assertEquals(1858.0, rows.getValue("Crushing Damage").forged!!, 0.0)
        assertEquals(100.0, RollQuality.Peerless.percentage(200.0), 0.0)
        assertEquals(-40.0, RollQuality.Ultimate.percentage(180.0), 0.0)
        assertEquals(150.0, RollQuality.Legendary.percentage(215.0), 0.0)
        assertTrue(detail.metadata.contains("Soulbound"))
        assertTrue(detail.groups.any { it.name == "Proficiency" })
    }

    /** Checks the forge projection with a known active charm, absent slots and an inactive charm.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun charmContributionsAndUncertainProjectionsStayDistinct() {
        val name = "Legendary Tempestuous Willow Staff of Destruction"
        val html = """<div class="eq"><div class="eqt">Staff Tier 0 / 0 / 25 Soulbound</div>
            <div class="ex"><div title="Base: 189"><div>Counter-resist</div><div>+<span>40</span></div><div> %</div></div>
            <div><div>HP Bonus</div><div>+<span>10</span></div></div></div></div>"""
        val slot = Jsoup.parse("""<div class="eqcharm"><table><tr><th>Penetrator (Greater)</th></tr></table></div>""")
        val doc = Jsoup.parse(html)
        val detail = requireNotNull(EquipmentReadoutParser.parse(doc, name, slot))
        val row = detail.groups.single().rows.first()
        assertEquals(50.0, row.forged!!, 0.000001)
        assertFalse(row.estimated)
        assertEquals(10.0, detail.groups.single().rows.last().forged!!, 0.0)
        val unknown = requireNotNull(EquipmentReadoutParser.parse(html, name)).groups.single().rows.first()
        assertEquals(60.0, unknown.forged!!, 0.000001)
        assertTrue(unknown.estimated)
        slot.selectFirst("th")!!.attr("data-active", "0")
        val broken = requireNotNull(EquipmentReadoutParser.parse(doc, name, slot)).groups.single().rows.first()
        assertEquals(60.0, broken.forged!!, 0.000001)
        assertFalse(broken.estimated)
    }

    /** Checks tradeable damage scaling and legacy quality baselines.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun tradeableDamageUsesDoubleRateAndItsOwnQualityCap() {
        val html = """<div class="eq"><div class="eqt">One-handed Weapon · Tradeable</div>
            <div title="Base: 120">+<span>300 Slashing Damage</span></div></div>"""
        val fine = requireNotNull(EquipmentReadoutParser.parse(html, "Fine Rapier"))
        assertEquals(RollQuality.Superior, fine.quality)
        assertEquals(420.0, fine.groups.single().rows.single().forged!!, 1e-9)
        assertEquals(RollQuality.Crude, EquipmentReadoutParser.parse(html, "Flimsy Axe")?.quality)
        assertNull(EquipmentReadoutParser.parse(html, "Unnamed")?.quality)
        assertNull(EquipmentReadoutParser.parse("", "Legendary Axe"))
    }
}
