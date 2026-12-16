package com.mitahv.mobile.data

import com.mitahv.mobile.model.BattleAction
import com.mitahv.mobile.model.BattleActionOption
import com.mitahv.mobile.model.BattlePage
import com.mitahv.mobile.model.BattleRoundFacts
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import org.json.JSONObject
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BattlePageParserTest {
    /**
     * Verifies that full and incremental monster panes use names from the matching round and slot.
     * Parameters: none.
     * @return Unit. Checks sprite-only and literal names with conflicting case.
     * Callers: JUnit test runner.
     */
    @Test fun monsterSpellingUsesCurrentSpawnForBitmapNamesOnly() {
        val document = Jsoup.parse(activeFixture("ring-of-blood"))
        document.selectFirst("#mkey_1 .btm3")!!.html("konata".map { "<div class='c3$it'></div>" }.joinToString(""))
        document.selectFirst("#mkey_2 .btm3")!!.text("MANBEARPIG")
        val log = document.selectFirst("#textlog tbody")!!
        log.html("<tr><td>Spawned Monster A: MID=20 (KoNaTa) LV=493 HP=900</td></tr>")
        val initial = BattlePageParser.parseBattle(document)
        assertEquals(listOf("KoNaTa", "MANBEARPIG"), initial.enemies.map { it.name })
        assertEquals(20L, initial.round.monsterIdsByTarget[initial.enemies.first().target])
        val reset = applyTurn(initial, JSONObject().put("textlog", org.json.JSONArray()
            .put(JSONObject().put("t", "Initializing Arena (Round 2 / 3) ..."))))
        assertEquals("Konata", reset.enemies.first().name)
        val updated = applyTurn(reset, JSONObject().put("pane_monster", document.selectFirst("#pane_monster")!!.html())
            .put("textlog", org.json.JSONArray().put(JSONObject().put("t", "Spawned Monster A: MID=21 (koNATA) LV=493 HP=800"))
                .put(JSONObject().put("t", "Spawned Monster B: MID=22 (ManBearPig) LV=493 HP=900"))))
        assertEquals(listOf("koNATA", "MANBEARPIG"), updated.enemies.map { it.name })
    }

    @Test fun actionLogHandlesPlainTextMarkupEntitiesAndBitmapGlyphsLikeTheBattlePage() {
        val page = BattlePageParser.parseBattle(activeFixture("ring-of-blood"))
        val messages = listOf("  You\t hit   for\u00a0100.\n", "Lost &amp; found", "One<br>two",
            "<span class='c3a'></span><span class='c3b'></span>", "Plain \u200Btext.")
        val batch = org.json.JSONArray().apply { messages.forEach { put(JSONObject().put("t", it)) } }
        val updated = applyTurn(page, JSONObject().put("textlog", batch))
        assertEquals(listOf("Plain text.", "Ab", "One two", "Lost & found", "You hit for 100."),
            updated.log.take(messages.size))
    }

    @Test fun actionResponseParsesFromOneBattleDocumentWithoutGenericPagePipeline() {
        val page = BattlePageParser.parseBattle(activeFixture("ring-of-blood"))
        val updatedVitals = Jsoup.parse(activeFixture("encounter")).selectFirst("#pane_vitals")!!.html()
        val updated = BattlePageParser.parseActionResponse(
            page,
            JSONObject().put("pane_vitals", updatedVitals),
            HvWorld.Persistent,
            HvRoute.Battle.url(HvWorld.Persistent, HvSite.Main),
        )

        assertEquals(listOf("22412", "5005", "2168", "0"), requireNotNull(updated).playerVitals.map { it.value })
        assertFalse(BattlePageParser.hasActionUpdate(JSONObject()))
    }

    @Test fun sceneSurvivesLogEvictionAndCanBeRecognizedFromAnAjaxRound() {
        val ring = BattlePageParser.parseBattle(activeFixture("ring-of-blood"))
        assertEquals(BattleScene.Colosseum, ring.scene)
        val log = org.json.JSONArray().apply { repeat(101) { put(JSONObject().put("t", "An ordinary turn")) } }
        val next = applyTurn(ring, JSONObject().put("textlog", log))
        assertFalse(next.log.any { it.startsWith("Initializing") }); assertEquals(ring.scene, next.scene)
        assertEquals(1 to 1, next.round.current to next.round.total)
        val init = org.json.JSONArray().put(JSONObject().put("t", "Initializing Item World (Round 2 / 5) ..."))
        val itemWorld = applyTurn(next.copy(scene = null), JSONObject().put("textlog", init))
        assertEquals(BattleScene.Item, itemWorld.scene)
        assertEquals(2 to 5, itemWorld.round.current to itemWorld.round.total)
    }

    @Test fun singleRoundEncounterRequiresAnIdentifiableStart() {
        val page = BattlePageParser.parseBattle(activeFixture("encounter"))
        assertEquals(null to null, page.round.current to page.round.total)
        val init = org.json.JSONArray().put(JSONObject().put("t", "Initializing random encounter ..."))
        val encounter = applyTurn(page, JSONObject().put("textlog", init))
        assertEquals(1 to 1, encounter.round.current to encounter.round.total)
    }

    @Test fun consecutivePaneUpdatesMatchFullPageMergeAndReuseUnchangedLists() {
        var html = activeFixture("ring-of-blood")
        var current = BattlePageParser.parseBattle(html)
        val other = Jsoup.parse(activeFixture("encounter"))
        val panes = JSONObject()
        for (id in listOf("pane_vitals", "pane_effects", "pane_action", "pane_monster", "pane_quickbar",
                "table_magic", "table_skills", "pane_item")) {
            panes.put(id, other.getElementById(id)!!.html())
        }
        for (turn in listOf(panes, JSONObject().put("exp", 311).put("textlog", org.json.JSONArray()
                .put(JSONObject().put("t", "First")).put(JSONObject().put("t", "<b>Second</b>"))),
                JSONObject().put("pane_completion", "").put("pane_monster", ""), JSONObject().put("exp", 1))) {
            val next = applyTurn(current, turn)
            html = BattlePageParser.mergeActionResponse(html, turn)
            assertEquals(BattlePageParser.parseBattle(html).copy(encounterKey = next.encounterKey, turnKey = next.turnKey), next)
            if (!turn.has("table_magic")) org.junit.Assert.assertSame(current.spells, next.spells)
            current = next
        }
    }

    @Test fun suppliedUtilitarianVitalsReadBothHealthIdsAndUpdateFromTheResponsePane() {
        val active = Jsoup.parse(activeFixture("ring-of-blood"))
        active.selectFirst("#dvrhd")!!.attr("id", "dvrhb")
        val before = BattlePageParser.parseBattle(active.outerHtml())
        assertEquals(listOf("25080", "5576", "2168", "0"), before.playerVitals.map { it.value })
        assertEquals(listOf(1f, 1f, 1f), before.playerVitals.take(3).map { it.fraction })

        val updatedVitals = Jsoup.parse(activeFixture("encounter")).selectFirst("#pane_vitals")!!.html()
        val updated = applyTurn(before, JSONObject().put("pane_vitals", updatedVitals))
        assertEquals(listOf("22412", "5005", "2168", "0"), updated.playerVitals.map { it.value })
        assertEquals(370f / 414f, updated.playerVitals[0].fraction)
        assertEquals(372f / 414f, updated.playerVitals[1].fraction)

        val defeat = requireNotNull(javaClass.getResource("/battle-completion/item-world-defeat.html")).readText()
        val defeatVitals = Jsoup.parse(defeat).selectFirst("#pane_vitals")!!.html()
        val defeated = applyTurn(updated, JSONObject().put("pane_vitals", defeatVitals))
        assertTrue(defeated.playerVitals.isEmpty())
    }

    @Test fun standardVitalIdsUseTheirOwnBarWidthsAndAcceptHealthReadoutChanges() {
        // Standard selector/width variation is taken from the supplied hvb.css
        // (lines 23-43), not presented as a captured Standard battle response.
        val standard = Jsoup.parse(activeFixture("ring-of-blood"))
        standard.select("#dvbc, #dvrc").remove()
        listOf("dvbh", "dvbm", "dvbs", "dvrhd", "dvrm", "dvrs").forEach { id ->
            standard.selectFirst("#$id")!!.attr("id", id.drop(1))
        }
        standard.selectFirst("#vbh img")!!.attr("style", "width:496px")
        standard.selectFirst("#vbm img")!!.attr("style", "width:207px")
        standard.selectFirst("#vbs img")!!.attr("style", "width:207px")
        val before = BattlePageParser.parseBattle(standard.outerHtml())
        assertEquals(listOf("25080", "5576", "2168"), before.playerVitals.map { it.value })
        assertEquals(listOf(1f, 1f, 1f), before.playerVitals.map { it.fraction })

        standard.selectFirst("#vrhd")!!.attr("id", "vrhb").text("12540")
        standard.selectFirst("#vbh img")!!.attr("style", "width:248px")
        standard.selectFirst("#vrm")!!.text("2788")
        standard.selectFirst("#vbm img")!!.attr("style", "width:103.5px")
        val updated = applyTurn(before, JSONObject().put("pane_vitals", standard.selectFirst("#pane_vitals")!!.html()))
        assertEquals(listOf("12540", "2788", "2168"), updated.playerVitals.map { it.value })
        assertEquals(listOf(0.5f, 0.5f, 1f), updated.playerVitals.map { it.fraction })
    }

    @Test fun capturedPresetVitalsReadTheThreeValuesAndDoNotInventMissingOvercharge() {
        val capturedMarkup = """
            <div id="battle_main">
              <div id="pane_vitals" class="nosel">
                <div id="vbh"><div><img src="bar_dgreen.png" style="width:496px"></div></div>
                <div id="vbm"><div><img src="bar_blue.png" style="width:184px"></div></div>
                <div id="vbs"><div><img src="bar_red.png" style="width:207px"></div></div>
                <div id="vrhd">25095</div><div id="vrm">4963</div><div id="vrs">2168</div>
              </div>
              <script>var battle_token = "fixture";</script>
            </div>
        """.trimIndent()

        val vitals = BattlePageParser.parseBattle(capturedMarkup).playerVitals
        assertEquals(listOf("25095", "4963", "2168"), vitals.map { it.value })
        assertEquals(listOf(1f, 184f / 207f, 1f), vitals.map { it.fraction })
        assertFalse(vitals.any { it.name == "Overcharge" })
    }

    @Test fun standardOverchargeIsReadFromThePresetDotIndicatorWhenPresent() {
        val standard = Jsoup.parse(activeFixture("ring-of-blood"))
        standard.select("#dvbc, #dvrc").remove()
        listOf("dvbh", "dvbm", "dvbs", "dvrhd", "dvrm", "dvrs").forEach { id ->
            standard.selectFirst("#$id")!!.attr("id", id.drop(1))
        }
        standard.selectFirst("#pane_vitals")!!.append(
            "<div id=\"vcp\"><div><div></div><div></div><div id=\"vcr\"></div></div></div>",
        )

        val overcharge = BattlePageParser.parseBattle(standard.outerHtml()).playerVitals.last()
        assertEquals("Overcharge", overcharge.name)
        assertEquals("2.5", overcharge.value)
        assertEquals(0.25f, overcharge.fraction)
    }

    @Test fun suppliedRingOfBloodIncludesEffectsOverchargeAndDisabledSkills() {
        val page = BattlePageParser.parseBattle(activeFixture("ring-of-blood"))
        assertEquals("fixture-battle-token", page.token)
        assertEquals(4, page.playerVitals.size)
        assertEquals("Overcharge", page.playerVitals.last().name)
        assertEquals("0", page.playerVitals.last().value)
        assertEquals(5, page.playerEffects.size)
        assertEquals("autocast", page.playerEffects.first().duration)
        assertEquals(5, page.skills.size)
        assertEquals(2, page.skills.count { it.enabled })
        assertFalse(page.skills.single { it.name == "FUS RO DAH" }.enabled)
        assertEquals(4, page.skills.single { it.name == "FUS RO DAH" }.chargeCost)
        assertEquals("sfus", page.skills.single { it.name == "FUS RO DAH" }.iconKey)
        assertEquals(10, page.skills.single { it.name == "FUS RO DAH" }.cooldown)
        assertEquals(6, page.controls.size)
        assertTrue(page.controls.all { it.enabled })
        assertTrue(page.enemies.all { it.targetable })
        assertTrue(page.enemies.all { it.magicFraction != null && it.spiritFraction != null })
        assertFalse(page.canContinue)
    }

    /** Reads server border colors independently of target names, actions or nested backgrounds.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun enemyBordersFollowTheCurrentMonsterPane() {
        val document = Jsoup.parse(activeFixture("ring-of-blood"))
        val initial = BattlePageParser.parseBattle(document)
        assertEquals(listOf(0xBD1F05, 0xBD7400), initial.enemies.map { it.borderRgb })
        val pane = requireNotNull(document.getElementById("pane_monster"))
        requireNotNull(pane.getElementById("mkey_1")).attr("style", "opacity:1; border-COLOR : #a60091 ; display:block")
        requireNotNull(pane.getElementById("mkey_2")).removeAttr("style")
        val updated = applyTurn(initial, JSONObject().put("pane_monster", pane.html()))
        val refreshed = BattlePageParser.parseBattle(document.outerHtml())
        assertEquals(listOf(0xA60091, null), updated.enemies.map { it.borderRgb })
        assertEquals(refreshed.enemies, updated.enemies)
        assertTrue(updated.enemies.all { it.targetable })
        assertSame(updated.enemies, applyTurn(updated, JSONObject().put("exp", 12)).enemies)
        requireNotNull(pane.getElementById("mkey_1")).attr("style", "--border-color:#A60091; border-color:#BD1F0500")
        assertTrue(applyTurn(updated, JSONObject().put("pane_monster", pane.html())).enemies.all { it.borderRgb == null })
    }

    /** Checks the last surviving monster after both a turn update and a full refresh.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun tenthEnemyRemainsPlayableAfterTurnAndRefresh() {
        val document = Jsoup.parse(activeFixture("encounter"))
        val initial = BattlePageParser.parseBattle(document)
        val pane = requireNotNull(document.getElementById("pane_monster"))
        pane.select("[id^=mkey_]:not(#mkey_0)").removeAttr("onclick")
        val updated = applyTurn(initial, JSONObject().put("pane_monster", pane.html()))
        val refreshed = BattlePageParser.parseBattle(document.outerHtml())
        val attack = BattleProgram("attack", "Attack", listOf(RuleBlock()))
        for (page in listOf(updated, refreshed)) {
            assertFalse(page.isComplete)
            assertEquals(listOf(10), page.enemies.filter { it.targetable }.map { it.target })
            assertEquals(RuleTurn.Submit(BattleAction("attack", 10)), attack.next(page))
        }
        assertEquals((1..10).toList(), initial.enemies.filter { it.targetable }.map { it.target })
    }

    /** Checks that the zero shortcut cannot activate an unavailable or mismatched target.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun tenthEnemyRequiresAnEnabledMatchingHandler() {
        val document = Jsoup.parse(activeFixture("encounter"))
        val tenth = requireNotNull(document.getElementById("mkey_0"))
        tenth.attr("aria-disabled", "true")
        assertFalse(BattlePageParser.parseBattle(document).enemies.last().targetable)
        tenth.removeAttr("aria-disabled")
        for (handler in listOf("", "battle.commit_target(0)", "battle.commit_target(1)")) {
            tenth.attr("onclick", handler)
            val enemy = BattlePageParser.parseBattle(document).enemies.last()
            assertEquals(10, enemy.target)
            assertFalse(enemy.targetable)
        }
    }

    @Test fun suppliedEncounterRetainsUnavailableCureAndUsedPotion() {
        val page = BattlePageParser.parseBattle(activeFixture("encounter"))
        assertEquals(10, page.enemies.size)
        assertEquals(16, page.quickActions.size)
        assertEquals("0530", page.quickActions.single { it.name == "Cure" }.iconKey)
        assertEquals("0130", page.spells.single { it.name == "Fiery Blast" }.iconKey)
        assertTrue(page.items.all { it.iconKey == null })
        assertFalse(page.quickActions.single { it.name == "Cure" }.enabled)
        assertFalse(page.spells.single { it.name == "Cure" }.enabled)
        assertEquals(64, page.spells.single { it.name == "Cure" }.manaCost)
        assertEquals(25, page.items.size)
        assertFalse(page.items.single { it.name == "Health Potion" }.enabled)
        assertTrue(page.items.single { it.name == "Mana Potion" }.enabled)
        assertTrue(page.enemies.first().effects.any { it.name == "Freezing Limbs" && it.duration == "3" })
        assertEquals("regen", page.playerEffects.first { it.name == "Regen" }.iconKey)
        assertEquals("coldslow", page.enemies.first().effects.first { it.name == "Freezing Limbs" }.iconKey)
        assertTrue(page.spells.any { it.group == "Damage" })
        assertTrue(page.items.any { it.group == "Scrolls" })
    }

    /** 验证快捷栏优先使用合法的图片文件名，动作提示与道具互不干扰。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun battleIconNamesFollowQuickbarImagesAndIgnoreInvalidKeys() {
        val doc = Jsoup.parse(activeFixture("encounter"))
        val quickbar = requireNotNull(doc.selectFirst("#quickbar"))
        val images = quickbar.select("img.btqi")
        images[0].attr("src", "https://example.invalid/y/a/New-Cure_2.png?v=2#cache")
        images[1].attr("src", "/y/a/bad%20key.png")
        images[2].attr("src", "/y/a/incorrect.jpg")
        requireNotNull(doc.selectFirst("#pane_item [id^=ikey_]"))
            .append("<img class='btqi' src='/y/a/item.png'>")
        requireNotNull(doc.selectFirst(".btm6 img[onmouseover]")).attr("src", "/y/e/bad.name.png")
        val page = BattlePageParser.parseBattle(doc)
        assertEquals("New-Cure_2", page.quickActions[0].iconKey)
        assertEquals("0530", page.quickActions[1].iconKey)
        assertEquals("1030", page.quickActions[2].iconKey)
        assertTrue(page.items.all { it.iconKey == null })
        assertEquals(null, page.enemies.first().effects.first().iconKey)
        images[0].attr("src", "/y/a/new_icon.png#v2")
        val refreshed = applyTurn(page, JSONObject().put("pane_quickbar", quickbar.outerHtml()))
        assertEquals("new_icon", refreshed.quickActions.first().iconKey)
    }

    @Test fun cooldownCountsOnlyObservedTurnsAndZeroTurnItemsKeepTheCount() {
        val doc = Jsoup.parse(activeFixture("encounter"))
        doc.selectFirst("#textlog tbody")!!.html("""
            <tr><td>You use Health Potion.</td></tr><tr><td class="tls"><hr></td></tr>
            <tr><td>You cast Cure.</td></tr>
        """.trimIndent())
        val page = BattlePageParser.parseBattle(doc)
        assertFalse(page.spells.first { it.name == "Cure" }.enabled)
        assertEquals(2, page.remainingCooldowns["Cure"])
        fun log(text: String) = JSONObject().put("textlog", org.json.JSONArray().put(JSONObject().put("t", text)))
        val next = applyTurn(page, log("You hit Target for 10 damage."))
        assertEquals(1, next.remainingCooldowns["Cure"])
        assertTrue(applyTurn(next, log("Cooldown expired for Cure")).remainingCooldowns.isEmpty())
        assertTrue(applyTurn(next, log("Initializing Item World (Round 2 / 5) ...")).remainingCooldowns.isEmpty())
        assertTrue(BattlePageParser.parseBattle(activeFixture("encounter")).remainingCooldowns.isEmpty())
    }

    /** 模拟第一轮先施法、使用药水，再用技能结束本轮的服务器回复。
     * 无入参。返回 BattlePage，包含下一轮按钮。Callers: fullRoundKeepsCooldownsUntilActionsOrExpiry、fullRoundDoesNotCountOldAttacksTwice、ajaxRoundDistinguishesContinuationFromNewBattle。
     */
    private fun completedCooldownRound(): BattlePage {
        val page = BattlePageParser.parseBattle(battleHtml).copy(
            scene = BattleScene.Item, round = BattleRoundFacts(current = 1, total = 5, sawStart = true),
            skills = listOf(BattleActionOption("1", "Shield Bash", "magic", 1, true, cooldown = 4)),
            spells = listOf(BattleActionOption("111", "Fire", "magic", 111, true, cooldown = 3)),
            items = listOf(BattleActionOption("ikey_1", "Health Potion", "items", 1, false)),
        )
        val spell = applyTurn(page, cooldownLog("You cast Fire."))
        val potion = applyTurn(spell, cooldownLog("You use Health Potion."))
        val end = applyTurn(potion, cooldownLog("You use Shield Bash.", "You are Victorious!")
            .put("pane_completion", """<div id="btcp" onclick="battle.battle_continue()">Continue</div>"""))
        assertTrue(end.continuation?.isNextRound == true)
        assertEquals(mapOf("Fire" to 2, "Health Potion" to 39, "Shield Bash" to 4), end.remainingCooldowns)
        return end
    }

    /** 将 [messages]（vararg String，按执行顺序）包装成 JSONObject 回合回复。
     * Callers: completedCooldownRound、fullRoundKeepsCooldownsUntilActionsOrExpiry、ajaxRoundDistinguishesContinuationFromNewBattle。
     */
    private fun cooldownLog(vararg messages: String) = JSONObject().put("textlog",
        org.json.JSONArray().apply { messages.forEach { put(JSONObject().put("t", it)) } })

    /** 验证整页换轮、零回合物品、明确到期及连续换轮。无入参，返回 Unit。Callers: JUnit 4。 */
    @Test fun fullRoundKeepsCooldownsUntilActionsOrExpiry() {
        val end = completedCooldownRound()
        val html = battleHtml.replace("Battle begins.", "Initializing Item World (Round 2 / 5) ...")
            .replace("id=\"111\"", "id=\"111\" disabled")
        val next = BattlePageParser.parseBattle(html).afterRoundContinuation(end)
        assertEquals(end.remainingCooldowns, next.remainingCooldowns)
        val free = applyTurn(next, cooldownLog("You use Mana Gem."))
        assertEquals(end.remainingCooldowns, free.remainingCooldowns)
        val attack = applyTurn(free, cooldownLog("You hit Target for 10 damage."))
        assertEquals(mapOf("Fire" to 1, "Health Potion" to 38, "Shield Bash" to 3), attack.remainingCooldowns)
        val victory = applyTurn(attack, cooldownLog("You hit Target for 8 damage.", "You are Victorious!")
            .put("pane_completion", """<div id="btcp" onclick="battle.battle_continue()">Continue</div>"""))
        val third = BattlePageParser.parseBattle(html.replace("Round 2", "Round 3")
            .replace("<tbody>", "<tbody><tr><td>Cooldown expired for Shield Bash.</td></tr>"))
        assertEquals(mapOf("Health Potion" to 37), third.afterRoundContinuation(victory).remainingCooldowns)
        val ready = BattlePageParser.parseBattle(html.replace(" disabled", ""))
        assertEquals(end.remainingCooldowns - "Fire", ready.afterRoundContinuation(end).remainingCooldowns)
        assertTrue(ready.afterRoundContinuation(end.copy(scene = BattleScene.Arena)).remainingCooldowns.isEmpty())
    }

    /** 页面保留上一轮日志时，只计算当前轮次的实际行动。无入参，返回 Unit。Callers: JUnit 4。 */
    @Test fun fullRoundDoesNotCountOldAttacksTwice() {
        val end = completedCooldownRound()
        val document = Jsoup.parse(battleHtml)
        requireNotNull(document.getElementById("111")).attr("disabled", "disabled")
        requireNotNull(document.selectFirst("#textlog tbody")).html("""
            <tr><td>You hit Target for 3 damage.</td></tr><tr><td class="tls"><hr></td></tr>
            <tr><td>Initializing Item World (Round 2 / 5) ...</td></tr><tr><td class="tls"><hr></td></tr>
            <tr><td>You hit Target for 9 damage.</td></tr>
        """.trimIndent())
        val updated = BattlePageParser.parseBattle(document).afterRoundContinuation(end)
        assertEquals(mapOf("Fire" to 1, "Health Potion" to 38, "Shield Bash" to 3), updated.remainingCooldowns)
        assertEquals(3, updated.logTurns.size)
    }

    /** 验证同场增量换轮与独立战斗的冷却隔离。无入参，返回 Unit。Callers: JUnit 4。 */
    @Test fun ajaxRoundDistinguishesContinuationFromNewBattle() {
        val end = completedCooldownRound()
        val disabled = end.copy(skills = end.skills.map { it.copy(enabled = false) },
            spells = end.spells.map { it.copy(enabled = false) }, items = end.items.map { it.copy(enabled = false) })
        val next = applyTurn(disabled, cooldownLog("Initializing Item World (Round 2 / 5) ...", "Spawned Monster A: MID=21 (A) LV=1 HP=20"))
        assertSame(end.encounterKey, next.encounterKey)
        assertEquals(end.remainingCooldowns, next.remainingCooldowns)
        val expired = applyTurn(next, cooldownLog("Cooldown expired for Fire."))
        assertEquals(end.remainingCooldowns - "Fire", expired.remainingCooldowns)
        for (init in listOf("Item World (Round 1 / 5)", "Item World (Round 3 / 5)", "arena challenge #2 (Round 2 / 5)")) {
            val fresh = applyTurn(disabled, cooldownLog("Initializing $init ..."))
            assertNotSame(end.encounterKey, fresh.encounterKey)
            assertTrue(fresh.remainingCooldowns.isEmpty())
        }
    }

    /** Verifies lookup priority, quickbar-only attacks and item cooldowns across successive turns.
     * No parameters. @return Unit. Callers: JUnit test runner.
     */
    @Test fun combatLookupsUseTheSubmittedPageAndPreserveGroupPriority() {
        val document = Jsoup.parse(battleHtml)
        requireNotNull(document.getElementById("mkey_1")).attr("onclick", "battle.commit_target(1)")
        val initial = BattlePageParser.parseBattle(document)
        val spell = initial.spells.single().copy(cooldown = 3)
        val shortcut = spell.copy(skill = 918, cooldown = 9)
        val item = spell.copy(name = "Health Potion", mode = "items", cooldown = null)
        val page = initial.copy(spells = listOf(spell), quickActions = listOf(shortcut), items = listOf(item))
        val target = page.enemies.single().target
        val reply = JSONObject().put("pane_quickbar", "").put("table_magic", "")
            .put("textlog", org.json.JSONArray().put(JSONObject().put("t", "You cast Fire.")))
        val next = requireNotNull(BattlePageParser.parseActionResponse(page, reply, HvWorld.Persistent,
            HvRoute.Battle.url(HvWorld.Persistent), BattleAction("magic", target, shortcut.skill)))
        assertEquals(target, next.lastTarget)
        assertEquals(3, next.remainingCooldowns["Fire"])
        assertTrue(next.quickActions.isEmpty() && next.spells.isEmpty())
        val potion = applyTurn(next, JSONObject().put("textlog",
            org.json.JSONArray().put(JSONObject().put("t", "You use Health Potion."))))
        assertEquals(40, potion.remainingCooldowns["Health Potion"])
    }

    @Test fun newMonsterEffectRetainsItsIconKeyAndExpiresWhenThePaneClears() {
        val page = BattlePageParser.parseBattle(activeFixture("encounter"))
        val monsters = Jsoup.parse(activeFixture("encounter")).selectFirst("#pane_monster")!!
        val icon = monsters.selectFirst(".btm6 img[onmouseover]")!!
        icon.attr("src", "/y/e/another_status.png?v=2")
        val updated = applyTurn(page, JSONObject().put("pane_monster", monsters.html()))
        val effect = updated.enemies.first().effects.first()
        assertEquals("another_status", effect.iconKey)
        monsters.select(".btm6").empty()
        assertTrue(applyTurn(updated, JSONObject().put("pane_monster", monsters.html())).enemies.all { it.effects.isEmpty() })
        assertEquals(page.playerEffects, updated.playerEffects)
    }

    @Test fun battleItemMetadataSurvivesPaneRefreshWhenScriptsAreRetained() {
        val script = """var dynjs_itemc={"11191":{"n":"Health Draught","q":"Provides <b>restoration</b>."}};"""
        val page = BattlePageParser.parseBattle(activeFixture("ring-of-blood"), listOf(script))
        assertEquals("Provides restoration.", page.items.single { it.name == "Health Draught" }.description)
        val pane = Jsoup.parse(activeFixture("ring-of-blood")).selectFirst("#pane_item")!!.html()
        val next = applyTurn(page, JSONObject().put("pane_item", pane))
        assertEquals(page.items.single { it.name == "Health Draught" }.description, next.items.single { it.name == "Health Draught" }.description)
        val enriched = next.copy(itemText = next.itemText +
            ("11191" to com.mitahv.mobile.model.BattleItemText("Health Draught", "New description")))
        assertEquals("New description", applyTurn(enriched, JSONObject().put("pane_item", pane))
            .items.single { it.name == "Health Draught" }.description)
    }

    /** Checks that only resource strips in direct monster slots supply measurements.
     * No parameters. @return Unit. Callers: JUnit test runner.
     */
    @Test fun nestedMonsterBarsKeepFirstMeasurementAndStayWithinTheirSlot() {
        val page = BattlePageParser.parseBattle(activeFixture("encounter"))
        val pane = """<div id=other><div id=mkey_7></div></div>
            <div id=mkey_2 onclick="battle.commit_target(2)">
              <img alt=health style="width:120px"><div><div class=btm3>First</div></div>
              <div class=chbd><span><img alt=" Health " style="width:30px"></span>
              <img alt=health style="width:80px"><img alt=magic><img alt=magic style="width:10px">
              <img alt=spirit style="width:0px"></div></div>
            <div id=mkey_3><div class=btm3>Second</div><img alt=health style="width:60px"></div>"""
        val enemies = applyTurn(page, JSONObject().put("pane_monster", pane)).enemies
        assertEquals(listOf(2, 3), enemies.map { it.target })
        assertEquals("First", enemies.first().name)
        assertEquals(.25f, enemies.first().healthFraction, 0f)
        assertEquals(null, enemies.first().magicFraction)
        assertEquals(0f, enemies.first().spiritFraction)
        assertFalse(enemies.last().healthMeasured)
    }

    @Test fun repeatedPanesReuseListsButStillAcknowledgeTurnsAndChangedMarkup() {
        val doc = Jsoup.parse(activeFixture("encounter"))
        val original = BattlePageParser.parseBattle(doc).copy(remainingCooldowns = mapOf("Cure" to 2))
        val monsterHtml = doc.getElementById("pane_monster")!!.html()
        val vitalsHtml = doc.getElementById("pane_vitals")!!.html()
        val message = "You hit Target for 10 damage."
        val response = JSONObject().put("pane_monster", monsterHtml).put("pane_vitals", vitalsHtml)
            .put("textlog", org.json.JSONArray().put(JSONObject().put("t", message)))
        val first = applyTurn(original, response)
        val second = applyTurn(first, response)
        assertSame(first.enemies, second.enemies)
        assertSame(first.playerVitals, second.playerVitals)
        assertNotSame(first.turnKey, second.turnKey)
        assertEquals(listOf(message, message), second.log.take(2))
        assertEquals(1, first.remainingCooldowns["Cure"])
        assertTrue(second.remainingCooldowns.isEmpty())

        val reset = second.copy(enemies = emptyList())
        assertEquals(first.enemies, applyTurn(reset, response).enemies)
        val renamedHtml = monsterHtml.replace(second.enemies.first().name, "Updated enemy")
        val changed = applyTurn(second, JSONObject().put("pane_monster", renamedHtml))
        assertEquals("Updated enemy", changed.enemies.first().name)
        assertEquals(first.enemies, applyTurn(changed, response).enemies)
        assertTrue(applyTurn(changed, JSONObject().put("pane_monster", "")).enemies.isEmpty())
        assertTrue(applyTurn(second, JSONObject().put("pane_completion", "")).isComplete)
    }

    @Test fun completionResponseStopsActionsButOnlyKnownControlEnablesContinue() {
        for (content in listOf("<img id='btcp' onclick='battle.battle_continue()' src='/y/battle/continue.png'>", "")) {
            val merged = BattlePageParser.mergeActionResponse(activeFixture("ring-of-blood"), JSONObject().put("pane_completion", content))
            val completed = BattlePageParser.parseBattle(merged)
            assertTrue(completed.isComplete)
            assertEquals(content.isNotBlank(), completed.canContinue)
            val refreshed = BattlePageParser.mergeActionResponse(merged, JSONObject())
            assertFalse(BattlePageParser.parseBattle(refreshed).canContinue)
            assertFalse(BattlePageParser.parseBattle(refreshed).isComplete)
        }
    }

    @Test fun logBatchMatchesOfficialPrependOrderAndServerDisabledTargetsStayDisabled() {
        val log = org.json.JSONArray().put(JSONObject().put("t", "First"))
            .put(JSONObject().put("t", "Second")).put(JSONObject().put("t", "Third"))
        val page = BattlePageParser.parseBattle(BattlePageParser.mergeActionResponse(activeFixture("ring-of-blood"), JSONObject().put("textlog", log)))
        assertEquals(listOf("Third", "Second", "First"), page.log.take(3))
        val doc = Jsoup.parse(activeFixture("ring-of-blood"))
        doc.selectFirst("#mkey_1")!!.removeAttr("onclick")
        doc.selectFirst("#ckey_focus")!!.removeAttr("onclick")
        val disabled = BattlePageParser.parseBattle(doc.outerHtml())
        assertFalse(disabled.enemies.first().targetable)
        assertFalse(disabled.controls.single { it.mode == "focus" }.enabled)
    }

    @Test
    fun parsesLiveBattleStateAndActionTypes() {
        val page = BattlePageParser.parseBattle(battleHtml)

        assertEquals("runtime-token", page.token)
        assertEquals("12000", page.playerVitals.first().value)
        assertEquals(0.5f, page.playerVitals.first().fraction)
        assertEquals("Target", page.enemies.single().name)
        assertEquals(0.5f, page.enemies.single().healthFraction)
        assertEquals("Cure", page.quickActions.single().name)
        assertFalse(page.quickActions.single().targetsEnemy)
        assertEquals("Fire", page.spells.single().name)
        assertTrue(page.spells.single().targetsEnemy)
    }

    @Test
    fun mergesBattleResponsePanesAndLog() {
        val update = JSONObject()
            .put("pane_monster", "<div id='mkey_1'><div class='btm2'>99</div><div class='btm3'>Target</div><div class='chbd'><img alt='health' style='width:24px'></div></div>")
            .put("textlog", org.json.JSONArray().put(JSONObject().put("t", "You strike the target.").put("c", "l")))
            .put("exp", 123.0)
        val html = BattlePageParser.mergeActionResponse(battleHtml, update)
        val page = BattlePageParser.parseBattle(html)

        assertEquals(0.2f, page.enemies.single().healthFraction)
        assertEquals("You strike the target.", page.log.first())
        assertEquals(123f, page.experienceBarWidth)
        assertTrue(page.completion.isEmpty())
    }

    @Test
    fun parsesChallengeTokenAndStartControl() {
        val page = BattlePageParser.parseArena(
            """
            <table id="arena_list"><tbody>
              <tr><th>Challenge</th><th>Highest Clear</th></tr>
              <tr><td>Sample Trial</td><td>PFUDOR</td><td>Lv. 20</td><td>5</td><td>X1.0</td>
                <td>1</td><td>100 C</td><td><img onclick="init_battle(205,1)"></td></tr>
            </tbody></table>
            <form id="initform"><input name="postoken" value="fresh-post-token"></form>
            """.trimIndent(),
        )

        assertEquals("fresh-post-token", page.postToken)
        assertEquals(205, page.challenges.single().id)
        assertTrue(page.challenges.single().available)
        assertEquals("1", page.challenges.single().entryCost)
    }

    @Test
    fun readsBitmapArenaChallengeFromLowLevelAccount() {
        val page = BattlePageParser.parseArena(fixture("ar-low-level"))
        val challenge = page.challenges.single()

        assertEquals("First Blood", challenge.name)
        assertEquals("-", challenge.highestClear)
        assertEquals("Lv. 1", challenge.minimumLevel)
        assertEquals("2", challenge.rounds)
        assertEquals("X1.0", challenge.experienceMultiplier)
        assertEquals("100 C", challenge.clearBonus)
        assertEquals(1, challenge.id)
        assertTrue(challenge.available)
        assertTrue(page.emptyMessage.isEmpty())
    }

    @Test
    fun fullWidthEmptyRowIsMessageRatherThanChallenge() {
        val page = BattlePageParser.parseArena(fixture("rb-low-level"))

        assertTrue(page.challenges.isEmpty())
        assertEquals("There are no challenges available at your level. Check back later!", page.emptyMessage)
    }

    @Test
    fun disabledStartControlAndCooldownDoNotCreateStartActions() {
        listOf("disabled", "aria-disabled", "image").forEach { state ->
            val document = Jsoup.parse(fixture("ar-low-level"))
            val control = document.selectFirst("#arena_list img[onclick]")!!
            when (state) {
                "disabled" -> control.attr("disabled", "disabled")
                "aria-disabled" -> control.attr("aria-disabled", "true")
                "image" -> control.attr("src", "/y/arena/startchallenge_d.png")
            }
            assertFalse(state, BattlePageParser.parseArena(document.outerHtml()).challenges.single().available)
        }
        val cooldownPage = BattlePageParser.parseArena(fixture("rb"))
        val cooldown = cooldownPage.challenges.single { it.name == "Flying Spaghetti Monster" }
        assertEquals("Cooldown: 4H 25M", cooldown.availabilityInfo)
        assertEquals("", cooldown.entryCost)
        assertFalse(cooldown.available)
    }

    @Test
    fun unnamedAndMergedNameRowsCannotBecomeChallenges() {
        val document = Jsoup.parse(fixture("ar-low-level"))
        document.selectFirst("#arena_list td")!!.empty()
        assertTrue(BattlePageParser.parseArena(document.outerHtml()).challenges.isEmpty())
        document.selectFirst("#arena_list td")!!.text("No challenges").attr("colspan", "8")
        assertTrue(BattlePageParser.parseArena(document.outerHtml()).challenges.isEmpty())
    }

    private fun applyTurn(page: com.mitahv.mobile.model.BattlePage, response: JSONObject) = requireNotNull(
        BattlePageParser.parseActionResponse(page, response, HvWorld.Persistent, HvRoute.Battle.url(HvWorld.Persistent)),
    )

    private fun fixture(name: String) = requireNotNull(javaClass.getResource("/battle-modes/$name.html")).readText()
    private fun activeFixture(name: String) = requireNotNull(javaClass.getResource("/battle-active/$name.html")).readText()

    private companion object {
        val battleHtml = """
            <div id="battle_main">
              <div id="pane_completion"></div><div id="pane_effects"></div>
              <div id="pane_action"></div>
              <div id="pane_vitals">
                <div id="dvbh"><img style="width:207px"></div>
                <div id="dvbm"><img style="width:414px"></div>
                <div id="dvbs"><img style="width:100px"></div>
                <div id="dvrhd">12000</div><div id="dvrm">5000</div><div id="dvrs">1000</div>
              </div>
              <div id="pane_quickbar"><div id="quickbar">
                <div id="qb1" onclick="battle.lock_action(this,1,'magic',311); battle.set_friendly_skill(311); battle.touch_and_go()" onmouseover="battle.set_infopane_spell('Cure', 'Restores health.')"></div>
              </div></div>
              <div id="pane_skill"><table id="table_skills"><div id="1001" class="btsd" onclick="battle.lock_action(this,1,'magic',1001); battle.set_friendly_skill(1001); battle.touch_and_go()"><span>Flee</span></div></table></div>
              <div id="pane_magic"><table id="table_magic"><div id="111" class="btsd" onclick="battle.lock_action(this,1,'magic',111); battle.set_hostile_skill(111)" onmouseover="battle.set_infopane_spell('Fire', 'Hits one enemy.')"><span>Fire</span></div></table></div>
              <div id="pane_item"></div>
              <div id="pane_monster"><div id="mkey_1"><div class="btm2">493</div><div class="btm3">Target</div><div class="chbd"><img alt="health" style="width:60px"></div></div></div>
              <div id="pane_log"><table id="textlog"><tbody><tr><td>Battle begins.</td></tr></tbody></table></div>
              <img id="expbar" style="width:64px">
              <script>var battle_token = "runtime-token";</script>
            </div>
        """.trimIndent()
    }
}
