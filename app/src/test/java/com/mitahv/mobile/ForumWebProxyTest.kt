package com.mitahv.mobile

import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.model.ProxyType
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ForumWebProxyTest {
    private val http = AppProxySettings(enabled = true, host = "proxy.example", port = 3128)

    /**
     * Checks that a disabled, unused or authenticated proxy never starts Chromium to render login.
     * Parameters: None.
     * @return [Unit]. Fails if a provider is accessed prematurely or an authenticated login is admitted.
     * Callers: JUnit via [Test].
     */
    @Test fun unusedOverrideIsLazyAndAuthenticatedLoginIsBlocked() = runBlocking {
        val controller = ForumProxyController({ error("Unexpected provider access") }, { _, _ -> error("Unexpected override") })
        assertEquals(ForumProxyState.Ready, controller.configure(AppProxySettings(), forLogin = true))
        assertEquals(ForumProxyState.Ready, controller.configure(http, forLogin = false))
        assertEquals(ForumProxyState.AuthRequired, controller.configure(http.copy(username = "fixture"), forLogin = true))
        val unsupported = ForumProxyController({ false }, { _, _ -> error("Unexpected override") })
        assertEquals(ForumProxyState.Unavailable, unsupported.configure(http, forLogin = true))
    }

    /**
     * Checks that cancelled login, replacement and clear operations finish in native callback order.
     * Parameters: None.
     * @return [Unit]. Fails on an early ready result, leaked credentials or an overlapping override.
     * Callers: JUnit via [Test].
     */
    @Test fun cancelledLoginAndSettingsChangesWaitForEachProviderAcknowledgement() = runBlocking {
        val requests = mutableListOf<String?>()
        val callbacks = Channel<Runnable>(Channel.UNLIMITED)
        val controller = ForumProxyController({ true }, { rule, callback ->
            requests += rule
            callbacks.trySend(callback).getOrThrow()
        })
        val first = async(start = CoroutineStart.UNDISPATCHED) { controller.configure(http, forLogin = true) }
        assertFalse(first.isCompleted)
        first.cancel()
        val socks = http.copy(type = ProxyType.SOCKS5, host = "::1", port = 1080)
        val replacement = async(start = CoroutineStart.UNDISPATCHED) { controller.configure(socks, forLogin = true) }
        val requestsBeforeAck = requests.toList()
        callbacks.receive().run()
        val socksApplied = withTimeout(5_000) { callbacks.receive() }
        val readyBeforeAck = replacement.isCompleted
        socksApplied.run()
        assertEquals(ForumProxyState.Ready, replacement.await())
        assertEquals(listOf("http://proxy.example:3128"), requestsBeforeAck)
        assertEquals("socks5://[::1]:1080", requests.last())
        assertFalse(readyBeforeAck)
        val protected = http.copy(username = "fixture", password = "example")
        assertEquals(ForumProxyState.AuthRequired, controller.configure(protected, forLogin = true))
        val clear = async(start = CoroutineStart.UNDISPATCHED) { controller.configure(AppProxySettings(), forLogin = false) }
        val clearedBeforeAck = clear.isCompleted
        callbacks.receive().run()
        assertEquals(ForumProxyState.Ready, clear.await())
        assertEquals(listOf("http://proxy.example:3128", "socks5://[::1]:1080", null), requests)
        assertFalse(clearedBeforeAck)
    }
}
