package com.mitahv.mobile

import com.mitahv.mobile.model.AppLanguage
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    /** Verify numeric ordering and reject unsupported tags. No parameters. @return Unit. Callers: JUnit. */
    @Test fun releases() {
        assertEquals(true, newerVersion("v0.10.2", "0.9.11"))
        assertEquals(false, newerVersion("1.0.1", "1.0.1+11"))
        assertEquals(false, newerVersion("0.11.12", "1.0.0"))
        assertNull(newerVersion("v2.0.0-rc1", "1.0.0"))
        assertNull(newerVersion("v1.0.0/../x", "1.0.0"))
    }

    /** Verify date tags across the initial release and calendar boundaries. No parameters. @return Unit. Callers: JUnit. */
    @Test fun calendarReleases() {
        assertEquals(true, newerVersion("v2026.12.14", "0.1.0"))
        assertEquals(false, newerVersion("v2026.12.14", "2026.12.14"))
        assertEquals(true, newerVersion("v2026.12.15", "2026.12.14"))
        assertEquals(true, newerVersion("v2027.01.01", "2026.12.31"))
        assertEquals(false, newerVersion("v2027.09.30", "2027.10.01"))
    }

    /** Verify region and script aware locale selection. No parameters. @return Unit. Callers: JUnit. */
    @Test fun languages() {
        assertEquals(AppLanguage.System, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.SimplifiedChinese, AppLanguage.fromTag("zh-Hans-CN"))
        assertEquals(AppLanguage.Taiwan, AppLanguage.fromTag("zh-Hant"))
        assertEquals(AppLanguage.HongKong, AppLanguage.fromTag("zh-Hant-HK"))
        assertEquals(AppLanguage.Japanese, AppLanguage.fromTag("ja-JP"))
        assertEquals(AppLanguage.Korean, AppLanguage.fromTag("ko-KR"))
        AppLanguage.entries.forEach { assertEquals(it, AppLanguage.fromTag(it.tag)) }
    }

    private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val tag = "v2026.12.15"
    private val url = "$PROJECT/releases/download/$tag/Obelisk-2026.12.15.apk"
    private val entry = """{"name":"Obelisk-2026.12.15.apk","browser_download_url":"$url","size":3,"digest":"sha256:$digest"}"""

    /** Accept one exactly named APK from this tag and reject malformed or foreign assets.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun verifiedReleaseAssets() {
        val json = JsonParser.parseString("""{"assets":[{"name":"checksums"},$entry]}""").asJsonObject
        assertEquals(ReleaseApk(tag.drop(1), url, 3, digest), releaseApk(json, tag))
        assertNull(releaseApk(json, "v2026.12.16"))
        assertNull(releaseApk(json, "v2026.02.30"))
        for (invalid in listOf("", "null", "$entry,$entry", entry.replace(PROJECT, "https://example.org"),
            entry.replace(digest, "bad"), entry.replace(":3,", ":0,"), entry.replace(":3,", ":9999999999,"),
            entry.replace(":3,", ":null,"), entry.replace("sha256:", "sha512:"))) {
            assertNull(invalid, releaseApk(JsonParser.parseString("""{"assets":[$invalid]}""").asJsonObject, tag))
        }
    }

    /** Check the digest, truncation, excess bytes, progress and write failures.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun downloadChecks() {
        val asset = ReleaseApk(tag.drop(1), url, 3, digest)
        val progress = mutableListOf<Int>()
        val output = ByteArrayOutputStream()
        asset.copyVerified("abc".byteInputStream(), output) { progress.add(it) }
        assertEquals("abc", output.toString())
        assertEquals(listOf(99), progress)
        for (payload in listOf("", "ab", "abcx", "abd")) {
            assertThrows(InvalidApk::class.java) { asset.copyVerified(payload.byteInputStream(), output) {} }
        }
        val full = object : java.io.OutputStream() {
            /** Reject [b] (Int) as a full disk would. Never returns. Callers: OutputStream.write. */
            override fun write(b: Int): Unit = throw IOException("Full")
        }
        assertThrows(IOException::class.java) { asset.copyVerified("abc".byteInputStream(), full) {} }
    }
}
