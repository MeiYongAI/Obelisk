package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWallet
import com.mitahv.mobile.model.HvWorld
import kotlinx.coroutines.runBlocking
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class HvWalletTest {
    /**
     * 核对余额来源，验证邮件、彩票、市场及训练页面的数字和零余额合并。
     * 参数：无。返回：[Unit]。
     * Callers: JUnit 的 [Test] 运行器。
     */
    @Test fun pageObservationsUseOnlyAccountBalances() {
        val world = HvWorld.Persistent
        val mail = HvWalletParser.parse(Jsoup.parse(fixture("mail-completion/compose-with-attachments.html")), HvRoute.MoogleMail, world)
        assertEquals(HvWallet(world, credits = 1_393_258, hath = 284), mail)
        val lottery = HvWalletParser.parse(Jsoup.parse(fixture("lottery/after-purchase.html")), HvRoute.ArmorLottery, world)
        assertEquals(HvWallet(world, gp = 3_985_289), lottery)
        assertEquals(HvWallet(world, 1_393_258, 0, 3_985_289), mail.merge(lottery).merge(HvWallet(world, hath = 0)))

        val market = Jsoup.parse(fixture("market-orders/buy-list.html"))
        assertEquals(1_393_689L, HvWalletParser.parse(market, HvRoute.Market, world).credits)
        market.select("#market_xfer .credit_balance").first()!!.remove()
        assertNull(HvWalletParser.parse(market, HvRoute.Market, world).credits)
        assertEquals(1_318_626L, HvWalletParser.parse(Jsoup.parse(fixture("character-sections/training.html")), HvRoute.Training, world).credits)
        assertEquals(1_393_259L, HvWalletParser.parse(Jsoup.parse(fixture("armory/repair-new.html")), HvRoute.Armory, world).credits)

        val message = Jsoup.parse("<div id='rightpane'><div>Each ticket costs 1,000 GP.</div></div>")
        assertNull(HvWalletParser.parse(message, HvRoute.WeaponLottery, world).gp)
        val malformed = Jsoup.parse("<div id='networth'>Credits: 1,00</div>")
        assertNull(HvWalletParser.parse(malformed, HvRoute.Training, world).credits)
    }

    /**
     * 核对异世界只接收独立的 Credits，包括响应带有永久区币种栏的情况。
     * 参数：无。返回：[Unit]。
     * Callers: JUnit 的 [Test] 运行器。
     */
    @Test fun isekaiWalletContainsOnlyItsOwnCredits() {
        val mail = Jsoup.parse(fixture("mail-completion/compose-with-attachments.html"))
        val lottery = Jsoup.parse(fixture("lottery/after-purchase.html"))
        val wallet = HvWalletParser.parse(mail, HvRoute.MoogleMail, HvWorld.Isekai)
        assertNull(wallet.hath)
        assertEquals(listOf("Credits" to 1_393_258L), wallet.balances)
        assertNull(HvWalletParser.parse(lottery, HvRoute.ArmorLottery, HvWorld.Isekai).gp)
        assertThrows(IllegalArgumentException::class.java) { wallet.merge(HvWallet(HvWorld.Persistent, credits = 0)) }
    }

    /**
     * 通过内存传输验证读取方式、单一来源失败时的余额保留及异世界路由范围。
     * 参数：无。返回：[Unit]。
     * Callers: JUnit 的 [Test] 运行器。
     */
    @Test fun readsOnlyAvailableWorldPagesAndRetainsPartialResults() = runBlocking {
        val routes = listOf(HvRoute.MoogleMail, HvRoute.WeaponLottery, HvRoute.ArmorLottery)
        for (world in HvWorld.entries) {
            val navbar = fixture("navigation/${world.name.lowercase()}.html")
            val mail = fixture("mail-completion/compose-with-attachments.html")
            val requested = java.util.concurrent.ConcurrentLinkedQueue<HvRoute>()
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                val request = chain.request()
                assertEquals("GET", request.method)
                assertNull(request.body)
                assertTrue(request.cacheControl.noCache)
                assertTrue(world.containsUrl(request.url))
                val isMail = request.url.queryParameter("ss") == HvRoute.MoogleMail.subsection
                if (isMail) assertEquals("new", request.url.queryParameter("filter"))
                requested += if (isMail) HvRoute.MoogleMail else HvRoute.WeaponLottery
                Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(if (isMail) 200 else 503).message("fixture")
                    .body((if (isMail) navbar + mail else "").toResponseBody()).build()
            }.build()
            val result = HentaiVerseClient(CookieJar.NO_COOKIES, httpClient = http).fetchWallet(world, routes)
            if (world == HvWorld.Persistent) {
                assertEquals(HvWallet(world, credits = 1_393_258, hath = 284), result.wallet)
                assertEquals(listOf(HvRoute.MoogleMail, HvRoute.WeaponLottery), requested.sortedBy { it.ordinal })
                assertEquals(503, (result.failures.single() as HvHttpException).statusCode)
            } else {
                assertEquals(HvWallet(world, credits = 1_393_258), result.wallet)
                assertEquals(listOf(HvRoute.MoogleMail), requested.toList())
                assertTrue(result.failures.isEmpty())
            }
        }
    }

    /**
     * 从类路径读取已脱敏的游戏页面。
     * @param path [String]，相对于测试资源根目录的路径。
     * @return [String]，HTML 测试页面。
     * Callers: HvWalletTest.kt:pageObservationsUseOnlyAccountBalances、isekaiWalletContainsOnlyItsOwnCredits、
     * readsOnlyAvailableWorldPagesAndRetainsPartialResults。
     */
    private fun fixture(path: String): String = requireNotNull(javaClass.getResource("/$path")).readText()
}
