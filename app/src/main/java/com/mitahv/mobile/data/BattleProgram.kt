package com.mitahv.mobile.data

import com.mitahv.mobile.R
import com.mitahv.mobile.model.*
import java.util.UUID

internal enum class Reading(val label: Int, val vital: String? = null) {
    Health(R.string.block_health, "Health"), Mana(R.string.block_mana, "Mana"),
    Spirit(R.string.block_spirit, "Spirit"), Charge(R.string.block_charge, "Overcharge"),
    Enemies(R.string.block_enemies), Round(R.string.block_round)
}

internal enum class Comparison(val label: Int) { Below(R.string.block_below), AtLeast(R.string.block_at_least) }
internal enum class Aim(val label: Int) { First(R.string.block_first), Lowest(R.string.block_lowest), Last(R.string.block_last) }
private val supportiveSpells = listOf(
        "Cure", "Full-Cure", "Regen", "Haste", "Protection", "Absorb", "Shadow Veil", "Spark of Life",
        "Spirit Shield", "Heartseeker", "Arcane Focus",
    )
internal enum class Move(val label: Int, val choices: List<String> = emptyList()) {
    Attack(R.string.block_attack), Item(R.string.block_item, listOf(
        "Mystic Gem", "Health Gem", "Health Draught", "Health Potion", "Health Elixir", "Mana Gem",
        "Mana Draught", "Mana Potion", "Mana Elixir", "Spirit Gem", "Spirit Draught", "Spirit Potion",
        "Spirit Elixir", "Last Elixir", "Infusion of Flames", "Infusion of Frost", "Infusion of Storms",
        "Infusion of Lightning", "Infusion of Divinity", "Infusion of Darkness", "Scroll of Swiftness",
        "Scroll of Protection", "Scroll of the Avatar", "Scroll of Absorption", "Scroll of Shadows",
        "Scroll of Life", "Scroll of the Gods", "Caffeinated Candy", "Energy Drink", "Flower Vase",
        "Bubble-Gum",
    )),
    Skill(R.string.block_skill, listOf(
        "Shield Bash", "Vital Strike", "Merciful Blow", "Iris Strike", "Backstab", "Frenzied Blows",
        "Great Cleave", "Rending Blow", "Shatter Strike", "Skyward Sword", "Concussive Strike", "Flee",
        "Scan", "FUS RO DAH", "Orbital Friendship Cannon",
    )),
    Spell(R.string.block_spell, supportiveSpells + listOf("Elemental tier 1", "Elemental tier 2", "Elemental tier 3") + listOf(
        "Fiery Blast", "Inferno", "Flames of Loki", "Freeze", "Blizzard", "Fimbulvetr", "Gale",
        "Downburst", "Storms of Njord", "Shockblast", "Chained Lightning", "Wrath of Thor", "Smite",
        "Banishment", "Paradise Lost", "Corruption", "Disintegrate", "Ragnarok", "Drain", "Weaken",
        "Imperil", "Slow", "Sleep", "Confuse", "Blind", "Silence", "Immobilize", "MagNet",
    )),
    Defend(R.string.block_defend), Focus(R.string.block_focus), Wait(R.string.block_wait),
    Spirit(R.string.tactic_stance);

    /** Indicates whether action [name] needs a monster selector. Callers: RuleBlock and ActionDialog. */
    fun targets(name: String): Boolean = when (this) {
        Attack -> true
        Skill -> name != "Flee"
        Spell -> name !in supportiveSpells
        else -> false
    }
}

internal data class AvailableMove(val mode: String, val skill: Int, val targetsEnemy: Boolean) {
    /** Builds a submission for server target [target]. Callers: RuleBlock and RuleEvaluator.select. */
    fun at(target: Int) = BattleAction(mode, target, skill)
}

/** Resolves [move] and [name] to a currently enabled control or slot. Callers: RuleBlock and RuleEvaluator.select. */
internal fun BattlePage.actionFor(move: Move, name: String): AvailableMove? {
    val options = when (move) {
        Move.Skill -> skills
        Move.Spell -> spells
        Move.Item -> items
        Move.Wait -> return null
        else -> {
            val mode = move.name.lowercase()
            return if (controls.any { it.mode == mode && it.enabled }) AvailableMove(mode, 0, move == Move.Attack) else null
        }
    }
    val mode = if (move == Move.Item) "items" else "magic"
    val resolved = actionName(name) ?: return null
    val option = (options.asSequence() + quickActions.asSequence()).firstOrNull {
        it.name == resolved && it.mode == mode && it.enabled && it.skill > 0
    } ?: return null
    return AvailableMove(mode, option.skill, option.targetsEnemy)
}

private val elementalSpells = mapOf(
    "Fire" to listOf("Fiery Blast", "Inferno", "Flames of Loki"), "Cold" to listOf("Freeze", "Blizzard", "Fimbulvetr"),
    "Wind" to listOf("Gale", "Downburst", "Storms of Njord"), "Elec" to listOf("Shockblast", "Chained Lightning", "Wrath of Thor"),
    "Holy" to listOf("Smite", "Banishment", "Paradise Lost"), "Dark" to listOf("Corruption", "Disintegrate", "Ragnarok")
)

/** Resolves a strongest-element tier [name] to a concrete spell when the equipped school is observed.
 * Returns the original name for all other actions. Callers: actionFor and TacticFrame.named.
 */
internal fun BattlePage.actionName(name: String): String? =
    if (!name.startsWith("Elemental tier ")) name else name.last().digitToIntOrNull()?.let { elementalSpells[currentEquipment?.element]?.getOrNull(it - 1) }

internal data class Predicate(val reading: Reading = Reading.Health, val comparison: Comparison = Comparison.Below, val value: Int = 40) : java.io.Serializable {
    init { require(value >= 0 && (reading.vital == null || value <= 100)) }

    /** Tests [page] against this threshold. Returns false for an unobserved reading. Callers: BattleProgram.next. */
    fun matches(page: BattlePage): Boolean {
        val number = when (reading) {
            Reading.Enemies -> page.enemies.count { it.targetable }.toFloat()
            Reading.Round -> page.round.current?.toFloat()
            else -> page.playerVitals.firstOrNull { it.measured && it.name == reading.vital }?.fraction?.times(100)
        } ?: return false
        return when (comparison) {
            Comparison.Below -> number < value
            Comparison.AtLeast -> number >= value
        }
    }
}

internal data class RuleBlock(
    val id: String = UUID.randomUUID().toString(),
    val conditions: List<Predicate> = emptyList(),
    val move: Move = Move.Attack,
    val choice: String = "",
    val aim: Aim = Aim.First,
    val fields: RuleFields = RuleFields(),
    val group: String = "",
    val enabled: Boolean = true,
    val layout: Map<Int, NodeShift> = emptyMap(),
) {
    val hasTargetSelector: Boolean get() = move.targets(choice)
    init { require(if (move.choices.isEmpty()) choice.isEmpty() else choice in move.choices) }
    val row = TacticRow(fields.condition, move, choice.ifEmpty { move.name }, fields.target,
        fields.scores.ifEmpty { when (aim) {
            Aim.First -> emptyList()
            Aim.Last -> listOf(TacticExpr.Field("slot"))
            Aim.Lowest -> listOf(TacticExpr.Call("neg", listOf(TacticExpr.Field("targetHP"))))
        } }, fields.reason)

    /** Resolves [page] at position [number] using its selected action and target.
     * Returns a legal move, a manual step, or null to try the next block. Callers: BattleProgram.next.
     */
    fun resolve(page: BattlePage, number: Int): RuleTurn? {
        if (move == Move.Wait) return RuleTurn.Stop(number)
        val option = page.actionFor(move, choice) ?: return null
        val target = if (!option.targetsEnemy) 0 else {
            val enemies = page.enemies.filter { it.targetable }
            when (aim) {
                Aim.First -> enemies.firstOrNull()
                Aim.Last -> enemies.lastOrNull()
                Aim.Lowest -> enemies.filter { it.healthMeasured }.minByOrNull { it.healthFraction }
            }?.target ?: return null
        }
        return RuleTurn.Submit(option.at(target))
    }
}

internal sealed interface RuleTurn {
    data class Submit(val action: BattleAction) : RuleTurn
    data class Stop(val number: Int, val message: String = "") : RuleTurn
    data object NoAction : RuleTurn
}

/** Required configuration fields in the order used by the editor. */
internal enum class ProgramField { Name, World, Build, Scene }

internal data class BattleProgram(val id: String, val name: String, val blocks: List<RuleBlock>,
    val variables: Map<String, RuleVariables> = emptyMap(),
    val worldTags: Set<HvWorld> = emptySet(), val buildTags: Set<String> = emptySet(),
    val sceneTags: Set<BattleScene> = emptySet()) {
    init {
        require(buildTags.all { it in BattleEquipment.builds })
        require(BattleScene.General !in sceneTags || sceneTags.size == 1)
    }

    /** Toggles the author tag [scene] (BattleScene). General and specific scenes are mutually exclusive.
     * Returns the updated BattleProgram draft. Callers: BattleProgramTags.kt:ProgramFieldEditor and BattleProgramTest.
     */
    fun toggleSceneTag(scene: BattleScene): BattleProgram {
        val tags = when {
            scene in sceneTags -> sceneTags - scene
            scene == BattleScene.General -> setOf(scene)
            else -> sceneTags - BattleScene.General + scene
        }
        return copy(sceneTags = tags)
    }

    val missingFields = buildList {
        if (name.isBlank()) add(ProgramField.Name)
        if (worldTags.isEmpty()) add(ProgramField.World)
        if (buildTags.isEmpty()) add(ProgramField.Build)
        if (sceneTags.isEmpty()) add(ProgramField.Scene)
    }
    val canSave = missingFields.isEmpty()
    // Pausing every rule must preserve both manual selection and automatic bindings.
    val canApply = canSave && blocks.isNotEmpty()
    private val active = blocks.filter { it.enabled }
    val enabledCount = active.size
    private val groups = active.map { it.group }.distinct().mapNotNull(variables::get)
    val usesRuleFrames = groups.isNotEmpty() || active.any { it.fields != RuleFields() }
    private val expressions = active.flatMap { listOfNotNull(it.fields.condition, it.fields.target) + it.fields.scores } +
        groups.flatMap { group -> group.values.map { it.expr } + group.guards }
    val readsMonsterData = expressions.any { it.readsMonsterData }
    val readsEquipment = active.any { block -> block.choice.startsWith("Elemental tier ") ||
        block.fields.build != null } || expressions.any { it.usesEquipment() }
    /** Compares editable values with [original], ignoring local row identifiers and inactive targets.
     * Returns true when saving would preserve the rules, name and author tags. Callers: BattleProgramScreen.
     */
    fun sameContent(original: BattleProgram?): Boolean {
        if (original == null || name.trim() != original.name.trim() || blocks.size != original.blocks.size ||
            variables != original.variables || worldTags != original.worldTags || buildTags != original.buildTags ||
            sceneTags != original.sceneTags) return false
        return blocks.indices.all { i ->
            val block = blocks[i]
            val previous = original.blocks[i]
            block.conditions == previous.conditions && block.fields == previous.fields && block.group == previous.group &&
                block.enabled == previous.enabled && block.layout == previous.layout &&
                block.move == previous.move && block.choice == previous.choice &&
                (!block.hasTargetSelector || block.aim == previous.aim)
        }
    }

    /** Chooses the first enabled match for [page] (BattlePage), using [memory] (MutableMap<String, TacticMemory>)
     * and [metadata] (Map<Int, MonsterRecord>). Returns RuleTurn with the original rule number for a stop.
     * Callers: RunBattleTurns, battle program and graph tests.
     */
    fun next(page: BattlePage, memory: MutableMap<String, TacticMemory> = mutableMapOf(), metadata: Map<Int, MonsterRecord> = emptyMap()): RuleTurn {
        if (page.isComplete || page.token.isBlank() || page.enemies.none { it.targetable }) return RuleTurn.NoAction
        val frames = mutableMapOf<String, TacticFrame?>()
        blocks.forEachIndexed { index, block ->
            if (!block.enabled || !block.conditions.all { it.matches(page) }) return@forEachIndexed
            val fields = block.fields
            if (fields.build != null && fields.build != page.battleBuild || fields.scene != null && fields.scene != page.scene) return@forEachIndexed
            val group = variables[block.group]
            if (fields != RuleFields() || group != null) {
                val evaluator = (group ?: emptyVariables).evaluator
                if (!frames.containsKey(block.group)) frames[block.group] =
                    evaluator.prepare(page, memory.getOrPut("variables:" + block.group, ::TacticMemory), metadata)
                frames[block.group]?.let { frame -> evaluator.select(block.row, frame, page, index + 1) }?.let { return it }
            } else block.resolve(page, index + 1)?.let { return it }
        }
        return RuleTurn.NoAction
    }

}

internal val emptyVariables = RuleVariables()
