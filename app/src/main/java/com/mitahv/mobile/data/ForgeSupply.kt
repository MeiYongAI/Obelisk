package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import okhttp3.HttpUrl
import org.jsoup.Jsoup

internal data class ForgeSupply(val stock: Map<String, Int>? = null, val prices: Map<String, ForgeQuote>? = null)

/** Reads positive credit amounts, leaving unavailable market prices unquoted.
 * @receiver String server cell. No parameters. @return Double? credits. Callers: parseForgeSupply, parseForgeHistory.
 */
private fun String.marketCredits(): Double? = replace(",", "").removeSuffix("C").trim().toDoubleOrNull()
    ?.takeIf { it.isFinite() && it > 0 }

/** Reads averages for one verified item. Missing periods do not become free purchases.
 * @param response HvPageResponse for the requested market item. @param world HvWorld selected by the user.
 * @param name String expected material name. @return Map of available periods to credits.
 * Callers: HentaiVerseClient.fetchForgeSupply.
 */
internal fun parseForgeHistory(response: HvPageResponse, world: HvWorld, name: String): Map<ForgePrice, Double> {
    val doc = Jsoup.parse(response.html, response.url.toString())
    if (doc.selectFirst("#market_outer #market_price") == null) throw PageParseException()
    val page = BazaarSectionsParser.parse(doc, HvRoute.Market, world, response.url)
    if (page.marketLinks?.currentItem != name) throw PageParseException()
    val rows = page.sections.singleOrNull { it.title == "Price History" }?.entries ?: throw PageParseException()
    return rows.mapNotNull { row ->
        val period = ForgePrice.entries.find { it.historical && it.name == row.title } ?: return@mapNotNull null
        val price = row.details.singleOrNull { it.first == "Avg" }?.second?.marketCredits() ?: return@mapNotNull null
        period to price
    }.toMap()
}

/** Extracts inventory or bid and ask columns without treating absent quotes as zero prices.
 * @param html String server response. @param world HvWorld of this loadout. @param url HttpUrl requested page.
 * @param market Boolean true for market, false for inventory. @return ForgeSupply from an identified page.
 * Callers: HentaiVerseClient.fetchForgeSupply and EquipmentAssistantTest.
 */
internal fun parseForgeSupply(html: String, world: HvWorld, url: HttpUrl, market: Boolean): ForgeSupply {
    val doc = Jsoup.parse(html, url.toString())
    if (!market) {
        if (doc.selectFirst("#item_outer #inv_item .itemlist") == null) throw PageParseException()
        val inventory = CharacterSectionsParser.parse(doc, HvRoute.ItemInventory, world, url)
        return ForgeSupply(stock = inventory.groups.single().rows.associate { row ->
            row.title to (row.value.replace(",", "").toIntOrNull()?.takeIf { it >= 0 } ?: throw PageParseException())
        })
    }
    if (doc.selectFirst("#market_outer #market_itemlist table") == null) throw PageParseException()
    val marketPage = BazaarSectionsParser.parse(doc, HvRoute.Market, world, url)
    val entries = marketPage.sections.firstOrNull { it.title == "Items" }?.entries ?: throw PageParseException()
    if (entries.none { item -> item.details.any { it.first == "Market Bid" || it.first == "Market Ask" } }) throw PageParseException()
    return ForgeSupply(prices = entries.associate { entry ->
        val values = entry.details.toMap()
        val id = entry.action?.url?.queryParameter("itemid")?.takeIf { it.toLongOrNull()?.let { n -> n > 0 } == true }
        entry.title to ForgeQuote(values["Market Bid"]?.marketCredits(), values["Market Ask"]?.marketCredits(), id)
    })
}
