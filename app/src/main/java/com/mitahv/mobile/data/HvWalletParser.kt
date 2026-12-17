package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWallet
import com.mitahv.mobile.model.HvWorld
import org.jsoup.nodes.Document

internal object HvWalletParser {
    private const val AMOUNT = """(\d+|\d{1,3}(?:,\d{3})+)"""
    private val creditsReadout = Regex("""Credits:\s*$AMOUNT""", RegexOption.IGNORE_CASE)
    private val mailCredits = Regex("""Current Funds:\s*$AMOUNT\s+Credits""", RegexOption.IGNORE_CASE)
    private val mailHath = Regex("""Current Funds:\s*$AMOUNT\s+Hath""", RegexOption.IGNORE_CASE)
    private val accountCredits = Regex("""(?:Account Balance|账户余额)\s*$AMOUNT\s*C""", RegexOption.IGNORE_CASE)
    private val lotteryGp = Regex("""(?:You currently have|你目前拥有)\s*$AMOUNT\s+GP[.。]?""", RegexOption.IGNORE_CASE)
    private val scriptCredits = Regex("""(?m)(?:^|;)\s*(?:const|var|let)\s+(?:credit_balance|current_credits)\s*=\s*(\d+)\s*;""")

    /**
     * 从当前游戏页面的余额栏读取各币种金额，保留页面没有提供的字段为空值。
     * @param document [Document]，游戏页面的 HTML 文档。
     * @param route [HvRoute]，当前页面的游戏功能，用于定位对应的余额栏。
     * @param world [HvWorld]，决定本页可提供的币种和余额所属的世界。
     * @return [HvWallet]，该页声明的余额。
     * Callers: HvNavigationParser.kt:HvNavigationParser.parse；BazaarSectionsParser.kt:Page.wallet；CharacterSectionsParser.kt:training。
     */
    fun parse(document: Document, route: HvRoute, world: HvWorld): HvWallet = when (route) {
        HvRoute.MoogleMail -> HvWallet(
            world = world,
            credits = mailCredits.amount(document.selectFirst("#mmail_attachcredits > div").hvText()),
            hath = if (world == HvWorld.Persistent) {
                mailHath.amount(document.selectFirst("#mmail_attachhath > div").hvText())
            } else null,
        )
        HvRoute.WeaponLottery, HvRoute.ArmorLottery -> HvWallet(
            world = world,
            gp = if (route.isAvailableIn(world)) {
                document.select("#rightpane > div").firstNotNullOfOrNull { lotteryGp.amount(it.hvText()) }
            } else null,
        )
        HvRoute.Market -> HvWallet(world,
            credits = document.select("#market_xfer .credit_balance").firstNotNullOfOrNull { accountCredits.amount(it.hvText()) },
        )
        HvRoute.Training -> HvWallet(world, credits = creditsReadout.amount(document.getElementById("networth").hvText()))
        HvRoute.Bazaar, HvRoute.Armory, HvRoute.Equipment, HvRoute.ItemWorld -> HvWallet(world,
            credits = creditsReadout.amount(document.getElementById("networth").hvText())
                ?: document.select("script:not([src])").firstNotNullOfOrNull {
                    scriptCredits.find(it.data())?.groupValues?.get(1)?.toLongOrNull()
                },
        )
        else -> HvWallet(world)
    }

    /**
     * 解析完整匹配的余额栏并去除千位分隔符。
     * @param text [String]，从单个余额栏读取的文本。
     * @receiver [Regex]，第一个捕获组为可用金额的余额栏格式。
     * @return [Long] 或空值，表示识别的余额或不可识别的文本。
     * Callers: HvWalletParser.kt:HvWalletParser.parse。
     */
    private fun Regex.amount(text: String): Long? =
        matchEntire(text)?.groupValues?.get(1)?.replace(",", "")?.toLongOrNull()
}
