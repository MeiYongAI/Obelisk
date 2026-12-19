package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import org.junit.Assert.*
import org.junit.Test

class BattleMonsterFactsTest {
    @Test fun sixthEffectPreservesHiddenEffectsFromTheLogUntilTheyExpire() {
        val old = (1..5).map { BattleEffect("Effect $it","","8") }
        val target = BattleEnemy(1,"Dragon","300",1f,effects=old,targetable=true)
        val saved = monsterEffectHistory(emptyMap(),listOf(target),emptyList())
        val six = target.copy(effects = old.drop(1).map { it.copy(duration="6") } + listOf(BattleEffect("Slow","","5"),BattleEffect("Weaken","","5")))
        val added = monsterEffectHistory(saved,listOf(six),listOf("Dragon gains the effect Asleep."))
        assertEquals("6",added[target.target]!!.first { it.name=="Effect 1" }.duration)
        assertTrue(added[target.target]!!.first { it.name=="Asleep" }.unknownStack)
        val expired = monsterEffectHistory(added,listOf(six),listOf("The effect Effect 1 on Dragon has expired.","Dragon has been roused from its sleep."))
        assertEquals(six.effects.toSet(),expired[target.target]!!.toSet())
        assertTrue(monsterEffectHistory(expired,listOf(target.copy(effects=emptyList())),emptyList()).isEmpty())
    }
}
