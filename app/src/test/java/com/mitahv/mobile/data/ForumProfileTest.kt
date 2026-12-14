package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvWorld
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Cookie
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class ForumProfileTest {
    private val home = """<div id="userlinks"><p class="home"><b>Logged in as:
        <a href="https://forums.e-hentai.org/index.php?showuser=6">山 &amp; 海</a></b>
        (<a href="?act=Login&amp;CODE=03">Log Out</a>)</p></div>"""
    private val session = LoginCookieJar().apply {
        val url = HvWorld.Persistent.baseUrl
        val auth = requireNotNull(HvAuthCookies.fromHeader("ipb_member_id=6; ipb_pass_hash=fixture"))
        saveFromResponse(url, auth.forDomain(url.host) + Cookie.Builder().name("game").value("private").domain(url.host).build())
    }

    /** 验证资料链接、嵌套文本和 HTML 实体。无参数。@return Unit。Callers: JUnit。 */
    @Test fun displayNameComesFromSignedInMemberLink() {
        assertEquals("山 & 海", parseForumDisplayName(home, "6"))
        val relative = home.replace("https://forums.e-hentai.org/", "").replace("山 &amp; 海", "<span>Moon&#39;s</span>")
        assertEquals("Moon's", parseForumDisplayName(relative, "6"))
    }

    /** 拒绝游客页、错误账号、外站链接及空白名称。无参数。@return Unit。Callers: JUnit。 */
    @Test fun unrelatedTextIsNeverCachedAsTheName() {
        for (html in listOf("<title>Just a moment...</title>", home.replace("userlinks", "other"),
            home.replace("showuser=6", "act=Login"), home.replace("showuser=6", "showuser=7"),
            home.replace("showuser=6", "showuser=6&amp;showuser=7"), home.replace("山 &amp; 海", "&nbsp;"),
            home.replace("forums.e-hentai.org", "example.org"))) {
            assertThrows(PageParseException::class.java) { parseForumDisplayName(html, "6") }
        }
    }

    /** 用模拟传输核对目标、认证范围、请求次数和 HTTP 错误。无参数。@return Unit。Callers: JUnit。 */
    @Test fun onlyTheVerifiedAccountCanRequestTheForumHome() {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(if (requests.size == 1) 200 else 403).message("fixture").body(home.toResponseBody()).build()
        }.build()
        assertThrows(IOException::class.java) { runBlocking { loadForumDisplayName("7", session, client) } }
        assertEquals("山 & 海", runBlocking { loadForumDisplayName("6", session, client) })
        val request = requests.single()
        assertEquals("GET", request.method)
        assertEquals("https://forums.e-hentai.org/", request.url.toString())
        assertEquals("ipb_member_id=6; ipb_pass_hash=fixture", request.header("Cookie"))
        assertTrue(request.cacheControl.noStore && request.cacheControl.noCache)
        assertNull(runBlocking { loadForumDisplayName("6", session, client) })
    }

    /** 共享认证请求仅允许指定 HTTPS 站点。无参数。@return Unit。Callers: JUnit。 */
    @Test fun accountRequestsRejectOtherOrigins() {
        val http = EhAccountHttp("6", session, OkHttpClient())
        for (url in listOf("https://example.org/", "http://forums.e-hentai.org/", "https://e-hentai.org:8443/")) {
            assertThrows(IllegalArgumentException::class.java) { http.newCall(Request.Builder().url(url).build()) }
        }
    }

    /** 论坛验证页不含名称时，核对当前装备的会员链接，忽略其他玩家。无参数。返回 Unit。Callers: JUnit。 */
    @Test fun forbiddenForumUsesVerifiedEquipmentOwner() = runBlocking {
        val requests = mutableListOf<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.url.toString()
            val forum = request.url.host == "forums.e-hentai.org"
            val html = when {
                forum -> "<title>Just a moment...</title>"
                request.url.queryParameter("ss") == "eq" -> """<div id=eqsb><div class=eqb><div>Hand</div>
                    <div onmouseover="equips.set(123,'slot_pane',0,0)">Item</div></div></div>
                    <script src="/dynjs/42/example/equip-123.js"></script>"""
                request.url.encodedPath.endsWith(".js") -> """var dynjs_equip={"123":{"k":"abc01"}};"""
                else -> """<div class=showequip><div><p>Found by <a href="https://forums.e-hentai.org/index.php?showuser=7">Finder</a></p>
                    <p>Owner: <a href="https://forums.e-hentai.org/index.php?showuser=6">Sea &amp; Moon</a></p></div></div>"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (forum) 403 else 200)
                .message("fixture").body(html.toResponseBody()).build()
        }.build()
        val hv = HentaiVerseClient(session, httpClient = http)
        val name = resolveAccountName("6", session, http) { hv.fetchEquippedMemberName("6", HvWorld.Persistent) }
        assertEquals("Sea & Moon", name)
        assertEquals(4, requests.size)
        assertEquals("https://hentaiverse.org/equip/123/abc01", requests.last())
    }

    /** 不接受外站、非归属区域或其他会员的链接。无参数。返回 Unit。Callers: JUnit。 */
    @Test fun unrelatedEquipmentLinksDoNotIdentifyTheAccount() {
        val html = """<a href="https://forums.e-hentai.org/index.php?showuser=6">Other</a><div class=showequip><div>
            <p><a href="https://forums.e-hentai.org/index.php?showuser=7">Finder</a></p>
            <p><a href="https://example.org/index.php?showuser=6">Other</a></p>
            <p><a href="/index.php?showuser=6">Other</a></p></div></div>"""
        assertNull(parseEquipmentMemberName(html, "6"))
    }
}
