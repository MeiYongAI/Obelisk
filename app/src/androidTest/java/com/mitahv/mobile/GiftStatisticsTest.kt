package com.mitahv.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.BattleJournal
import com.mitahv.mobile.data.BattlePageParser
import com.mitahv.mobile.data.MonsterGiftStore
import com.mitahv.mobile.model.HvWorld
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GiftStatisticsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Isolates test runs and waits for outstanding asynchronous writes before removing the fixture.
     * @param name String identifying a test-only preferences file.
     * @param run (SharedPreferences) -> Unit exercising the empty store.
     * @return Unit. Callers: resetOnlySelectedWorld, journalSurvivesRecreation.
     */
    private fun withEmptyStore(name: String, run: (SharedPreferences) -> Unit) {
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        check(prefs.edit().clear().commit())
        try {
            run(prefs)
        } finally {
            check(prefs.edit().clear().commit())
            check(context.deleteSharedPreferences(name))
        }
    }

    /** Checks reset visibility, world separation, unread receipts, persistence and later additions.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun resetOnlySelectedWorld() {
        val world = HvWorld.Persistent
        val html = "<div id=messagebox_inner><p>Rex brought you a gift!</p><p>Received 3x Hide</p></div>"
        withEmptyStore("gift-statistics-test") { prefs ->
            val gifts = MonsterGiftStore(prefs)
            val stream = gifts.totals(world)
            val expected = mapOf("Rex" to mapOf("Hide" to 3L))
            gifts.record(world, html)
            gifts.record(HvWorld.Isekai, html)
            assertEquals(expected, stream.value)
            gifts.reset(world)
            assertTrue(stream.value.isEmpty())
            val restored = MonsterGiftStore(prefs)
            assertTrue(restored.totals(world).value.isEmpty())
            assertEquals(expected, restored.totals(HvWorld.Isekai).value)
            assertEquals(expected, restored.pending(world).value)
            restored.record(world, html)
            restored.acknowledge(world, expected)
            assertEquals(expected, restored.totals(world).value)
            assertEquals(expected, restored.pending(world).value)
        }
    }

    /** Stores two separate encounters with identical outcomes while ignoring reloads after recreation.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun journalSurvivesRecreation() {
        val html = """<script>var battle_token='private-fixture'</script><div id=battle_main>
            <table id=textlog><tr><td>You gain 342 EXP!</td></tr><tr><td>You cast Gale.</td></tr></table>
            <div id=pane_completion>You are victorious!</div></div>"""
        withEmptyStore("battle-statistics-test") { prefs ->
            val first = BattleJournal(prefs)
            first.accept(BattlePageParser.parseBattle(html), true)
            assertFalse(first.snapshot().contains("private-fixture"))
            val journal = BattleJournal(prefs, first.snapshot())
            journal.accept(BattlePageParser.parseBattle(html), true)
            assertEquals(342L, journal.history().single().totals.experience)
            assertEquals(1L, journal.history().single().totals.actions["Gale"])
            journal.leave()
            journal.accept(BattlePageParser.parseBattle(html), true)
            assertEquals(2, BattleJournal(prefs).history().map { it.id }.distinct().size)
        }
    }
}
