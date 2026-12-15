package com.mitahv.mobile

import com.mitahv.mobile.data.CharacterSectionsParser
import com.mitahv.mobile.data.EquipmentReadoutParser
import com.mitahv.mobile.data.PageParseException
import com.mitahv.mobile.data.parseForgeSupply
import com.mitahv.mobile.model.*
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.roundToLong

class EquipmentAssistantTest {
    private val world = HvWorld.Persistent
    private val zero = EquipmentLevels(0, 0)
    private val target = DamageTarget(500, 500, MonsterProfile.Arthropod)
    private val page by lazy {
        CharacterSectionsParser.parse(fixture("equipment.html"), HvRoute.Equipment, world,
            supplementalScripts = listOf(fixture("equipment-data.js"))).copy(equipmentPlayerLevel = 500)
    }

    /** Reads a saved server response. @param name String fixture filename.
     * @return String response body. Callers: page, supplies, activeTanks, bitmapEquipmentReadingsMatchPlainText.
     */
    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/character-sections/$name")).readText()

    /** Reads active tiers only and rejects incomplete skill data. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun activeTanks() {
        val html = fixture("abilities-cloth.html").replaceFirst("+100% Maximum Health", "+80% Maximum Health")
        val skills = CharacterSectionsParser.parse(html, HvRoute.Abilities, world)
        assertEquals(mapOf("Base Health" to 8, "Base Mana" to 10, "Base Spirit" to 10), skills.tankRanks())
        assertThrows(PageParseException::class.java) { page.tankRanks() }
    }

    /** 用位图字体呈现装备栏、面板标题和倍率，核对物理与法术两种估算。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun bitmapEquipmentReadingsMatchPlainText() {
        val doc = Jsoup.parse(fixture("equipment.html"))
        doc.body().prepend("<div id='level_readout'>PFUDOR Lv.493</div>")
        for (node in doc.select("#eqsb .eqb > div:first-child, #stats_scrollable .spc, #stats_scrollable td")) {
            val text = node.text().lowercase()
            if (text.isEmpty() || text.any { it !in "abcdefghijklmnopqrstuvwxyz0123456789 .,%+-" }) continue
            val glyphs = text.map { c -> when (c) {
                ' ' -> "c39"
                in 'a'..'z' -> "c3$c"
                else -> "c2" + "0123456789.,!?%+-".indexOf(c).toString(36)
            } }
            node.html(glyphs.joinToString("") { "<div class='$it'></div>" })
        }
        val parsed = CharacterSectionsParser.parse(doc, HvRoute.Equipment, world)
        assertEquals(493, parsed.equipmentPlayerLevel)
        assertEquals("Staff", parsed.battleEquipment?.style)
        val panel = parsed.projectPanel(emptyList())
        assertEquals(1.50, panel["Mainhand Attack", "Crit Multiplier"])
        val plain = page.projectPanel(emptyList())
        assertEquals(plain.rows, panel.rows)
        assertEquals(requireNotNull(plain.physicalEstimate(target, "Staff", false)), panel.physicalEstimate(target, "Staff", false))
        for (element in BattleEquipment.schools) {
            assertEquals(requireNotNull(plain.spellEstimate(target, element)), panel.spellEstimate(target, element))
        }
    }

    /** 验证法术预览取所选元素，缺少双持副手时不把主手伤害显示为总值。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun summaryRequiresCompleteDamageReadings() {
        val panel = page.projectPanel(emptyList())
        val magic = DamagePreview(panel, target, "Staff", "Wind")
        assertEquals(requireNotNull(magic.spell).score.roundToLong(), magic.amount)
        assertNull(magic.main)
        val dual = DamagePreview(panel, target, "DualWield", null)
        assertNotNull(dual.main)
        assertNull(dual.second)
        assertNull(dual.amount)
        assertNull(DamagePreview(panel.copy(rows = emptyList()), target, "Staff", "Wind").amount)
    }

    /** 缺少报价时仅展示基础费用，库存抵扣、价格来源和重置均应同步更新预算。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun summaryRepricesOnlyUncoveredMaterials() {
        val state = AssistantState(page.groups.single { it.title == "Equipment Slots" }.rows)
        state.simulating = true
        state.maximize()
        val initial = state.budget
        assertTrue(initial.fees > 0)
        assertNull(initial.total)
        val amounts = initial.purchases.associate { it.name to it.count }
        val part = amounts.keys.first { !it.endsWith(" Core") }
        state.stock = amounts
        assertEquals(initial.fees.toDouble(), state.budget.total)
        state.stock = amounts - part
        assertNull(state.budget.total)
        state.prices = mapOf(part to ForgeQuote(10.0, 12.5))
        assertEquals(initial.fees + amounts.getValue(part) * 12.5, state.budget.total)
        state.priceSource = ForgePrice.Bid
        assertEquals(initial.fees + amounts.getValue(part) * 10.0, state.budget.total)
        state.deductStock = false
        assertNull(state.budget.total)
        assertEquals("1,234,567.89", 1234567.891.creditText())
        state.reset()
        assertTrue(state.budget.purchases.isEmpty())
        assertEquals(0L, state.budget.fees)
    }

    /** Checks real tooltips, slot recipes and derived mage estimates. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun staffLoadout() {
        val plans = page.groups.single { it.title == "Equipment Slots" }.rows.mapNotNull { it.planItem() }
        assertEquals(listOf(ForgeMaterial.Staff) + List(4) { ForgeMaterial.Phase } + ForgeMaterial.Cloth,
            plans.map { it.plan.material })
        assertEquals(listOf(25, 4, 0, 0, 2, 25), plans.map { it.plan.current.forge })
        assertTrue(plans.all { it.plan.current.iw == 25 && it.plan.limit == 25 })
        val items = plans.map { it.previewItem(500) }
        assertTrue(items.all { it.changes.isEmpty() })
        assertEquals(listOf(Strike(3, .5)), items.first().strikes)
        val panel = page.projectPanel(items)
        assertEquals(5158.0, panel["Magic Attack", "Damage Bonus"])
        val spell = requireNotNull(panel.spellEstimate(target, "Wind"))
        assertEquals(5158 * 4.998, spell.score, .00001)
        assertEquals(.6982, spell.pf, .00001)
        assertEquals(1.0, spell.rolls.sum(), .000001)
        assertEquals(3, spell.kill.size)
        assertTrue(spell.kill.zipWithNext().all { (a, b) -> a <= b && a >= 0 && b <= 1 })
        assertTrue(requireNotNull(panel.spellEstimate(target.copy(level = 20), "Wind")).kill.all { it > .99 })
        assertNull(panel.physicalEstimate(target, "Staff", true))
        val cap = plans[1]
        val enhanced = cap.copy(plan = cap.plan.copy(target = EquipmentLevels(25, 25))).previewItem(500)
        assertTrue(requireNotNull(page.projectPanel(listOf(enhanced))["Spell Damage Bonus", "Wind"]) > 399.8)
    }

    /** 验证模拟切换、整套满锻和重置对当前值、材料与属性的影响。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun simulationUsesSeparateLevelsAndCosts() {
        val slots = page.groups.single { it.title == "Equipment Slots" }.rows
        val state = AssistantState(slots)
        val actual = state.visibleItems
        assertTrue(state.canMaximize)
        assertFalse(state.simulating)
        state.simulating = true
        state.maximize()
        val planned = state.visibleItems
        assertTrue(state.changed)
        assertFalse(state.canMaximize)
        assertTrue(planned.values.all { it.plan.target == EquipmentLevels(it.plan.limit, it.plan.limit) })
        assertTrue(planned.values.any { it.plan.steps().isNotEmpty() })
        state.simulating = false
        assertEquals(actual, state.visibleItems)
        assertTrue(state.visibleItems.values.all { it.plan.steps().isEmpty() && it.previewItem(500).changes.isEmpty() })
        state.simulating = true
        assertEquals(planned, state.visibleItems)
        state.reset()
        assertFalse(state.changed)
        assertEquals(actual, state.visibleItems)
        assertTrue(state.canMaximize)
    }

    /** Checks all tier boundaries, stock allocation and unknown prices. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun recipes() {
        val totals = listOf(2050000, 1750000, 1250000, 350000, 100000, 10000)
        assertEquals(listOf(33, 30, 25, 20, 15, 10), forgeQualities.map { it.forgeCap / 2 })
        for ((index, quality) in forgeQualities.withIndex()) {
            val plan = ForgePlan(quality, ForgeMaterial.Phase, zero)
            val steps = plan.copy(target = EquipmentLevels(plan.limit, plan.limit)).steps()
            assertEquals(totals[index], steps.sumOf { it.credits })
            assertEquals(plan.limit * 2, steps.size)
            assertEquals(listOf(3, 3, 3, 2, 1, 1)[index], steps.first().items["World Seed"])
            assertEquals(minOf(5, plan.limit / 5), steps.last().items["Crystallized Phazon"])
            assertThrows(IllegalArgumentException::class.java) { plan.copy(target = EquipmentLevels(1, 0)) }
            assertThrows(IllegalArgumentException::class.java) { plan.copy(target = EquipmentLevels(0, plan.limit + 1)) }
        }
        val steps = ForgePlan(RollQuality.Peerless, ForgeMaterial.Weapon, EquipmentLevels(24, 25),
            target = EquipmentLevels(26, 26)).steps()
        assertEquals(3, steps.size)
        val parts = (steps + steps).purchases(mapOf("World Seed" to 5, "High-Grade Metals" to 999),
            mapOf("World Seed" to ForgeQuote(5.0, 15.0)), ForgePrice.Ask).associateBy { it.name }
        assertEquals(15.0, parts.getValue("World Seed").subtotal)
        assertEquals(0.0, parts.getValue("High-Grade Metals").subtotal)
        assertNull(parts.getValue("Mid-Grade Metals").subtotal)
        assertEquals(200000.0, parts.getValue("Legendary Weapon Core").subtotal)
        assertEquals(5000000.0, parts.getValue("Peerless Weapon Core").subtotal)
    }

    /** Reads actual stock and separated bid/ask columns. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun supplies() {
        val items = parseForgeSupply(fixture("inventory.html"), world, HvRoute.ItemInventory.url(world), false)
        assertEquals(52519, items.stock?.get("Health Draught"))
        val market = """<div id="market_outer"><div id="market_itemlist"><table>
            <tr><th></th><th>Your Stock</th><th>Market Bid</th><th>Market Ask</th><th>Market Stock</th></tr>
            <tr><td>World Seed</td><td>6</td><td>1,234.5 C</td><td>2,300 C</td><td>10</td></tr>
            <tr><td>High-Grade Metals</td><td>0</td><td>9 C</td><td>—</td><td>0</td></tr>
            </table></div></div>"""
        val url = HvRoute.Market.url(world)
        val prices = requireNotNull(parseForgeSupply(market, world, url, true).prices)
        assertEquals(ForgeQuote(1234.5, 2300.0), prices["World Seed"])
        assertEquals(ForgeQuote(9.0, null), prices["High-Grade Metals"])
        assertThrows(PageParseException::class.java) { parseForgeSupply("<div>login</div>", world, url, true) }
    }

    /** Keeps each hand's stats independent, including same-type weapons. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun dualWield() {
        val html = """<div id="eqch_outer"><div id="eqsb">
            <div class="eqb"><div>Main Hand</div><div data-eid="1">Legendary Rapier</div></div>
            <div class="eqb"><div>Off Hand</div><div data-eid="2">Legendary Rapier</div></div></div>
            <div id="stats_scrollable"><div class="spc">Mainhand Attack</div><table>
            <tr><td>3000</td><td>Piercing Damage</td></tr><tr><td>900</td><td>Accuracy</td></tr>
            <tr><td>1.6x</td><td>Crit Multiplier</td></tr></table>
            <div class="spc">Offhand Attack</div><div></div><table>
            <tr><td>2000</td><td>Piercing Damage</td></tr><tr><td>600</td><td>Accuracy</td></tr>
            <tr><td>1.8x</td><td>Crit Multiplier</td></tr></table></div></div>"""
        val sample = CharacterSectionsParser.parse(html, HvRoute.Equipment, world)
        val style = sample.battleEquipment?.style
        assertEquals("DualWield", style)
        val damage = StatKey("", "Piercing Damage")
        val accuracy = StatKey("", "Attack Accuracy")
        val items = listOf(ItemPreview("Main Hand", mapOf(damage to 1000.0), mapOf(damage to 1100.0), emptyList(), null, false),
            ItemPreview("Off Hand", mapOf(damage to 500.0), mapOf(damage to 550.0, accuracy to 15.0), emptyList(), null, false))
        val panel = sample.projectPanel(items)
        assertEquals(3100.0, panel["Mainhand Attack", "Piercing Damage"])
        assertEquals(2050.0, panel["Offhand Attack", "Piercing Damage"])
        assertEquals(900.0, panel["Mainhand Attack", "Accuracy"])
        assertEquals(615.0, panel["Offhand Attack", "Accuracy"])
        val main = requireNotNull(panel.physicalEstimate(target, style, false))
        val off = requireNotNull(panel.physicalEstimate(target, style, true))
        assertEquals(3100.0 / 2050.0, main.body / off.body, .000001)
        assertEquals(1.0, main.hitRates.sum(), .000001)
        assertEquals(10, main.criticals.size)
        assertEquals(main.hitRates.first(), main.criticals.sumOf { it.second }, .000001)
        assertEquals(main.expected + (1 - .23 * .23) * (1 - .3125 * .3125) * off.expected, main.expectedAttack(off), .00001)
        assertTrue(main.skills.isNotEmpty() && off.skills.isEmpty())
    }

    /** Checks charm replacement, void removal and duplicate strikes. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun charms() {
        val doc = Jsoup.parse("""<div class="eq"><div class="eqt">One-handed Weapon Tier 2 / 3 / 25</div>
            <div title="Base: 182">+<span>1000 Void Damage</span></div><div>Void Strike (50%)</div>
            <div>Fire Strike (25%)</div><div>Fire Strike (25%)</div>
            <div class="eqc">Burden: 12 &nbsp; Interference: 8</div></div>
            <div class="eqcharm"><table><tr><th>Greater Hollowforged Charm</th></tr></table></div>
            <div class="eqcharm"><div class="eqce">Empty</div></div>""")
        val name = "Legendary Rapier"
        val read = requireNotNull(EquipmentReadoutParser.parse(doc, name, doc))
        val item = requireNotNull(CharacterSectionRow("Main Hand", name, readout = read).planItem())
        assertEquals(2, read.charmCapacity)
        assertEquals(listOf(EquipmentCharm("hollowforged", true)), item.selected)
        val preview = item.copy(selected = listOf(EquipmentCharm("butcher", true), EquipmentCharm("featherweight", true))).previewItem(500)
        assertEquals("Piercing Damage", preview.damageOverride)
        assertEquals(listOf(Strike(0, .5)), preview.strikes)
        assertEquals(1100.0, preview.after[StatKey("", "Void Damage")])
        assertEquals(2.0, preview.after[StatKey("", "Burden")])
        assertEquals(0.0, preview.after[StatKey("", "Interference")])
    }

    /** Verifies a real armor pouch and checks the same-item constraint. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun armorySnapshot() {
        val doc = Jsoup.parse(requireNotNull(javaClass.getResource("/armory/charm-slot-empty.html")).readText())
        val name = "Legendary Amber Power Helmet of Slaughter"
        val pane = doc.selectFirst("#eqstats")
        val item = requireNotNull(CharacterSectionRow("Helmet", name, readout = EquipmentReadoutParser.parse(pane, name)).planItem())
        val detail = requireNotNull(EquipmentReadoutParser.parse(pane, name, doc.selectFirst("#charmslots")))
        val loaded = item.withCharmDetails(detail.copy(groups = detail.groups.reversed()))
        assertEquals(6, loaded.readout.charmCapacity)
        assertEquals(listOf(EquipmentCharm("featherweight", true)), loaded.selected)
        assertThrows(PageParseException::class.java) { item.withCharmDetails(detail.copy(levels = zero)) }
        assertThrows(PageParseException::class.java) { item.withCharmDetails(detail.copy(groups = detail.groups.drop(1))) }
        val simulated = loaded.copy(selected = listOf(EquipmentCharm("juggernaut", true))).previewItem(500)
        assertEquals(10.0, simulated.after[StatKey("", "HP Bonus")])
        assertTrue(simulated.approximate)
    }

    /** Checks mana cost, capacity effects and unavailable burden points. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun derivedStats() {
        val item = ItemPreview("Body", emptyMap(), mapOf(StatKey("", "Interference") to 10.0,
            StatKey("", "Mana Conservation") to 20.0, StatKey("", "Burden") to 20.0,
            StatKey("Primary Attributes", "Endurance") to 10.0), emptyList(), null, false)
        val panel = page.projectPanel(listOf(item), mapOf("Base Health" to VitalBonus(5, true)))
        assertEquals(-30.2, requireNotNull(panel["Magic Attack", "Mana Cost Modifier"]), .00001)
        assertEquals(25179.0, panel["Vitals", "Base Health"])
        assertEquals(25.4, panel["Compromise", "Burden"])
        assertTrue(panel.approximate)
    }

    /** Checks world constraints and all thirteen monster profiles. No parameters. Returns Unit. Callers: JUnit. */
    @Test fun worldAndRace() {
        assertEquals(13, MonsterProfile.entries.size)
        assertEquals(75.0, target.mitigation(0, 0.0), .00001)
        assertEquals(0.0, target.copy(imperil = true).mitigation(0, 1.0), .00001)
        assertEquals(-12.5, target.copy(monster = MonsterProfile.Undead).mitigation(0, 1.0), .00001)
        assertEquals(1.65, target.copy(dd = 50, tower = 100).boost, .00001)
        assertThrows(IllegalArgumentException::class.java) { target.copy(isekai = true, dd = 10) }
        assertThrows(IllegalArgumentException::class.java) { target.copy(isekai = true, tower = 1) }
        assertThrows(IllegalArgumentException::class.java) { target.copy(level = 0) }
    }
}
