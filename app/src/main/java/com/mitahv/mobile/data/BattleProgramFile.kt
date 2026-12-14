package com.mitahv.mobile.data

import java.io.IOException
import java.io.InputStream
import java.util.UUID
import okio.buffer
import okio.source
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** File interchange for one Obelisk battle program. Account selection and local identifiers stay on-device. */
internal object BattleProgramFile {
    private const val FORMAT = "obelisk-battle-program"
    private const val BASE_VERSION = 5
    private const val SWITCH_VERSION = 6
    private const val MAX_BYTES = 1024L * 1024L

    class Invalid : IOException()
    class Version : IOException()
    class TooLarge : IOException()

    /** Serializes a named and tagged [program] (BattleProgram) to a UTF-8 JSON ByteArray.
     * Callers: BattleProgramScreen's export callback and file round-trip tests.
     */
    fun encode(program: BattleProgram): ByteArray {
        require(program.canSave)
        val content = program.record()
        content.remove("id")
        val blocks = content.getJSONArray("blocks")
        for (i in 0 until blocks.length()) {
            val block = blocks.getJSONObject(i)
            block.remove("id")
            block.remove("layout")
        }
        // Readers without switches must reject a file containing disabled actions.
        val version = if (program.enabledCount == program.blocks.size) BASE_VERSION else SWITCH_VERSION
        val json = JSONObject().put("format", FORMAT).put("version", version).put("program", content)
        val bytes = (json.toString(2) + "\n").toByteArray(Charsets.UTF_8)
        if (bytes.size > MAX_BYTES) throw TooLarge()
        return bytes
    }

    /** Reads one file from [input] (InputStream), allocating fresh identifiers. Returns a validated BattleProgram.
     * Throws [Invalid], [Version], [TooLarge] or a provider I/O error.
     * Callers: BattleProgramScreen's import callback and file round-trip tests.
     */
    fun decode(input: InputStream): BattleProgram {
        val text = input.source().buffer().use { source ->
            if (source.request(MAX_BYTES + 1)) throw TooLarge()
            source.readUtf8().removePrefix("\uFEFF")
        }
        try {
            val tokens = JSONTokener(text)
            val root = tokens.nextValue() as? JSONObject ?: throw Invalid()
            if (tokens.nextClean() != '\u0000' || root.opt("format") != FORMAT) throw Invalid()
            val version = root.opt("version") as? Int ?: throw Invalid()
            if (version !in BASE_VERSION..SWITCH_VERSION) throw Version()
            val content = root.getJSONObject("program")
            val name = (content.opt("name") as? String)?.trim()?.takeIf(String::isNotEmpty) ?: throw Invalid()
            val blocks = content.getJSONArray("blocks")
            content.put("id", UUID.randomUUID().toString()).put("name", name)
            for (i in 0 until blocks.length()) {
                val block = blocks.getJSONObject(i)
                if (version == SWITCH_VERSION && !block.has("enabled")) throw Invalid()
                if (version == BASE_VERSION && block.opt("enabled") == false) throw Invalid()
                block.remove("layout")
                block.put("id", UUID.randomUUID().toString())
                val conditions = block.getJSONArray("conditions")
                for (j in 0 until conditions.length()) {
                    val predicate = conditions.getJSONArray(j)
                    if (predicate.length() != 3 || predicate.opt(2) !is Int) throw Invalid()
                }
            }
            return readProgram(content)
        } catch (_: JSONException) {
            throw Invalid()
        } catch (_: IllegalArgumentException) {
            throw Invalid()
        }
    }
}
