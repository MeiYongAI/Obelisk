package com.mitahv.mobile.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mitahv.mobile.model.HvWorld
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup

internal const val ENCOUNTER_LIMIT = 24
internal const val ENCOUNTER_COOLDOWN = 30 * 60_000L
internal const val UTC_DAY = 86_400_000L

internal sealed interface EncounterEvent {
    data class Found(val key: String) : EncounterEvent
    data object Dawn : EncounterEvent
    data object None : EncounterEvent
}

private val newsUrl = "https://e-hentai.org/news.php".toHttpUrl()
private val popupUrl = Regex("""["']((?:https?://|//|\?)[^"'\s]+)["']""")

/**
 * 读取新闻事件区内的永久区入场链接或黎明提示。
 * @param html E-Hentai 新闻页 HTML。
 * @return 服务器返回的事件，无法识别页面时抛出 PageParseException。
 * Callers: checkEncounterNews、RandomEncounterTest。
 */
internal fun parseEncounterNews(html: String): EncounterEvent {
    val doc = Jsoup.parse(html)
    val pane = doc.getElementById("eventpane")
    if (pane == null) {
        if (doc.getElementById("newsinner") == null) throw PageParseException()
        return EncounterEvent.None
    }
    for (link in pane.select("a")) {
        val candidates = sequenceOf(link.attr("href")) + popupUrl.findAll(link.attr("onclick")).map { it.groupValues[1] }
        for (raw in candidates) {
            if (raw.isBlank()) continue
            val url = HvWorld.Persistent.baseUrl.resolve(raw) ?: continue
            if (!HvWorld.Persistent.containsUrl(url) || url.queryParameterNames != setOf("s", "ss", "encounter") ||
                url.queryParameterValues("s") != listOf("Battle") || url.queryParameterValues("ss") != listOf("ba")) continue
            val key = url.queryParameterValues("encounter").singleOrNull()?.takeIf { it.isNotBlank() } ?: continue
            return EncounterEvent.Found(key)
        }
    }
    if (pane.text().contains("It is the dawn of a new day", ignoreCase = true)) return EncounterEvent.Dawn
    if (pane.html().contains("encounter=", ignoreCase = true)) throw PageParseException()
    return EncounterEvent.None
}

/**
 * 按用户请求访问官方新闻页一次，沿用应用代理，避免缓存重放旧事件。
 * @param memberId 当前登录账号 ID。
 * @param session 保存已验证 HV 凭据的 CookieJar。
 * @param client 当前应用 HTTP 客户端。
 * @return 新闻页提供的遭遇事件；网络或解析失败向调用方报告。
 * Callers: MainActivity.kt:ObeliskApp、EncounterJob.onStartJob。
 */
internal suspend fun checkEncounterNews(memberId: String, session: CookieJar, client: OkHttpClient): EncounterEvent {
    val request = Request.Builder().url(newsUrl).build()
    return EhAccountHttp(memberId, session, client).newCall(request).awaitBody { response ->
        if (!response.isSuccessful) throw HvHttpException(response.code)
        parseEncounterNews(response.body?.string().orEmpty())
    }
}

internal data class EncounterHistory(
    val day: Long = -1,
    val keys: Set<String> = emptySet(),
    val lastEvent: Long = 0,
    val pending: String? = null,
    val sawDawn: Boolean = false,
    val checked: Boolean = false,
) {
    /** 获取当前 UTC 日的检测记录。
     * @param now 当前 Unix 毫秒。
     * @return 当日记录。跨日后可重新检测黎明。
     * Callers: observe、EncounterDialog、RandomEncounterTest。
     */
    fun today(now: Long) = if (day == now / UTC_DAY) this else EncounterHistory(day = now / UTC_DAY, pending = pending)

    /** 由服务端提示更新本机次数和下一次检测时间。
     * @param event 解析出的新闻事件。
     * @param now 接收事件的 Unix 毫秒。
     * @return 按事件去重后的当日记录。
     * Callers: ObeliskApp、RandomEncounterTest。
     */
    fun observe(event: EncounterEvent, now: Long): EncounterHistory {
        val current = today(now).copy(checked = true)
        return when (event) {
            is EncounterEvent.Found -> if (event.key in current.keys || event.key == current.pending) current else
                current.copy(keys = current.keys + event.key, lastEvent = now, pending = event.key)
            EncounterEvent.Dawn -> if (current.sawDawn) current else
                EncounterHistory(day = current.day, lastEvent = now, sawDawn = true, checked = true)
            EncounterEvent.None -> current
        }
    }
}

/** 某个登录账号的本机检测记录，由 ObeliskApp 持有。 */
internal class EncounterStore(context: Context, val member: String) {
    private val prefs = context.applicationContext.getSharedPreferences("encounters_$member", Context.MODE_PRIVATE)
    var history by mutableStateOf(EncounterHistory(prefs.getLong("day", -1), prefs.getStringSet("keys", null).orEmpty(),
        prefs.getLong("lastEvent", 0), prefs.getString("pending", null), prefs.getBoolean("dawn", false),
        prefs.getBoolean("checked", false)))
        private set
    private var enabled by mutableStateOf(prefs.getBoolean("alerts", false))
    var alerts: Boolean
        get() = enabled
        set(value) {
            enabled = value
            prefs.edit().putBoolean("alerts", value).apply()
        }
    var ticket: String?
        get() = prefs.getString("notification", null)
        set(value) { prefs.edit().putString("notification", value).apply() }
    var checking by mutableStateOf(false)
    var entering by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    /** 同时保存次数、冷却及待进入的遭遇。
     * @param next 最新的账号记录。
     * @return Unit。
     * Callers: MainActivity.kt:ObeliskApp。
     */
    fun save(next: EncounterHistory) {
        prefs.edit().putLong("day", next.day).putStringSet("keys", next.keys).putLong("lastEvent", next.lastEvent)
            .putString("pending", next.pending).putBoolean("dawn", next.sawDawn).putBoolean("checked", next.checked).apply()
        history = next
    }
}
