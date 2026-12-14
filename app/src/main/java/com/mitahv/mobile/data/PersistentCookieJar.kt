package com.mitahv.mobile.data

import android.content.Context
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

internal class PersistentCookieJar(context: Context) : CookieJar {
    private val preferences = context.applicationContext.getSharedPreferences("hv_http_cookies", Context.MODE_PRIVATE)
    private val store = SessionStore(preferences.getString(SESSION, null), preferences.getString(DISPLAY_NAME, null)) { value, name ->
        val previous = preferences.getString(SESSION, null)
        val previousName = preferences.getString(DISPLAY_NAME, null)
        val saved = preferences.edit().clear().putString(SESSION, value).putString(DISPLAY_NAME, name).commit()
        if (!saved) preferences.edit().putString(SESSION, previous).putString(DISPLAY_NAME, previousName).commit()
        saved
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = store.saveFromResponse(url, cookies)
    override fun loadForRequest(url: HttpUrl) = store.loadForRequest(url)
    fun memberId() = store.memberId()
    fun logout() = store.logout()
    fun replaceHvSession(auth: HvAuthCookies, verifiedCookies: List<Cookie>) = store.replaceHvSession(auth, verifiedCookies)

    /** 读取已验证账号的显示名。
     * @param memberId String，当前会员 ID。
     * @return String?，该会话缓存的论坛名称。Callers: ObeliskApp。
     */
    fun displayName(memberId: String) = store.displayName(memberId)

    /** 将论坛显示名保存到发起请求的账号。
     * @param memberId String，请求对应的会员 ID。
     * @param name String，论坛显示名。
     * @return Boolean，是否保存成功。Callers: ObeliskApp、Android 会话测试。
     */
    fun saveDisplayName(memberId: String, name: String) = store.saveDisplayName(memberId, name)

    private companion object {
        const val SESSION = "session"
        const val DISPLAY_NAME = "forum_display_name"
    }
}
