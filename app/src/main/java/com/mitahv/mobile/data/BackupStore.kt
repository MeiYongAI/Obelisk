package com.mitahv.mobile.data

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.Strictness
import com.mitahv.mobile.model.AppAppearance
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class BackupScope(val account: String, val site: HvSite) {
    /** Preserves the original single-world paths and reserves a separate combined file.
     * @param world HvWorld to transfer, null for both. @return String document name. Callers: BackupScreen.
     */
    fun filename(world: HvWorld?) = "Obelisk-${site.name}-$account-${world?.name ?: "All"}.json"

    /** Identifies the same history for gameplay and offline backup access.
     * @param world HvWorld owning the records. @return String preferences key. Callers: ObeliskApp.
     */
    fun journalKey(world: HvWorld) = "battle-stats-${site.name}-$account-${world.name}"
}
internal data class DisplayBackup(val appearance: AppAppearance, val autoNextRound: Boolean, val showMonsterData: Boolean)
internal data class ProgramBackup(val programs: List<BattleProgram>, val bindings: Map<BindingScope, String>, val manual: String?)
internal data class WorldBackup(val reports: List<BattleReport>, val library: ProgramBackup, val gifts: MonsterGifts)
internal data class BackupData(val scope: BackupScope, val worlds: Map<HvWorld, WorldBackup>,
    val display: DisplayBackup, val created: Long = System.currentTimeMillis())
internal enum class BackupPart { History, Library, Gifts }
internal data class RestoreItem(val world: HvWorld, val part: BackupPart)
internal class WrongBackupScope : IllegalArgumentException()
internal class BackupTooLarge : IOException()
internal class InvalidBackupAddress : IllegalArgumentException()
private const val limit = 16 * 1024 * 1024
private val codec = GsonBuilder().setStrictness(Strictness.STRICT).create()

/** Bounds both document and WebDAV reads, including responses without a content length.
 * @receiver InputStream owned by the caller. No parameters.
 * @return ByteArray containing one complete file. Callers: BackupScreen, BackupDav.download.
 */
internal fun InputStream.readBackup(): ByteArray {
    val bytes = java.io.ByteArrayOutputStream()
    val block = ByteArray(8192)
    while (true) {
        val size = read(block)
        if (size == -1) break
        if (size + bytes.size() > limit) throw BackupTooLarge()
        bytes.write(block, 0, size)
    }
    return bytes.toByteArray()
}

/** Hashes the compact payload to detect incomplete transfers and accidental edits.
 * @receiver JsonObject containing all portable data. No parameters.
 * @return String SHA-256 checksum. Callers: encodeBackup, decodeBackup.
 */
private fun JsonObject.checksum(): String = MessageDigest.getInstance("SHA-256").digest(toString().toByteArray())
    .joinToString("") { "%02x".format(it) }

/** Encodes the per-world fields shared by single and combined backups.
 * @receiver JsonObject destination. @param data WorldBackup for one world. @return Unit. Callers: encodeBackup.
 */
private fun JsonObject.addWorld(data: WorldBackup) {
    add("reports", codec.toJsonTree(data.reports))
    add("gifts", codec.toJsonTree(data.gifts))
    add("programs", com.google.gson.JsonParser.parseString(JSONArray(data.library.programs.map { it.record() }).toString()))
    add("bindings", com.google.gson.JsonParser.parseString(data.library.bindings.bindingRecords().toString()))
    addProperty("manual", data.library.manual)
}

/** Keeps single-world exports readable by older clients; combined files share one display section.
 * @param data BackupData scoped to one account and site. @return ByteArray UTF-8 JSON. Callers: BackupStore.export.
 */
internal fun encodeBackup(data: BackupData): ByteArray {
    require(data.worlds.isNotEmpty())
    val single = data.worlds.keys.singleOrNull()
    val identity = codec.toJsonTree(data.scope).asJsonObject
    val payload = JsonObject().apply {
        add("scope", identity)
        addProperty("created", data.created)
        add("display", codec.toJsonTree(data.display))
        if (single != null) {
            identity.addProperty("world", single.name)
            addWorld(data.worlds.getValue(single))
        } else {
            val rows = JsonArray()
            for ((world, content) in data.worlds) rows.add(JsonObject().apply {
                addProperty("world", world.name)
                addWorld(content)
            })
            add("worlds", rows)
        }
    }
    val file = JsonObject().apply {
        addProperty("format", if (single != null) "Obelisk/1" else "Obelisk/2")
        addProperty("sha256", payload.checksum())
        add("data", payload)
    }.toString().toByteArray()
    if (file.size > limit) throw BackupTooLarge()
    return file
}

/** Validates the entire file before any store is modified. Recheck constructor invariants bypassed by Gson.
 * @param bytes ByteArray from the selected document or remote file. @param scope BackupScope of the destination.
 * @return BackupData ready for selective restoration. Callers: BackupScreen.
 */
internal fun decodeBackup(bytes: ByteArray, scope: BackupScope): BackupData {
    if (bytes.size > limit) throw BackupTooLarge()
    val file = requireNotNull(codec.fromJson(bytes.decodeToString(throwOnInvalidSequence = true), JsonObject::class.java))
    val format = file.get("format")?.asString
    require(format == "Obelisk/1" || format == "Obelisk/2")
    val data = requireNotNull(file.getAsJsonObject("data"))
    require(file.get("sha256")?.asString == data.checksum())
    val identity = requireNotNull(data.getAsJsonObject("scope"))
    val legacyWorld = if (format == "Obelisk/1") HvWorld.valueOf(requireNotNull(identity.remove("world")).asString) else null
    if (identity != codec.toJsonTree(scope)) throw WrongBackupScope()
    val created = requireNotNull(data.get("created")).asLong
    require(created > 0)
    val display = requireNotNull(codec.fromJson(data.get("display"), DisplayBackup::class.java))
    require(codec.toJsonTree(display) == data.get("display"))
    display.appearance.copy()
    val worlds = if (legacyWorld != null) {
        mapOf(legacyWorld to readWorld(data))
    } else {
        val rows = requireNotNull(data.getAsJsonArray("worlds"))
        require(rows.size() == HvWorld.entries.size)
        val decoded = rows.associate { row ->
            val content = row.asJsonObject
            HvWorld.valueOf(requireNotNull(content.get("world")).asString) to readWorld(content)
        }
        require(decoded.size == rows.size())
        decoded
    }
    return BackupData(scope, worlds, display, created)
}

/** Checks report IDs, programs, bindings and gift counts independently for each world.
 * @param data JsonObject containing a single world. @return WorldBackup validated data. Callers: decodeBackup.
 */
private fun readWorld(data: JsonObject): WorldBackup {
    val ids = mutableSetOf<String>()
    val reports = requireNotNull(data.getAsJsonArray("reports")).map { row ->
        val report = requireNotNull(codec.fromJson(row, BattleReport::class.java))
        require(codec.toJsonTree(report) == row && UUID.fromString(report.id).toString() == report.id && ids.add(report.id))
        require(report.started > 0 && requireNotNull(report.finished) >= report.started)
        requireNotNull(report.outcome)
        require(report.staminaHundredths == null || report.staminaHundredths >= 0)
        with(requireNotNull(report.totals)) {
            require(listOf(experience, credits, turns, kills, physical, magical, bonus, incomingPhysical, incomingMagical,
                absorbed, crits, hits).all { it >= 0 })
            for (counts in listOf(actions, loot, consumed)) require(counts.all { (key, count) -> key.isNotBlank() && count > 0 })
            require(proficiency.all { (key, amount) -> key.isNotBlank() && amount.isFinite() && amount >= 0 })
        }
        report
    }
    val programs = requireNotNull(data.getAsJsonArray("programs")).map { readProgram(JSONObject(it.toString())) }
    require(programs.all { it.id.isNotBlank() } && programs.distinctBy { it.id }.size == programs.size)
    val usable = programs.filter { it.canApply }.map { it.id }.toSet()
    val rows = JSONArray(requireNotNull(data.getAsJsonArray("bindings")).toString())
    val bindings = rows.sceneAssignments()
    require(bindings.size == rows.length() && bindings.values.all { it in usable })
    val manual = requireNotNull(data.get("manual")).takeUnless { it.isJsonNull }?.asString
    require(manual == null || manual in usable)
    val gifts = requireNotNull(data.getAsJsonObject("gifts")).entrySet().associate { (monster, items) ->
        require(monster.isNotBlank())
        monster to items.asJsonObject.entrySet().associate { (name, count) ->
            require(name.isNotBlank() && count.asJsonPrimitive.isNumber)
            name to count.asString.toLong().also { require(it > 0) }
        }
    }
    return WorldBackup(reports, ProgramBackup(programs, bindings, manual), gifts)
}

internal data class WorldStores(val journal: BattleJournal, val library: BattleProgramStore)

internal class BackupStore(val scope: BackupScope, private val gifts: MonsterGiftStore,
    private val stores: (HvWorld) -> WorldStores) {
    /** 核对备份目标，防止跨账号或跨世界读写选择。@param world HvWorld 目标世界。
     * @return WorldStores 已确认归属的存储。Callers: export、restore。
     */
    private fun destination(world: HvWorld) = stores(world).also {
        require(it.library.scope == ProgramScope(scope.account, world))
    }

    /** Captures completed reports and durable settings, excluding running battles and unread notices.
     * @param display DisplayBackup shared preferences. @param world HvWorld or null for both.
     * @return ByteArray JSON. Callers: BackupScreen.
     */
    fun export(display: DisplayBackup, world: HvWorld?): ByteArray {
        val worlds = (world?.let { listOf(it) } ?: HvWorld.entries).associateWith { target ->
            val (journal, library) = destination(target)
            WorldBackup(journal.history(), ProgramBackup(library.programs, library.bindings, library.manualId),
                gifts.totals(target).value)
        }
        return encodeBackup(BackupData(scope, worlds, display))
    }

    /** Resolves every selected destination before writing; shared preferences are applied separately by the UI.
     * @param data BackupData from preview. @param choices Set of confirmed world-specific items.
     * @return Int number of new battles. Callers: BackupScreen.
     */
    fun restore(data: BackupData, choices: Set<RestoreItem>): Int {
        require(scope == data.scope && choices.all { it.world in data.worlds })
        val targets = choices.groupBy({ it.world }, { it.part })
        val destinations = targets.keys.associateWith(::destination)
        val libraries = targets.filterValues { BackupPart.Library in it }.keys
        if (libraries.isNotEmpty()) {
            val shared = libraries.map { destinations.getValue(it).library.shared }.distinct().single()
            shared.restore(scope.account, libraries.associateWith { data.worlds.getValue(it).library })
        }
        return targets.entries.sumOf { (world, parts) ->
            val journal = destinations.getValue(world).journal
            val content = data.worlds.getValue(world)
            if (BackupPart.Gifts in parts) gifts.replaceTotals(world, content.gifts)
            if (BackupPart.History in parts) journal.merge(content.reports) else 0
        }
    }
}

private val davClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
    .callTimeout(45, TimeUnit.SECONDS).build()

/** A single scoped WebDAV file; credentials are session-only and never shared with the game client. */
internal class BackupDav(folder: String, user: String, password: String, filename: String,
    private val client: OkHttpClient = davClient) {
    private val url = folder.trim().toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
    }?.newBuilder()?.addPathSegment(filename)?.build() ?: throw InvalidBackupAddress()
    private val request = Request.Builder().url(url).header("Authorization", Credentials.basic(user, password, Charsets.UTF_8)).build()

    /** Writes one confirmed backup to an existing directory.
     * @param bytes ByteArray JSON body. @return Unit. Callers: BackupScreen.
     */
    fun upload(bytes: ByteArray) {
        val put = request.newBuilder().put(bytes.toRequestBody("application/json".toMediaType())).build()
        client.newCall(put).execute().use { if (!it.isSuccessful) throw IOException("HTTP ${it.code}") }
    }

    /** Retrieves the selected scope's remote backup. No parameters.
     * @return ByteArray bounded JSON. Callers: BackupScreen.
     */
    fun download(): ByteArray = client.newCall(request).execute().use {
        if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
        it.body?.byteStream()?.readBackup() ?: throw IOException("HTTP ${it.code}")
    }
}
