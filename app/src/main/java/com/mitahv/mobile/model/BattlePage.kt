package com.mitahv.mobile.model

data class ArenaPage(
    val postToken: String,
    val challenges: List<ArenaChallenge>,
    val emptyMessage: String = "",
)

data class ArenaChallenge(
    val id: Int?,
    val name: String,
    val highestClear: String,
    val minimumLevel: String,
    val rounds: String,
    val experienceMultiplier: String,
    val entryCost: String,
    val clearBonus: String,
    val availabilityInfo: String,
    val available: Boolean,
)

data class BattlePage(
    val token: String,
    val playerVitals: List<BattleVital>,
    val enemies: List<BattleEnemy>,
    val quickActions: List<BattleActionOption>,
    val skills: List<BattleActionOption>,
    val spells: List<BattleActionOption>,
    val items: List<BattleActionOption>,
    val log: List<String>,
    val completion: String,
    val experienceBarWidth: Float,
    val scene: BattleScene? = null,
    val round: BattleRoundFacts = BattleRoundFacts(),
    val encounterKey: Any = Any(), // Retained across pane updates and a confirmed next-round request.
    val turnKey: Any = Any(),
    val playerEffects: List<BattleEffect> = emptyList(),
    val controls: List<BattleControl> = emptyList(),
    val isComplete: Boolean = false,
    private val completionControl: BattleContinuation? = null,
    val completionLines: List<String> = emptyList(),
    val itemText: Map<String, BattleItemText> = emptyMap(),
    val remainingCooldowns: Map<String, Int> = emptyMap(),
    val difficulty: String? = null,
    val lastTarget: Int? = null,
    val world: HvWorld = HvWorld.Persistent,
    val playerLevel: Int? = null,
    val equipment: BattleEquipment? = null,
    val monsterEffects: Map<Int, List<BattleEffect>> = emptyMap(),
) {
    // Response metadata is separate from the visible field and its equality contract.
    internal var logTurns: List<List<String>> = emptyList()

    private var submittedAtMs: Long? = null
    private var autoRunKey: Any? = null
    internal var turnIntervalMs: Long? = null
        private set

    /** Records the submission gap on a confirmed reply before publishing this page.
     * @param previous BattlePage that initiated the action.
     * @param startedMs Long monotonic time in milliseconds when the client submitted it.
     * @param runKey Any? identifying one uninterrupted automatic run, or null for manual play.
     * @return Unit. Full page loads and transitions start without a measurement.
     * Callers: MainActivity.kt:ObeliskApp.submitBattleAction and BattleTurnIntervalTest.
     */
    internal fun recordConfirmedTurn(previous: BattlePage, startedMs: Long, runKey: Any?) {
        if (encounterKey !== previous.encounterKey || round.current != previous.round.current ||
            round.floor != previous.round.floor) return
        submittedAtMs = startedMs
        autoRunKey = runKey
        if (previous.autoRunKey === runKey) turnIntervalMs = previous.submittedAtMs?.let { startedMs - it }
    }

    // These exact fragments describe this instance's parsed lists. A copy can replace a list
    // or enrich the item dictionary, so copy() intentionally starts with no recorded fragments.
    internal var parsedPaneHtml: Map<String, String> = emptyMap()

    private val skillStyle = BattleEquipment.skillStyle(skills)
    val battleStyle = skillStyle ?: equipment?.style
    val currentEquipment = equipment?.takeUnless { skillStyle != null && it.style != null && it.style != skillStyle }
    val battleBuild: String? get() = when (val style = battleStyle) {
        "OneHanded", "TwoHanded", "DualWield", "Niten" -> currentEquipment?.maximum?.let {
            if (it > (if (style == "OneHanded") 70 else 100)) style + "Mage" else style
        }
        else -> style
    }

    // A reload ends a single-round encounter. The entry route can supply the scene after HTML parsing.
    val continuation = completionControl?.takeUnless { scene == BattleScene.Encounter && it.isNextRound }
    val canContinue: Boolean get() = continuation != null
    val isFinalResult: Boolean get() = isComplete && continuation?.isNextRound != true
    /** Looks up status history only for a full monster pane.
     * @param enemy BattleEnemy on this turn.
     * @return List of observed effects for this target. Callers: TacticFrame, BattleProgramTest.
     */
    internal fun effectsOf(enemy: BattleEnemy): List<BattleEffect> =
        if (enemy.targetable && enemy.effects.size == 6) monsterEffects[enemy.target] ?: enemy.effects else enemy.effects
}

/** A missing GET action means the official continue control reloads the current battle URL. */
data class BattleContinuation(
    val label: String,
    val action: NativeAction? = null,
    val destination: HvRoute? = null,
) {
    val isNextRound: Boolean get() = action == null && destination == null
}

data class BattleItemText(val name: String, val descriptionHtml: String)

data class BattleVital(val name: String, val value: String, val fraction: Float, val measured: Boolean = true)

data class BattleEnemy(
    val target: Int,
    val name: String,
    val level: String,
    val healthFraction: Float,
    val magicFraction: Float? = null,
    val spiritFraction: Float? = null,
    val effects: List<BattleEffect> = emptyList(),
    val targetable: Boolean = false,
    val healthMeasured: Boolean = true,
    internal val bitmapName: String? = null,
    /** Explicit #RRGGBB outline on this slot in the battle pane, independent of monster records. */
    val borderRgb: Int? = null,
)

data class BattleEffect(val name: String, val description: String, val duration: String,
    val iconKey: String? = null, val unknownStack: Boolean = false)

data class BattleControl(val mode: String, val enabled: Boolean, val selected: Boolean = false)

data class BattleActionOption(
    val id: String,
    val name: String,
    val mode: String,
    val skill: Int,
    val targetsEnemy: Boolean,
    val enabled: Boolean = true,
    val description: String = "",
    val manaCost: Int? = null,
    val chargeCost: Int? = null,
    val cooldown: Int? = null,
    val group: String = "",
    val iconKey: String? = null,
    val itemId: Int? = null,
)

data class BattleAction(
    val mode: String,
    val target: Int = 0,
    val skill: Int = 0,
)
