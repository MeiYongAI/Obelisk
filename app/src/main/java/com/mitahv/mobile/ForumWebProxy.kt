package com.mitahv.mobile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.model.ProxyType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.Executor
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

internal enum class ForumProxyState { Applying, Ready, AuthRequired, Unavailable }

/** Serializes changes to the process-wide WebView override across composition and activity lifetimes. */
internal class ForumProxyController(
    private val supportsProxy: () -> Boolean,
    private val applyRule: (String?, Runnable) -> Unit,
) {
    private val mutex = Mutex()
    private var appliedRule: String? = null

    /**
     * Waits for Chromium to acknowledge the chosen route before admitting a login page.
     * @param settings [AppProxySettings] containing the saved endpoint and authentication mode.
     * @param forLogin Boolean indicating a login request. Settings updates only maintain an existing override.
     * @return [ForumProxyState] indicating whether the web login may issue network requests.
     * Callers: ForumWebProxy.kt:SyncWebViewProxy and LoginScreen.kt:ForumLoginScreen.
     */
    suspend fun configure(settings: AppProxySettings, forLogin: Boolean): ForumProxyState = mutex.withLock {
        val authenticated = settings.enabled && settings.username.isNotEmpty()
        if (authenticated) return@withLock ForumProxyState.AuthRequired
        if (appliedRule == null && !forLogin) return@withLock ForumProxyState.Ready
        val rule = if (settings.enabled) {
            val scheme = if (settings.type == ProxyType.HTTP) "http" else "socks5"
            val host = settings.networkHost
            val authority = if (':' in host) "[$host]" else host
            "$scheme://$authority:${settings.port}"
        } else null
        if (rule != appliedRule) {
            if (!supportsProxy()) return@withLock ForumProxyState.Unavailable
            // Chromium applies queued operations even if their caller leaves the screen.
            // Keep the mutex until the native callback so that a later clear cannot finish first.
            try {
                suspendCoroutine<Unit> { continuation ->
                    applyRule(rule, Runnable { continuation.resume(Unit) })
                }
            } catch (_: IllegalArgumentException) {
                // An installed provider can reject a rule supported by newer providers.
                return@withLock ForumProxyState.Unavailable
            }
            appliedRule = rule
        }
        ForumProxyState.Ready
    }
}

private val callbackExecutor = Executor { runnable -> runnable.run() }
internal val forumWebProxy = ForumProxyController(
    supportsProxy = { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) },
    applyRule = { rule, done ->
        val controller = ProxyController.getInstance()
        if (rule == null) controller.clearProxyOverride(callbackExecutor, done)
        else {
            val config = ProxyConfig.Builder().addProxyRule(rule).removeImplicitRules().build()
            controller.setProxyOverride(config, callbackExecutor, done)
        }
    },
)

/**
 * Clears or updates the in-process override after a settings change, without starting an unused WebView.
 * @param proxy [AppProxySettings] selected by the player.
 * @return [Unit]. Updates the existing Chromium override when needed.
 * Callers: MainActivity.kt:ObeliskApp.
 */
@Composable
internal fun SyncWebViewProxy(proxy: AppProxySettings) {
    LaunchedEffect(proxy) { forumWebProxy.configure(proxy, forLogin = false) }
}
