package com.mitahv.mobile

import com.mitahv.mobile.data.BattleTotals

/** 收支明细的展示顺序。 */
internal enum class RewardGroup(val title: Int) {
    Equipment(R.string.stats_equipment), Consumable(R.string.stats_consumable), Material(R.string.stats_material),
    Token(R.string.stats_token), Food(R.string.stats_food), Figurine(R.string.stats_figurine),
    Artifact(R.string.stats_artifact), Trophy(R.string.stats_trophy), Crystal(R.string.stats_crystal), Other(R.string.stats_other),
}

private val trophies = setOf(
    "ManBearPig Tail", "Holy Hand Grenade of Antioch", "Mithra's Flower", "Dalek Voicebox", "Lock of Blue Hair",
    "Bunny-Girl Costume", "Hinamatsuri Doll", "Broken Glasses", "Black T-Shirt", "Sapling", "Unicorn Horn", "Noodly Appendage",
)

/** 按游戏原名识别有专名的战利品和通用战利品。
 * @param name String，未翻译的物品名。
 * @return Boolean，是否属于战利品。
 * Callers: BattleRewards.kt:rewardGroup、ItemArtwork.kt:itemDrawable。
 */
internal fun isTrophyName(name: String): Boolean =
    name in trophies || name.endsWith(" Charm") || name.endsWith(" Trophy")

/** 根据服务器原名归类，避免语言切换影响同名物品合并。
 * @param name 未翻译的物品名。@return 收支分组。Callers: BattleTotals.rewardGroups、battleLogItem、MailAttachmentPicker。
 */
internal fun rewardGroup(name: String): RewardGroup = when {
    parseEquipmentName(name) != null -> RewardGroup.Equipment
    name.startsWith("Crystal of ") -> RewardGroup.Crystal
    name.endsWith(" Figurine") -> RewardGroup.Figurine
    name.endsWith(" Artifact") -> RewardGroup.Artifact
    isTrophyName(name) -> RewardGroup.Trophy
    name == "Token of Blood" || name.endsWith(" Token") || name == "Soul Fragment" || name == "Soul Fragments" -> RewardGroup.Token
    name == "Monster Chow" || name == "Monster Edibles" || name == "Monster Cuisine" || name == "Happy Pills" -> RewardGroup.Food
    name.endsWith(" Potion") || name.endsWith(" Draught") || name.endsWith(" Elixir") || name.endsWith(" Shard") ||
        name.startsWith("Infusion of ") || name.startsWith("Scroll of ") || name == "World Seed" || name == "Flower Vase" ||
        name == "Bubble-Gum" || name == "Bubble Gum" || name == "Energy Drink" || name == "Caffeinated Candy" -> RewardGroup.Consumable
    name.startsWith("Binding of ") || name.startsWith("Scrap ") || "-Grade " in name || name.endsWith(" Core") ||
        name.endsWith(" Catalyst") || name in materials -> RewardGroup.Material
    else -> RewardGroup.Other
}

private val materials = setOf("Cloth", "Leather", "Wood", "Metals", "Energy Cell", "Shade Fragment", "Crystallized Phazon",
    "Soul Stone", "Repurposed Actuator", "Defense Matrix Modulator")

/** 合并掉落和使用的物品，装备优先按品质降序，同品质按数量和名称排序。
 * @receiver 单场或筛选后的累计收支。@return 仅包含非空分组的有序物品名。Callers: BattleReportContent、BattleHistoryContent、BattleRewardsTest。
 */
internal fun BattleTotals.rewardGroups(): Map<RewardGroup, List<String>> =
    (loot.keys + consumed.keys).groupBy { if (it in consumed) RewardGroup.Consumable else rewardGroup(it) }
        .toSortedMap().mapValues { (group, names) ->
            names.sortedWith(compareByDescending<String> {
                if (group == RewardGroup.Equipment) EquipmentNameTone.valueOf(it.substringBefore(' ')).ordinal else 0
            }.thenByDescending { loot[it] ?: 0L }.thenBy { it })
        }
