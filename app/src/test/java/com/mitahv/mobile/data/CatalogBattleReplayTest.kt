package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Runs the catalog's recorded JPX decisions against blocks saved and opened by the Obelisk editor. */
class CatalogBattleReplayTest {
    private val fixture = requireNotNull(javaClass.getResourceAsStream("/battle-tactics/catalog-replays.json.gz")).use {
        GZIPInputStream(it).bufferedReader().use { reader -> JSONObject(reader.readText()) }
    }
    private val items = fixture.getJSONArray("itemNames").strings().toSet()
    private val skills = fixture.getJSONArray("skills").strings().toSet()

    /** Returns string values from this fixture array. No inputs. Callers: replay and page. */
    private fun JSONArray.strings() = List(length(), ::getString)

    /** Decodes integer-valued game observations in this object. No inputs. Callers: page. */
    private fun JSONObject.counts() = keys().asSequence().associateWith(::getInt)

    /** Reads observed effects with stacks and durations. No inputs. Callers: page. */
    private fun JSONObject.effects() = keys().asSequence().map { key ->
        val effect = getJSONObject(key)
        BattleEffect(key + " (x" + effect.getInt("stack") + ")", "", effect.getInt("turns").toString())
    }.toList()

    /** Rebuilds the game observations in [f] and metadata from the same input to the reference implementation.
     * Returns the turn and database records. Callers: replay, grindfestComboAndDebuffCoverageMatchAcrossTurns,
     * publishedMaceMatchesReferenceTurns.
     */
    private fun page(f: JSONObject): Pair<BattlePage, Map<Int, MonsterRecord>> {
        val monsters = f.getJSONArray("monsters")
        val facts = List(monsters.length(), monsters::getJSONObject)
        val enemies = facts.mapIndexed { i, m -> BattleEnemy(i+1, m.getString("name"), "Lv. " + m.getInt("level"),
            m.getDouble("hpPercentage").toFloat(), m.getDouble("mpPercentage").toFloat(), m.getDouble("spPercentage").toFloat(),
            effects = m.getJSONObject("effectObj").effects(), targetable = m.getBoolean("isAlive")) }
        val metadata = facts.mapIndexed { i, m -> i+1 to MonsterRecord(i+1L, m.getString("name"), m.getString("family"), "Fire",
            m.getLong("power"), LocalDate.now(ZoneOffset.UTC).minusDays(m.getLong("age")).toString()) }.toMap()
        val cooldowns = f.getJSONObject("cooldowns")
        val options = cooldowns.keys().asSequence().sorted().mapIndexed { i, name ->
            val self = name in items || name in listOf("Regen","Cure","Full-Cure","Haste","Protection","Absorb",
                "Shadow Veil","Spark of Life","Spirit Shield","Heartseeker","Arcane Focus")
            BattleActionOption("slot",name,if (name in items) "items" else "magic",i+1,!self,cooldowns.optInt(name,-1)==0)
        }.toList()
        val v = f.getJSONObject("vitals")
        val vitals = listOf("hpPercentage" to "Health", "mpPercentage" to "Mana","spPercentage" to "Spirit","oc" to "Overcharge")
            .map { (key, name) -> BattleVital(name,"",(v.getDouble(key) / if (key == "oc") 10 else 1).toFloat()) }
        val turn = BattlePage("turn", vitals, enemies, emptyList(), options.filter { it.name in skills },
            options.filter { it.name !in skills && it.name !in items }, options.filter { it.name in items }, emptyList(), "", 0f,
            scene = BattleScene.valueOf(f.getString("scene")), difficulty = f.getString("difficulty"),
            lastTarget = f.optInt("lastSlot").takeIf { it > 0 }, world = HvWorld.valueOf(f.getString("world")), playerLevel = f.getInt("level"),
            controls = listOf(BattleControl("attack",true), BattleControl("spirit",true,f.getBoolean("stance"))),
            remainingCooldowns = cooldowns.keys().asSequence().filter { cooldowns.optInt(it,-1)>0 }.associateWith(cooldowns::getInt),
            equipment = BattleEquipment(null,null,BattleEquipment.schools.associateWith { if (it == f.getString("school")) 110.0 else 0.0 }),
            playerEffects = f.getJSONObject("playerEffects").effects(),
            round = BattleRoundFacts(current = f.getInt("current"), total = f.getInt("total"), floor = f.getInt("floor"),
                sawStart = true, casts = f.getJSONObject("counts").counts(), priorRoundCasts = f.getJSONObject("prior").counts(),
                priorRoundsKnown = true, history = f.getJSONArray("history").strings(),
                maxHealth = facts.mapIndexed { i,m -> i to m.getInt("maxHP") }.toMap()))
        return turn to metadata
    }

    /** Appends [additional] attack blocks to [prefix], preserving both sets of named observations.
     * Returns the complete editable program. Callers: replay, publishedProfilesMatchReplays and grindfestComboAndDebuffCoverageMatchAcrossTurns.
     */
    private fun appendActions(prefix: BattleProgram, additional: BattleProgram): BattleProgram {
        val before = prefix.variables.getValue("")
        val after = additional.variables.getValue("")
        return prefix.copy(blocks = prefix.blocks + additional.blocks,
            variables = mapOf("" to RuleVariables(before.values + after.values, before.guards + after.guards)))
    }

    /** Runs each [section] profile against the observations in [frameKey]. Returns Unit. Callers: JUnit replay tests. */
    private fun replay(section: String, frameKey: String = "frames") {
        val frames = fixture.getJSONArray(frameKey)
        val inputs = List(frames.length()) { page(frames.getJSONObject(it)) }
        val samples = fixture.getJSONArray(section)
        val differences = mutableListOf<String>()
        for (i in 0 until samples.length()) {
            val sample = samples.getJSONObject(i)
            val label = sample.getJSONArray("labels").getString(0)
            val prefix = readProgram(sample.getJSONObject("program"))
            val original = if (sample.has("extraBlocks")) {
                val source = requireNotNull(javaClass.getResource("/battle-tactics/" + sample.getString("extraBlocks")))
                appendActions(prefix, ScenarioBlocks.parse(source.readText()))
            } else prefix
            val program = BattleProgramFile.decode(BattleProgramFile.encode(original).inputStream())
            val expected = sample.getJSONArray("expected")
            if (section == "checks") {
                assertTrue("$label has no passing input", inputs.indices.any { !expected.isNull(it) })
                assertTrue("$label has no failing input", inputs.indices.any(expected::isNull))
            }
            inputs.forEachIndexed { index, (turn, records) ->
                val result = program.next(turn, metadata = records)
                val actual = when (result) {
                    RuleTurn.NoAction -> null
                    is RuleTurn.Stop -> "Wait " + result.message
                    is RuleTurn.Submit -> with(result.action) {
                        val option = (turn.items + turn.skills + turn.spells).find { it.skill == skill }
                        (option?.name ?: mode.replaceFirstChar(Char::uppercaseChar)) + " @" + target
                    }
                }
                val gold = expected.optJSONObject(index)?.let { action ->
                    if (action.getString("name") == "Wait") "Wait " + action.getString("message")
                    else action.getString("name") + " @" + action.getInt("slot")
                }
                if (actual != gold) differences += "$label turn $index expected $gold, received $actual"
            }
        }
        assertTrue(differences.take(30).joinToString("\n"), differences.isEmpty())
    }

    /** Replays original Grindfest custom actions across confirmed casts, resistance, kills and retained slots.
     * No inputs. Returns Unit. Callers: JUnit.
     */
    @Test fun grindfestComboAndDebuffCoverageMatchAcrossTurns() {
        val native = ScenarioBlocks.parse(requireNotNull(javaClass.getResource("/battle-tactics/grindfest.rules")).readText())
        val support = readProgram(fixture.getJSONObject("grindSupport"))
        val complete = appendActions(support, native)
        val program = BattleProgramFile.decode(BattleProgramFile.encode(complete).inputStream())
        val sequences = fixture.getJSONArray("sequences")
        for (i in 0 until sequences.length()) {
            val turns = sequences.getJSONArray(i)
            val fight = Any()
            val memory = mutableMapOf<String,TacticMemory>()
            for (step in 0 until turns.length()) {
                val row = turns.getJSONObject(step)
                val (input, records) = page(row.getJSONObject("input"))
                val expected = row.getJSONObject("expected")
                val actual = program.next(input.copy(encounterKey = fight),memory,records)
                assertTrue("Sequence $i, turn $step: $actual",actual is RuleTurn.Submit)
                val action = (actual as RuleTurn.Submit).action
                val name = (input.skills + input.spells + input.items).find { it.skill == action.skill }?.name ?: "Attack"
                assertEquals("Sequence $i, turn $step",expected.getString("name") to expected.getInt("slot"),name to action.target)
            }
        }
    }

    /** Replays all nonempty factory modes, including the two-handed custom action. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun nonemptyFactoryModesMatchReference() = replay("factorySamples", "factoryFrames")

    /** Checks all declarative reference condition keys with a positive and negative outcome. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun conditionFamiliesMatchReference() = replay("checks")

    /** Checks complete ordered support and attack lists from the indexed catalog and local modes. No inputs. Returns Unit. Callers: JUnit. */
    @Test fun wholeDeclarativeConfigurationsMatchReference() = replay("samples")

    /** Compare downloadable files to the programs used by the JPX reference replays.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun publishedProfilesMatchReplays() {
        val factory = fixture.getJSONArray("factorySamples")
        val modes = mapOf("OneHanded_General" to "jpx-1h", "OneHanded_Tower" to "jpx-1h-tower",
            "TwoHanded_General" to "jpx-2h", "Staff_General" to "jpx-staff")
        assertEquals(modes.size, factory.length())
        for (i in 0 until factory.length()) {
            val sample = factory.getJSONObject(i)
            val mode = sample.getJSONArray("labels").getString(0)
            val prefix = readProgram(sample.getJSONObject("program"))
            val complete = if (sample.has("extraBlocks")) {
                val source = requireNotNull(javaClass.getResource("/battle-tactics/" + sample.getString("extraBlocks")))
                appendActions(prefix, ScenarioBlocks.parse(source.readText()))
            } else prefix
            val scene = BattleScene.valueOf(mode.substringAfter('_'))
            verifyProfile(modes.getValue(mode), complete.copy(buildTags = setOf(mode.substringBefore('_')),
                worldTags = if (scene == BattleScene.Tower) setOf(HvWorld.Isekai) else HvWorld.entries.toSet(),
                sceneTags = setOf(scene)))
        }
        val grind = ScenarioBlocks.parse(requireNotNull(javaClass.getResource("/battle-tactics/grindfest.rules")).readText())
        verifyProfile("isekai-2h-grindfest", appendActions(readProgram(fixture.getJSONObject("grindSupport")), grind)
            .copy(buildTags = setOf("TwoHanded"), worldTags = setOf(HvWorld.Isekai), sceneTags = setOf(BattleScene.Battle1000)))
        val published = requireNotNull(File("../docs/configs").list())
            .filter { it.endsWith(".obelisk.json") }.toSet()
        assertEquals((modes.values + listOf("isekai-2h-grindfest", "jpx-2h-mace")).map { "$it.obelisk.json" }.toSet(), published)
    }

    /** Checks the published mace setup after import and export against recorded JPX skill and target choices.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun publishedMaceMatchesReferenceTurns() {
        val mace = File("../docs/configs/jpx-2h-mace.obelisk.json").inputStream().use(BattleProgramFile::decode)
        assertTrue(mace.canApply)
        val restored = BattleProgramFile.decode(BattleProgramFile.encode(mace).inputStream())
        assertTrue(mace.sameContent(restored))
        assertEquals(107, mace.blocks.size)
        assertEquals(103, mace.enabledCount)
        assertEquals(HvWorld.entries.toSet(), mace.worldTags)
        assertEquals(setOf("TwoHanded"), mace.buildTags)
        assertEquals(setOf(BattleScene.General), mace.sceneTags)
        // JPX mace decisions on the shared frames, including a turn with both skills available.
        val frames = fixture.getJSONArray("frames")
        for ((index, skill, target) in listOf(Triple(7, "Rending Blow", 3), Triple(18, "Great Cleave", 5),
            Triple(26, "Rending Blow", 2))) {
            val (turn, records) = page(frames.getJSONObject(index))
            val result = restored.next(turn, metadata = records)
            assertTrue("Mace turn $index: $result", result is RuleTurn.Submit)
            val action = (result as RuleTurn.Submit).action
            assertEquals(skill to target, turn.skills.single { it.skill == action.skill }.name to action.target)
        }
    }

    /** Check tags, rule order and expressions independently of translated names and messages.
     * @param slug String download basename. @param expected BattleProgram from a replay fixture.
     * @return Unit. Callers: publishedProfilesMatchReplays.
     */
    private fun verifyProfile(slug: String, expected: BattleProgram) {
        val file = File("../docs/configs/$slug.obelisk.json")
        val actual = file.inputStream().use(BattleProgramFile::decode)
        assertTrue(slug, actual.canApply)
        assertEquals(expected.blocks.size, actual.blocks.size)
        val blocks = expected.blocks.zip(actual.blocks) { block, downloaded ->
            assertEquals(block.fields.reason.isBlank(), downloaded.fields.reason.isBlank())
            block.copy(fields = block.fields.copy(reason = downloaded.fields.reason))
        }
        assertTrue(slug, actual.sameContent(expected.copy(name = actual.name, blocks = blocks)))
    }
}
