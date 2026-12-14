package com.mitahv.mobile.data

import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request

/** 使用当前账号和代理读取图库账户数据，仅向对应官方表单提交用户确认的操作。 */
internal class GalleryAccountClient(memberId: String, session: CookieJar, client: OkHttpClient) {
    private val transport = EhAccountHttp(memberId, session, client)

    /** 读取给定功能的官方页面，支持账本分页和提交后的同页跳转。
     * @param destination 账户功能。@param number 从零开始的记录页码。
     * @param body 用户已确认的交易或购买表单，读取时为空。
     * @return 本次请求对应的服务端页面。Callers: GalleryAccountScreen、GalleryAccountTest。
     */
    suspend fun load(destination: GalleryDestination, number: Int = 0, body: FormBody? = null): GalleryPage {
        val log = destination == GalleryDestination.Credits || destination == GalleryDestination.Karma
        require(number >= 0 && (log || number == 0) && (!log || body == null))
        val url = if (number == 0) destination.url else destination.url.newBuilder()
            .addQueryParameter("page", number.toString()).build()
        val request = Request.Builder().url(url).header("Accept", "text/html")
        if (body != null) request.header("Referer", url.toString()).header("Origin", "https://e-hentai.org").post(oneShot(body))
        val page = transport.newCall(request.build()).awaitBody { response ->
            if (body != null && response.code in listOf(302, 303) && response.header("Location")?.let(url::resolve) == url) null
            else {
                if (!response.isSuccessful) throw HvHttpException(response.code)
                parseGalleryPage(destination, url, response.body?.string() ?: throw PageParseException())
            }
        }
        return page ?: load(destination, number)
    }
}
