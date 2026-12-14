package com.mitahv.mobile.data

import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.model.ProxyType
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AppProxyTransportTest {
    /**
     * 检查协议输入范围和诊断文本，验证禁用代理时保留基础客户端。
     * 参数：无。返回：[Unit]。
     * Callers: JUnit 的 [Test] 运行器。
     */
    @Test fun validatesOnlyHostPortAndSupportedCredentials() {
        listOf("localhost", "proxy.example", "127.0.0.1", "::1", "[2001:db8::2]", "例子.测试").forEach {
            assertTrue(it, AppProxySettings.validHost(it))
        }
        listOf("", "a:80", "http://a", "name@host", "host/path", "bad host", "999.2.3.4", "localhost..",
            "[::1]:80", "-bad.example", "h#q", "host%2fpath").forEach {
            assertFalse(it, AppProxySettings.validHost(it))
        }
        listOf("1", "65535").forEach { assertTrue(AppProxySettings.validPort(it)) }
        listOf("", "0", "65536", "3.5", "+23").forEach { assertFalse(AppProxySettings.validPort(it)) }
        assertFalse(AppProxySettings.validCredentials("alice:other", "pass"))
        assertFalse(AppProxySettings.validCredentials("", "pass"))
        assertFalse(AppProxySettings.validCredentials("alice", "a\nb"))
        assertTrue(AppProxySettings.validCredentials("alice", "pass:with-colon"))
        val settings = AppProxySettings(username = "private-user", password = "private-password")
        assertFalse(settings.toString().contains("private-"))
        val base = OkHttpClient()
        assertSame(base, base.withAppProxy(settings))
    }

    /**
     * 经本机 HTTP 代理进行真实请求，检查首次请求无凭据、Basic 质询后只发送代理认证。
     * 参数：无。返回：[Unit]。
     * Callers: JUnit 的 [Test] 运行器。
     */
    @Test fun httpSendsBasicCredentialsOnlyAfterProxyChallenge() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val capture = CompletableFuture.supplyAsync {
                (1..2).map { attempt ->
                    server.accept().use { peer ->
                        peer.soTimeout = 5000
                        val lines = peer.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                            .lineSequence().takeWhile(String::isNotEmpty).toList()
                        val status = if (attempt == 1) "407 Proxy Authentication Required\r\nProxy-Authenticate: Basic realm=\"proxy\""
                            else "200 OK"
                        peer.getOutputStream().write("HTTP/1.1 $status\r\nConnection: close\r\nContent-Length: 0\r\n\r\n"
                            .toByteArray(Charsets.US_ASCII))
                        lines
                    }
                }
            }
            val settings = AppProxySettings(true, ProxyType.HTTP, "127.0.0.1", server.localPort, "fixture", "pwd")
            val client = OkHttpClient().withAppProxy(settings)
            client.newCall(Request.Builder().url("http://unresolved.invalid/path").build()).execute().use { assertEquals(200, it.code) }
            val requests = capture.get(6, TimeUnit.SECONDS)
            assertEquals("GET http://unresolved.invalid/path HTTP/1.1", requests.first().first())
            assertFalse(requests.first().any { it.startsWith("Proxy-Authorization:", true) })
            assertTrue(requests.last().contains("Proxy-Authorization: ${Credentials.basic("fixture", "pwd")}"))
            assertFalse(requests.flatten().any { it.startsWith("Authorization:", true) })
        }
    }

    /**
     * 通过本机 SOCKS5 服务验证无认证协商和远端域名解析。
     * 参数：无。返回：[Unit]。
     * Callers: JUnit 的 [Test] 运行器。
     */
    @Test fun socksSendsTheDestinationHostnameToTheProxy() {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 5000
            val destination = CompletableFuture.supplyAsync {
                server.accept().use { peer ->
                    peer.soTimeout = 5000
                    val input = DataInputStream(peer.getInputStream())
                    val output = peer.getOutputStream()
                    assertEquals(5, input.readUnsignedByte())
                    val methods = ByteArray(input.readUnsignedByte()).also(input::readFully)
                    assertTrue(0.toByte() in methods)
                    output.write(byteArrayOf(5, 0))
                    assertEquals(listOf(5, 1, 0, 3), List(4) { input.readUnsignedByte() })
                    val host = ByteArray(input.readUnsignedByte()).also(input::readFully).toString(Charsets.US_ASCII)
                    assertEquals(80, input.readUnsignedShort())
                    output.write(byteArrayOf(5, 0, 0, 1, 127, 0, 0, 1, 0, 80))
                    input.bufferedReader(Charsets.US_ASCII).lineSequence().takeWhile(String::isNotEmpty).toList()
                    output.write("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    host
                }
            }
            val settings = AppProxySettings(true, ProxyType.SOCKS5, "127.0.0.1", server.localPort)
            val client = OkHttpClient().withAppProxy(settings)
            client.newCall(Request.Builder().url("http://unresolved.invalid/path").build()).execute().use { assertEquals(200, it.code) }
            assertEquals("unresolved.invalid", destination.get(6, TimeUnit.SECONDS))
        }
    }
}
