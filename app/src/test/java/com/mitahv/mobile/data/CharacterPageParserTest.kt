package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.jsoup.Jsoup

class CharacterPageParserTest {
    @Test
    fun sharedDocumentCanBeClassifiedAndParsedWithoutChangingItsContents() {
        val html = fixture("persistent.html")
        val world = HvWorld.Persistent
        val url = HvRoute.Character.url(world)
        val document = Jsoup.parse(html, url.toString())
        val before = document.outerHtml()
        val expected = CharacterPageParser.parse(html)

        HvNavigationParser.parse(document, world, HvRoute.Character, url)
        assertFalse(RiddlePageParser.isRiddlePage(document))
        assertFalse(BattlePageParser.isBattlePage(document))
        assertEquals(expected, CharacterPageParser.parse(document))
        HvDataScriptRequests.fromPage(document, world, HvSite.Main, url)
        assertEquals(expected, CharacterPageParser.parse(document))
        assertEquals(before, document.outerHtml())
    }

    /** Checks persona availability and both attribute columns in the persistent world.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test
    fun parsesPersistentCharacterFixtureAndFullPersonaSlots() {
        val page = CharacterPageParser.parse(fixture("persistent.html"))

        assertEquals("2", page.personaId)
        assertEquals("Persona 2", page.personaName)
        assertEquals(3, page.personaOptions.size)
        assertEquals(3, page.usedPersonaCount)
        assertEquals(3, page.personaSlotCapacity)
        assertTrue(page.canSwitchPersona)
        assertTrue(page.canRenamePersona)
        assertFalse(page.canClonePersona)
        assertFalse(page.canCreateBlankPersona)
        assertTrue(page.canEditAttributes)
        assertEquals(61_496_539_988L, page.availableExperience)
        assertEquals(listOf(405, 455, 568, 567, 568, 568), page.attributes.map { it.value })
        assertEquals("+45", page.attributes.first().artifactBonus)
        assertEquals("+42", page.attributes[2].artifactBonus)
        assertEquals("+503", page.attributes[2].equipmentBonus)
        assertEquals("+6", page.isekaiBonus)
        assertEquals(256_912_513L, page.attributes.first().nextExperience)
        assertEquals("Equipment proficiency", page.proficiencyGroups.first().name)
        assertEquals("517.244", page.proficiencyGroups.first().values.first().value)
    }

    /** Checks that the Isekai character does not gain the persistent world's all-stat bonus.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test
    fun parsesIsekaiCharacterFixtureAndAvailablePersonaSlot() {
        val page = CharacterPageParser.parse(fixture("isekai.html"))

        assertEquals("1", page.personaId)
        assertEquals(2, page.usedPersonaCount)
        assertEquals(3, page.personaSlotCapacity)
        assertTrue(page.canClonePersona)
        assertTrue(page.canCreateBlankPersona)
        assertTrue(page.canEditAttributes)
        assertEquals(10_322_973L, page.availableExperience)
        assertEquals(listOf(355, 354, 354, 354, 354, 354), page.attributes.map { it.value })
        assertEquals(52_190_842L, page.attributes.first().nextExperience)
        assertEquals(null, page.isekaiBonus)
        assertEquals("+0", page.attributes.first().artifactBonus)
        assertEquals("+299", page.attributes.first().equipmentBonus)
    }

    @Test
    fun defaultsToFirstPersonaWhenSelectHasNoSelectedAttribute() {
        val document = Jsoup.parse(fixture("persistent.html"))
        document.select("#persona_form option").removeAttr("selected")

        val page = CharacterPageParser.parse(document.outerHtml())

        assertEquals("1", page.personaId)
        assertEquals("Persona 1", page.personaName)
        assertTrue(page.canSwitchPersona)
    }

    @Test
    fun readsScriptStateAndKeepsValueAsDisplayedValue() {
        val document = Jsoup.parse(fixture("isekai.html"))
        document.selectFirst("#str_display")!!.text("stale")
        document.selectFirst("#remaining_exp")!!.empty()
        val html = document.outerHtml().replace(
            "var attr_delta = {\"str\":0,",
            "var attr_delta = {\"str\":2,",
        )

        val page = CharacterPageParser.parse(html)

        assertEquals(357, page.attributes.first().value)
        assertEquals(2, page.attributes.first().pendingDelta)
        assertEquals(10_322_973L, page.availableExperience)
        assertTrue(page.canEditAttributes)
    }

    @Test
    fun readsBitmapNumbersWhenScriptStateIsAbsent() {
        val document = Jsoup.parse(fixture("isekai.html"))
        document.select("script").remove()
        document.selectFirst("#str_display")!!.html(
            """<div class="fr f4b"><div class="c43"></div><div class="c45"></div><div class="c45"></div></div>""",
        )
        document.selectFirst("#remaining_exp")!!.html(
            """<div class="fr f4b"><div class="c41"></div><div class="c40"></div><div class="c4b"></div><div class="c43"></div><div class="c42"></div><div class="c42"></div><div class="c4b"></div><div class="c49"></div><div class="c47"></div><div class="c43"></div></div>""",
        )
        val page = CharacterPageParser.parse(document.outerHtml())

        assertEquals(355, page.attributes.first().value)
        assertEquals(10_322_973L, page.availableExperience)
        assertTrue(page.canEditAttributes)
    }

    /** 检查当前等级和增量完整、升级费用等待页面计算时的加点能力，并拒绝损坏的数值。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun dynamicAttributeCostUsesConfirmedLevels() {
        for (file in listOf("persistent.html", "isekai.html")) {
            val doc = Jsoup.parse(fixture(file))
            val expected = CharacterPageParser.parse(doc)
            doc.select("#attr_table td[id$=_left]").empty()
            val page = CharacterPageParser.parse(doc)
            assertTrue(page.canEditAttributes)
            assertEquals(expected.attributes.map { it.nextExperience }, page.attributes.map { it.nextExperience })
            doc.selectFirst("#str_left")!!.text("?")
            assertFalse(CharacterPageParser.parse(doc).canEditAttributes)
            doc.selectFirst("#str_left")!!.empty()
            val missing = doc.clone()
            missing.select("#str_left").remove()
            assertFalse(CharacterPageParser.parse(missing).canEditAttributes)
            val disabled = doc.clone()
            disabled.select("#attr_form input[name=attr_apply]").attr("disabled", "")
            assertFalse(CharacterPageParser.parse(disabled).canEditAttributes)
            doc.select("#attr_form input[name=str_delta]").remove()
            assertFalse(CharacterPageParser.parse(doc).canEditAttributes)
        }
    }

    @Test
    fun missingNumericStateOrFormFieldDisablesAttributeSubmission() {
        val missingExperience = Jsoup.parse(fixture("isekai.html"))
        missingExperience.select("script").remove()
        missingExperience.selectFirst("#remaining_exp")!!.empty()
        assertFalse(CharacterPageParser.parse(missingExperience.outerHtml()).canEditAttributes)

        val missingValue = Jsoup.parse(fixture("isekai.html"))
        missingValue.select("script").remove()
        missingValue.selectFirst("#str_display")!!.empty()
        assertFalse(CharacterPageParser.parse(missingValue.outerHtml()).canEditAttributes)

        val missingFormField = Jsoup.parse(fixture("isekai.html"))
        missingFormField.select("#attr_form input[name=str_delta]").remove()
        assertFalse(CharacterPageParser.parse(missingFormField.outerHtml()).canEditAttributes)
    }

    @Test
    fun disabledCreationControlsAndMissingPersonaFormAreNotEnabled() {
        val document = Jsoup.parse(fixture("isekai.html"))
        document.select("#persona_new img").forEach { element ->
            element.attr("src", element.attr("src").replace(".png", "_d.png"))
        }
        val page = CharacterPageParser.parse(document.outerHtml())
        assertFalse(page.canClonePersona)
        assertFalse(page.canCreateBlankPersona)

        document.select("#persona_form").remove()
        val missingForm = CharacterPageParser.parse(document.outerHtml())
        assertFalse(missingForm.canSwitchPersona)
        assertFalse(missingForm.canRenamePersona)
        assertFalse(missingForm.canClonePersona)
    }

    @Test
    fun readsServerMessagesFromMessageBox() {
        val html = fixture("isekai.html").replace(
            "<body>",
            """<body><div id="messagebox_inner"><p class="messagebox_error">The persona could not be created.</p></div>""",
        )
        assertEquals(
            listOf("The persona could not be created."),
            CharacterPageParser.parse(html).messages,
        )
    }

    @Test
    fun parsesDirectChildProficiencyAndStatSections() {
        val page = CharacterPageParser.parse(
            """
            <div id="mainpane">
              <table id="attr_table"><tbody><tr>
                <td>Strength</td><td id="str_display">355</td><td></td><td>+12</td>
              </tr></tbody></table>
              <div id="prof_outer">
                <div>
                  <div><div><div>Equipment proficiency</div></div></div>
                  <table><tbody><tr><td>One-handed</td><td>517.244</td></tr></tbody></table>
                </div>
              </div>
              <div id="stats_scrollable">
                <div class="spc">Mainhand Attack</div>
                <table><tbody><tr><td>4629</td><td>Crushing Damage</td></tr></tbody></table>
              </div>
            </div>
            """.trimIndent(),
        )

        assertEquals("Equipment proficiency", page.proficiencyGroups.single().name)
        assertEquals("One-handed", page.proficiencyGroups.single().values.single().label)
        assertEquals("517.244", page.proficiencyGroups.single().values.single().value)
        assertEquals("Mainhand Attack", page.statGroups.single().name)
        assertEquals("Crushing Damage", page.statGroups.single().values.single().label)
        assertEquals("4629", page.statGroups.single().values.single().value)
        assertFalse(page.canEditAttributes)
    }

    /** Verifies the cumulative and current-level readings independently of the unallocated experience.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun readsLevelTooltipSeparatelyFromAllocationBudget() {
        val page = CharacterPageParser.parse("""
            <div id=level_readout>PFUDOR Lv.495</div>
            <div id=level_details><div><p>8,362,010,814,530 / 8,492,448,401,928</p><p>Next: 130,437,587,398</p></div></div>
            <div id=mainpane><table id=attr_table></table><div id=remaining_exp>53,233,095,738</div></div>
        """)
        val exp = requireNotNull(page.levelExperience)
        assertEquals(495, exp.level)
        assertEquals(8_362_010_814_530L, exp.total)
        assertEquals(8_153_191_488_907L, exp.start)
        assertEquals(8_492_448_401_928L, exp.target)
        assertEquals(208_819_325_623L, exp.earned)
        assertEquals(339_256_913_021L, exp.required)
        assertEquals(130_437_587_398L, exp.remaining)
        assertEquals(61.55, exp.progress * 100, 0.005)
        assertEquals(53_233_095_738L, page.availableExperience)
    }

    /** Exercises the two world samples, level boundaries and incomplete or stale tooltip data.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun levelProgressRequiresConsistentThresholds() {
        val samples = listOf(
            Triple(493, "7,607,691,046,990 / 7,827,749,064,427 Next: 220,058,017,437", 92_143_296_602L),
            Triple(319, "9,686,807,357 / 9,991,453,198 Next: 304,645,841", 52_968_284L),
            Triple(1, "0 / 99 Next: 99", 0L),
            Triple(2, "99 / 168 Next: 69", 0L),
            Triple(500, "10,000,000,000,000 / 10,000,000,000,005 Next: 5", null),
            Triple(2, "98 / 168 Next: 70", null),
            Triple(2, "150 / 168 Next: 19", null),
            Triple(2, "168 / 168 Next: 0", null),
            Triple(2, "", null),
        )
        for ((level, text, expected) in samples) {
            val page = CharacterPageParser.parse("""<div id=level_readout>Lv. $level</div><div id=level_details>$text</div>
                <div id=mainpane><table id=attr_table></table></div>""")
            assertEquals(text, expected, page.levelExperience?.earned)
        }
        assertEquals(null, CharacterPageParser.parse(fixture("persistent.html")).levelExperience)
    }

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/character/$name")).readText()
}
