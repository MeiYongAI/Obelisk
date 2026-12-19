package com.mitahv.mobile

import com.mitahv.mobile.model.AppLanguage
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class UpdateTest {
    /** Exclude adjacent versions, links and Markdown delimiters. No parameters. @return Unit. Callers: JUnit. */
    @Test fun localizedReleaseSection() {
        val markdown = """
            ## 1.0.10 · Newer
            - unrelated
            ## 1.0.1 · 修正
            [APK](https://example.org)
            ### 改善点
            - **速度** [詳細](https://example.org)
            ## 1.0.0 · Initial
            - unrelated
        """.trimIndent()
        assertEquals(listOf(ReleaseLine("改善点", true, false), ReleaseLine("速度 詳細", false, true)),
            releaseNotes(markdown, "v1.0.1"))
        assertTrue(releaseNotes(markdown, "v1.0.2").isEmpty())
    }

    /** Check ordering at patch, minor and major boundaries. No parameters. @return Unit. Callers: JUnit. */
    @Test fun releases() {
        assertEquals(true, newerVersion("v1.0.1", "1.0.0"))
        assertEquals(true, newerVersion("v1.0.10", "1.0.9"))
        assertEquals(true, newerVersion("v1.10.0", "1.9.999"))
        assertEquals(true, newerVersion("v2.0.0", "1.999.999"))
        assertEquals(false, newerVersion("v1.0.1", "1.0.1"))
        assertEquals(false, newerVersion("v1.1.12", "2.0.0"))
    }

    /** Check the full Android version code range and distinguish component boundaries.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun versionCodes() {
        assertEquals(1_000_000_000, releaseVersionCode("0.0.0"))
        assertEquals(1_001_000_000, releaseVersionCode("1.0.0"))
        assertEquals(1_001_002_034, releaseVersionCode("1.2.34"))
        assertEquals(1_001_023_004, releaseVersionCode("1.23.4"))
        assertEquals(1_999_999_999, releaseVersionCode("999.999.999"))
    }

    /** Reject unsupported versions before prompting or looking for a downloadable update.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun unsupportedVersions() {
        for (tag in listOf("v2026.12.16", "v2027.01.01", "v1.0.0-rc1", "v1.0.0+11", "v1.0.0/../x",
            "V1.0.0", "1.0.0", "v01.0.0", "v1.00.0", "v1.0.01", "v1.1000.0", "v1.0.1000", "v1.0", "v1.0.0.0", "")) {
            assertNull(tag, newerVersion(tag, "1.0.0"))
        }
        assertNull(newerVersion("v1.0.1", "2026.12.16"))
        assertNull(newerVersion("v1.0.1", "v1.0.0"))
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
    private val tag = "v1.0.1"
    private val url = "$PROJECT/releases/download/$tag/Obelisk-1.0.1.apk"
    private val entry = """{"name":"Obelisk-1.0.1.apk","browser_download_url":"$url","size":3,"digest":"sha256:$digest"}"""

    /** Accept one exactly named APK from this tag and reject malformed or foreign assets.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun verifiedReleaseAssets() {
        val json = JsonParser.parseString("""{"assets":[{"name":"checksums"},$entry]}""").asJsonObject
        assertEquals(ReleaseApk(tag.drop(1), url, 3, digest), releaseApk(json, tag))
        assertNull(releaseApk(json, "v1.0.2"))
        for (version in listOf("2026.12.16", "1.01.0", "1.0.1-rc1")) {
            val bad = JsonParser.parseString(json.toString().replace("1.0.1", version)).asJsonObject
            assertNull(version, releaseApk(bad, "v$version"))
        }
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
