package com.mitahv.mobile.data

import com.google.gson.Gson
import com.mitahv.mobile.model.BattlePage
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BattleJournalTest {
    private val world = HvWorld.Persistent
    private val url = HvRoute.Battle.url(world)

    /** 验证日志可跨页面重建保留全部回合，重复响应不重复写入，关闭开关和删除可独立生效。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun savedLogBeyondServerWindow() = kotlinx.coroutines.runBlocking {
        val root = java.nio.file.Files.createTempDirectory("battle-log-test").toFile()
        var enabled = false
        val store = BattleLogStore(root) { enabled }
        var progress = BattleProgress()
        var page = fixture("flee").copy(isComplete = false, log = emptyList())
        progress.accept(page, true, 0, store::append)
        val id = requireNotNull(progress.report).id
        assertTrue(store.read(id).isEmpty())
        assertFalse(store.hasLog(id))
        enabled = true
        val expected = mutableListOf<String>()
        repeat(115) { turn ->
            val line = "Fire dropped [${turn + 1}x Crystal of Vigor]"
            expected += line
            page = action(page, line)
            progress.accept(page, false, turn.toLong(), store::append)
            progress.accept(page, false, turn.toLong(), store::append)
            if (turn == 50) progress = Gson().fromJson(Gson().toJson(progress), BattleProgress::class.java)
        }
        val refresh = page.copy(turnKey = Any())
        refresh.logTurns = listOf(page.log.asReversed())
        progress.accept(refresh, true, 150, store::append)
        assertEquals(expected.asReversed(), store.read(id))
        enabled = false
        store.append(id, listOf("not saved"))
        assertEquals(expected.asReversed(), store.read(id))
        assertTrue(store.hasLog(id))
        val stream = java.io.ByteArrayOutputStream()
        com.mitahv.mobile.writeBattleLog(stream, store.read(id)) { "日志：$it" }
        assertEquals(expected.map { "日志：$it" }, stream.toString("UTF-8").reader().readLines())
        store.delete(id)
        assertFalse(store.hasLog(id))
        assertTrue(store.read(id).isEmpty())
        assertTrue(root.delete())
    }

    /** Loads a real Item World response.
     * @param name String fixture suffix. @return BattlePage parsed from the sample.
     * Callers: realCompletion, multiRound, truncatedHistory.
     */
    private fun fixture(name: String) = BattlePageParser.parseBattle(
        requireNotNull(javaClass.getResource("/battle-completion/item-world-$name.html")).readText())

    /** Simulates a confirmed JSON response.
     * @param before BattlePage before the action. @param lines Array<String> chronological log entries.
     * @param final Boolean adding the result pane. @return BattlePage of the next turn.
     * Callers: multiRound, truncatedHistory, carriedLogDoesNotRepeatRoundIncome.
     */
    private fun action(before: BattlePage, vararg lines: String, final: Boolean = false): BattlePage {
        val json = JSONObject().put("textlog", JSONArray(lines.map { JSONObject().put("t", it) }))
        if (final) json.put("pane_completion", "<div id=btcp><div>You are victorious!</div></div>")
        return requireNotNull(BattlePageParser.parseActionResponse(before, json, world, url))
    }

    /** Checks all official final outcomes and the single count of the last reward.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun realCompletion() {
        for ((name, outcome) in mapOf("victory" to BattleOutcome.Victory, "defeat" to BattleOutcome.Defeat, "flee" to BattleOutcome.Escape)) {
            val page = fixture(name)
            val progress = BattleProgress()
            val result = requireNotNull(progress.accept(page, true, 100L))
            assertTrue(result.partial)
            assertEquals(outcome, result.outcome)
            assertNull(progress.accept(page.copy(turnKey = Any()), true, 200L))
            if (name == "victory") {
                assertEquals(4857591L, result.totals.experience)
                assertEquals(31L, result.totals.credits)
                assertEquals(1L, result.totals.loot["Lesser Featherweight Charm"])
                assertTrue(result.totals.magical >= 136209)
                assertTrue(result.totals.crits > 0)
            }
        }
    }

    /** 验证单轮遭遇战收到刷新按钮时结算一次，保留最后一击和奖励。
     * 无入参。@return Unit。Callers: JUnit 4。
     */
    @Test fun encounterReloadFinishesOnce() {
        val start = BattlePageParser.parseBattle("""<script>var battle_token='test'</script><div id=battle_main>
            <table id=textlog><tr><td>Initializing random encounter ...</td></tr></table></div>""")
        val progress = BattleProgress()
        assertNull(progress.accept(start, true, 10L))
        val json = JSONObject().put("pane_completion",
            """<div id=btcp onclick="battle.battle_continue()"><div>You are victorious!</div></div>""")
            .put("textlog", JSONArray().put(JSONObject().put("t", "You hit Foe for 123 Crushing damage."))
                .put(JSONObject().put("t", "Foe has been defeated."))
                .put(JSONObject().put("t", "You gain 456 EXP!")))
        val end = requireNotNull(BattlePageParser.parseActionResponse(start, json, world, url))
        assertTrue(end.isFinalResult)
        assertNull(end.continuation)
        val report = requireNotNull(progress.accept(end, false, 20L))
        assertEquals(BattleScene.Encounter, report.scene)
        assertEquals(BattleOutcome.Victory, report.outcome)
        assertEquals(123L, report.totals.dealt)
        assertEquals(1L, report.totals.kills)
        assertEquals(456L, report.totals.experience)
        assertNull(progress.accept(end.copy(turnKey = Any()), true, 30L))
    }

    /** 验证整页结算可由入口补全遭遇战场景，并保留服务器指定的返回地址。
     * 无入参。@return Unit。Callers: JUnit 4。
     */
    @Test fun encounterCompletionUsesConfirmedScene() {
        val html = """<script>var battle_token='test'</script><div id=battle_main><div id=pane_completion>
            <div id=btcp onclick="battle.battle_continue()">You have been defeated!</div></div></div>"""
        val page = BattlePageParser.parseBattle(html)
        assertFalse(page.isFinalResult)
        val encounter = page.copy(scene = BattleScene.Encounter)
        assertTrue(encounter.isFinalResult)
        assertNull(encounter.continuation)
        assertEquals(BattleOutcome.Defeat, BattleProgress().accept(encounter, true, 10L)?.outcome)
        val returned = BattlePageParser.parseBattle(html.replace("battle.battle_continue()", "document.location='?s=Battle&ss=ar'"))
            .copy(scene = BattleScene.Encounter)
        assertEquals(HvRoute.Battle, returned.continuation?.destination)
        assertTrue(returned.isFinalResult)
    }

    /** Verifies that round changes, reloads and saved-state restoration retain a single encounter.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun multiRound() {
        val next = fixture("next-round")
        val progress = BattleProgress()
        assertNull(progress.accept(next, true, 10L))
        assertNull(progress.accept(fixture("next-round"), true, 20L))
        assertEquals(3643193L, progress.report!!.totals.experience)
        val start = BattlePageParser.parseBattle("""<script>var battle_token='test'</script><div id=battle_main>
            <table id=textlog><tr><td>Initializing Item World (Round 2 / 5) ...</td></tr></table></div>""")
        assertNull(progress.accept(start, true, 30L))
        val id = progress.report!!.id
        val gson = Gson()
        val restored = gson.fromJson(gson.toJson(progress), BattleProgress::class.java)
        val result = requireNotNull(restored.accept(action(start, "You cast Cure.", "You gain 4,857,591 EXP!", final = true), false, 40L))
        assertEquals(8500784L, result.totals.experience)
        assertEquals(80L, result.totals.credits)
        assertEquals(id, result.id)
        assertEquals(10L, result.started)
        assertEquals(40L, result.finished)
    }

    /** Checks identical confirmed turns, replayed requests and HTML overlapping the 100-line window.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun truncatedHistory() {
        var page = fixture("flee").copy(isComplete = false, log = emptyList())
        val progress = BattleProgress()
        progress.accept(page, true, 0)
        repeat(110) { n ->
            page = action(page, "You cast Gale.", "Foe was hit for 123 Wind damage")
            progress.accept(page, false, n.toLong())
            progress.accept(page, false, n.toLong())
        }
        assertEquals(100, page.log.size)
        val refresh = page.copy(turnKey = Any(), log = listOf("You use Health Potion.") + page.log.take(99))
        refresh.logTurns = listOf(listOf(refresh.log.last())) + page.log.take(98).asReversed().chunked(2) +
            listOf(listOf("You use Health Potion."))
        progress.accept(refresh, true, 200)
        val totals = requireNotNull(progress.report).totals
        assertEquals(110L, totals.turns)
        assertEquals(111L, totals.actionCount)
        assertEquals(110L * 123L, totals.magical)
        assertEquals(1L, totals.consumed["Health Potion"])
    }

    /** Reloads a second round containing the entire preceding round in the same log window.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun carriedLogDoesNotRepeatRoundIncome() {
        val progress = BattleProgress()
        val first = """<script>var battle_token='fixture'</script><div id=battle_main>
            <table id=textlog><tr><td>Initializing Item World (Round 1 / 2) ...</td></tr></table></div>"""
        val page = BattlePageParser.parseBattle(first)
        progress.accept(page, true, 10)
        val reward = "<tr><td>You gain 100 EXP!</td></tr><tr><td>You cast Gale.</td></tr><tr><td class=tls><hr></td></tr>"
        val middle = first.replace("<table id=textlog>", "<table id=textlog>$reward").replace("</table>",
            """</table><div id=pane_completion><div id=btcp onclick="battle.battle_continue()">Next</div></div>""")
        assertNull(progress.accept(BattlePageParser.parseBattle(middle), true, 20))
        val second = first.replace("<table id=textlog>", """<table id=textlog>
            <tr><td>Initializing Item World (Round 2 / 2) ...</td></tr><tr><td class=tls><hr></td></tr>$reward""")
        val next = BattlePageParser.parseBattle(second)
        assertNull(progress.accept(next, true, 30))
        val done = requireNotNull(progress.accept(action(next, "You cast Gale.", "You gain 120 EXP!", final = true), false, 40))
        assertEquals(220L, done.totals.experience)
        assertEquals(2L, done.totals.turns)
        assertFalse(done.partial)
    }

    /** Verifies automated conversion removes the original item and includes the received materials.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun convertedDrops() {
        val stats = BattleTotals()
        stats.record(listOf("You cast Gale.", "Foe dropped [Fine Gloves]",
            "A traveling salesmoogle salvages it into 3x [Cloth]", "You received a [Mana Potion]"), true)
        assertEquals(mapOf("Cloth" to 3L, "Mana Potion" to 1L), stats.loot)
    }

    /** Exercises mixed damage, counter hits, quantities, consumables and proficiency gains.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun metricGroups() {
        val totals = BattleTotals()
        totals.record(listOf("You 2x-crit Test, causing 1,500 points of Crushing damage.",
            "Wind Strike hits Test, causing 1360 additional points of Wind damage.",
            "Test casts Blizzard, which glances! You resist the attack, and take 273 Cold damage.",
            "Test crits you, causing 2178 points of Crushing damage.", "Your spike shield hits Test for 432 points of cold damage.",
            "Test has been defeated.", "Test dropped [2x Crystal of Vigor]", "You received five [Soul Fragment]",
            "You gain 0.015 points of Light Armor proficiency.", "You gain 100 Credits!", "Test dropped [1 Credit]"), true)
        totals.record(listOf("You use Mana Potion."), true)
        totals.record(listOf("You use Health Gem."), true)
        val sum = BattleTotals().apply { include(totals); include(totals) }
        assertEquals(1500L, totals.physical)
        assertEquals(1792L, totals.bonus)
        assertEquals(2451L, totals.taken)
        assertEquals(1L, totals.crits)
        assertEquals(1L, totals.kills)
        assertEquals(1L, totals.turns)
        assertEquals(3L, totals.actionCount)
        assertEquals(mapOf("Mana Potion" to 1L), totals.consumed)
        assertEquals(202L, sum.credits)
        assertEquals(4L, sum.loot["Crystal of Vigor"])
        assertEquals(10L, sum.loot["Soul Fragment"])
        assertEquals(0.03, sum.proficiency.getValue("Light Armor"), 0.00001)
    }

    /** 验证高精力边界、入场扣费、世界倍率和免费模式。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun staminaBoundaries() {
        assertEquals(8, staminaCost(BattleScene.Item, world, 3, 6006))
        assertEquals(16, staminaCost(BattleScene.Arena, HvWorld.Isekai, 3, 6012))
        assertEquals(107, staminaCost(BattleScene.Battle1000, world, 3, 6103))
        assertEquals(0, staminaCost(BattleScene.Encounter, world, null, null))
        assertEquals(0, staminaCost(BattleScene.Colosseum, world, 1, null))
        assertNull(staminaCost(BattleScene.Tower, world, 8, null))
        assertNull(staminaCost(BattleScene.Arena, world, null, 8000))
    }

    /** 验证进度恢复后的精力计费只按轮数结算一次。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun restoredStamina() {
        val gson = Gson()
        val progress = gson.fromJson(gson.toJson(BattleProgress(8000)), BattleProgress::class.java)
        val page = fixture("victory")
        val report = requireNotNull(progress.accept(page, true, 5L))
        assertEquals(requireNotNull(page.round.current) * 3, report.staminaHundredths)
        assertNull(progress.accept(page, true, 6L))
    }
}
