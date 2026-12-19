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

    /** Exercises the rule selected by a spell name across server updates, including an omitted pane.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun buffIsCastOnlyWhenMissingAcrossTurns() {
        for ((spell, status) in listOf("Haste" to "Hastened", "Absorb" to "Absorbing Ward", "Regen" to "Regen")) {
            val condition = RuleVariables().parse("""buff("$spell") < 0""")
            val rule = RuleBlock(move = Move.Spell, choice = spell, fields = RuleFields(condition))
            val program = starter.copy(blocks = listOf(rule, RuleBlock()))
            val cast = RuleTurn.Submit(BattleAction("magic", skill = 12))
            val initial = page.copy(spells = listOf(BattleActionOption("spell", spell, "magic", 12, false)))
            assertEquals(spell, cast, program.next(initial))
            val html = """<img onmouseover="battle.set_infopane_effect('$status','Active',5)" />"""
            val active = afterUpdate(initial, JSONObject().put("pane_effects", html))
            assertEquals(status, active.playerEffects.single().name)
            assertEquals(spell, attack, program.next(active))
            val unchanged = afterUpdate(active, JSONObject().put("exp", 311))
            assertEquals(spell, attack, program.next(unchanged))
            val expired = afterUpdate(unchanged, JSONObject().put("pane_effects", ""))
            assertEquals(spell, cast, program.next(expired))
        }
    }

    /** Reads an incremental response as the next turn of an existing battle.
     * @param current BattlePage before the turn. @param response JSONObject with changed panes.
     * @return BattlePage following the update. Callers: buffIsCastOnlyWhenMissingAcrossTurns.
     */
    private fun afterUpdate(current: BattlePage, response: JSONObject): BattlePage = requireNotNull(
        BattlePageParser.parseActionResponse(current, response, HvWorld.Persistent, HvRoute.Battle.url(HvWorld.Persistent)))

    /** Checks editor defaults in both directions and leaves explicit early refresh thresholds intact.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun selfBuffDefaultsDoNotInvertPrerequisitesOrOverrideExplicitRefresh() {
        val vars = RuleVariables()
        val reading = vars.parse("""buff("Hastened")""")
        assertEquals(vars.parse("""buff("Hastened") < 0"""), initialReadingCondition(reading, "Haste"))
        assertEquals(vars.parse("""buff("Hastened") >= 0"""), initialReadingCondition(reading, "Regen"))
        val refresh = vars.parse("""buff("Haste") <= 2 and timer("Haste") == 2 and stacks("Haste") == 1""")
        val spell = BattleActionOption("spell", "Haste", "magic", 12, false)
        val rule = RuleBlock(move = Move.Spell, choice = "Haste", fields = RuleFields(refresh))
        val program = starter.copy(blocks = listOf(rule, RuleBlock()))
        val active = page.copy(spells = listOf(spell), playerEffects = listOf(BattleEffect("Hastened", "", "2")))
        assertEquals(RuleTurn.Submit(BattleAction("magic", skill = 12)), program.next(active))
        assertEquals(attack, program.next(active.copy(spells = listOf(spell.copy(enabled = false)))))
    }

    /** Checks the captured automatic effect can enable a dependent action without triggering a refresh.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun automaticHasteIsVisibleToDependentRules() {
        val captured = BattlePageParser.parseBattle(requireNotNull(javaClass.getResource("/battle-active/encounter.html")).readText())
        val active = page.copy(playerEffects = captured.playerEffects)
        val condition = RuleVariables().parse("""buff("Haste") == 9999 and buff("Hastened") == 9999""")
        val program = starter.copy(blocks = listOf(RuleBlock(move = Move.Item, choice = "Health Potion",
            fields = RuleFields(condition)), RuleBlock()))
        assertEquals(attack, program.next(page))
        assertEquals(heal, program.next(active))
    }

    /** Verifies per-target debuff selection using both spell and combat names, including resisted casts.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun debuffsChooseOnlyEligibleEnemiesUntilTheyExpire() {
        val pairs = listOf("Imperil" to "Imperiled", "Weaken" to "Weakened", "Slow" to "Slowed",
            "Sleep" to "Asleep", "Confuse" to "Confused", "Blind" to "Blinded", "Silence" to "Silenced",
            "Immobilize" to "Immobilized", "MagNet" to "Magically Snared")
        val vars = RuleVariables()
        for ((spell, status) in pairs) {
            val option = BattleActionOption("spell", spell, "magic", 12, true)
            val first = enemy.copy(effects = listOf(BattleEffect(status, "", "4")))
            val second = enemy.copy(target = 2)
            val missing = page.copy(spells = listOf(option), enemies = listOf(first, second))
            val cast = RuleTurn.Submit(BattleAction("magic", 2, 12))
            for (key in listOf(spell, status)) {
                val filter = vars.parse("""effect("$key") < 0""")
                val rule = RuleBlock(move = Move.Spell, choice = spell, fields = RuleFields(target = filter))
                val program = starter.copy(blocks = listOf(rule, RuleBlock()))
                assertEquals(key, cast, program.next(missing))
                val covered = missing.copy(enemies = listOf(first, first.copy(target = 2)))
                assertEquals(key, attack, program.next(covered))
                assertEquals(key, cast, program.next(missing.copy(enemies = listOf(first, second))))
                assertEquals(key, attack, program.next(missing.copy(spells = listOf(option.copy(enabled = false)))))
                assertEquals(key, attack, program.next(missing.copy(enemies = listOf(first, second.copy(targetable = false)))))
                assertEquals(key, filter, initialReadingCondition(vars.parse("""effect("$key")"""), spell))
            }
        }
    }

    /** Checks durations, stacks and unknown values for every selectable enemy status.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun everyEnemyStatusKeepsItsOwnDurationAndLayers() {
        val vars = RuleVariables()
        for (name in com.mitahv.mobile.namedChoices("effect", vars)) {
            val effect = BattleEffect("$name (x3)", "", "2")
            val first = enemy.copy(effects = listOf(effect))
            val second = enemy.copy(target = 2, effects = listOf(effect.copy(duration = "-", unknownStack = true)))
            val frame = TacticFrame(page.copy(enemies = listOf(first, second)), emptyMap(), emptyMap(), emptyMap())
            val turns = vars.parse("""effect("$name")""")
            val layers = vars.parse("""layers("$name")""")
            assertEquals(name, 2.0, frame.read(turns, first))
            assertEquals(name, 3.0, frame.read(layers, first))
            assertNull(name, frame.read(turns, second))
            assertNull(name, frame.read(layers, second))
        }
    }

    /** Ensures a saturated status bar does not copy another monster's effects by display name.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun sameNameEnemiesDoNotShareHiddenEffects() {
        val common = (1..5).map { BattleEffect("Effect $it", "", "8") }
        val first = enemy.copy(effects = common + BattleEffect("Imperiled", "", "4"))
        val second = enemy.copy(target = 2, effects = common + BattleEffect("Asleep", "", "2"))
        val targets = listOf(first, second)
        val history = monsterEffectHistory(emptyMap(), targets, listOf("Dragon gains the effect Slowed."))
        val active = page.copy(enemies = targets, monsterEffects = history)
        assertEquals(first.effects, active.effectsOf(first))
        assertEquals(second.effects, active.effectsOf(second))
        assertTrue(monsterEffectHistory(history, targets.map { it.copy(targetable = false) }, emptyList()).isEmpty())
    }

    /** Checks that hidden countdowns expire and log-only stack changes use a single status key.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun hiddenDebuffExpiresAndLoggedStacksAreRemoved() {
        val visible = (1..6).map { BattleEffect("Effect $it", "", "8") }
        val first = enemy.copy(effects = visible.take(4) + BattleEffect("Imperiled", "", "1"))
        val history = monsterEffectHistory(emptyMap(), listOf(first), emptyList())
        val full = enemy.copy(effects = visible.map { it.copy(duration = "6") })
        val gained = monsterEffectHistory(history, listOf(full), listOf("Dragon gains the effect Penetrated Armor (x3)."))
        val active = page.copy(enemies = listOf(full), monsterEffects = gained)
        val frame = TacticFrame(active, emptyMap(), emptyMap(), emptyMap())
        assertEquals(-1.0, frame.read(RuleVariables().parse("""effect("Imperiled")"""), full))
        assertEquals(3.0, frame.read(RuleVariables().parse("""layers("Penetrated Armor")"""), full))
        val lost = monsterEffectHistory(gained, listOf(full), listOf("The effect Penetrated Armor on Dragon has worn off."))
        assertEquals(full.effects, lost[full.target])
    }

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
