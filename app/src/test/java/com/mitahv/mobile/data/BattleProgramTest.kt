package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BattleProgramTest {
    private val starter = BattleProgram("starter", "Starter", listOf(
        RuleBlock(conditions = listOf(Predicate()), move = Move.Item, choice = "Health Potion"), RuleBlock()),
        worldTags = setOf(HvWorld.Isekai), buildTags = setOf("Staff"), sceneTags = setOf(BattleScene.General))
    private val potion = BattleActionOption("slot", "Health Potion", "items", 4, false)
    private val enemy = BattleEnemy(7, "Dragon", "1", .8f, targetable = true)
    private val page = BattlePage("token", listOf(BattleVital("Health", "30", .3f)), listOf(enemy),
        emptyList(), emptyList(), emptyList(), listOf(potion), emptyList(), "", 0f,
        controls = listOf(BattleControl("attack", true)))
    private val attack = RuleTurn.Submit(BattleAction("attack", 7))
    private val heal = RuleTurn.Submit(BattleAction("items", skill = 4))

    /** Verifies priority, strict thresholds and server availability. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun potionUsesTheCurrentSlotAndFallsThroughWhenUnavailable() {
        assertEquals(heal, starter.next(page))
        assertEquals(attack, starter.next(page.copy(items = listOf(potion.copy(enabled = false)))))
        assertEquals(attack, starter.next(page.copy(playerVitals = listOf(BattleVital("Health", "40", .4f)))))
        assertEquals(attack, starter.next(page.copy(playerVitals = listOf(BattleVital("Health", "", 0f, measured = false)))))
        assertEquals(attack, starter.copy(blocks = starter.blocks.reversed()).next(page))
        assertEquals(RuleTurn.NoAction, starter.next(page.copy(isComplete = true)))
    }

    /** Exercises priority, stop numbering, all-off behavior and restoring an unchanged rule.
     * No arguments. Returns Unit. Callers: JUnit.
     */
    @Test fun switchingRulesPreservesPriorityAndSkipsDisabledActions() {
        val off = starter.blocks.first().copy(enabled = false)
        val paused = starter.copy(blocks = listOf(off, starter.blocks.last()))
        assertEquals(attack, paused.next(page))
        assertFalse(paused.sameContent(starter))
        assertEquals(RuleTurn.Stop(2), paused.copy(blocks = listOf(off, RuleBlock(move = Move.Wait))).next(page))
        val stopped = paused.copy(blocks = paused.blocks.map { it.copy(enabled = false) })
        assertTrue(stopped.canApply)
        assertEquals(0, stopped.enabledCount)
        assertEquals(RuleTurn.NoAction, stopped.next(page))
        val restored = stopped.copy(blocks = stopped.blocks.map { it.copy(enabled = true) })
        assertTrue(starter.sameContent(restored))
        assertEquals(heal, restored.next(page))
    }

    /** Checks that only groups with enabled readers can require metadata or write memory.
     * No arguments. Returns Unit. Callers: JUnit.
     */
    @Test fun pausedGroupsDoNotRequestReadings() {
        val vars = RuleVariables(guards = listOf(TacticExpr.Field("age"), TacticExpr.Field("bonus")))
        val disabled = RuleBlock(group = "extra", enabled = false, fields = RuleFields(target = TacticExpr.Field("power")),
            move = Move.Spell, choice = "Elemental tier 1")
        val program = starter.copy(blocks = listOf(disabled, RuleBlock()), variables = mapOf("extra" to vars))
        val memory = mutableMapOf<String, TacticMemory>()
        assertEquals(attack, program.next(page, memory))
        assertTrue(memory.isEmpty())
        assertFalse(program.readsEquipment)
        assertFalse(program.readsMonsterData)
        assertFalse(program.usesRuleFrames)
        val shared = program.copy(blocks = program.blocks + RuleBlock(group = "extra"))
        assertTrue(shared.readsEquipment)
        assertTrue(shared.readsMonsterData)
        assertTrue(shared.usesRuleFrames)
    }

    /** Verifies switch persistence, absent and malformed values and file version requirements.
     * No arguments. Returns Unit. Callers: JUnit.
     */
    @Test fun switchesRoundTripThroughPreferencesAndFiles() {
        val paused = starter.copy(blocks = starter.blocks.mapIndexed { i, block -> block.copy(enabled = i != 0) })
        assertEquals(paused, readProgram(JSONObject(paused.record().toString())))
        val base = starter.record()
        base.getJSONArray("blocks").getJSONObject(0).remove("enabled")
        assertEquals(starter, readProgram(base))
        val bytes = BattleProgramFile.encode(paused)
        val imported = BattleProgramFile.decode(bytes.inputStream())
        assertTrue(paused.sameContent(imported))
        assertEquals(attack, imported.next(page))
        val file = JSONObject(bytes.toString(Charsets.UTF_8))
        assertEquals(6, file.getInt("version"))
        val first = file.getJSONObject("program").getJSONArray("blocks").getJSONObject(0)
        for (invalid in listOf("false", 0, JSONObject.NULL, null)) {
            first.put("enabled", invalid)
            assertThrows(BattleProgramFile.Invalid::class.java) { BattleProgramFile.decode(file.toString().byteInputStream()) }
        }
    }

    /** Verifies conjunction, missing reads and one legal enemy per action. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun predicatesAndTargetSelectionUseOnlyObservedValues() {
        val spell = BattleActionOption("spell", "Fiery Blast", "magic", 12, true)
        val block = RuleBlock(conditions = listOf(Predicate(), Predicate(Reading.Enemies, Comparison.AtLeast, 2)),
            move = Move.Spell, choice = spell.name, aim = Aim.Lowest)
        val program = starter.copy(blocks = listOf(block, RuleBlock()))
        val battle = page.copy(spells = listOf(spell), enemies = listOf(enemy, enemy.copy(target = 2, healthFraction = .2f),
            enemy.copy(target = 3, healthFraction = 0f, healthMeasured = false), enemy.copy(target = 4, healthFraction = .01f, targetable = false)))
        assertEquals(RuleTurn.Submit(BattleAction("magic", 2, 12)), program.next(battle))
        assertEquals(attack, program.next(battle.copy(enemies = listOf(enemy))))
        assertEquals(attack, program.next(battle.copy(spells = listOf(spell.copy(enabled = false)))))
        assertEquals(attack, program.next(battle.copy(enemies = battle.enemies.map { it.copy(healthMeasured = false) })))
        assertFalse(Predicate(Reading.Round, Comparison.Below, 2).matches(battle))
    }

    /** Checks scene-only edits, explicit General, multi-selection and clearing. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun sceneTagsDescribeTheProgramWithoutRestrictingItsRules() {
        val cleared = starter.toggleSceneTag(BattleScene.General)
        assertFalse(starter.sameContent(cleared))
        assertEquals(cleared, readProgramDraft(cleared.record()))
        assertTrue(starter.sameContent(cleared.toggleSceneTag(BattleScene.General)))
        val pair = starter.toggleSceneTag(BattleScene.Tower).toggleSceneTag(BattleScene.Item)
        assertEquals(setOf(BattleScene.Item, BattleScene.Tower), pair.sceneTags)
        assertEquals(starter, pair.toggleSceneTag(BattleScene.General))
        val item = pair.toggleSceneTag(BattleScene.Tower)
        assertEquals(setOf(BattleScene.Item), item.sceneTags)
        assertTrue(cleared.sameContent(item.toggleSceneTag(BattleScene.Item)))
        assertEquals(heal, pair.next(page))
    }

    /** Verifies that an exported file recreates author tags and executable blocks with fresh identifiers.
     * No inputs. Returns Unit. Callers: JUnit.
     */
    @Test fun exportedProgramRemainsExecutableAfterImport() {
        val tagged = starter.copy(worldTags = HvWorld.entries.toSet(), buildTags = BattleEquipment.builds.toSet(),
            sceneTags = BattleScene.entries.toSet() - BattleScene.General)
        val bytes = BattleProgramFile.encode(tagged)
        val imported = BattleProgramFile.decode(bytes.inputStream())
        assertFalse(starter.sameContent(tagged))
        assertTrue(imported.sameContent(tagged))
        assertEquals(tagged.worldTags, imported.worldTags)
        assertEquals(tagged.buildTags, imported.buildTags)
        assertEquals(tagged.sceneTags, imported.sceneTags)
        assertEquals(starter.name, imported.name)
        assertNotEquals(starter.id, imported.id)
        assertEquals(starter.blocks, imported.blocks.mapIndexed { i, b -> b.copy(id = starter.blocks[i].id) })
        assertTrue(imported.blocks.none { b -> starter.blocks.any { it.id == b.id } })
        assertEquals(heal, imported.next(page))
    }

    /** Ensures incomplete drafts can be restored but cannot be shared or applied. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun eachTagGroupIsRequiredForSharingAndUse() {
        val drafts = listOf(starter.copy(worldTags = emptySet()), starter.copy(buildTags = emptySet()),
            starter.copy(sceneTags = emptySet()))
        for (draft in drafts) {
            assertFalse(draft.canSave)
            assertFalse(draft.canApply)
            assertEquals(draft, readProgramDraft(draft.record()))
            assertThrows(IllegalArgumentException::class.java) { readProgram(draft.record()) }
            assertThrows(IllegalArgumentException::class.java) { BattleProgramFile.encode(draft) }
        }
        for (key in listOf("worldTags", "buildTags", "sceneTags")) {
            val file = JSONObject(BattleProgramFile.encode(starter).toString(Charsets.UTF_8))
            val program = file.getJSONObject("program")
            program.remove(key)
            assertThrows(BattleProgramFile.Invalid::class.java) { BattleProgramFile.decode(file.toString().byteInputStream()) }
            program.put(key, org.json.JSONArray())
            assertThrows(BattleProgramFile.Invalid::class.java) { BattleProgramFile.decode(file.toString().byteInputStream()) }
        }
    }

    /** Checks sharing of a fully tagged program with no rules. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun emptyConfigurationCanBeExportedAndImported() {
        val empty = starter.copy(blocks = emptyList())
        val imported = BattleProgramFile.decode(BattleProgramFile.encode(empty).inputStream())
        assertEquals(empty.name, imported.name)
        assertNotEquals(empty.id, imported.id)
        assertTrue(imported.blocks.isEmpty())
        assertEquals(RuleTurn.NoAction, imported.next(page))
    }

    /** Rejects foreign, truncated, future-version and invalid tag or block data. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun importRejectsUnusableFilesBeforeSaving() {
        val valid = JSONObject(BattleProgramFile.encode(starter).toString(Charsets.UTF_8))
        val formatError = BattleProgramFile.Invalid::class.java
        assertThrows(formatError) { BattleProgramFile.decode("""{"rules":[]}""".byteInputStream()) }
        assertThrows(formatError) { BattleProgramFile.decode("{".byteInputStream()) }
        assertThrows(formatError) { BattleProgramFile.decode((valid.toString() + " bad").byteInputStream()) }
        assertThrows(BattleProgramFile.Version::class.java) {
            BattleProgramFile.decode(valid.put("version", 7).toString().byteInputStream())
        }
        assertThrows(BattleProgramFile.Version::class.java) { BattleProgramFile.decode(valid.put("version", 1).toString().byteInputStream()) }
        valid.put("version", 5)
        val content = valid.getJSONObject("program")
        for (key in listOf("worldTags", "buildTags", "sceneTags")) {
            val tags = content.getJSONArray(key)
            content.put(key, org.json.JSONArray().put("Unrecognized tag"))
            assertThrows(formatError) { BattleProgramFile.decode(valid.toString().byteInputStream()) }
            content.put(key, tags)
        }
        for (other in listOf("Tower", "General")) {
            content.put("sceneTags", org.json.JSONArray().put("Tower").put(other))
            assertThrows(formatError) { BattleProgramFile.decode(valid.toString().byteInputStream()) }
            content.put("sceneTags", org.json.JSONArray().put("General"))
        }
        valid.getJSONObject("program").getJSONArray("blocks").getJSONObject(0)
            .getJSONArray("conditions").getJSONArray(0).put(2, 101)
        assertThrows(formatError) { BattleProgramFile.decode(valid.toString().byteInputStream()) }
    }

    /** Checks that saving and decoding preserves program order and stable game keys. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun programRoundTripsWithItsBlockIdsAndParameters() {
        assertEquals(starter, readProgram(JSONObject(starter.record().toString())))
    }
}
