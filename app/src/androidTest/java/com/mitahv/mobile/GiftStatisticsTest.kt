package com.mitahv.mobile

import android.content.Context
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.AppAppearance
import com.mitahv.mobile.model.AppFont
import com.mitahv.mobile.model.AppThemeMode
import com.mitahv.mobile.model.ColorStyle
import com.mitahv.mobile.data.BattlePageParser
import com.mitahv.mobile.data.MonsterGiftStore
import com.mitahv.mobile.model.HvWorld
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GiftStatisticsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    /** Isolates test runs and waits for outstanding asynchronous writes before removing the fixture.
     * @param name String identifying a test-only preferences file.
     * @param run (SharedPreferences) -> Unit exercising the empty store.
     * @return Unit. Callers: persistedSchema, resetOnlySelectedWorld, journalSurvivesRecreation, liveLogBeyondWindow, selectiveRestore, bothWorlds.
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

    /** Checks persisted JSON against a fixed schema independent of the current serializer.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun persistedSchema() {
        val file = InstrumentationRegistry.getInstrumentation().context.assets.open("battle-backup-v1.json").use { it.readBytes() }
        val backup = decodeBackup(file, BackupScope("700", HvSite.Main))
        val appearance = backup.display.appearance
        assertEquals(AppThemeMode.Dark, appearance.mode)
        assertEquals(ColorStyle.Vivid, appearance.style)
        assertEquals(AppFont.Serif, appearance.font)
        assertEquals(listOf(-16777216), appearance.customColors)
        val report = backup.worlds.getValue(HvWorld.Persistent).reports.single()
        assertEquals(BattleScene.Arena, report.scene)
        assertEquals(BattleOutcome.Victory, report.outcome)
        assertEquals(7L, report.totals.loot["Hide"])
        assertEquals(0.125, report.totals.proficiency["Staff"])

        withEmptyStore("schema-journal-test") { prefs ->
            val row = JSONObject(file.decodeToString()).getJSONObject("data").getJSONArray("reports").getJSONObject(0)
            val saved = """{"openingStamina":80,"report":$row,"previousLog":["Gale"],"waitingForRound":true}"""
            val journal = BattleJournal(prefs, saved)
            assertEquals(report.id, journal.current?.id)
            assertEquals(listOf("Gale"), journal.liveLog())
            val snapshot = JSONObject(journal.snapshot())
            assertTrue(snapshot.getBoolean("waitingForRound"))
            assertEquals(80, snapshot.getInt("openingStamina"))
        }
        withEmptyStore("schema-loadout-test") { prefs ->
            val saved = """{"persona":1,"set":2,"equipment":{"main":{"name":"Willow Staff","id":"42",
                "empty":false,"base":"Willow Staff"},"off":{"name":"","empty":true,"base":"Empty"},
                "bonuses":{"Wind":12.5}}}"""
            prefs.edit().putString("active", saved).apply()
            val loadout = BattleLoadoutStore(prefs).current
            assertEquals(BattleSlot(1, 2), loadout.slot)
            assertEquals("Staff", loadout.equipment?.style)
            assertEquals(12.5, loadout.equipment?.bonuses?.get("Wind"))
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

    /** 验证关闭保存时整场仍可查看，快照不随新回合变化，重建和刷新不重记，退出后释放。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun liveLogBeyondWindow() = withEmptyStore("battle-live-log-test") { prefs ->
        val retained = androidx.compose.runtime.mutableStateListOf<String>()
        var journal = BattleJournal(prefs, sessionLines = retained)
        val initial = BattlePageParser.parseBattle("""<script>var battle_token='fixture'</script><div id=battle_main>
            <table id=textlog><tr><td>First line</td></tr></table></div>""")
        journal.accept(initial, true)
        val first = journal.liveLog()
        var window = initial.log
        repeat(5_000) { turn ->
            val lines = List(10) { "Event ${turn * 10 + it}" }
            window = (lines.asReversed() + window).take(BattlePageParser.LOG_WINDOW)
            val next = initial.copy(turnKey = Any(), log = window).also { it.logTurns = listOf(lines) }
            journal.accept(next, false)
            journal.accept(next, false)
            if (turn == 2500) journal = BattleJournal(prefs, journal.snapshot(), sessionLines = retained)
        }
        val state = journal.snapshot()
        assertFalse(state.contains("First line"))
        assertEquals(window, BattleJournal(prefs, state).liveLog())
        journal.accept(initial.copy(turnKey = Any(), log = window).also { it.logTurns = listOf(window.asReversed()) }, true)
        val all = journal.liveLog()
        assertEquals(50_001, all.size)
        assertEquals("Event 49999", all.first())
        assertEquals("First line", all.last())
        assertEquals(listOf("First line"), first)
        assertTrue(prefs.all.isEmpty())
        journal.leave()
        assertTrue(journal.liveLog().isEmpty())
        val out = java.io.ByteArrayOutputStream()
        writeBattleLog(out, all) { it }
        out.toString("UTF-8").reader().buffered().use { reader ->
            assertEquals("First line", reader.readLine())
            repeat(50_000) { assertEquals("Event $it", reader.readLine()) }
            assertNull(reader.readLine())
        }
    }

    /** Checks real preferences after deletion and repeated selective imports, including the program library.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun selectiveRestore() {
        val world = HvWorld.Persistent
        val scope = BackupScope("backup-test", HvSite.Main)
        withEmptyStore("backup-test-library") { configs ->
            withEmptyStore("backup-test-gifts") { giftsPrefs ->
                withEmptyStore("backup-test-journal") { prefs ->
                    val journal = BattleJournal(prefs)
                    val library = BattleProgramLibrary(configs)[scope.account, world]
                    val gifts = MonsterGiftStore(giftsPrefs)
                    val store = BackupStore(scope, gifts) { check(it == world); WorldStores(journal, library) }
                    library.save(BattleProgram("attack", "Attack", listOf(RuleBlock()),
                        worldTags = setOf(HvWorld.Persistent), buildTags = setOf("Staff"),
                        sceneTags = setOf(com.mitahv.mobile.model.BattleScene.General)))
                    library.applyManually("attack")
                    gifts.record(world, "<div id=messagebox_inner><p>Rex brought you a gift!</p><p>Received 3x Hide</p></div>")
                    val html = "<script>var battle_token='private-fixture'</script><div id=battle_main><table id=textlog><tr><td>You received five [Soul Fragment]</td></tr></table>" +
                        "<div id=pane_completion>You are victorious!</div></div>"
                    repeat(2) { journal.leave(); journal.accept(BattlePageParser.parseBattle(html), true) }
                    val data = decodeBackup(store.export(DisplayBackup(AppAppearance(), false, true), world), scope)
                    journal.delete(listOf(journal.history().first()))
                    assertEquals(1, journal.history().size)
                    gifts.reset(world)
                    library.remove("attack")
                    assertEquals(1, store.restore(data, setOf(RestoreItem(world, BackupPart.History))))
                    assertTrue(gifts.totals(world).value.isEmpty())
                    assertTrue(library.programs.isEmpty())
                    assertEquals(0, store.restore(data, BackupPart.entries.map { RestoreItem(world, it) }.toSet()))
                    assertEquals(2, BattleJournal(prefs).history().size)
                    assertEquals("attack", BattleProgramLibrary(configs)[scope.account, world].manualId)
                    assertEquals(3L, gifts.totals(world).value["Rex"]?.get("Hide"))
                    assertEquals(3L, gifts.pending(world).value["Rex"]?.get("Hide"))
                }
            }
        }
    }

    /** Restores the shared collection without changing the active world selection, then merges both histories twice.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun bothWorlds() {
        val scope = BackupScope("both-test", HvSite.Main)
        val first = HvWorld.Persistent
        val second = HvWorld.Isekai
        withEmptyStore("both-test-gifts") { prefs ->
            val gifts = MonsterGiftStore(prefs)
            withEmptyStore("both-test-library") { configs ->
                val shared = BattleProgramLibrary(configs)
                withEmptyStore(scope.journalKey(first)) { a ->
                    withEmptyStore(scope.journalKey(second)) { b ->
                        val active = WorldStores(BattleJournal(a), shared[scope.account, first])
                        val other = WorldStores(BattleJournal(b), shared[scope.account, second])
                        val store = BackupStore(scope, gifts) { if (it == first) active else other }
                        val html = "<script>var battle_token='private-fixture'</script><div id=battle_main><table id=textlog><tr><td>You received five [Soul Fragment]</td></tr></table>" +
                            "<div id=pane_completion>You are victorious!</div></div>"
                        for ((world, target) in mapOf(first to active, second to other)) {
                            target.library.save(BattleProgram(world.name, world.name, listOf(RuleBlock()),
                                worldTags = setOf(world), buildTags = setOf("Staff"),
                                sceneTags = setOf(com.mitahv.mobile.model.BattleScene.General)))
                            target.library.applyManually(world.name)
                            target.journal.accept(BattlePageParser.parseBattle(html), true)
                            gifts.record(world, "<div id=messagebox_inner><p>Rex brought you a gift!</p><p>Received ${world.ordinal + 1}x Hide</p></div>")
                        }
                        val display = DisplayBackup(AppAppearance(), false, true)
                        val backup = decodeBackup(store.export(display, null), scope)
                        val old = decodeBackup(store.export(display, second), scope)
                        val firstId = active.journal.history().single().id
                        val secondId = other.journal.history().single().id
                        active.journal.delete(active.journal.history())
                        other.journal.delete(other.journal.history())
                        other.library.remove(second.name)
                        gifts.reset(second)
                        store.restore(old, setOf(RestoreItem(second, BackupPart.Library)))
                        assertEquals(first.name, active.library.manualId)
                        assertEquals(second.name, BattleProgramLibrary(configs)[scope.account, second].manualId)
                        assertEquals(listOf(first.name, second.name), active.library.programs.map { it.id })
                        store.restore(backup, HvWorld.entries.map { RestoreItem(it, BackupPart.Library) }.toSet())
                        assertEquals(2, active.library.programs.size)
                        assertEquals(first.name, active.library.manualId)
                        assertEquals(second.name, other.library.manualId)
                        assertTrue(gifts.totals(second).value.isEmpty())
                        val selection = setOf(RestoreItem(second, BackupPart.History), RestoreItem(second, BackupPart.Gifts))
                        assertEquals(1, store.restore(backup, selection))
                        assertTrue(active.journal.history().isEmpty())
                        assertEquals(1L, gifts.totals(first).value["Rex"]?.get("Hide"))
                        assertEquals(2L, gifts.totals(second).value["Rex"]?.get("Hide"))
                        val both = selection + RestoreItem(first, BackupPart.History)
                        assertEquals(1, store.restore(backup, both))
                        assertEquals(0, store.restore(backup, both))
                        assertEquals(firstId, BattleJournal(a).history().single().id)
                        assertEquals(secondId, BattleJournal(b).history().single().id)
                    }
                }
            }
        }
    }
}
