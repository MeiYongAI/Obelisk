package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvWorld
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class RandomEncounterTest {
    private val session = LoginCookieJar().apply {
        val url = HvWorld.Persistent.baseUrl
        val auth = requireNotNull(HvAuthCookies.fromHeader("ipb_member_id=6; ipb_pass_hash=fixture"))
        saveFromResponse(url, auth.forDomain(url.host))
    }

    /** 核对新闻请求的来源、账号、缓存策略和请求次数，不访问真实站点。无参数。@return Unit。Callers: JUnit。 */
    @Test fun checksNewsOnceWithGalleryReferer() {
        val requests = mutableListOf<Request>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            val html = """<div id=newsinner><div id=eventpane>
                <a href="#" onclick="window.open('https://hentaiverse.org/?s=Battle&amp;ss=ba&amp;encounter=abc123XYZ=')">Random Encounter!</a>
            </div></div>"""
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").addHeader("Set-Cookie", "event=unused; Path=/").body(html.toResponseBody()).build()
        }.build()
        assertEquals(EncounterEvent.Found("abc123XYZ="), runBlocking { checkEncounterNews("6", session, client, "TestWebView") })
        val request = requests.single()
        assertEquals("GET", request.method)
        assertEquals("https://e-hentai.org/news.php", request.url.toString())
        assertEquals("https://e-hentai.org", request.header("Referer"))
        assertEquals("TestWebView", request.header("User-Agent"))
        assertEquals("en-US,en;q=0.9", request.header("Accept-Language"))
        assertTrue(request.header("Accept").orEmpty().contains("text/html"))
        assertEquals("ipb_member_id=6; ipb_pass_hash=fixture", request.header("Cookie"))
        assertTrue(request.cacheControl.noCache && request.cacheControl.noStore)
    }

    /** 新闻先下发 event，再返回黎明或遭遇；最终无事件时也只允许两次请求。无参数。@return Unit。Callers: JUnit。 */
    @Test fun followsTheNewsEventCookieOncePerCheck() {
        val empty = "<div id=newsinner></div>"
        val dawn = "<div id=eventpane>It is the dawn of a new day!</div>"
        val encounter = """<div id=eventpane><a href="?s=Battle&amp;ss=ba&amp;encounter=next=">Fight</a></div>"""
        val requests = mutableListOf<Request>()
        var secondPage = empty
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            requests += chain.request()
            val html = if (requests.size % 2 == 1) empty else secondPage
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .addHeader("Set-Cookie", "event=fixtureState; Path=/; Secure; HttpOnly")
                .addHeader("Set-Cookie", "ipb_member_id=99; Path=/; Secure")
                .addHeader("Set-Cookie", "unrelated=ignored; Path=/")
                .body(html.toResponseBody()).build()
        }.build()
        for ((page, expected) in listOf(dawn to EncounterEvent.Dawn, encounter to EncounterEvent.Found("next="),
            empty to EncounterEvent.None)) {
            secondPage = page
            requests.clear()
            assertEquals(expected, runBlocking { checkEncounterNews("6", session, client, "TestWebView") })
            assertEquals(2, requests.size)
            val (first, next) = requests
            assertEquals(first.url, next.url)
            assertEquals("ipb_member_id=6; ipb_pass_hash=fixture", first.header("Cookie"))
            assertEquals(first.header("Cookie") + "; event=fixtureState", next.header("Cookie"))
            assertEquals(first.header("User-Agent"), next.header("User-Agent"))
        }
    }

    /** 首个响应抵达时账号已切换，不能用新账号继续上一账号的事件。无参数。@return Unit。Callers: JUnit。 */
    @Test fun stopsNewsCheckOnAccountChange() {
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            val url = HvWorld.Persistent.baseUrl
            val changed = requireNotNull(HvAuthCookies.fromHeader("ipb_member_id=7; ipb_pass_hash=changed"))
            session.saveFromResponse(url, changed.forDomain(url.host))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .addHeader("Set-Cookie", "event=first; Path=/").body("<div id=newsinner></div>".toResponseBody()).build()
        }.build()
        assertThrows(java.io.IOException::class.java) { runBlocking { checkEncounterNews("6", session, client, null) } }
        assertEquals(1, calls)
    }

    /** 验证无效的事件状态不触发第二次请求。无参数。@return Unit。Callers: JUnit。 */
    @Test fun ignoresInapplicableNewsCookies() {
        for (header in listOf("event=gone; Max-Age=0", "event=other; Path=/other", "event=; Path=/",
            "event=wrong; Domain=example.org", "something=else; Path=/")) {
            var calls = 0
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                calls++
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .addHeader("Set-Cookie", header).body("<div id=newsinner></div>".toResponseBody()).build()
            }.build()
            assertEquals(EncounterEvent.None, runBlocking { checkEncounterNews("6", session, client, null) })
            assertEquals(header, 1, calls)
        }
    }

    /** 登录提示即使在新闻页内也不能计为无事件。无参数。@return Unit。Callers: JUnit。 */
    @Test fun loginPromptIsNotAnEmptyNewsPage() {
        assertThrows(EncounterLoginRequiredException::class.java) {
            parseEncounterNews("<div id=newsinner>You must be <b>logged in</b> to view this page.</div>")
        }
    }

    /** 检查新闻响应的登录状态；其他跳转和服务器错误仍需保留实际状态码。无参数。@return Unit。Callers: JUnit。 */
    @Test fun distinguishesSignInFromOtherHttpFailures() {
        assertThrows(EncounterLoginRequiredException::class.java) { checkNewsResponse(401) }
        assertThrows(EncounterLoginRequiredException::class.java) { checkNewsResponse(302, "/bounce_login.php?b=news") }
        assertThrows(EncounterLoginRequiredException::class.java) { checkNewsResponse(303, "https://e-hentai.org/bounce_login.php") }
        assertEquals(302, assertThrows(HvHttpException::class.java) { checkNewsResponse(302, "/news.php") }.statusCode)
        assertEquals(503, assertThrows(HvHttpException::class.java) { checkNewsResponse(503) }.statusCode)
    }

    /** 使用本地拦截器模拟一次新闻请求，不连接外部服务。
     * @param status Int，模拟的响应状态码。
     * @param location String?，可选的重定向目标。
     * @return EncounterEvent，检测结果；请求错误由断言检查。
     * Callers: distinguishesSignInFromOtherHttpFailures。
     */
    private fun checkNewsResponse(status: Int, location: String? = null): EncounterEvent {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(status).message("Fixture").body("".toResponseBody())
                .apply { if (location != null) header("Location", location) }.build()
        }.build()
        return runBlocking { checkEncounterNews("6", session, client, null) }
    }

    /** 验证事件区内的完整地址不依赖特定控件或弹窗函数。无参数。@return Unit。Callers: JUnit。 */
    @Test fun readsBattleAddressAcrossTheEventPane() {
        val query = "?s=Battle&ss=ba&encounter=Key123=="
        val url = "https://hentaiverse.org/$query"
        for (source in listOf(
            """<a data-url="${url.replace("&", "&amp;")}" onclick="popUp(this.dataset.url)">Fight</a>""",
            """<script>const fight = '$url';</script>""",
            """<script>const fight = '${url.replace("&", "&amp;")}';</script>""",
            """<button onclick="window.open(`$query`)">Fight</button>""",
            """<span>$url</span>""",
        )) {
            val html = """<div id=eventpane>You have encountered a monster!<br>$source</div>"""
            assertEquals(source, EncounterEvent.Found("Key123=="), parseEncounterNews(html))
        }
        for (invalid in listOf("https://other.invalid/$query", "//other.invalid/$query", "/isekai/$query",
            "http://hentaiverse.org/$query", "$url&action=other", "$url&encounter=second", "$url#fragment",
            "$url&ss=ba", "$url&s=Battle", "?s=Battle&ss=ba&encounter=", "?s=Battle&ss=ba&encounter=bad%20key")) {
            assertThrows(invalid, PageParseException::class.java) {
                parseEncounterNews("""<div id=eventpane><span data-url="$invalid">Fight</span></div>""")
            }
        }
        assertEquals(EncounterEvent.None, parseEncounterNews("""<div id=newsinner><script>const link = '$url'</script></div>"""))
        assertEquals(EncounterEvent.None, parseEncounterNews("""<div id=eventpane><!-- <a href="$url">Fight</a> --></div>"""))
    }

    /** 检查事件区控件携带的入场地址，拒绝其他站点及无效链接。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun eventControlsCanCarryTheBattleLink() {
        val query = "?s=Battle&amp;ss=ba&amp;encounter=sample%3D"
        val url = "https://hentaiverse.org/$query"
        for (control in listOf(
            """<button onclick="return popUp('$url',1250,720)">Fight</button>""",
            """<a href="javascript:popUp('$url',1250,720)">Fight</a>""",
            """<a onclick="window.open('/$query')">Fight</a>""",
            """<a href="$url">Fight</a>""",
        )) {
            assertEquals(control, EncounterEvent.Found("sample="), parseEncounterNews("<div id=eventpane>$control</div>"))
        }
        for (invalid in listOf("https://other.invalid/$query", "https://alt.hentaiverse.org/isekai/$query",
            "$url&amp;encounter=second", "$url&amp;action=other", "http://hentaiverse.org/$query")) {
            assertThrows(PageParseException::class.java) {
                parseEncounterNews("""<div id=eventpane><button onclick="popUp('$invalid')">Fight</button></div>""")
            }
        }
        assertThrows(PageParseException::class.java) {
            parseEncounterNews("<div id=eventpane>You have encountered a monster! <a href='#'>Fight</a></div>")
        }
    }

    /** 检查真实弹窗格式、备用站链接及无事件新闻页。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun readsOnlyTheNewsEventPane() {
        val url = "https://hentaiverse.org/?s=Battle&amp;ss=ba&amp;encounter=A42%3D"
        val popup = """<a href="#" onclick="popUp('$url',1250,720); return false">Fight</a>"""
        assertEquals(EncounterEvent.Found("A42="), parseEncounterNews("<div id=eventpane>$popup</div>"))
        assertEquals(EncounterEvent.Found("A42="), parseEncounterNews(
            """<div id=eventpane><a href="${url.replace("hentaiverse.org", "alt.hentaiverse.org")}">Fight</a></div>"""))
        assertEquals(EncounterEvent.None, parseEncounterNews("<div id=newsinner>$popup</div>"))
        assertEquals(EncounterEvent.Dawn, parseEncounterNews("<div id=eventpane>It is the dawn of a new day!</div>"))
        assertThrows(PageParseException::class.java) { parseEncounterNews("<title>Login</title>") }
        assertThrows(PageParseException::class.java) {
            parseEncounterNews("<div id=eventpane>${popup.replace("hentaiverse.org", "example.org")}</div>")
        }
    }

    /** 验证空结果只推迟自动轮询，手动刷新仍可用。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun emptyResultsThrottleOnlyAutomaticChecks() {
        val now = 20 * UTC_DAY
        val empty = EncounterHistory().observe(EncounterEvent.None, now)
        assertEquals(0L, empty.cooldown(now))
        assertEquals(now + ENCOUNTER_CHECK_INTERVAL, empty.automaticCheckAt)
        assertEquals(0L, empty.cooldown(now + 1))
        val dawn = empty.observe(EncounterEvent.Dawn, now + 1000)
        val due = now + 1000 + ENCOUNTER_COOLDOWN
        assertEquals(due, dawn.automaticCheckAt)
        assertEquals(1L, dawn.cooldown(due - 1))
        assertEquals(0L, dawn.cooldown(due))
        val checked = dawn.observe(EncounterEvent.None, due)
        assertTrue(checked.checkedAt > checked.lastEvent)
        assertEquals(0L, checked.cooldown(due))
        assertEquals(due + ENCOUNTER_CHECK_INTERVAL, checked.automaticCheckAt)
    }

    /** 验证只计算当日次数，达到上限后前后台同时等到次日。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun checksRespectTheDailyLimit() {
        val now = 20 * UTC_DAY + 4000
        val full = EncounterHistory(day = 20, keys = (1..ENCOUNTER_LIMIT).map { it.toString() }.toSet())
        assertEquals(UTC_DAY - 4000, full.cooldown(now))
        assertEquals(21 * UTC_DAY, full.automaticCheckAt)
        assertEquals(0L, full.cooldown(21 * UTC_DAY))
        val empty = EncounterHistory().observe(EncounterEvent.None, 21 * UTC_DAY - 500)
        assertEquals(21 * UTC_DAY, empty.automaticCheckAt)
    }

    /** 同一入口只计一次，检测失败或重复黎明不重置计时。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun distinctPromptsStartOneCooldownEach() {
        val start = 20 * UTC_DAY
        val dawn = EncounterHistory().observe(EncounterEvent.Dawn, start)
        assertEquals(0, dawn.keys.size)
        assertEquals(dawn.copy(checkedAt = start + 400), dawn.observe(EncounterEvent.Dawn, start + 400))
        val time = start + ENCOUNTER_COOLDOWN
        val event = EncounterEvent.Found("first")
        val found = dawn.observe(event, time)
        assertEquals(found.copy(checkedAt = time + 42), found.observe(event, time + 42))
        assertEquals(found.copy(checkedAt = time + 500), found.observe(EncounterEvent.None, time + 500))
        assertEquals("first", found.today(time + ENCOUNTER_COOLDOWN).pending)
        val used = found.copy(pending = null)
        assertEquals(used.copy(checkedAt = time + 800), used.observe(event, time + 800))
        val second = used.observe(EncounterEvent.Found("second"), time + ENCOUNTER_COOLDOWN)
        assertEquals(2, second.keys.size)
        assertEquals(second.copy(checkedAt = time + ENCOUNTER_COOLDOWN + 10), second.observe(event, time + ENCOUNTER_COOLDOWN + 10))
        assertEquals(0, second.today(start + UTC_DAY).keys.size)
    }
}
