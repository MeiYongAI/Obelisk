package com.mitahv.mobile.data

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.model.ProxyType
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoginProxyTransportTest {
    private val target = "obelisk-native-proxy.invalid"

    /**
     * Checks the HTTPS CONNECT authority and that forum credentials remain outside the plain-text proxy handshake.
     * Parameters: None.
     * @return [Unit]. Fails if the Android login transport skips the proxy or exposes the submitted form.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun accountLoginTunnelsHttpsThroughHttpProxy() {
        recordLogin(ProxyType.HTTP) { socket ->
            val headers = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
                .lineSequence().takeWhile(String::isNotEmpty).toList()
            assertEquals("CONNECT $target:443 HTTP/1.1", headers.first())
            assertTrue(headers.none { it.contains("fixture-password") })
            socket.getOutputStream().write("HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
                .toByteArray(Charsets.US_ASCII))
        }
    }

    /**
     * Verifies that Android sends the DNS name and HTTPS port to the SOCKS5 peer for remote resolution.
     * Parameters: None.
     * @return [Unit]. Fails on local name resolution, missing SOCKS negotiation or an incorrect address type.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun accountLoginSendsHostnameToSocks5ProxyForRemoteResolution() {
        recordLogin(ProxyType.SOCKS5) { socket ->
            val input = DataInputStream(socket.getInputStream())
            val output = socket.getOutputStream()
            assertEquals(5, input.readUnsignedByte())
            val methods = ByteArray(input.readUnsignedByte()).also(input::readFully)
            assertTrue(0.toByte() in methods)
            output.write(byteArrayOf(5, 0))
            assertEquals(listOf(5, 1, 0, 3), List(4) { input.readUnsignedByte() })
            assertEquals(target, ByteArray(input.readUnsignedByte()).also(input::readFully).toString(Charsets.US_ASCII))
            assertEquals(443, input.readUnsignedShort())
            output.write(byteArrayOf(5, 4, 0, 1, 0, 0, 0, 0, 0, 0))
        }
    }

    /**
     * Drives a synthetic password login to a reserved host through a loopback recording proxy.
     * @param type [ProxyType] to apply to the production login client's base transport.
     * @param inspect Callback reading the handshake from the accepted [Socket] and rejecting the connection.
     * @return [Unit]. Waits for the handshake and the expected login transport failure.
     * Callers: LoginProxyTransportTest.accountLoginTunnelsHttpsThroughHttpProxy and
     * LoginProxyTransportTest.accountLoginSendsHostnameToSocks5ProxyForRemoteResolution.
     */
    private fun recordLogin(type: ProxyType, inspect: (Socket) -> Unit) = runBlocking {
        val loopback = InetAddress.getByName("127.0.0.1")
        ServerSocket(0, 1, loopback).use { server ->
            server.soTimeout = 8_000
            val capture = async(Dispatchers.IO) {
                server.accept().use { peer ->
                    peer.soTimeout = 8_000
                    inspect(peer)
                }
            }
            val host = requireNotNull(loopback.hostAddress)
            val base = OkHttpClient.Builder().dns(object : Dns {
                /**
                 * Resolves only the synthetic proxy so that the test never uses an external resolver.
                 * @param hostname String submitted to OkHttp's DNS lookup.
                 * @return List containing the loopback [InetAddress] for the proxy hostname.
                 * Callers: OkHttp route selection in LoginProxyTransportTest.recordLogin.
                 */
                override fun lookup(hostname: String): List<InetAddress> =
                    if (hostname == host) listOf(loopback) else throw UnknownHostException(hostname)
            }).addInterceptor { chain ->
                val request = chain.request()
                assertEquals("forums.e-hentai.org", request.url.host)
                chain.proceed(request.newBuilder().url(request.url.newBuilder().host(target).build()).build())
            }.connectTimeout(6, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).build()
            val client = base.withAppProxy(AppProxySettings(true, type, host, server.localPort))
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            val cookieFile = "instrumentation-proxy-login-${type.name}"
            val isolated = object : ContextWrapper(context) {
                /** Uses this fixture context. Parameters: None. @return [Context]. Callers: PersistentCookieJar. */
                override fun getApplicationContext(): Context = this

                /**
                 * Scopes session storage to the proxy test.
                 * @param name String identifying the preferences requested by the production cookie jar.
                 * @param mode Int containing the Android preferences access mode.
                 * @return [SharedPreferences] for the isolated test file.
                 * Callers: PersistentCookieJar constructor.
                 */
                override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                    context.getSharedPreferences(cookieFile, mode)
            }
            try {
                val login = LoginSessionClient(PersistentCookieJar(isolated), HvSite.Main, client)
                assertThrows(IOException::class.java) {
                    runBlocking { login.signIn("fixture", "fixture-password", HvWorld.Persistent) }
                }
                capture.await()
            } finally {
                context.deleteSharedPreferences(cookieFile)
            }
        }
    }
}
