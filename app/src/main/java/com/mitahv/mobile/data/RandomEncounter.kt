package com.mitahv.mobile.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
internal const val ENCOUNTER_CHECK_INTERVAL = ENCOUNTER_COOLDOWN / 2
internal const val UTC_DAY = 86_400_000L

internal sealed interface EncounterEvent {
    data class Found(val key: String) : EncounterEvent
    data object Dawn : EncounterEvent
    data object None : EncounterEvent
}

private val newsUrl = "https://e-hentai.org/news.php".toHttpUrl()
private val popupUrl = Regex("""["']((?:https?://|//|/?\?)[^"'\s]+)["']""")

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
    for (link in pane.select("a[href], [onclick]")) {
        val href = link.attr("href").trim()
        val handlers = sequenceOf(link.attr("onclick"), href.takeIf { it.startsWith("javascript:", ignoreCase = true) }.orEmpty())
        val candidates = sequenceOf(href) + handlers.flatMap { popupUrl.findAll(it) }.map { it.groupValues[1] }
        for (raw in candidates) {
            if (raw.isBlank()) continue
            val url = HvWorld.Persistent.baseUrl.resolve(raw) ?: continue
            if (!HvWorld.Persistent.containsUrl(url) || url.queryParameterNames != setOf("s", "ss", "encounter") ||
                url.queryParameterValues("s") != listOf("Battle") || url.queryParameterValues("ss") != listOf("ba")) continue
            val key = url.queryParameterValues("encounter").singleOrNull()?.takeIf { it.isNotBlank() } ?: continue
            return EncounterEvent.Found(key)
        }
    }
    val message = pane.text()
    if (pane.html().contains("encounter=", ignoreCase = true) ||
        message.contains("You have encountered a monster", ignoreCase = true)) throw PageParseException()
    if (message.contains("It is the dawn of a new day", ignoreCase = true)) return EncounterEvent.Dawn
    return EncounterEvent.None
}

/**
 * 访问官方新闻页一次，沿用应用代理，避免缓存重放旧事件。
 * @param memberId 当前登录账号 ID。
 * @param session 保存已验证 HV 凭据的 CookieJar。
 * @param client 当前应用 HTTP 客户端。
 * @return 新闻页提供的遭遇事件；网络或解析失败向调用方报告。
 * Callers: EncounterAlerts.check。
 */
internal suspend fun checkEncounterNews(memberId: String, session: CookieJar, client: OkHttpClient): EncounterEvent {
    val request = Request.Builder().url(newsUrl).header("Accept", "text/html").build()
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
    val checkedAt: Long = 0,
) {
    /** 获取当前 UTC 日的检测记录。
     * @param now Long 当前 Unix 毫秒。
     * @return EncounterHistory 当日记录。跨日后可重新检测黎明。
     * Callers: observe、EncounterDialog、RandomEncounterTest。
     */
    fun today(now: Long) = if (day == now / UTC_DAY) this else EncounterHistory(day = now / UTC_DAY, pending = pending)

    private val resetAt get() = (day + 1) * UTC_DAY
    private val cooldownUntil get() = when {
        keys.size >= ENCOUNTER_LIMIT -> resetAt
        lastEvent == 0L -> 0L
        else -> minOf(resetAt, lastEvent + ENCOUNTER_COOLDOWN)
    }

    /** 自动检测还需等待轮询间隔。UTC 日切时重新检查当天的事件。 */
    val automaticCheckAt get() = if (checkedAt == 0L) cooldownUntil
        else maxOf(cooldownUntil, minOf(resetAt, checkedAt + ENCOUNTER_CHECK_INTERVAL))

    /** 计算手动和自动检测共用的冷却时间，达到上限时等到次日。
     * @param now Long 当前 Unix 毫秒。@return Long 剩余毫秒，可检测时为零。
     * Callers: EncounterDialog、EncounterStore.beginCheck、RandomEncounterTest。
     */
    fun cooldown(now: Long) = (cooldownUntil - now).coerceAtLeast(0L)

    /** 由服务端提示更新本机次数和下一次检测时间。
     * @param event 解析出的新闻事件。
     * @param now 接收事件的 Unix 毫秒。
     * @return 按事件去重后的当日记录。
     * Callers: EncounterAlerts.record、RandomEncounterTest、PageNavigationTest.encounterCheckAfterCooldownShowsResult、PageNavigationTest.encounterChecksAtDawnCooldownEnd。
     */
    fun observe(event: EncounterEvent, now: Long): EncounterHistory {
        val current = today(now).copy(checkedAt = now)
        return when (event) {
            is EncounterEvent.Found -> if (event.key in current.keys || event.key == current.pending) current else
                current.copy(keys = current.keys + event.key, lastEvent = now, pending = event.key)
            EncounterEvent.Dawn -> if (current.sawDawn) current else
                EncounterHistory(day = current.day, lastEvent = now, sawDawn = true, checkedAt = now)
            EncounterEvent.None -> current
        }
    }
}

/** 某个登录账号的本机检测记录，由 ObeliskApp 持有。 */
internal class EncounterStore(context: Context, val member: String) {
    private val prefs = context.applicationContext.getSharedPreferences("encounters_$member", Context.MODE_PRIVATE)
    var history by mutableStateOf(EncounterHistory(prefs.getLong("day", -1), prefs.getStringSet("keys", null).orEmpty(),
        prefs.getLong("lastEvent", 0), prefs.getString("pending", null), prefs.getBoolean("dawn", false),
        prefs.getLong("checkedAt", 0)))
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
        private set
    private var retryAt by mutableLongStateOf(0L)
    var entering by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    /** 前后台共用的下次自动检测时间，失败后的重试时间也会触发前台重新计时。 */
    val nextAutomaticCheckAt get() = maxOf(history.automaticCheckAt, retryAt)

    /** 在主线程上为一次新闻请求占用检测状态，防止前台、后台和手动操作重复请求。
     * @param automatic Boolean 是否由提醒触发。@return Boolean 是否已取得本次检测权。
     * Callers: ObeliskApp.checkEncounter、EncounterJob.onStartJob。
     */
    fun beginCheck(automatic: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (checking || entering || history.cooldown(now) > 0) return false
        if (automatic && (!alerts || nextAutomaticCheckAt > now)) return false
        checking = true
        error = null
        return true
    }

    /** 释放检测状态。成功的检测间隔由历史记录维护，失败后允许用户手动重试。
     * @param failure String? 本次网络或解析错误的本地化提示。@return Unit。
     * Callers: EncounterAlerts.check。
     */
    fun finishCheck(failure: String?) {
        retryAt = if (failure == null) 0L else System.currentTimeMillis() + ENCOUNTER_CHECK_INTERVAL
        error = failure
        checking = false
    }

    /** 同时保存次数、冷却及待进入的遭遇。
     * @param next 最新的账号记录。
     * @return Unit。
     * Callers: ObeliskApp.enterEncounter、EncounterAlerts.record、PageNavigationTest.encounterCheckAfterCooldownShowsResult、PageNavigationTest.encounterChecksAtDawnCooldownEnd。
     */
    fun save(next: EncounterHistory) {
        prefs.edit().putLong("day", next.day).putStringSet("keys", next.keys).putLong("lastEvent", next.lastEvent)
            .putString("pending", next.pending).putBoolean("dawn", next.sawDawn).putLong("checkedAt", next.checkedAt).apply()
        history = next
    }
}
