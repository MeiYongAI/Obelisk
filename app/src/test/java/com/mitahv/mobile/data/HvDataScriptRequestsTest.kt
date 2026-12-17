package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class HvDataScriptRequestsTest {
    /** Reads renamed equipment and elemental damage from successive pre-battle equipment responses.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun battlePreparationReadsCurrentWeaponsAndDamageFromTheRequestedWorld() = runBlocking {
        val original = "Legendary Tempestuous Willow Staff of Destruction"
        val html = requireNotNull(javaClass.getResource("/character-sections/equipment.html")).readText()
        var title = original
        var wind = "399.8%"
        var activeSet = 1
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("GET", request.method)
            val character = HvRoute.Character.url(HvWorld.Isekai,HvSite.Alt)
            val equipment = HvRoute.Equipment.url(HvWorld.Isekai,HvSite.Alt)
            assertTrue(request.url == character || request.url == equipment)
            assertTrue(request.cacheControl.noCache)
            val body = if (request.url == character) requireNotNull(javaClass.getResource("/character/persistent.html")).readText()
            else html.replace("set1_on", if (activeSet == 1) "set1_on" else "set1_off")
                .replace("set2_off", if (activeSet == 2) "set2_on" else "set2_off").replace(original, "My staff").replace("399.8%", wind).replace("<body>",
                """<body><script>var dynjs_equip={"303429104":{"n":"$title","t":"My staff"}};</script>""")
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        try {
            val client = HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Alt, transport)
            val roster = requireNotNull(client.fetchBattlePersonas(HvWorld.Isekai))
            assertEquals("2", roster.personaId)
            assertEquals(listOf("1","2","3"), roster.personaOptions.map { it.id })
            val firstPage = requireNotNull(client.fetchBattleEquipmentPage(HvWorld.Isekai, withBonuses = true))
            assertNull(firstPage.detailFailure)
            val first = requireNotNull(firstPage.page.battleEquipment)
            assertEquals("Willow Staff", first.main?.base)
            assertEquals("Wind", first.element)
            assertEquals(1, firstPage.page.activeEquipmentSet)
            title = "Legendary Demonic Katalox Staff of Destruction"
            wind = "1.0%"
            activeSet = 2
            val secondPage = requireNotNull(client.fetchBattleEquipmentPage(HvWorld.Isekai, withBonuses = true))
            val second = requireNotNull(secondPage.page.battleEquipment)
            assertEquals(2, secondPage.page.activeEquipmentSet)
            val overview = requireNotNull(client.fetchBattleEquipmentPage(HvWorld.Isekai, withBonuses = false)).page
            assertEquals(second, overview.battleEquipment)
            assertEquals(2, overview.copy(groups = emptyList()).activeEquipmentSet)
            assertNull(overview.copy(navigation = overview.navigation.map { it.copy(selected = false) }).activeEquipmentSet)
            assertEquals("Katalox Staff", second.main?.base)
            assertEquals("Dark", second.element)
            assertEquals(1.0, second.bonuses.getValue("Wind"), 0.0)
        } finally {
            transport.dispatcher.executorService.shutdownNow()
            transport.connectionPool.evictAll()
        }
    }

    /** Verifies that set selection survives a failed dictionary request and that slot-only reads skip it.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun activeSetDoesNotRequireEquipmentDictionary() = runBlocking {
        val html = """<div id="eqch_outer"><div id="eqsb"></div><div id="eqsl"><img src="set3_on.png"></div></div>
            <script src="/dynjs/149140/equip-1234.js"></script>"""
        var requests = 0
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.url.encodedPath.endsWith(".js")) {
                requests++
                throw IOException("Equipment details unavailable")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(html.toResponseBody()).build()
        }.build()
        try {
            val client = HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Main, transport)
            val slots = requireNotNull(client.fetchBattleEquipmentPage(HvWorld.Persistent, withBonuses = false, withNavigation = true))
            assertNull(slots.navigation)
            assertEquals(3, slots.page.activeEquipmentSet)
            assertNull(slots.detailFailure)
            assertEquals(0, requests)
            val details = requireNotNull(client.fetchBattleEquipmentPage(HvWorld.Persistent, withBonuses = true))
            assertEquals(3, details.page.activeEquipmentSet)
            assertNotNull(details.detailFailure)
            assertEquals(1, requests)
        } finally {
            transport.dispatcher.executorService.shutdownNow()
            transport.connectionPool.evictAll()
        }
    }

    /** Rejects redirected and slot-selection pages even when their markup contains an equipment summary.
     * No parameters. Returns Unit. Callers: JUnit.
     */
    @Test fun equipmentPreviewRequiresTheRequestedOverview() {
        val world = HvWorld.Persistent
        val slots = "<div id=eqch_outer><div id=eqsb></div></div>"
        val overview = HvRoute.Equipment.url(world)
        val invalid = listOf(HvRoute.Character.url(world) to slots,
            overview to (slots + "<div id=equipselect_outer></div>"), overview to "<div id=eqch_outer></div>")
        for ((url, html) in invalid) {
            val transport = OkHttpClient.Builder().addInterceptor { chain ->
                val responseRequest = chain.request().newBuilder().url(url).build()
                Response.Builder().request(responseRequest).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(html.toResponseBody()).build()
            }.build()
            try {
                val client = HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Main, transport)
                assertThrows(PageParseException::class.java) {
                    runBlocking { client.fetchBattleEquipmentPage(world, withBonuses = false, withNavigation = true) }
                }
            } finally {
                transport.dispatcher.executorService.shutdownNow()
                transport.connectionPool.evictAll()
            }
        }
    }

    @Test fun fetchesOnlyReferencedDataDictionariesAtTheSelectedSite() {
        val requests = HvDataScriptRequests.fromPage("""
            <script src="/z/091c/hvc.js"></script>
            <script src="/dynjs/149140/itemc.js"></script>
            <script src="https://hentaiverse.org/dynjs/149140/itemc.js"></script>
            <script src="/dynjs/1795200978/example/equip-1234.js"></script>
            <script src="https://example.com/dynjs/149140/itemc.js"></script>
            <script src="http://hentaiverse.org/dynjs/149140/itemc.js"></script>
            <script src="/other/itemc.js"></script>
            <script src="/dynjs/1/other.js"></script>
        """, HvWorld.Persistent, HvSite.Alt, HvRoute.Equipment.url(HvWorld.Persistent))

        assertEquals(2, requests.size)
        assertEquals(listOf("/dynjs/149140/itemc.js", "/dynjs/1795200978/example/equip-1234.js"), requests.map { it.url.encodedPath })
        requests.forEach {
            assertEquals("GET", it.method)
            assertEquals("alt.hentaiverse.org", it.url.host)
            assertEquals(HvRoute.Equipment.url(HvWorld.Persistent, HvSite.Alt).toString(), it.header("Referer"))
            HvEndpointPolicy.check(it)
        }
    }

    @Test fun isekaiKeepsItsRefererWhileLoadingTheReferencedRootDictionary() {
        for (site in HvSite.entries) {
            val request = HvDataScriptRequests.fromPage("<script src='/dynjs/149140/itemc.js'></script>",
                HvWorld.Isekai, site, HvRoute.ItemInventory.url(HvWorld.Isekai)).single()
            assertEquals("https://alt.hentaiverse.org/dynjs/149140/itemc.js", request.url.toString())
            assertEquals(HvRoute.ItemInventory.url(HvWorld.Isekai).toString(), request.header("Referer"))
            HvEndpointPolicy.check(request)
            assertThrows(IOException::class.java) {
                HvEndpointPolicy.check(request.newBuilder().url("https://alt.hentaiverse.org/?s=Battle&ss=ar").build())
            }
        }
    }

    @Test fun clientReturnsScriptTextWithoutExecutingIt() = runBlocking {
        val visited = mutableListOf<String>()
        val dictionary = "var dynjs_itemc={\"10005\":{\"n\":\"Health Gem\",\"q\":\"Restores health.\"}};"
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            HvEndpointPolicy.check(chain.request())
            visited += chain.request().url.toString()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(dictionary.toResponseBody()).build()
        }.build()
        val client = HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Alt, transport)
        val result = client.fetchSupplementalScripts(HvWorld.Persistent,
            "<script src='/dynjs/149140/itemc.js'></script>", HvRoute.ItemInventory.url(HvWorld.Persistent))
        assertEquals(listOf(dictionary), result.scripts)
        assertTrue(result.failures.isEmpty())
        assertEquals(listOf("https://alt.hentaiverse.org/dynjs/149140/itemc.js"), visited)
    }

    @Test fun clientReusesSuccessfulDictionaryResponsesWithinTheSameAccountSiteClient() = runBlocking {
        var calls = 0
        val dictionary = "var dynjs_itemc={};"
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            HvEndpointPolicy.check(chain.request())
            calls++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(dictionary.toResponseBody()).build()
        }.build()
        val client = HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Main, transport)
        val requests = HvDataScriptRequests.fromPage(
            "<script src='/dynjs/149140/itemc.js'></script>",
            HvWorld.Persistent,
            HvSite.Main,
            HvRoute.ItemInventory.url(HvWorld.Persistent),
        )

        assertEquals(null, client.cachedSupplementalScripts(requests))
        assertEquals(listOf(dictionary), client.fetchSupplementalScripts(requests).scripts)
        assertEquals(listOf(dictionary), client.cachedSupplementalScripts(requests))
        assertEquals(listOf(dictionary), client.fetchSupplementalScripts(requests).scripts)
        assertEquals(1, calls)
    }

    @Test fun loadsDictionariesConcurrentlyAndKeepsSuccessfulResponses() = runBlocking {
        val bothStarted = CountDownLatch(2)
        val dictionary = "var dynjs_itemc={};"
        val transport = OkHttpClient.Builder().addInterceptor { chain ->
            HvEndpointPolicy.check(chain.request())
            bothStarted.countDown()
            if (!bothStarted.await(2, TimeUnit.SECONDS)) throw IOException("Dictionary requests were serialized")
            val succeeds = chain.request().url.encodedPath.endsWith("itemc.js")
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (succeeds) 200 else 503).message(if (succeeds) "OK" else "Unavailable")
                .body((if (succeeds) dictionary else "unavailable").toResponseBody()).build()
        }.build()
        try {
            val client = HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Main, transport)
            val result = client.fetchSupplementalScripts(HvWorld.Persistent, """
                <script src="/dynjs/149140/itemc.js"></script>
                <script src="/dynjs/1795200978/example/equip-1234.js"></script>
            """, HvRoute.ItemInventory.url(HvWorld.Persistent))

            assertEquals(listOf(dictionary), result.scripts)
            assertEquals(1, result.failures.size)
            assertEquals(503, (result.failures.single() as HvHttpException).statusCode)
        } finally {
            transport.dispatcher.executorService.shutdownNow()
            transport.connectionPool.evictAll()
        }
    }
}
