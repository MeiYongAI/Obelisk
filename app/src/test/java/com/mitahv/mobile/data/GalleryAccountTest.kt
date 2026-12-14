package com.mitahv.mobile.data

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class GalleryAccountTest {
    /** 核对挂单边界、整数单位、请求字段及撤单。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun ordersUseCurrentSideAndPriceLimits() {
        for (side in OrderSide.entries) {
            val form = GalleryOrderForm(side, "Available", "0", "0", 8, 8, "fresh")
            assertNull(form.order("1", (side.minimum - 1).toString()))
            assertNull(form.order("-1", "300"))
            assertNull(form.order("1.5", "300"))
            assertNull(form.order("100000000", "300"))
            val valid = requireNotNull(form.order("02", side.minimum.toString()))
            assertEquals(listOf("actionkey", "${side.prefix}_count", "${side.prefix}_price"), (0 until valid.size).map(valid::name))
            assertEquals(listOf("fresh", "2", side.minimum.toString()), (0 until valid.size).map(valid::value))
            assertEquals("0", form.order("0", "0")?.value(1))
        }
    }

    /** 下一页须属于当前账本，附言允许为空。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun ledgerUsesOnlyItsOwnNextLink() {
        val dst = GalleryDestination.Karma
        val table = """<div class=logbox><table><tr><th>Date<th>Karma<th>Member<th>Subject<th>Note</tr>
            <tr><td>Today<td>10<td>Person<td>Subject<td></table></div>"""
        val unrelated = """<a href="https://example.org/logs.php?t=karma&amp;page=1">Next</a><a href="?t=credits&amp;page=1">More</a>"""
        val log = parseGalleryPage(dst, dst.url, table + unrelated).content as GalleryContent.Log
        assertEquals(listOf("Today", "10", "Person", "Subject", ""), log.rows.single())
        assertNull(log.next)
        val valid = parseGalleryPage(dst, dst.url, table + """<a href="?t=karma&amp;page=1">More</a>""").content as GalleryContent.Log
        assertEquals("1", valid.next?.queryParameter("page"))
    }

    /** 已购买或禁用的特权不生成提交，实际表单必须回到官方地址。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun perksFollowServerEligibility() {
        val dst = GalleryDestination.Perks
        val html = """<div class=stuffbox><table>
            <tr><td>Owned<td>Details<td>50 Hath<br><p>Obtained</p></tr>
            <tr><td>Locked<td>Details<td>80 Hath<br><button name=purchase disabled>Purchase</button></tr>
            <tr><td>Available<td>Details<td>20 Hath<br><form method=post action="">
            <input type=hidden name=purchase_id value=7><button name=purchase value=Purchase>Purchase</button></form></tr></table></div>"""
        val rows = (parseGalleryPage(dst, dst.url, html).content as GalleryContent.Perks).rows
        assertEquals("Obtained", rows[0].status)
        assertNull(rows[0].purchase)
        assertNull(rows[1].purchase)
        assertEquals("7", rows[2].purchase?.value(0))
        assertThrows(PageParseException::class.java) { parseGalleryPage(dst, dst.url, html.replace("action=\"\"", "action=\"https://example.org/\"")) }
        assertEquals(BigDecimal("50"), rows[0].price)
    }

    /** 读取 Hath 小数余额与双周期市场统计的标签和值。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun accountSummaryPreservesHathAndComparableMarketValues() {
        val perks = parseGalleryPage(
            GalleryDestination.Perks,
            GalleryDestination.Perks.url,
            """<div class=stuffbox><div><p>You currently have <span>1,234.50</span> Hath.</p></div>
                <table><tr><td>Benefit<td>Description<td>2,000 Hath</table></div>""",
        ).content as GalleryContent.Perks
        assertEquals(BigDecimal("1234.50"), perks.balance)
        assertEquals(BigDecimal("2000"), perks.rows.single().price)

        val url = GalleryDestination.HathExchange.url
        val forms = listOf("buy" to "bid", "sell" to "ask").joinToString("") { (side, prefix) ->
            val formId = "${side}form"
            """<div><h2>$side</h2><div><form id="$formId" method=post action="">
                <input type=hidden name=actionkey value=current-key>
                <input name="${prefix}_count" maxlength=8 value=0>
                <input name="${prefix}_price" maxlength=8 value=0></form></div><div>Available: 200 Hath</div></div>"""
        }
        val stats = listOf(
            "<strong>High</strong>: 2,328 Credits &nbsp; <strong>Low</strong>: 2,300 Credits &nbsp; " +
                "<strong>Avg</strong>: 2,308 Credits &nbsp; <strong>Vol</strong>: 302,669 Hath",
            "<strong>High</strong>: 2,341 Credits &nbsp; <strong>Low</strong>: 2,300 Credits &nbsp; " +
                "<strong>Avg</strong>: 2,318 Credits &nbsp; <strong>Vol</strong>: 324,205 Hath",
        )
        val periodHtml = stats.mapIndexed { index, value -> "<div><h2>$index hours</h2><div>$value</div></div>" }.joinToString("")
        val html = """<div class=stuffbox>
            <div class=outer>$periodHtml</div>
            $forms
            <h3>Bids</h3><table><tr><td>10 Hath<td>@<td>2,300 Credits</table>
            <h3>Asks</h3><table><tr><td>20 Hath<td>@<td>2,350 Credits</table>
            <table id=historytable><tr><th>Time<th>Seller<th>Buyer<th>Volume<th>Unit
            <tr><td>Today<td>Seller<td>Buyer<td>10 Hath<td>2,300 Credits</table></div>"""
        val exchange = parseGalleryPage(GalleryDestination.HathExchange, url, html).content as GalleryContent.Exchange
        assertEquals(listOf("High" to "2,328 Credits", "Low" to "2,300 Credits",
            "Avg" to "2,308 Credits", "Vol" to "302,669 Hath"), exchange.periods[0].metrics)
        assertEquals("2,341 Credits", exchange.periods[1].metrics.first().second)
        assertEquals("2,300 Credits", exchange.periods[1].metrics[1].second)
        assertEquals("302,669 Hath", exchange.periods[0].metrics.last().second)
    }
}
