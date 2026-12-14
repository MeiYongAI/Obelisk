package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import org.junit.Assert.*
import org.junit.Test

class MonsterLabToolsTest {
    private fun snapshot(name: String): MonsterDetail {
        val html = requireNotNull(javaClass.getResource("/monster-lab/$name.html")).readText()
        return MonsterLabParser.parse(html, HvWorld.Persistent, slot(1)).monsterDetail()
    }

    private fun slot(index: Int) = HvRoute.MonsterLab.url(HvWorld.Persistent).newBuilder()
        .addQueryParameter("slot", index.toString()).build()

    @Test fun realAttributePagesSupplyRecordsRanksAndUpgradeCosts() {
        val monster = snapshot("slot")
        assertEquals("10", monster.wins)
        assertEquals("1", monster.kills)
        val crystals = monster.upgrades.filter { it.key.startsWith("crystal-") }
        assertEquals(12, crystals.size)
        assertEquals(1067, monsterPower(crystals.take(6).map { it.rank }, crystals.drop(6).map { it.rank }))
        assertEquals(58480L, crystals[2].nextCost)
        val zero = snapshot("unnamed-slot").upgrades.filter { it.key.startsWith("crystal-") }
        assertEquals(List(12) { 0 }, zero.map { it.rank })
    }

    @Test fun powerAndCrystalCostIncludeEveryIntermediateRank() {
        assertEquals(0, monsterPower(List(6) { 0 }, List(6) { 0 }))
        assertEquals(1008, monsterPower(List(6) { 16 }, List(6) { 30 }))
        assertEquals(2250, monsterPower(List(6) { 25 }, List(6) { 50 }))
        assertEquals(58480L, monsterCrystalCost(false, 16))
        val target = target(1).upgrade
        assertEquals(50L, target.cost(1))
        assertEquals((0..4).sumOf { monsterCrystalCost(false, it) }, target.cost(5))
        assertNull(target.copy(rank = 23).cost(5))
        assertNull(target.copy(nextCost = 55).cost(5))
    }

    @Test fun calculatorMatchesHvutPresetsAndFractionalPower() {
        val expected = listOf(250.0, 502.5, 750.0, 1003.5, 1253.0, 1502.5, 1750.0, 2250.0)
        assertEquals(expected, powerPresets.values.map { PowerBuild(1, "", 1, it).power })
        val build = decodePowerBuilds(null).single()
        assertEquals(6194L, build.crystals(false))
        assertEquals(5862L, build.crystals(true))
        assertEquals(3097L, averageCrystalCost(build.crystals(false) * 3))
        assertEquals(55L, averageCrystalCost(build.crystals(false) - build.crystals(true)))
        assertEquals(listOf(5, 6, 6, 6, 6, 6), build.step(false, 1).ranks.take(6))
        assertEquals(List(6) { 6 }, build.step(false, 6).ranks.take(6))
        assertEquals(List(6) { 5 }, build.step(false, -6).ranks.take(6))
        assertEquals(build, build.step(false, -1).step(false, 1))
        val named = build.copy(name = "Dusk Talon", count = 200)
        assertEquals(listOf(named), decodePowerBuilds(encodePowerBuilds(listOf(named))))
        assertTrue(decodePowerBuilds(encodePowerBuilds(emptyList())).isEmpty())
    }

    @Test fun giftMessagesAccumulateOnlyWithinTheirMonsterGroup() {
        val notices = monsterNotices(listOf("Received 1x Before", "Dusk Talon brought you some gifts!",
            "Received 1,000x Crystal", "Received 2x Crystal", "Received 1x Hide",
            "Other message", "Received 4x Other", "Ice brought you a gift!", "Received 1x Hide",
            "Dusk Talon brought you a gift!", "Received 2x Hide"))
        assertEquals(mapOf("Dusk Talon" to mapOf("Crystal" to 1002L, "Hide" to 3L),
            "Ice" to mapOf("Hide" to 1L)), notices.gifts)
        assertEquals(listOf("Received 1x Before", "Other message", "Received 4x Other"), notices.messages)
    }

    private fun target(index: Int): UpgradeTarget {
        val url = slot(index)
        val action = NativeAction(url, "POST", label = "Upgrade")
        val upgrade = MonsterUpgrade("crystal-0-0", "Strength", 0, 25, "Crystal of Vigor", 50L, 150L, mapOf(1 to action, 5 to action))
        return UpgradeTarget(url, "Monster $index", upgrade, 1)
    }

    private fun UpgradeTarget.detail(state: MonsterUpgrade = upgrade) = MonsterDetail(name, null, null, null, listOf(state))

    @Test fun verifiesEachUpgradeBeforeStartingTheNext() = runBlocking {
        val plan = (1..2).map(::target)
        val requests = mutableListOf<Pair<HttpUrl, String>>()
        runMonsterUpgrades(plan, { url, action ->
            val target = plan.single { it.url == url }
            requests += url to (action?.method ?: "GET")
            target.detail(if (action == null) target.upgrade else target.upgrade.copy(rank = 1))
        }) { _, _ -> }
        assertEquals(plan.flatMap { listOf(it.url to "GET", it.url to "POST") }, requests)
    }

    @Test fun heterogeneousGoalsSplitIntoServerStepsAndShareMaterials() = runBlocking {
        fun make(slot: Int, key: String, title: String, material: String, goal: Int): UpgradeTarget {
            val target = target(slot)
            val action = target.upgrade.actions.getValue(1)
            val chaos = key.startsWith("chaos")
            return target.copy(upgrade = target.upgrade.copy(key = key, title = title, material = material,
                nextCost = if (chaos) 1L else 50L, stock = 10000L,
                actions = listOf(1, 5).associateWith { step -> action.copy(fields = listOf("step" to step.toString())) }), goal = goal)
        }
        val plan = listOf(make(1, "crystal-0-0", "Strength", "Vigor", 7),
            make(2, "crystal-0-3", "Endurance", "Fortitude", 2),
            make(3, "chaos-0", "Scavenger", "Chaos Tokens", 3),
            make(2, "crystal-0-0", "Strength", "Vigor", 1))
        val budgets = monsterBudgets(plan).associateBy { it.material }
        assertEquals(plan[0].cost!! + 50, budgets.getValue("Vigor").cost)
        assertEquals(6L, budgets.getValue("Chaos Tokens").cost)
        val sharedLimit = plan[0].cost!!
        assertFalse(canRunMonsterPlan(plan.map { it.copy(upgrade = it.upgrade.copy(stock = sharedLimit)) }))
        val posts = mutableListOf<Int>()
        val queued = plan.iterator()
        var current = plan.first()
        var currentRank = 0
        var completed = 0
        runMonsterUpgrades(plan, { url, action ->
            if (action == null) {
                current = queued.next()
                assertEquals(current.url, url)
                currentRank = 0
            } else {
                val step = action.fields.toMap().getValue("step").toInt()
                posts += step
                currentRank += step
            }
            val upgrade = current.upgrade
            val cost = if (upgrade.key.startsWith("chaos")) currentRank + 1L else monsterCrystalCost(false, currentRank)
            current.detail(upgrade.copy(rank = currentRank, nextCost = cost))
        }) { done, _ -> completed = done }
        assertEquals(listOf(5, 1, 1, 1, 1, 1, 1, 1, 1), posts)
        assertEquals(13, completed)
    }

    @Test fun changedStockOrRankStopsBeforeAnotherSubmission() {
        for (changed in listOf(target(2).upgrade.copy(stock = 49), target(2).upgrade.copy(rank = 1))) {
            val plan = (1..3).map(::target)
            val posted = mutableListOf<HttpUrl>()
            assertThrows(IllegalStateException::class.java) {
                runBlocking {
                    runMonsterUpgrades(plan, { url, action ->
                        val target = plan.single { it.url == url }
                        if (action != null) posted += url
                        target.detail(when {
                            url == plan[1].url -> changed
                            action != null -> target.upgrade.copy(rank = 1)
                            else -> target.upgrade
                        })
                    }) { _, _ -> }
                }
            }
            assertEquals(listOf(plan.first().url), posted)
        }
    }

    @Test fun unverifiedResponseStopsWithoutRepeatingThePost() {
        val plan = (1..2).map(::target)
        var posts = 0
        assertThrows(IllegalStateException::class.java) {
            runBlocking {
                runMonsterUpgrades(plan, { url, action ->
                    if (action != null) posts++
                    plan.single { it.url == url }.detail()
                }) { _, _ -> }
            }
        }
        assertEquals(1, posts)
    }
}
