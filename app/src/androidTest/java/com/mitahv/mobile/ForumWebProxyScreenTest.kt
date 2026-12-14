package com.mitahv.mobile

import android.content.res.Resources
import android.os.Build
import android.os.SystemClock
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.webkit.WebView
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.core.view.descendants
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.webkit.WebViewFeature
import com.mitahv.mobile.i18n.ProvideLocalizedText
import com.mitahv.mobile.model.AppProxySettings
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ForumWebProxyScreenTest {
    /**
     * Records the login browser's CONNECT locally, then checks for a direct TLS connection after clearing the override.
     * Parameters: None.
     * @return [Unit]. Fails on a missing tunnel, unexpected target or retained proxy after disabling.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun forumLoginUsesTheConfiguredHttpProxyAndClearsItWhenDisabled() {
        assumeTrue(WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE))
        val loopback = InetAddress.getByName("127.0.0.1")
        val target = "obelisk-webview-proxy.invalid"
        val disabled = AppProxySettings()
        try {
            ServerSocket(0, 8, loopback).use { proxyServer ->
                proxyServer.soTimeout = 15_000
                ServerSocket(0, 8, loopback).use { origin ->
                    origin.soTimeout = 15_000
                    val proxy = AppProxySettings(enabled = true, host = loopback.hostAddress!!, port = proxyServer.localPort)
                    val settings = mutableStateOf(proxy.copy(username = "fixture"))
                    val url = mutableStateOf("https://$target/")
                    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                        lateinit var resources: Resources
                        scenario.onActivity { activity ->
                            resources = activity.resources
                            activity.setContent {
                                ProvideLocalizedText {
                                    MaterialTheme {
                                        ForumLoginScreen(busy = false, error = null, loginUrl = url.value,
                                            proxy = settings.value, onBack = {}, onCookiesCaptured = { error("Unexpected session") })
                                    }
                                }
                            }
                        }
                        val blocked = resources.getString(R.string.forum_proxy_auth_required)
                        awaitVisibleText(blocked)
                        scenario.onActivity { activity ->
                            val content = activity.findViewById<ViewGroup>(android.R.id.content)
                            assertFalse(content.descendants.any { it is WebView })
                            settings.value = proxy
                        }
                        proxyServer.accept().use { tunnel ->
                            tunnel.soTimeout = 8_000
                            val connect = tunnel.getInputStream().bufferedReader(Charsets.US_ASCII).readLine()
                            assertEquals("CONNECT $target:443 HTTP/1.1", connect)
                            tunnel.getOutputStream().write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                                .toByteArray(Charsets.US_ASCII))
                        }
                        scenario.onActivity {
                            url.value = "https://127.0.0.1:${origin.localPort}/"
                            settings.value = disabled
                        }
                        origin.accept().use { connection ->
                            connection.soTimeout = 8_000
                            // The HTTPS origin receives a TLS handshake record once the override has been cleared.
                            assertEquals(0x16, connection.getInputStream().read())
                        }
                    }
                }
            }
        } finally {
            runBlocking { forumWebProxy.configure(disabled, forLogin = false) }
        }
    }

    /**
     * Traverses Compose's virtual accessibility children and retains the visible labels for failure diagnostics.
     * @param expected String for the login notice localized by the activity.
     * @return [Unit]. Fails if the notice is absent after eight seconds.
     * Callers: ForumWebProxyScreenTest.forumLoginUsesTheConfiguredHttpProxyAndClearsItWhenDisabled.
     */
    private fun awaitVisibleText(expected: String) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val until = SystemClock.elapsedRealtime() + 8_000
        val visible = mutableListOf<String>()
        do {
            if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val pending = ArrayDeque<AccessibilityNodeInfo>()
            automation.rootInActiveWindow?.let(pending::addLast)
            visible.clear()
            while (pending.isNotEmpty()) {
                val node = pending.removeFirst()
                if (node.isVisibleToUser) {
                    listOfNotNull(node.text, node.contentDescription, node.error).forEach { visible += it.toString() }
                }
                for (child in 0 until node.childCount) node.getChild(child)?.let(pending::addLast)
            }
            if (visible.any { expected in it }) return
            SystemClock.sleep(60)
        } while (SystemClock.elapsedRealtime() < until)
        throw AssertionError("Missing '$expected' among $visible; provider: ${WebView.getCurrentWebViewPackage()?.packageName}")
    }
}
