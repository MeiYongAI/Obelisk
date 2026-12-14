package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ShrineBatchTest {
    private val order = ShrineOrder("30021", "armor_light", "13", 3)

    private fun page(owned: Int, token: String = "initial"): BazaarSectionsPage {
        val row = if (owned == 0) "" else
            """<div onclick="snowflake.set_shrine_item(30021,$owned,8,'Broken Glasses')">Broken Glasses</div>"""
        return BazaarSectionsParser.parse("""<div id=shrine_outer><div id=inv_item>$row</div>
            <form id=shopform method=post><input type=hidden name=token value='$token'></form>
            <div id=accept_equip><input value=Helmet onclick="snowflake.submit_shrine_reward('armor_cloth','13')">
            <input value=Helmet onclick="snowflake.submit_shrine_reward('armor_light','13')"></div></div>""",
            HvRoute.Shrine, HvWorld.Persistent)
    }

    @Test fun confirmsEachDeductionAndUsesLatestRewardForm() = runBlocking {
        val tokens = mutableListOf<String?>()
        val progress = mutableListOf<Long>()
        runShrineBatch(page(24), order, { false }, { progress += it }) { action ->
            assertEquals("armor_light", action.shrineField("select_reward_type"))
            assertEquals("13", action.shrineField("select_reward_slot"))
            tokens += action.shrineField("token")
            page(24 - tokens.size * 8, tokens.size.toString())
        }
        assertEquals(listOf("initial", "1", "2"), tokens)
        assertEquals(listOf(1L, 2L, 3L), progress)
    }

    @Test fun stopsOnUnchangedStockOrUserStopAndRejectsOversizedOrder() = runBlocking {
        var posts = 0
        var confirmed = 0L
        runShrineBatch(page(24), order, { false }, { confirmed = it }) { posts++; page(24) }
        assertEquals(1, posts)
        assertEquals(0L, confirmed)
        runShrineBatch(page(24), order, { confirmed == 1L }, { confirmed = it }) { posts++; page(16) }
        assertEquals(2, posts)
        assertEquals(1L, confirmed)
        runShrineBatch(page(23), order, { false }, { error("Unexpected deduction") }) { error("Unexpected POST") }
    }
}
