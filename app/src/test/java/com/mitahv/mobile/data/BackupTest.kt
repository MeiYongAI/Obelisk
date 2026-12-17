package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class BackupTest {
    private val scope = BackupScope("700", HvSite.Main)
    private val program = BattleProgram("attack", "Attack", listOf(RuleBlock()),
        worldTags = setOf(HvWorld.Persistent), buildTags = setOf("Staff"),
        sceneTags = setOf(com.mitahv.mobile.model.BattleScene.General))
    private val slot = BindingScope(BattleSlot(1, 2), BattleScene.Encounter)
    private val report = BattleReport(started = 42, finished = 46, scene = BattleScene.Encounter, difficulty = null,
        round = 1, totalRounds = 1, floor = null, partial = false, staminaHundredths = 0).also {
        it.totals.record(listOf("You received five [Soul Fragment]", "You gain 0.012 points of Light Armor proficiency."), false)
    }
    private val content = WorldBackup(listOf(report), ProgramBackup(listOf(program), mapOf(slot to program.id), program.id),
        mapOf("Rex" to mapOf("Hide" to 8L)))
    private val data = BackupData(scope, mapOf(HvWorld.Persistent to content), DisplayBackup(AppAppearance(textPercent = 95), true, false))

    /** Exercises actual rule parsing, selected programs, and localized display-independent keys.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun roundTrip() {
        val decoded = decodeBackup(encodeBackup(data), scope)
        assertEquals(data.display, decoded.display)
        val copy = decoded.worlds.getValue(HvWorld.Persistent)
        assertEquals(content.gifts, copy.gifts)
        assertEquals(content.library.bindings, copy.library.bindings)
        assertEquals(program.id, copy.library.manual)
        assertEquals(5L, copy.reports.single().totals.loot["Soul Fragment"])
        assertEquals(0.012, copy.reports.single().totals.proficiency["Light Armor"])
        assertEquals(0, copy.reports.single().staminaHundredths)
    }

    /** Rejects a changed payload, wrong identity, duplicate reports and dangling selections before restore.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun rejectedFiles() {
        val bytes = encodeBackup(data)
        for (other in listOf(scope.copy(account = "701"), scope.copy(site = HvSite.Alt))) {
            assertThrows(WrongBackupScope::class.java) { decodeBackup(bytes, other) }
        }
        assertThrows(IllegalArgumentException::class.java) { decodeBackup(String(bytes).replace("Rex", "Max").toByteArray(), scope) }
        for (invalid in listOf(content.copy(reports = listOf(report, report)), content.copy(reports = listOf(report.copy(finished = null))),
            content.copy(library = content.library.copy(manual = "missing")), content.copy(library = content.library.copy(bindings = mapOf(slot to "missing"))))) {
            assertThrows(IllegalArgumentException::class.java) { decodeBackup(encodeBackup(data.copy(worlds = data.worlds + (HvWorld.Isekai to invalid))), scope) }
        }
    }

    /** Checks both file types and keeps identical IDs in separate worlds independent.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun combinedBackup() {
        val second = content.copy(gifts = emptyMap())
        val both = data.copy(worlds = data.worlds + (HvWorld.Isekai to second))
        val bytes = encodeBackup(both)
        val copy = decodeBackup(bytes, scope)
        assertEquals(data.display, copy.display)
        assertEquals(content.gifts, copy.worlds.getValue(HvWorld.Persistent).gifts)
        assertTrue(copy.worlds.getValue(HvWorld.Isekai).gifts.isEmpty())
        assertEquals(listOf(report.id, report.id), copy.worlds.values.map { it.reports.single().id })
        assertThrows(WrongBackupScope::class.java) { decodeBackup(bytes, scope.copy(site = HvSite.Alt)) }
        val single = encodeBackup(data.copy(worlds = mapOf(HvWorld.Isekai to second)))
        assertTrue(String(single).contains("Obelisk/1"))
        assertEquals(setOf(HvWorld.Isekai), decodeBackup(single, scope).worlds.keys)
        assertEquals("Obelisk-Main-700-Isekai.json", scope.filename(HvWorld.Isekai))
        assertEquals(3, (HvWorld.entries.map { scope.filename(it) } + scope.filename(null)).distinct().size)
    }

    /** Verifies scoped remote paths, PUT and GET transfer, HTTPS enforcement and failed status handling.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun davTransfer() {
        var file: ByteArray? = null
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("/dav/${scope.filename(HvWorld.Persistent)}", request.url.encodedPath)
            assertNull(request.header("Cookie"))
            assertNotNull(request.header("Authorization"))
            if (request.method == "PUT") file = okio.Buffer().also { request.body!!.writeTo(it) }.readByteArray()
            else assertEquals("GET", request.method)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (file == null) 404 else 200)
                .message("fixture").body((file ?: byteArrayOf()).toResponseBody()).build()
        }.build()
        val dav = BackupDav("https://example.invalid/dav/", "name", "pass", scope.filename(HvWorld.Persistent), client)
        assertThrows(IOException::class.java) { dav.download() }
        dav.upload(encodeBackup(data))
        assertEquals(report.id, decodeBackup(dav.download(), scope).worlds.getValue(HvWorld.Persistent).reports.single().id)
        assertThrows(InvalidBackupAddress::class.java) { BackupDav("http://example.invalid", "name", "pass", scope.filename(null)) }
    }
}
