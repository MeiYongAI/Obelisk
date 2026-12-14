package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import org.junit.Assert.*
import org.junit.Test

class TacticTableTest {
    private val source = requireNotNull(javaClass.getResource("/battle-tactics/two_handed.rules")).readText()
    private val enemy = BattleEnemy(1, "Dragon", "Lv. 300", 1f, targetable = true)
    private val base = BattlePage("turn", listOf(BattleVital("Health", "100", 1f), BattleVital("Mana", "100", 1f),
        BattleVital("Spirit", "100", 1f), BattleVital("Overcharge", "0", 0f)), listOf(enemy),
        emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f, scene = BattleScene.Tower,
        round = BattleRoundFacts(current = 1, total = 3, sawStart = true), world = HvWorld.Isekai,
        controls = listOf(BattleControl("attack", true), BattleControl("spirit", true)), playerLevel = 250,
        equipment = BattleEquipment(EquippedHand("Longsword", "123", false), EquippedHand("", null, true),
            BattleEquipment.schools.associateWith { 0.0 }))
    /** Compiles [text] (String) as a tagged BattleProgram for the tower and item-world scenarios.
     * Callers: TacticTableTest replay and rule tests.
     */
    private fun program(text: String) = ScenarioBlocks.parse(text).copy(worldTags = setOf(HvWorld.Isekai),
        buildTags = setOf("OneHanded"), sceneTags = setOf(BattleScene.Tower, BattleScene.Item))

    /** Checks all four combinations of example, mode, native export and current item slot. Callers: JUnit. */
    @Test fun examplesUseTheSameSupplyPriorityInBothModes() {
        for (auto in listOf(false, true)) for (scene in listOf(BattleScene.Item, BattleScene.Tower)) {
            val table = program(source.replace("autoRecovery = false", "autoRecovery = " + auto))
            val restored = BattleProgramFile.decode(BattleProgramFile.encode(table).inputStream())
            val page = base.copy(scene = scene, playerVitals = base.playerVitals.map { if (it.name == "Mana") it.copy(fraction = .7f) else it },
                items = listOf(BattleActionOption("slot", "Mana Gem", "items", 7, false)))
            assertEquals(RuleTurn.Submit(BattleAction("items", skill = 7)), restored.next(page))
            assertEquals(RuleTurn.NoAction, restored.next(page.copy(world = HvWorld.Persistent)))
        }
    }

    /** Tests manual protection, automatic emergency mana and legal fallthrough. Callers: JUnit. */
    @Test fun emergencyVariantsChooseDifferentActions() {
        val page = base.copy(playerVitals = base.playerVitals.map {
            if (it.name in setOf("Health", "Mana")) it.copy(value = "25", fraction = .25f) else it
        }, round = base.round.copy(casts = mapOf("Cloak of the Fallen" to 1)),
            playerEffects = listOf(BattleEffect("Cloak of the Fallen", "", "2")),
            items = listOf(BattleActionOption("slot", "Mana Elixir", "items", 4, false)))
        assertTrue(program(source).next(page) is RuleTurn.Stop)
        assertEquals(RuleTurn.Submit(BattleAction("items", skill = 4)),
            program(source.replace("autoRecovery = false", "autoRecovery = true")).next(page))
        assertTrue(program(source.replace("autoRecovery = false", "autoRecovery = true")).next(page.copy(items = emptyList())) is RuleTurn.Stop)
    }

    /** Tests target identity, positional aggregates, secondary scores and unavailable actions. Callers: JUnit. */
    @Test fun ranksLivingOriginalSlotsAndSkipsMissingObservations() {
        val table = program("true -> Sleep | area(3, effect(\"Asleep\") < 0) >= 2 | -targetHP | slot\ntrue -> Attack")
        val page = base.copy(enemies = listOf(enemy, enemy.copy(target = 2, healthFraction = .4f),
            enemy.copy(target = 3, targetable = false), enemy.copy(target = 4, healthMeasured = false)),
            spells = listOf(BattleActionOption("s", "Sleep", "magic", 91, true)))
        assertEquals(RuleTurn.Submit(BattleAction("magic", 2, 91)), table.next(page))
        assertEquals(RuleTurn.Submit(BattleAction("attack", 1)), table.next(page.copy(spells = emptyList())))
        val gap = program("true -> Attack | slot == 4 and near(-1, 0, true) == 1")
        assertEquals(RuleTurn.Submit(BattleAction("attack", 4)), gap.next(page))
    }

    /** Tests one state transition per turn plus wave and encounter resets. Callers: JUnit. */
    @Test fun stateDoesNotAdvanceOnRedrawOrLeakBetweenBattles() {
        val table = program("wave local = default(prior(\"local\"), 0) + 1\nfight all = default(prior(\"all\"), 0) + 1\nlocal == 2 -> Wait: second\nall == 3 -> Wait: new wave\ntrue -> Attack")
        val memory = mutableMapOf<String, TacticMemory>()
        val attack = RuleTurn.Submit(BattleAction("attack", 1))
        assertEquals(attack, table.next(base, memory))
        assertEquals(attack, table.next(base.copy(), memory))
        assertEquals(RuleTurn.Stop(1, "second"), table.next(base.copy(turnKey = Any()), memory))
        assertEquals(RuleTurn.Stop(2, "new wave"), table.next(base.copy(turnKey = Any(), round = base.round.copy(current = 2)), memory))
        assertEquals(attack, table.next(base.copy(turnKey = Any(), encounterKey = Any()), memory))
    }

    /** Exercises database conditions, power ranking and unknown records.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun monsterDatabaseRulesFilterByClassAttackAndPowerThenRankMatches() {
        val names = listOf("Ash Drake", "Ember Wyrm", "Stone Drake", "Cinder Hound", "Young Drake", "Unknown Wisp")
        val page = base.copy(enemies = names.mapIndexed { i, name -> enemy.copy(target = i + 1, name = name) })
        val records = mapOf(
            1 to MonsterRecord(11, "Ash Drake", "Dragonkin", "Fire", 1150, "2026-11-01"),
            2 to MonsterRecord(22, "Ember Wyrm", "Dragonkin", "Fire", 1600, "2026-11-01"),
            3 to MonsterRecord(33, "Stone Drake", "Dragonkin", "Crushing", 2000, "2026-11-01"),
            4 to MonsterRecord(44, "Cinder Hound", "Beast", "Fire", 2100, "2026-11-01"),
            5 to MonsterRecord(55, "Young Drake", "Dragonkin", "Fire", 900, "2026-11-01"))
        val rule = program("""let eligible = family("Dragonkin") and attackType("Fire") and power >= 1000
            |count(default(eligible, false)) >= 1 -> Attack | eligible | power
            |true -> Wait: unknown
        """.trimMargin())
        assertTrue(rule.readsMonsterData)
        assertEquals(RuleTurn.Submit(BattleAction("attack", 2)), rule.next(page, metadata = records))
        assertEquals(RuleTurn.Stop(2, "unknown"), rule.next(page, metadata = records - 1 - 2))
        assertEquals(RuleTurn.Stop(2, "unknown"), rule.next(page))
        assertTrue(program("true -> Attack | attackType(\"Cold\")").readsMonsterData)
        assertTrue(program("true -> Attack | true | -age").readsMonsterData)
        assertFalse(program("# power\ntrue -> Wait: family or attackType").readsMonsterData)
    }

    /** Round-trips visual rules with named round memory and equipment conditions.
     * No inputs. Returns Unit. Callers: JUnit.
     */
    @Test fun visualBlocksKeepChineseMemoryNamesAfterExport() {
        val counter = TacticValue("wave", "回合计数", TacticFormula("default(prior(\"回合计数\"), 0) + 1",
            emptySet(),setOf("回合计数")).parse())
        val vars = RuleVariables(listOf(counter))
        val guards = RuleFields(condition = vars.parse("回合计数 >= 2"), reason = "确认")
        val profile = BattleProgram("test","战法",listOf(RuleBlock(move = Move.Wait, fields = guards),RuleBlock()),
            variables = mapOf("" to vars), worldTags = setOf(HvWorld.Isekai),
            buildTags = setOf("OneHandedMage"), sceneTags = setOf(BattleScene.Tower))
        val imported = BattleProgramFile.decode(BattleProgramFile.encode(profile).inputStream())
        assertTrue(profile.sameContent(imported))
        val rule = program("mainHand(\"Longsword\") and offHand(\"Empty\") and damage(\"Cold\") >= 100 -> Attack")
        assertTrue(rule.readsEquipment)
        assertEquals(RuleTurn.NoAction, rule.next(base))
        assertEquals(RuleTurn.Submit(BattleAction("attack", 1)), rule.next(base.copy(equipment =
            base.equipment!!.copy(bonuses = mapOf("Cold" to 100.0)))))
        val memory = mutableMapOf<String,TacticMemory>()
        assertEquals(RuleTurn.Submit(BattleAction("attack",1)), imported.next(base,memory))
        assertEquals(RuleTurn.Stop(1,"确认"), imported.next(base.copy(turnKey = Any()),memory))
    }

    /** Replays 25 offline reference situations for each 1.9 approval mode and battle scene.
     * No inputs. Returns Unit. Callers: JUnit.
     */
    @Test fun replayReferenceDecisions() {
        val fixtures = org.json.JSONArray(requireNotNull(javaClass.getResource("/battle-tactics/1.9-decisions.json")).readText())
        val failures = mutableListOf<String>()
        val programs = mutableMapOf<String, BattleProgram>()
        for (auto in listOf(false, true)) for (scene in listOf(BattleScene.Tower, BattleScene.Item)) {
            for (i in 0 until fixtures.length()) {
                val row = fixtures.getJSONObject(i)
                val options = row.getJSONObject("input")
                var rules = source.replace("autoRecovery = false", "autoRecovery = " + auto)
                if (options.optBoolean("defendDisabled")) rules = rules.replace("defendMode = 0", "defendMode = -1")
                val page = referencePage(options, scene)
                val visual = programs.getOrPut(rules) {
                    val imported = BattleProgramFile.decode(BattleProgramFile.encode(program(rules)).inputStream())
                    BattleProgramFile.decode(BattleProgramFile.encode(imported).inputStream())
                }
                val result = visual.next(page)
                val actual = when (result) {
                    is RuleTurn.Submit -> {
                        val action = result.action
                        val name = if (action.mode == "attack") "Attack" else (page.items + page.spells + page.skills).find { it.skill == action.skill }?.name ?: action.mode
                        name + if (action.target != 0) " @" + action.target else ""
                    }
                    is RuleTurn.Stop -> "Wait"
                    RuleTurn.NoAction -> "No action"
                }
                val expected = row.getString(if (auto) "auto" else "manual")
                if (actual != expected) failures += "$scene $auto " + row.getString("case") + ": $actual vs $expected"
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** Replays all eight world/approval variants from the 1.5 and 1.8.5 tower and item samples.
     * Their original custom actions supplied the recorded decisions. No inputs. Returns Unit. Callers: JUnit.
     */
    @Test fun earlierTowerAndItemProgramsMatchReferenceTurns() {
        val samples = requireNotNull(javaClass.getResourceAsStream("/battle-tactics/catalog-replays.json.gz")).use {
            java.util.zip.GZIPInputStream(it).bufferedReader().use { reader -> org.json.JSONObject(reader.readText()).getJSONArray("towerReplays") }
        }
        for (i in 0 until samples.length()) {
            val variant = samples.getJSONObject(i)
            val auto = variant.getBoolean("auto")
            val scene = BattleScene.valueOf(variant.getString("scene"))
            var rules = source.replace("autoRecovery = false", "autoRecovery = " + auto)
            if (variant.getString("version") == "1.5") {
                rules = rules.lineSequence().filterNot { it.startsWith("controlFirst and not low and idle and pair") }
                    .joinToString("\n").replace("useBudget = known(baseSP) and sp >= 10 and spirit > 0", "useBudget = false")
                if (!auto) rules = rules.replace("scrollSpark = spark and icon(\"sparklife_scroll\")","scrollSpark = false")
            }
            val profile = BattleProgramFile.decode(BattleProgramFile.encode(program(rules)).inputStream())
            val cases = variant.getJSONArray("cases")
            for (j in 0 until cases.length()) {
                val row = cases.getJSONObject(j)
                val page = referencePage(row.getJSONObject("input"), scene)
                val decision = when (val turn = profile.next(page)) {
                    is RuleTurn.Submit -> {
                        val action = turn.action
                        val chosen = (page.spells + page.skills + page.items).find { it.skill == action.skill }
                        (chosen?.name ?: action.mode.replaceFirstChar(Char::uppercaseChar)) + if (action.target == 0) "" else " @" + action.target
                    }
                    is RuleTurn.Stop -> "Wait"
                    RuleTurn.NoAction -> "No action"
                }
                assertEquals(variant.getString("version") + " $auto $scene " + row.getString("label"),row.getString("decision"), decision)
            }
        }
    }

    /** Reconstructs game facts and legal slots from synthetic scenario [o] in [scene].
     * Returns the same observable turn used to record the reference decisions. Callers: replayReferenceDecisions.
     */
    private fun referencePage(o: org.json.JSONObject, scene: BattleScene): BattlePage {
        val vitals = listOf("Health" to "hp", "Mana" to "mp", "Spirit" to "sp", "Overcharge" to "oc").map { (name, key) ->
            val value = if (key == "oc") o.optDouble(key, 10.0) / 10 else o.optDouble(key, 1.0)
            BattleVital(name, "", value.toFloat())
        }
        val buffs = listOf("Spark of Life", "Heartseeker", "Regen", "Protection", "Hastened", "Shadow Veil", "Absorbing Ward",
            "Regeneration", "Replenishment", "Refreshment").filterNot { it == "Spark of Life" && o.optBoolean("noSpark") }.map {
            BattleEffect(it, "", "9999", "sparklife_scroll".takeIf { _ -> it == "Spark of Life" && o.optBoolean("scrollSpark") })
        } + listOfNotNull(BattleEffect("Cloak of the Fallen", "", "5").takeIf { o.optBoolean("cloak") })
        val count = o.optInt("count", 10)
        val monsters = (1..count).map { slot ->
            val effects = buildList {
                if (o.optBoolean("controlled")) add("Stunned")
                if (o.optBoolean("sleeping") && slot <= 3) add("Asleep")
                if (o.optBoolean("burning")) add("Burning Soul")
                if (o.optBoolean("armor")) add("Penetrated Armor")
                if (o.optBoolean("debuffed")) addAll(listOf("Weakened", "Silenced", "Slowed", "Blinded"))
            }
            enemy.copy(target = slot, name = "Fixture " + (slot - 1), level = (300 + o.optInt("gap", 200)).toString(),
                healthFraction = o.optDouble("monsterHP", 1.0).toFloat(), magicFraction = 1f, spiritFraction = 1f,
                effects = effects.map { BattleEffect(it, "", if (it == "Stunned") "3" else "5") })
        }
        val skills = listOf("Great Cleave", "Rending Blow", "Shatter Strike", "Scan")
        val spells = listOf("Sleep","Weaken","Silence","Slow","Blind","Drain","Paradise Lost","Banishment",
            "Cure","Full-Cure","Regen","Haste","Heartseeker","Protection","Shadow Veil","Spark of Life","Absorb","Spirit Shield")
        val options = (skills + spells).mapIndexed { i, name ->
            BattleActionOption(name, name, "magic", 100 + i, name in skills || i in 4..11,
                !o.optBoolean("noSpells") && !(name in skills.take(3) && o.optBoolean("weaponCooldown")))
        }
        val items = o.optJSONArray("items") ?: org.json.JSONArray()
        return base.copy(scene = scene, difficulty = "PFUDOR", playerLevel = 300.takeUnless { o.optBoolean("noPlayer") },
            playerVitals = vitals, playerEffects = buffs, enemies = monsters,
            remainingCooldowns = if (o.optBoolean("weaponCooldown")) skills.take(3).associateWith { 3 } else emptyMap(),
            spells = options.drop(skills.size), skills = options.take(skills.size),
            items = List(items.length()) { BattleActionOption("slot", items.getString(it), "items", 300 + it, false) },
            round = base.round.copy(current = o.optInt("round", 1), total = if (o.optBoolean("final")) 1 else 100,
                priorRoundsKnown = true, maxHealth = if (o.optBoolean("noDatabase")) emptyMap() else monsters.indices.associateWith { 100000 },
                casts = if (o.optBoolean("priorWeapons")) mapOf("Rending Blow" to 1,"Shatter Strike" to 1,"Attack" to 7) else emptyMap(),
                history = if (o.optBoolean("priorWeapons")) listOf("Attack","Shatter Strike","Rending Blow") else emptyList()))
    }

    /** Routes weapon and elemental readings through all six scenes including precise mage boundaries.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun allBuildsRouteByBothWeaponsAndDamageInEveryScene() {
        val hands = mapOf("OneHanded" to ("Rapier" to "Buckler"), "TwoHanded" to ("Mace" to ""),
            "DualWield" to ("Club" to "Axe"), "Niten" to ("Katana" to "Wakizashi"),
            "Staff" to ("Ebony Staff" to ""), "Unarmed" to ("" to ""))
        for ((family, pair) in hands) for (bonus in listOf(70.0, 70.1, 100.0, 100.1)) {
            val build = when (family) {
                "OneHanded" -> if (bonus > 70) "OneHandedMage" else family
                "TwoHanded", "DualWield", "Niten" -> if (bonus > 100) family + "Mage" else family
                else -> family
            }
            val equipment = BattleEquipment(EquippedHand(pair.first, "501", pair.first.isEmpty()),
                EquippedHand(pair.second, "502", pair.second.isEmpty()), BattleEquipment.schools.associateWith { if (it == "Cold") bonus else 0.0 })
            for (scene in BattleScene.entries.filterNot { it == BattleScene.General }) {
                val page = base.copy(equipment = equipment, scene = scene)
                val text = "scope $build ${scene.name}\nguard damage(\"Cold\") == $bonus\ntrue -> Wait: selected"
                assertEquals(RuleTurn.Stop(1, "selected"), program(text).next(page))
                val otherBuild = if (build == "Staff") "Unarmed" else "Staff"
                assertEquals(RuleTurn.NoAction, program(text.replace("scope $build ", "scope $otherBuild ")).next(page))
                assertEquals(RuleTurn.NoAction, program(text).next(page.copy(scene = null)))
                assertEquals(RuleTurn.NoAction, program(text).next(page.copy(equipment = null)))
            }
        }
    }

    /** Exercises each battle action offered by the editor against a legal and an unavailable control.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun everyEditorActionResolvesThroughItsBattleControl() {
        val gear = base.equipment!!.copy(bonuses = BattleEquipment.schools.associateWith { if (it == "Holy") 65.0 else 0.0 })
        val names = mutableSetOf<String>()
        for (move in Move.entries) for (name in move.choices.ifEmpty { listOf(move.name) }) {
            assertTrue(name, names.add(name))
            val table = program("true -> $name")
            if (move == Move.Wait) {
                assertEquals(RuleTurn.Stop(1), table.next(base))
                continue
            }
            val mode = when (move) {
                Move.Skill, Move.Spell -> "magic"
                Move.Item -> "items"
                else -> move.name.lowercase()
            }
            val actualName = when (name) {
                "Elemental tier 1" -> "Smite"
                "Elemental tier 2" -> "Banishment"
                "Elemental tier 3" -> "Paradise Lost"
                else -> name
            }
            val options = listOf(BattleActionOption("slot", actualName, mode, 11, move.targets(name)))
            val page = base.copy(equipment = gear, controls = listOf(BattleControl(mode, true)),
                items = if (move == Move.Item) options else emptyList(),
                spells = if (move == Move.Spell) options else emptyList(),
                skills = if (move == Move.Skill) options else emptyList())
            val skill = if (mode == "magic" || mode == "items") 11 else 0
            assertEquals(name, RuleTurn.Submit(BattleAction(mode, if (move.targets(name)) 1 else 0, skill)), table.next(page))
            assertEquals(name, RuleTurn.NoAction, table.next(page.copy(controls = emptyList(), items = emptyList(), spells = emptyList(), skills = emptyList())))
        }
        assertEquals(93, names.size)
    }

    /** Uses parsed equipment, original IDs, a non-leading school and an enemy name pattern to cast a tier spell.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun equipmentFixtureSelectsTheWeaponAndElementalAction() {
        val html = requireNotNull(javaClass.getResource("/character-sections/equipment.html")).readText()
        val equipment = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent).battleEquipment!!
        val page = base.copy(equipment = equipment, spells = listOf(BattleActionOption("w", "Storms of Njord", "magic", 42, true)))
        val table = program("""scope Staff Any
            |guard mainHand("Willow Staff") and mainHand("303429104") and offHand("Empty") and damage("Dark") == 77
            |element("Wind") and bonus == 399.8 -> Elemental tier 3 | matches("^Dra.*on$")
        """.trimMargin())
        assertEquals(RuleTurn.Submit(BattleAction("magic", 1, 42)), table.next(page))
        val example = program(requireNotNull(javaClass.getResource("/battle-tactics/weapon_magic.rules")).readText())
        assertEquals(RuleTurn.Submit(BattleAction("magic", 1, 42)), example.next(page.copy(enemies = (1..3).map { enemy.copy(target = it) })))
        val changed = page.copy(skills = listOf(BattleActionOption("s", "Shield Bash", "magic", 55, true, enabled = false)))
        assertEquals("OneHanded", changed.battleStyle)
        assertNull(changed.currentEquipment)
        assertEquals(RuleTurn.NoAction, table.next(changed))
    }

    /** Confirms both weapon skills keep their target group across a zero-time item.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun rendAndShatterKeepTheirGroupThroughAnItem() {
        val table = program(source)
        val memory = mutableMapOf<String, TacticMemory>()
        val opening = referencePage(org.json.JSONObject(), BattleScene.Item)
        assertEquals(RuleTurn.Submit(BattleAction("magic", 8, 101)), table.next(opening, memory))
        val afterRend = opening.copy(turnKey = Any(), lastTarget = 8, round = opening.round.observe(listOf("You use Rending Blow.")),
            enemies = opening.enemies.map { if (it.target < 6) it else it.copy(effects = listOf(BattleEffect("Penetrated Armor", "", "5"))) },
            playerVitals = opening.playerVitals.map { if (it.name == "Mana") it.copy(fraction = .5f) else it },
            items = listOf(BattleActionOption("gem", "Mana Gem", "items", 7, false)))
        assertEquals(RuleTurn.Submit(BattleAction("items", skill = 7)), table.next(afterRend, memory))
        val afterItem = afterRend.copy(turnKey = Any(), lastTarget = null, items = emptyList(),
            round = afterRend.round.observe(listOf("You use Mana Gem.")))
        assertEquals(RuleTurn.Submit(BattleAction("magic", 8, 102)), table.next(afterItem, memory))
    }

    /** Checks the scan reference through a gem, two defends, and the final cleave.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun scanAndDefendThroughSupply() {
        val table = program(source)
        val memory = mutableMapOf<String, TacticMemory>()
        val page = referencePage(org.json.JSONObject("""{"count":1,"monsterHP":0.1,"round":3}"""), BattleScene.Tower)
        val initial = page.copy(controls = page.controls + BattleControl("defend", true),
            playerEffects = page.playerEffects.map { it.copy(duration = when (it.name) {
                "Protection" -> "70"
                "Spark of Life" -> "permanent"
                else -> "50"
            }) })
        assertEquals(RuleTurn.Submit(BattleAction("magic", 1, 103)), table.next(initial, memory))
        val scanned = initial.copy(turnKey = Any(), lastTarget = 1, round = initial.round.observe(listOf("Scanning Fixture 0")),
            playerEffects = initial.playerEffects.map { if (it.name == "Protection") it.copy(duration = "69") else it },
            playerVitals = initial.playerVitals.map { if (it.name == "Mana") it.copy(fraction = .6f) else it },
            items = listOf(BattleActionOption("gem", "Mana Gem", "items", 7, false)))
        assertEquals(RuleTurn.Submit(BattleAction("items", skill = 7)), table.next(scanned, memory))
        val resupplied = scanned.copy(turnKey = Any(), items = emptyList(), lastTarget = null,
            round = scanned.round.observe(listOf("You use Mana Gem.")))
        val defend = RuleTurn.Submit(BattleAction("defend"))
        assertEquals(defend, table.next(resupplied, memory))
        val first = resupplied.copy(turnKey = Any(), round = resupplied.round.observe(listOf("Defending.")),
            playerEffects = resupplied.playerEffects + BattleEffect("Defending", "", "0"))
        assertEquals(defend, table.next(first, memory))
        val second = first.copy(turnKey = Any(), round = first.round.observe(listOf("Defending.")),
            playerEffects = resupplied.playerEffects + BattleEffect("Defending", "", "1"))
        assertEquals(RuleTurn.Submit(BattleAction("magic", 1, 100)), table.next(second, memory))
    }

    /** Ensures invalid rules identify their line before saving and never become unconditional. Callers: JUnit. */
    @Test fun malformedRulesAreRejected() {
        for (line in listOf("nonexistent -> Attack", "true -> Undefined", "hp < -> Attack", "true -> Cure | slot > 1")) {
            assertEquals(2, assertThrows(TacticInputError::class.java) { program("# example\n" + line) }.line)
        }
    }
}
