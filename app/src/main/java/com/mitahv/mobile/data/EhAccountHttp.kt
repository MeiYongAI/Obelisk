package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvWorld
import java.io.IOException
import okhttp3.CacheControl
import okhttp3.Call
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request

/** 用当前 HV 账号访问官方论坛和图库，隔离响应 Cookie，禁止自动跳转和重试。 */
internal class EhAccountHttp(private val memberId: String, private val session: CookieJar, client: OkHttpClient) {
    private val transport = client.newBuilder().cookieJar(CookieJar.NO_COOKIES).followRedirects(false)
        .retryOnConnectionFailure(false).build()

    /** 每次请求都重新核对账号，仅新闻页可附带本次检测返回的事件状态。
     * @param request Request，指定官方页面和可选的表单正文。
     * @param newsEvent Cookie?，同一次新闻检测中由服务端设置的 event，其他请求为空。
     * @return Call，尚未执行且不使用页面缓存的请求。
     * Callers: loadForumDisplayName、GalleryAccountClient.load、checkEncounterNews。
     */
    fun newCall(request: Request, newsEvent: Cookie? = null): Call {
        val url = request.url
        require(url.scheme == "https" && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
            (url.host == "e-hentai.org" || url.host == "forums.e-hentai.org"))
        val auth = HvAuthCookies.fromCookies(session.loadForRequest(HvWorld.Persistent.baseUrl))
            ?.takeIf { it.memberId == memberId } ?: throw IOException("Account session changed")
        val cookies = auth.forDomain(url.host).toMutableList()
        if (newsEvent != null) {
            require(url == encounterNewsUrl && newsEvent.name == "event" && newsEvent.matches(url))
            if (newsEvent.expiresAt <= System.currentTimeMillis()) throw IOException("News event expired")
            cookies += newsEvent
        }
        return transport.newCall(request.newBuilder()
            .cacheControl(CacheControl.Builder().noCache().noStore().build())
            .header("Cookie", cookies.joinToString("; ") { "${it.name}=${it.value}" })
            .build())
    }
}
