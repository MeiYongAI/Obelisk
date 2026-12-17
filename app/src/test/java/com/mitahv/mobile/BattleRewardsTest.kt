package com.mitahv.mobile

import com.mitahv.mobile.data.BattleTotals
import org.junit.Assert.assertEquals
import org.junit.Test

class BattleRewardsTest {
    /** 验证同名收支合并、品质排序和易与装备混淆的材料。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun groupedDrops() {
        val stats = BattleTotals()
        val names = listOf("Legendary Rapier of Slaughter", "Peerless Rapier of Slaughter", "Legendary Weapon Core",
            "Mana Potion", "Soul Fragment", "Monster Chow", "Rarity Figurine", "Precursor Artifact", "Noodly Appendage",
            "Crystal of Vigor", "Unknown relic")
        stats.record(names.map { "You received a [$it]" }, false)
        stats.record(listOf("You use Mana Potion."), true)
        stats.record(listOf("You use Health Potion."), true)
        val groups = stats.rewardGroups()
        assertEquals(RewardGroup.entries.toList(), groups.keys.toList())
        assertEquals(names.take(2).reversed(), groups[RewardGroup.Equipment])
        assertEquals(listOf("Legendary Weapon Core"), groups[RewardGroup.Material])
        assertEquals(listOf("Mana Potion", "Health Potion"), groups[RewardGroup.Consumable])
        assertEquals(names.size + 1, groups.values.flatten().size)
    }
}
