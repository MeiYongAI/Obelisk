package com.mitahv.mobile.data

import com.mitahv.mobile.i18n.GameTranslator
import com.mitahv.mobile.i18n.HvTextTranslator
import com.mitahv.mobile.model.*
import com.mitahv.mobile.namedChoices
import java.io.File
import org.json.JSONObject
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class OneHandedImperilTest {
    /**
     * Checks that the Chinese enemy effect picker identifies the status unambiguously.
     * Parameters: none.
     * @return Unit. Action queries must still use the spell name.
     * Callers: JUnit test runner.
     */
    @Test fun imperilPickerDistinguishesStatusFromSpell() {
        val game = GameTranslator(HvTextTranslator(File("src/main/assets/hv_zh.json").readText()))
        val label = game.battleTerm("Imperiled")
        for (key in listOf("effect", "layers")) {
            val choices = namedChoices(key, emptyVariables)
            assertEquals(listOf("Imperiled"), choices.filter { game.battleTerm(it) == label })
            assertTrue(choices.none { it in Move.Spell.choices })
            assertEquals(emptyList<String>(), choices.filter { game.battleTerm(it) == it })
        }
        assertTrue("Imperil" in namedChoices("uses", emptyVariables))
    }

    /**
     * Replays the last surviving slot through the published profiles and the battle pane parser.
     * Parameters: none.
     * @return Unit. Checks that only an absent or expired effect triggers another cast.
     * Callers: JUnit test runner.
     */
    @Test fun lastSurvivorWithImperilIsAttacked() {
        val document = Jsoup.parse(requireNotNull(javaClass.getResource("/battle-active/encounter.html")).readText())
        val pane = requireNotNull(document.selectFirst("#pane_monster"))
        pane.select(".btm1:not(#mkey_3)").removeAttr("onclick")
        val status = requireNotNull(pane.selectFirst("#mkey_3 .btm6"))
        val icon = status.html()
        status.empty()
        val parsed = BattlePageParser.parseBattle(document)
        val spell = parsed.spells.single { it.name == "Imperil" }
        assertTrue(spell.enabled && spell.targetsEnemy)
        val page = parsed.copy(spells = listOf(spell), skills = emptyList(), items = emptyList(), quickActions = emptyList(),
            controls = listOf(BattleControl("attack", true)), round = BattleRoundFacts(current = 1, floor = 40,
                sawStart = true, casts = mapOf("Imperil" to 12)))
        assertEquals(3, page.enemies.single { it.targetable }.target)
        for (slug in listOf("jpx-1h", "jpx-1h-tower")) {
            val imported = File("../docs/configs/$slug.obelisk.json").inputStream().use(BattleProgramFile::decode)
            val program = readProgram(JSONObject(imported.record().toString()))
            for (name in listOf("Mikuru Asahina", "Ordinary Monster")) {
                requireNotNull(pane.selectFirst("#mkey_3 .btm3")).text(name)
                val memory = mutableMapOf<String, TacticMemory>()
                var turn = if (slug == "jpx-1h-tower") page.copy(scene = BattleScene.Tower, world = HvWorld.Isekai) else page
                for (duration in listOf(-1, 60, 829, 1, 0)) {
                    status.html(if (duration < 0) "" else icon.replace(",60)", ",$duration)"))
                    turn = requireNotNull(BattlePageParser.parseActionResponse(turn,
                        JSONObject().put("pane_monster", pane.html()), turn.world, HvRoute.Battle.url(turn.world)))
                    val enemy = turn.enemies.single { it.targetable }
                    assertEquals(name, enemy.name)
                    assertEquals(duration, enemy.effects.singleOrNull()?.duration?.toInt() ?: -1)
                    val expected = if (duration > 0) BattleAction("attack", 3) else BattleAction("magic", 3, spell.skill)
                    assertEquals("$slug $name duration=$duration", RuleTurn.Submit(expected), program.next(turn, memory))
                    if (duration == 829 && name == "Ordinary Monster") {
                        // The spell can legally center on slot 3 while slot 2 still needs the effect.
                        val pair = turn.copy(enemies = turn.enemies.map {
                            if (it.target == 2) it.copy(targetable = true, effects = emptyList()) else it
                        })
                        assertEquals(RuleTurn.Submit(BattleAction("magic", 3, spell.skill)), program.next(pair))
                    }
                }
            }
        }
    }
}
