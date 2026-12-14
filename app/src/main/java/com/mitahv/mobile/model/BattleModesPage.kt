package com.mitahv.mobile.model

sealed interface BattleModesPage {
    val messages: List<String>

    data class RingOfBlood(
        val tokenBalance: String,
        val challenges: List<BattleModesChallenge>,
        override val messages: List<String>,
        val emptyMessage: String = "",
    ) : BattleModesPage

    data class GrindFest(
        val rounds: String,
        val staminaCost: String,
        val rules: List<String>,
        val start: NativeAction?,
        override val messages: List<String>,
    ) : BattleModesPage

    data class Tower(
        val ranking: String,
        val floor: String,
        val difficulty: String,
        val attempts: String,
        val clears: String,
        val rules: List<String>,
        val start: NativeAction?,
        override val messages: List<String>,
    ) : BattleModesPage {
        // Keep the server lines intact for display when they contain more than the known figures.
        private val floorParts = towerFloor.matchEntire(floor)?.groupValues
        private val difficultyParts = towerDifficulty.matchEntire(difficulty)?.groupValues
        val floorNumber = floorParts?.get(1)?.toIntOrNull()
        val rounds = floorParts?.get(2).orEmpty()
        val difficultyName = difficultyParts?.get(1) ?: difficulty
        val monsterLevel = difficultyParts?.get(2).orEmpty()
        val attemptProgress = towerProgress(attempts)
        val clearProgress = towerProgress(clears)
    }

    data class ItemWorld(
        val filters: List<BattleModesFilter>,
        val equipment: List<BattleModesEquipment>,
        override val messages: List<String>,
    ) : BattleModesPage
}

private val towerFloor = Regex("""(\d+)(?:\s*\(([\d,]+)\s+Rounds?\))?""", RegexOption.IGNORE_CASE)
private val towerDifficulty = Regex("""(.+?),\s*Monster Level\s+([\d,]+)""", RegexOption.IGNORE_CASE)
private val towerCounter = Regex("""(\d+)\s*/\s*(\d+)""")

/**
 * Reads a daily counter without inferring a quota from absent or non-numeric text.
 * @param value Server [String] for daily attempts or clears.
 * @return [Float] fraction in 0..1, or null when the counter has no usable scale.
 * Callers: BattleModesPage.kt:BattleModesPage.Tower.attemptProgress and clearProgress.
 */
private fun towerProgress(value: String): Float? {
    val counts = towerCounter.matchEntire(value)?.groupValues ?: return null
    val used = counts[1].toIntOrNull() ?: return null
    val limit = counts[2].toIntOrNull() ?: return null
    return if (limit > 0 && used <= limit) used.toFloat() / limit else null
}

data class BattleModesChallenge(
    val name: String,
    val highestClear: String,
    val minimumLevel: String,
    val rounds: String,
    val experienceMultiplier: String,
    val entryCost: String,
    val clearBonus: String,
    val status: String,
    val start: NativeAction?,
)

data class BattleModesFilter(val name: String, val selected: Boolean, val action: NativeAction)

data class BattleModesMaterial(val name: String, val required: Long, val owned: Long)

data class BattleModesEquipment(
    val id: String,
    val name: String,
    val group: String,
    val tier: String,
    val worldLevel: String,
    val rounds: String,
    val monsterLevel: String,
    val difficulty: String,
    val materials: List<BattleModesMaterial>,
    val selectable: Boolean,
    val unavailableReason: String?,
    val start: NativeAction?,
    val equipmentDetails: String = "",
    val originalEquipmentName: String? = null,
    val readout: EquipmentReadout? = null,
)
