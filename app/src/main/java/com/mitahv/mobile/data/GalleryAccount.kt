package com.mitahv.mobile.data

import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import java.math.BigDecimal
import com.mitahv.mobile.R

/** 图库账户功能及其官方入口。 */
internal enum class GalleryDestination(val title: Int, path: String, val unit: String = "") {
    Credits(R.string.gallery_credit_log, "logs.php?t=credits"),
    Karma(R.string.gallery_karma_log, "logs.php?t=karma"),
    HathExchange(R.string.gallery_hath_exchange, "exchange.php?t=hath", "Hath"),
    GpExchange(R.string.gallery_gp_exchange, "exchange.php?t=gp", "kGP"),
    Perks(R.string.gallery_perks, "hathperks.php");

    val url = "https://e-hentai.org/$path".toHttpUrl()
}

internal sealed interface GalleryContent {
    class Log(val rows: List<List<String>>, val next: HttpUrl?, val total: Long?) : GalleryContent
    class Perks(val balance: BigDecimal?, val rows: List<GalleryPerk>) : GalleryContent
    class Exchange(val periods: List<GalleryPeriod>, val buy: GalleryOrderForm, val sell: GalleryOrderForm,
        val bids: List<List<String>>, val asks: List<List<String>>, val trades: List<List<String>>) : GalleryContent
}

internal class GalleryPage(val content: GalleryContent, val notice: String)
internal class GalleryPeriod(val metrics: List<Pair<String, String>>, val summary: String)
internal class GalleryPerk(val name: String, val description: String, val price: BigDecimal, val status: String,
    val purchase: FormBody?)
internal enum class OrderSide(val prefix: String, val minimum: Int) { Buy("bid", 101), Sell("ask", 100) }

internal class GalleryOrderForm(val side: OrderSide, val balance: String, val count: String, val price: String,
    val countLimit: Int, val priceLimit: Int, private val actionKey: String) {
    /** 根据服务器表单校验数量、价格与撤单值，构造一次提交。
     * @param quantity 数量文本。@param limitPrice 每单位的 Credits 文本。
     * @return 合法的表单或 null。Callers: GalleryOrderDialog、GalleryAccountTest。
     */
    fun order(quantity: String, limitPrice: String): FormBody? {
        if (quantity.length !in 1..countLimit || limitPrice.length !in 1..priceLimit ||
            !quantity.all { it in '0'..'9' } || !limitPrice.all { it in '0'..'9' }) return null
        val amount = quantity.toIntOrNull() ?: return null
        val rate = limitPrice.toIntOrNull() ?: return null
        if (amount > 0 && rate < side.minimum) return null
        return FormBody.Builder().add("actionkey", actionKey).add("${side.prefix}_count", amount.toString())
            .add("${side.prefix}_price", rate.toString()).build()
    }
}

/** 读取非嵌套表格行，保留空白单元格及字段顺序。
 * @receiver 数据表。@param columns 此表的字段数。
 * @return 按文档顺序排列的单元格。Callers: parseGalleryPage。
 */
private fun Element.dataRows(columns: Int): List<List<Element>> =
    select("> tbody > tr, > tr").mapNotNull { row ->
        val cells = row.children().filter { it.tagName() == "td" }
        when {
            cells.isEmpty() || cells.size == 1 && cells.first().hasAttr("colspan") -> null
            cells.size == columns -> cells
            else -> throw PageParseException()
        }
    }

/** 提取页面要求提供的元素。
 * @receiver 当前 DOM 范围。@param selector 已核对的 CSS 选择器。
 * @return 对应元素。Callers: parseGalleryPage、readOrder。
 */
private fun Element.required(selector: String) = selectFirst(selector) ?: throw PageParseException()

/** 仅接受提交到当前官方页面的 POST 表单。
 * @receiver 当前 form 元素。@param url 已验证的页面地址。
 * @return 当前表单。Callers: readOrder、parseGalleryPage。
 */
private fun Element.postForm(url: HttpUrl): Element {
    if (!attr("method").equals("post", true) || url.resolve(attr("action")) != url) throw PageParseException()
    return this
}

/** 读取实时订单值、凭据与可用余额。
 * @receiver 买卖面板。@param side 买卖方向。@param url 官方交易所地址。
 * @return 可构造下单请求的表单。Callers: parseGalleryPage。
 */
private fun Element.readOrder(side: OrderSide, url: HttpUrl): GalleryOrderForm {
    val form = postForm(url)
    val key = form.required("input[type=hidden][name=actionkey]").attr("value")
    val quantity = form.required("input[name=${side.prefix}_count]")
    val price = form.required("input[name=${side.prefix}_price]")
    val panel = parent()?.parent() ?: throw PageParseException()
    val balance = panel.children().filter { it.tagName() == "div" && it != form.parent() }
        .joinToString("\n") { it.text() }
    if (key.isBlank()) throw PageParseException()
    return GalleryOrderForm(side, balance, quantity.attr("value"), price.attr("value"),
        quantity.attr("maxlength").toIntOrNull() ?: throw PageParseException(),
        price.attr("maxlength").toIntOrNull() ?: throw PageParseException(), key)
}

/** 按官方页面结构读取账户记录、交易所或特权列表。
 * @param destination 功能入口。@param url 当前页地址。@param html 实时或测试响应。
 * @return 页面内容和服务端消息。Callers: GalleryAccountClient、GalleryAccountTest。
 */
internal fun parseGalleryPage(destination: GalleryDestination, url: HttpUrl, html: String): GalleryPage {
    val document = Jsoup.parse(html, url.toString())
    val content = when (destination) {
        GalleryDestination.Credits, GalleryDestination.Karma -> {
            val box = document.required(".logbox")
            val isKarma = destination == GalleryDestination.Karma
            val table = box.required("table")
            val columns = if (isKarma) 5 else 3
            if (table.select("th").size != columns) throw PageParseException()
            val page = url.queryParameter("page")?.toIntOrNull() ?: 0
            val nextUrl = destination.url.newBuilder().addQueryParameter("page", (page + 1).toString()).build()
            val next = nextUrl.takeIf { target -> document.select("a[href]").any { url.resolve(it.attr("href")) == target } }
            val totalText = if (isKarma) box.previousElementSibling()?.takeIf { !it.hasAttr("id") }
                ?.selectFirst("span")?.text()?.replace(",", "") else null
            val total = totalText?.toLongOrNull() ?: if (totalText == null) null else throw PageParseException()
            GalleryContent.Log(table.dataRows(columns).map { cells -> cells.map(Element::text) }, next, total)
        }
        GalleryDestination.Perks -> {
            val box = document.required(".stuffbox")
            val table = box.required("table")
            val balanceText = box.select("p").firstOrNull { it.parent()?.parent() == box && it.text().contains("Hath", true) &&
                it.selectFirst("span, strong, b")?.text()?.matches(Regex("[0-9,.]+")) == true }
                ?.selectFirst("span, strong, b")?.text()?.replace(",", "")
            val balance = balanceText?.toBigDecimalOrNull() ?: if (balanceText != null) throw PageParseException() else null
            val perks = table.dataRows(3).map { (name, description, action) ->
                val button = action.selectFirst("button[name=purchase]:not([disabled])")
                val body = button?.let {
                    val form = it.closest("form")?.postForm(url) ?: throw PageParseException()
                    val id = form.required("input[type=hidden][name=purchase_id]").attr("value")
                    if (id.toIntOrNull() == null) throw PageParseException()
                    FormBody.Builder().add("purchase_id", id).add("purchase", it.attr("value")).build()
                }
                val price = action.ownText().removeSuffix(" Hath").replace(",", "").toBigDecimalOrNull() ?: throw PageParseException()
                GalleryPerk(name.text(), description.text(), price, action.selectFirst("p")?.text().orEmpty(), body)
            }
            GalleryContent.Perks(balance, perks)
        }
        GalleryDestination.GpExchange, GalleryDestination.HathExchange -> {
            val box = document.required(".stuffbox")
            val periods = box.select(".outer").first()?.select("h2")?.map { headline ->
                val stats = headline.nextElementSibling() ?: throw PageParseException()
                val metrics = stats.select("strong").map { label ->
                    val value = (label.nextSibling() as? TextNode)?.text()?.trim()?.trimStart(':', '：')?.trim()
                    if (value.isNullOrEmpty()) throw PageParseException()
                    label.text() to value
                }
                GalleryPeriod(metrics, stats.text())
            }.orEmpty()
            val books = box.select("h3 + table")
            if (periods.size != 2 || books.size != 2) throw PageParseException()
            GalleryContent.Exchange(periods, box.required("form#buyform").readOrder(OrderSide.Buy, url),
                box.required("form#sellform").readOrder(OrderSide.Sell, url),
                books[0].dataRows(3).map { it.map(Element::text) },
                books[1].dataRows(3).map { it.map(Element::text) },
                box.required("#historytable").dataRows(5).map { it.map(Element::text) })
        }
    }
    val notice = document.select("#messagebox, .d.err, .stuffbox > p, .stuffbox > .message, #lb ~ .d")
        .joinToString("\n") { it.text() }
    return GalleryPage(content, notice)
}
