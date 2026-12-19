package com.mitahv.mobile

import android.app.Application
import android.content.Intent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.buffer
import okio.source
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Offline upgrade tests. Supply a higher-version, same-signed APK in the test device cache for the full path. */
@RunWith(AndroidJUnit4::class)
class UpdateInstallTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application

    /** Verify that the current version cannot upgrade itself and unrelated cache files stay private.
     * No arguments. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun installerBoundary() {
        val current = File(app.applicationInfo.sourceDir)
        val installed = app.packageManager.getPackageInfo(app.packageName, 0)
        val version = requireNotNull(installed.versionName)
        @Suppress("DEPRECATION")
        assertEquals(releaseVersionCode(version), installed.versionCode)
        assertThrows(InvalidApk::class.java) { app.verifyPackage(current, version) }
        assertThrows(IllegalArgumentException::class.java) { app.installIntent(File(app.cacheDir, "outside.apk")) }
        val intent = app.installIntent(File(app.cacheDir, "updates/Obelisk.apk"))
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("content", intent.data?.scheme)
        assertEquals("${app.packageName}.updates", intent.data?.authority)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
    }

    /** Exercise cancellation, integrity checks, retry and the install permission dialog with a local APK.
     * No parameters. Returns Unit. Callers: AndroidJUnit4 when supplied a newer cache/upgrade-test.apk.
     */
    @Test fun offlineUpgrade() {
        val source = File(app.cacheDir, "upgrade-test.apk")
        assumeTrue(source.isFile)
        val version = requireNotNull(app.packageManager.getPackageArchiveInfo(source.path, 0)?.versionName)
        val hash = MessageDigest.getInstance("SHA-256").digest(source.readBytes()).joinToString("") { "%02x".format(it) }
        val name = "Obelisk-$version.apk"
        val url = "$PROJECT/releases/download/v$version/$name"
        val json = """{"tag_name":"v$version","assets":[{"name":"$name","size":${source.length()},"digest":"sha256:$hash","browser_download_url":"$url"}]}"""
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        var corrupt = true
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = if (request.url.host == "api.github.com") json.toResponseBody()
            else if (request.url.host == "raw.githubusercontent.com") "## $version · Test\n- Verified release".toResponseBody()
            else {
                check(request.url.toString() == url)
                started.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                if (corrupt) "incomplete".toResponseBody() else source.source().buffer().asResponseBody(contentLength = source.length())
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()
        }.build()
        val preferences = AppPreferences(app)
        val previous = preferences.lastUpdateCheck
        val updates = AppUpdates(app)
        try {
            runBlocking(Dispatchers.Main) {
                updates.check(client, true)
                assertEquals("v$version", updates.available)
                updates.download(client)
                withTimeout(5000) { while (started.count > 0) delay(10) }
                updates.cancelDownload()
                release.countDown()
                withTimeout(5000) { while (updates.progress != null) delay(10) }
                assertNull(updates.verified)
                assertNull(updates.error)
                updates.download(client)
                withTimeout(5000) { while (updates.progress != null) delay(10) }
                assertEquals(R.string.update_mismatch, updates.error)
                corrupt = false
                updates.download(client)
                withTimeout(20000) { while (updates.progress != null) delay(20) }
                assertNull(updates.error)
                assertEquals(source.length(), requireNotNull(updates.verified).length())
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var label: String
                lateinit var denied: String
                scenario.onActivity { activity ->
                    label = activity.getString(R.string.update_install)
                    denied = activity.getString(R.string.update_denied)
                    activity.setContent { MaterialTheme { UpdatePrompt(updates, client) } }
                }
                val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
                val button = awaitNode(label)
                if (!app.packageManager.canRequestPackageInstalls()) {
                    assertTrue(generateSequence(button) { it.parent }.first { it.isClickable }
                        .performAction(AccessibilityNodeInfo.ACTION_CLICK))
                    val deadline = android.os.SystemClock.elapsedRealtime() + 6000
                    do {
                        val owner = automation.rootInActiveWindow?.packageName
                        if (owner != null && owner != app.packageName) break
                        Thread.sleep(100)
                    } while (android.os.SystemClock.elapsedRealtime() < deadline)
                    assertNotEquals(app.packageName, requireNotNull(automation.rootInActiveWindow?.packageName))
                    assertTrue(automation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
                    awaitNode(denied)
                    awaitNode(label)
                }
            }
        } finally {
            release.countDown()
            preferences.lastUpdateCheck = previous
            updates.verified?.let { check(it.delete()) }
        }
    }

    /** Wait for Compose text in the active dialog, including nodes under scroll containers.
     * @param label String localized control text. @return AccessibilityNodeInfo with the matching text.
     * Callers: offlineUpgrade.
     */
    private fun awaitNode(label: String): AccessibilityNodeInfo {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = android.os.SystemClock.elapsedRealtime() + 6000
        do {
            val nodes = mutableListOf<AccessibilityNodeInfo>()
            automation.rootInActiveWindow?.let { nodes.add(it) }
            var i = 0
            while (i < nodes.size) {
                val node = nodes[i++]
                if (node.text?.toString() == label) return node
                (0 until node.childCount).mapNotNullTo(nodes) { node.getChild(it) }
            }
            Thread.sleep(100)
        } while (android.os.SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Expected $label")
    }
}
