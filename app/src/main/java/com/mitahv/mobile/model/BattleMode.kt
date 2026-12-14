package com.mitahv.mobile.model

enum class BattleScene {
    General, Arena, Encounter, Colosseum, Battle1000, Item, Tower;

    companion object {
        private val oneRound = Regex("""\(Round\s+1\s*/\s*1\)""", RegexOption.IGNORE_CASE)
        fun fromLog(lines: List<String>): BattleScene? = lines.firstNotNullOfOrNull { line ->
            if (!line.startsWith("Initializing ")) return@firstNotNullOfOrNull null
            val start = line.removePrefix("Initializing ")
            when {
                start.startsWith("arena challenge", true) -> if (oneRound.containsMatchIn(start)) Colosseum else Arena
                start.startsWith("random encounter", true) -> Encounter
                start.startsWith("Grindfest", true) -> Battle1000
                start.startsWith("Item World", true) -> Item
                start.startsWith("The Tower", true) -> Tower
                else -> null
            }
        }
    }
}
