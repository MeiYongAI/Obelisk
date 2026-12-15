package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.model.RollQuality
import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class EquipmentLinkTest {
    private val example = "https://alt.hentaiverse.org/isekai/equip/961148/5022ceefee"

    /** Checks supported official origins and rejection of other navigation targets.
     * @return Unit. No parameters. Callers: JUnit.
     */
    @Test fun validatesOriginsPathsAndSharedText() {
        val link = requireNotNull(EquipmentLink.fromSharedText("Equipment title\n($example?shared=1#stats)"))
        assertEquals(example, link.url.toString())
        assertEquals(HvWorld.Isekai, link.world)
        assertEquals(HvSite.Alt, link.site)
        for (site in HvSite.entries) {
            val persistent = requireNotNull(EquipmentLink.parse("https://${site.host}/equip/1/aa"))
            assertEquals(HvWorld.Persistent, persistent.world)
            assertEquals(site, persistent.site)
        }
        for (address in listOf(example.replace("https:", "http:"), example.replace("alt.", ""),
            example.replace("org/", "org.evil/"), example.replace("alt.", "name@alt."), example.replace("org/", "org:444/"),
            example.substringBeforeLast('/'), "$example/other", example.replace("961148", "zero"))) {
            assertNull(address, EquipmentLink.parse(address))
        }
    }

    /** Exercises the public request and named-item parsing with a different active site.
     * @return Unit. No parameters. Callers: JUnit.
     */
    @Test fun readsKeyedPageOnLinkOriginAndPreservesOriginalNameAndOwner() = runBlocking {
        val link = requireNotNull(EquipmentLink.parse(example))
        val html = """<div class=showequip><div><a>Named cap</a><div>(Magnificent Phase Cap)</div></div>
            <div><div class=eq><div class=eqt>Cloth Armor</div><div class=ex>
            <div title="Base: 177"><div>Attack Accuracy</div><div>+<span>12</span></div></div>
            </div></div></div><div><p>Current Owner: Player</p></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals(example, request.url.toString())
            assertEquals("GET", request.method)
            val scope = requireNotNull(request.tag(HvRequestScope::class.java))
            assertFalse(scope.accepts(link.world.baseUrl))
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(html.toResponseBody()).build()
        }.build()
        val item = HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Main, http).fetchLinkedEquipment(link)
        assertEquals(example, item.readout.publicUrl.toString())
        assertEquals("Named cap", item.name)
        assertEquals("Magnificent Phase Cap", item.originalName)
        assertEquals(RollQuality.Magnificent, item.readout.quality)
        assertTrue("Current Owner: Player" in item.readout.metadata)
        assertEquals(177.0, item.readout.averageBase!!, 0.0)
    }

    /** Checks sign-in and missing-item responses separately.
     * @return Unit. No parameters. Callers: JUnit.
     */
    @Test fun rejectsLoginAndMissingEquipmentPages() {
        assertThrows(LoginException::class.java) {
            EquipmentReadoutParser.parsePublicPage("You must be logged on to visit the HentaiVerse.")
        }
        assertThrows(PageParseException::class.java) { EquipmentReadoutParser.parsePublicPage("<p>No such item</p>") }
    }
}
