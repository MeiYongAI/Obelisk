package com.mitahv.mobile.data

import com.mitahv.mobile.RequestState
import com.mitahv.mobile.parseLoadedPage
import com.mitahv.mobile.model.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

/** Exercises client request preparation through an in-memory transport; never contacts HV. */
class HentaiVerseClientEndpointTest {
    /** Verifies world-specific read-only requests and rejects a mismatched item ID.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun assistantReadsOnlySelectedWorld() = runBlocking {
        val inventory = requireNotNull(javaClass.getResource("/character-sections/inventory.html")).readText()
        val armor = requireNotNull(javaClass.getResource("/armory/charm-slot-empty.html")).readText()
        val history = requireNotNull(javaClass.getResource("/market-orders/buy-detail.html")).readText()
            .replace("Precursor Artifact", "World Seed")
        val market = """<div id="market_outer"><div id="market_itemlist"><table>
            <tr><th></th><th>Market Bid</th><th>Market Ask</th></tr>
            <tr onclick="document.location='?s=Bazaar&amp;ss=mk&amp;screen=browseitems&amp;filter=ma&amp;itemid=20001'">
            <td>World Seed</td><td>9 C</td><td>10 C</td></tr></table></div></div>"""
        for (world in HvWorld.entries) {
            val requests = mutableListOf<Request>()
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                requests += request
                val html = when (request.url.queryParameter("ss")) {
                    "it" -> inventory
                    "am" -> armor
                    "mk" -> if (request.url.queryParameter("itemid") == "20001") history else market
                    else -> error("Unexpected assistant route")
                }
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(html.toResponseBody()).build()
            }.build()
            val client = HentaiVerseClient(CookieJar.NO_COOKIES, httpClient = http)
            assertEquals(52519, client.fetchForgeSupply(world, false).stock?.get("Health Draught"))
            assertEquals(10.0, client.fetchForgeSupply(world, true).prices?.get("World Seed")?.ask)
            assertEquals("ma", requests.last().url.queryParameter("filter"))
            val quote = client.fetchForgeSupply(world, true, setOf("World Seed")).prices?.get("World Seed")
            assertEquals(3859.0, quote?.history?.get(ForgePrice.Day))
            assertEquals(4896.0, quote?.history?.get(ForgePrice.Year))
            val name = "Legendary Amber Power Helmet of Slaughter"
            assertEquals(6, client.fetchEquipmentReadout(world, "309083529", name)?.charmCapacity)
            assertNull(client.fetchEquipmentReadout(world, "123", name))
            assertEquals(6, requests.size)
            assertTrue(requests.all { it.method == "GET" && world.containsUrl(it.url) })
        }
    }

    /** Checks that only the requested slot's POST form is exposed by the read-only lookup.
     * Parameters: none. @return Unit. Callers: JUnit test runner.
     */
    @Test fun charmLookupRejectsWrongEquipmentSlotAndIncompleteResponses() {
        val world = HvWorld.Persistent
        val url = HvRoute.Armory.url(world).newBuilder().addQueryParameter("screen", "modify")
            .addQueryParameter("filter", "equipped").addQueryParameter("eqids[]", "309083529")
            .addQueryParameter("charmslot", "2").build()
        val html = requireNotNull(javaClass.getResource("/armory/charm-slot-empty.html")).readText()
        val replies = listOf(html,
            html.replace("name=\"eqids[]\" value=\"309083529\"", "name=\"eqids[]\" value=\"100\""),
            html.replace("const charmslot = 2;", "const charmslot = 3;"),
            html.replace("method=\"post\"", "method=\"get\""),
            html.replace("id=\"setcharm\"", "id=\"missing\""),
            "<html><body>No equipment selected</body></html>")
        val requests = mutableListOf<Request>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val body = replies[requests.size]
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        val client = HentaiVerseClient(CookieJar.NO_COOKIES, httpClient = http)
        val form = runBlocking { client.fetchArmoryCharm(world, url) }
        assertEquals(2, form.armoryCharm?.slot)
        assertEquals("POST", form.actions.single().method)
        assertEquals(url, form.actions.single().url)
        assertEquals("309083529", form.actions.single().fields.toMap()["eqids[]"])
        repeat(replies.size - 1) {
            assertThrows(PageParseException::class.java) { runBlocking { client.fetchArmoryCharm(world, url) } }
        }
        for (key in listOf("screen", "s", "ss", "eqids[]", "charmslot")) {
            val ambiguous = url.newBuilder().addQueryParameter(key, url.queryParameter(key)).build()
            assertThrows(PageParseException::class.java) { runBlocking { client.fetchArmoryCharm(world, ambiguous) } }
        }
        assertThrows(PageParseException::class.java) { runBlocking { client.fetchArmoryCharm(HvWorld.Isekai, url) } }
        assertEquals(replies.size, requests.size)
        assertTrue(requests.all { it.method == "GET" && it.url == url && it.body == null && it.cacheControl.noCache })
    }

    @Test fun compressedBattleRepliesUseTheSameTurnParser() = runBlocking {
        val world = HvWorld.Persistent
        val url = HvRoute.Battle.url(world)
        val json = """{"textlog":[{"t":"You hit the monster."}]}"""
        val gzip = java.io.ByteArrayOutputStream().also { bytes ->
            java.util.zip.GZIPOutputStream(bytes).use { it.write(json.toByteArray()) }
        }.toByteArray()
        val brotli = java.util.Base64.getDecoder().decode("ixSAeyJ0ZXh0bG9nIjpbeyJ0IjoiWW91IGhpdCB0aGUgbW9uc3Rlci4ifV19Aw==")
        for ((encoding, bytes) in listOf("br" to brotli, "gzip" to gzip, "identity" to json.toByteArray())) {
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                assertEquals(setOf("br", "gzip"), request.header("Accept-Encoding")!!.split(",").toSet())
                Response.Builder().request(request).protocol(Protocol.HTTP_2).code(200).message("OK")
                    .header("Content-Encoding", encoding).body(bytes.toResponseBody()).build()
            }.build()
            val response = HentaiVerseClient(CookieJar.NO_COOKIES, httpClient = http)
                .submitBattleAction(world, url, "fixture", BattleAction("attack", 1))
            assertEquals("You hit the monster.", response.getJSONArray("textlog").getJSONObject(0).getString("t"))
        }
    }

    @Test fun battleRefreshReadsTheCurrentUrlAndDisplaysTheReturnedLobby() = runBlocking {
        val world = HvWorld.Isekai
        val url = HvRoute.Battle.url(world)
        val responses = listOf("/battle-active/ring-of-blood.html", "/battle-modes/ar-low-level.html")
        val requests = mutableListOf<Request>()
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val html = requireNotNull(javaClass.getResource(responses[requests.size])).readText()
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(html.toResponseBody()).build()
        }.build()
        val client = HentaiVerseClient(CookieJar.NO_COOKIES, httpClient = transport)
        val initial = client.fetchPage(world, url)
        assertTrue(parseLoadedPage(HvRoute.Battle, world, initial.html, false, initial.url, emptyList()) is RequestState.BattleReady)
        val refreshed = client.fetchPage(world, url, forceNetwork = true)
        assertTrue(parseLoadedPage(HvRoute.Battle, world, refreshed.html, false, refreshed.url, emptyList()) is RequestState.ArenaReady)
        val refresh = requests.last()
        assertEquals(url, refresh.url)
        assertEquals("GET", refresh.method)
        assertNull(refresh.body)
        assertTrue(refresh.cacheControl.noCache)
    }

    @Test fun foregroundPagesAndBattleActionsProceedWhileSameHostImagesAreStillPending() = runBlocking {
        val world = HvWorld.Persistent
        val url = HvRoute.Battle.url(world)
        val imageSlots = CountDownLatch(5)
        val releaseImages = CountDownLatch(1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val reply = Response.Builder().request(request).protocol(Protocol.HTTP_2).code(200).message("OK")
            when {
                request.url.encodedPath.endsWith(".png") -> {
                    imageSlots.countDown()
                    check(releaseImages.await(10, TimeUnit.SECONDS)) { "Battle requests waited behind image downloads" }
                    reply.body("icon".toResponseBody())
                }
                request.method == "POST" -> {
                    assertEquals("/json", request.url.encodedPath)
                    assertTrue(request.body!!.isOneShot())
                    assertTrue(request.cacheControl.noStore)
                    reply.body("{}".toResponseBody())
                }
                request.url == HvRoute.Equipment.url(world) -> {
                    assertFalse(request.cacheControl.noCache)
                    reply.body("<html>Equipment</html>".toResponseBody())
                }
                else -> {
                    assertEquals(url, request.url)
                    assertTrue(request.cacheControl.noCache)
                    assertEquals(setOf("br", "gzip"), request.header("Accept-Encoding")!!.split(",").toSet())
                    val compressed = java.util.Base64.getDecoder().decode("iwmAPGh0bWw+Um91bmQgMjwvaHRtbD4D")
                    reply.header("Content-Encoding", "br").body(compressed.toResponseBody())
                }
            }.build()
        }.build()
        val client = HentaiVerseClient(CookieJar.NO_COOKIES, httpClient = http)
        val images = (1..5).map { index ->
            async(Dispatchers.IO) { client.fetchImage(world, url, requireNotNull(url.resolve("/y/$index.png"))) }
        }
        try {
            assertTrue(imageSlots.await(4, TimeUnit.SECONDS))
            assertEquals("<html>Equipment</html>", client.fetchPage(world, HvRoute.Equipment.url(world)).html)
            client.submitBattleAction(world, url, "fixture", BattleAction("attack", 1))
            assertEquals("<html>Round 2</html>", client.fetchPage(world, url, forceNetwork = true).html)
        } finally {
            releaseImages.countDown()
            images.awaitAll()
            http.dispatcher.executorService.shutdown()
            http.connectionPool.evictAll()
        }
    }

    @Test fun everyClientOperationUsesSelectedSiteAndPreservesPayload() = runBlocking {
        for (world in HvWorld.entries) for (site in HvSite.entries) {
            val requests = mutableListOf<Request>()
            val transport = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                requests += request
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body((if (request.url.encodedPath.endsWith("/json")) "{}" else "<html></html>").toResponseBody()).build()
            }.build()
            val client = HentaiVerseClient(CookieJar.NO_COOKIES, site, transport)
            val current = HvRoute.Equipment.url(world).newBuilder().addQueryParameter("filter", "1h").build()
            client.fetchHtml(HvRoute.Character, world)
            client.fetchPage(world, current)
            client.executeNativeAction(world, NativeAction(current, fields = listOf("eqids[]" to "123", "eqids[]" to "456"), label = "Equip"))
            client.restoreStamina(world, HvRoute.Equipment, HvStaminaRecovery(current, listOf("recover" to "stamina")), current)
            client.startArenaChallenge(HvRoute.Battle, world, 1, "synthetic-token")
            client.submitPersonaForm(world, "2", rename = "A & B")
            client.submitAttributeAllocation(world, mapOf("str" to 1))
            client.submitBattleAction(world, HvRoute.Battle.url(world), "synthetic-token", BattleAction("attack", 1))

            assertEquals(8, requests.size)
            assertTrue(requests.all { it.url.host == world.baseUrl(site).host })
            assertTrue(requests.all { world.containsUrl(it.url, allowJson = true) })
            requests.forEach { request ->
                HvEndpointPolicy.check(request)
                request.header("Referer")?.let { assertTrue(it.startsWith(world.baseUrl(site).toString())) }
                if (request.method == "POST") assertTrue(request.body!!.isOneShot())
            }
            assertEquals("1h", requests[1].url.queryParameter("filter"))
            assertEquals("eqids%5B%5D=123&eqids%5B%5D=456", requests[2].bodyText())
            assertEquals("recover=stamina", requests[3].bodyText())
            assertEquals("initid=1&postoken=synthetic-token", requests[4].bodyText())
            assertTrue(requests[5].bodyText().contains("persona_rename=A%20%26%20B"))
            assertTrue(requests[6].bodyText().contains("str_delta=1"))
            assertEquals("${world.baseUrl.encodedPath}json", requests[7].url.encodedPath)
            assertEquals(HvRoute.Battle.url(world, site).toString(), requests[7].header("Referer"))
        }
    }

    @Test fun actionForOtherWorldIsRejectedBeforeTransport() = runBlocking {
        var requests = 0
        val transport = OkHttpClient.Builder().addInterceptor { requests++; error("Must not reach transport") }.build()
        val client = HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Alt, transport)
        var rejected = false
        try {
            client.executeNativeAction(HvWorld.Persistent, NativeAction(HvRoute.Bazaar.url(HvWorld.Isekai), label = "Buy"))
        } catch (_: IllegalArgumentException) { rejected = true }
        assertTrue(rejected)
        assertEquals(0, requests)
    }

    private fun Request.bodyText(): String = Buffer().also { body!!.writeTo(it) }.readUtf8()
}
