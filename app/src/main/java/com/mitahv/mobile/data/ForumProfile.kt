package com.mitahv.mobile.data

import java.io.IOException
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

private val forumHome = ForumLoginProtocol.ORIGIN.toHttpUrl()

/** 查找当前会员的显示名。论坛拒绝访问时，HV 装备归属栏也提供官方论坛资料链接。
 * @param memberId String，已验证的会员 ID。
 * @param session CookieJar，当前 HV 会话。
 * @param client OkHttpClient，应用网络客户端。
 * @param equippedName 读取已穿戴装备的会员名，返回 String?。
 * @return String?，无可确认的名称时保留数字 ID，不打断登录。Callers: ObeliskApp、ForumProfileTest。
 */
internal suspend fun resolveAccountName(memberId: String, session: CookieJar, client: OkHttpClient,
    equippedName: suspend () -> String?): String? = try {
    loadForumDisplayName(memberId, session, client) ?: equippedName()
} catch (_: IOException) {
    null // 仅名称不可用，调用方继续显示已验证的会员 ID。
}

/** 读取论坛首页登录栏，资料链接文字已包含显示名，无需再访问个人资料页。
 * @param memberId String，已验证的会员 ID。
 * @param session CookieJar，当前 HV 会话。
 * @param client OkHttpClient，使用当前应用代理。
 * @return String?，论坛显示名，HTTP 403 时为空。其他网络或解析失败抛出 IOException。
 * Callers: resolveAccountName、ForumProfileTest。
 */
internal suspend fun loadForumDisplayName(memberId: String, session: CookieJar, client: OkHttpClient): String? {
    val request = Request.Builder().url(forumHome).header("Accept", "text/html").build()
    return EhAccountHttp(memberId, session, client).newCall(request).awaitBody { response ->
        if (response.code == 403) return@awaitBody null
        if (!response.isSuccessful) throw HvHttpException(response.code)
        parseForumDisplayName(response.body?.string() ?: throw PageParseException(), memberId)
    }
}

/** 只接受登录栏内指向当前会员资料的链接，拒绝游客页面或其他会员的名称。
 * @param html String，论坛首页 HTML。
 * @param memberId String，当前会员 ID。
 * @return String，解码后的非空显示名。无匹配项时抛出 PageParseException。
 * Callers: loadForumDisplayName、ForumProfileTest。
 */
internal fun parseForumDisplayName(html: String, memberId: String): String {
    val link = Jsoup.parse(html).selectFirst("#userlinks a[href]") ?: throw PageParseException()
    return memberLinkName(link, forumHome, memberId) ?: throw PageParseException()
}

/** 从已穿戴的槽位和同页装备字典构造一条官方详情链接，不访问背包或其他玩家的装备。
 * @param doc Document，当前世界的装备概览。
 * @param scripts List<String>，装备页引用的字典脚本。
 * @param base HttpUrl，当前世界和站点的根地址。
 * @return EquipmentLink?，首件有公开详情的装备。Callers: HentaiVerseClient.fetchEquippedMemberName。
 */
internal fun equippedProfileLink(doc: Document, scripts: List<String>, base: HttpUrl): EquipmentLink? {
    val sources = doc.select("script").map { it.data() } + scripts
    val equipment = sources.firstNotNullOfOrNull { HvScriptObjectParser.parse(it, "dynjs_equip") } ?: return null
    for (slot in doc.select("#eqsb .eqb")) {
        val eid = CharacterSectionsParser.equippedId(slot) ?: continue
        val key = (equipment.optJSONObject(eid)?.opt("k") as? String)?.takeIf { it.isNotBlank() } ?: continue
        val url = base.newBuilder().addPathSegment("equip").addPathSegment(eid).addPathSegment(key).build()
        EquipmentLink.parse(url.toString())?.let { return it }
    }
    return null
}

/** 从装备出处和持有人信息中查找当前会员的论坛链接，排除其他会员。
 * @param html String，HV 装备详情页。
 * @param memberId String，已验证的论坛会员 ID。
 * @return String?，与会员 ID 匹配的显示名。Callers: HentaiVerseClient.fetchEquippedMemberName、ForumProfileTest。
 */
internal fun parseEquipmentMemberName(html: String, memberId: String): String? =
    Jsoup.parse(html).select(".showequip > div > p a[href]").firstNotNullOfOrNull {
        memberLinkName(it, null, memberId)
    }

/** 核对资料链接的来源、路径及唯一的会员编号。
 * @param link Element，资料链接。
 * @param base HttpUrl?，仅论坛首页允许相对链接，其他页面必须提供绝对地址。
 * @param memberId String，当前账号编号。
 * @return String?，匹配时返回非空显示名。Callers: parseForumDisplayName、parseEquipmentMemberName。
 */
private fun memberLinkName(link: Element, base: HttpUrl?, memberId: String): String? {
    val href = link.attr("href")
    val profile = (if (base == null) href.toHttpUrlOrNull() else base.resolve(href)) ?: return null
    if (profile.resolve("/") != forumHome || profile.encodedPath != "/index.php" ||
        profile.queryParameterValues("showuser") != listOf(memberId)) return null
    return link.text().takeIf { it.isNotBlank() }
}
