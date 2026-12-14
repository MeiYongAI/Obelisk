package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Uses the app importer and decision engine on the same files that readers download. */
class DocumentedProgramsTest {
    private val skill = File("../skills/obelisk-battle-config")
    private val starter = skill.resolve("assets/starter.obelisk.json")

    /** Checks import, applicability and preservation across export and re-import.
     * @param file File containing a complete battle program.
     * @return BattleProgram parsed by the client.
     * Callers: DocumentedProgramsTest.downloadsRoundTrip, checkSelectedFile, arenaDecisions and starterDecisions.
     */
    private fun roundTrip(file: File): BattleProgram {
        val program = file.inputStream().use(BattleProgramFile::decode)
        assertTrue(file.name, program.canApply)
        val restored = BattleProgramFile.decode(BattleProgramFile.encode(program).inputStream())
        assertTrue(file.name, program.sameContent(restored))
        return program
    }

    /** Verifies all downloadable examples, including the rule counts advertised in the guides.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun downloadsRoundTrip() {
        assertEquals(2, roundTrip(starter).blocks.size)
        assertEquals(32, roundTrip(File("../docs/永久区杖法通用.obelisk.json")).blocks.size)
        assertEquals(66, roundTrip(File("../docs/永久区杖法进阶.obelisk.json")).blocks.size)
    }

    /** Verifies the Skill's action vocabulary against the editor, including unnamed actions.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun skillActionNamesMatchEditor() {
        val actions = JSONObject(skill.resolve("references/actions.json").readText())
        assertEquals(Move.entries.map { it.name }.toSet(), actions.keys().asSequence().toSet())
        for (move in Move.entries) {
            val choices = actions.getJSONArray(move.name)
            assertEquals(move.name, move.choices.ifEmpty { listOf("") }, List(choices.length(), choices::getString))
        }
    }

    /** Exercises the published threshold, equality and a disabled item using a synthetic turn.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun starterDecisions() {
        val program = roundTrip(starter)
        val item = BattleActionOption("slot", "Health Potion", "items", 4, false)
        val page = BattlePage("test", listOf(BattleVital("Health", "39", .39f)),
            listOf(BattleEnemy(7, "Example", "1", .8f, targetable = true)),
            emptyList(), emptyList(), emptyList(), listOf(item), emptyList(), "", 0f,
            controls = listOf(BattleControl("attack", true)))
        val attack = RuleTurn.Submit(BattleAction("attack", 7))
        assertEquals(RuleTurn.Submit(BattleAction("items", skill = 4)), program.next(page))
        assertEquals(attack, program.next(page.copy(playerVitals = listOf(BattleVital("Health", "40", .4f)))))
        assertEquals(attack, program.next(page.copy(items = listOf(item.copy(enabled = false)))))
    }

    /** Checks the Skill prompt against the corresponding download, including health and targeting boundaries.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun arenaDecisions() {
        val program = roundTrip(skill.resolve("assets/arena.obelisk.json"))
        val enemy = BattleEnemy(7, "Example", "1", .8f, targetable = true)
        val page = BattlePage("test", listOf(BattleVital("Health", "39", .39f)),
            listOf(enemy, enemy.copy(target = 2, healthFraction = .2f)),
            emptyList(), emptyList(), emptyList(), listOf(BattleActionOption("slot", "Health Potion", "items", 4, false)),
            emptyList(), "", 0f, scene = BattleScene.Arena, controls = listOf(BattleControl("attack", true)))
        assertEquals(4, program.blocks.size)
        assertEquals(1, (program.next(page.copy(playerVitals = emptyList())) as RuleTurn.Stop).number)
        assertEquals(RuleTurn.Submit(BattleAction("items", skill = 4)), program.next(page))
        assertEquals(3, (program.next(page.copy(items = emptyList())) as RuleTurn.Stop).number)
        assertEquals(RuleTurn.Submit(BattleAction("attack", 2)),
            program.next(page.copy(playerVitals = listOf(BattleVital("Health", "40", .4f)))))
    }

    /** Tests an optional file supplied by the Skill user through OBELISK_CONFIG_FILE.
     * No parameters. Returns Unit. Callers: JUnit, skipped unless a path was supplied.
     */
    @Test fun checkSelectedFile() {
        val path = System.getenv("OBELISK_CONFIG_FILE")
        assumeTrue(!path.isNullOrBlank())
        roundTrip(File(requireNotNull(path)))
    }
}
