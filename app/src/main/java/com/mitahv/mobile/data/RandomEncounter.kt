package com.mitahv.mobile.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mitahv.mobile.model.HvWorld
import java.io.IOException
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.jsoup.Jsoup
import org.jsoup.parser.Parser

internal const val ENCOUNTER_LIMIT = 24
internal const val ENCOUNTER_COOLDOWN = 30 * 60_000L
internal const val ENCOUNTER_CHECK_INTERVAL = ENCOUNTER_COOLDOWN / 2
internal const val UTC_DAY = 86_400_000L

/** 新闻页要求登录，不能将此次响应记为无事件。 */
internal class EncounterLoginRequiredException : IOException()

internal sealed interface EncounterEvent {
    data class Found(val key: String) : EncounterEvent
    data object Dawn : EncounterEvent
    data object None : EncounterEvent
}

internal val encounterNewsUrl = "https://e-hentai.org/news.php".toHttpUrl()
// 匹配完整地址，不能从外站地址或异世界路径中单独截取查询串。
private val eventUrl = Regex("""(?:^|["'`\s])([^"'`\s<>?]*\?[^"'`\s<>]+)(?=$|["'`\s])""")
private val encounterKeyPattern = Regex("""[A-Za-z0-9_+/.-]+=*""")

/** 从完整地址读取唯一的永久区遭遇密钥，不执行页面脚本。
 * @param raw String，事件区中独立的地址或相对查询串。
 * @return String?，非官方永久区入口或参数不完整时为 null。Callers: parseEncounterNews。
 */
private fun encounterKey(raw: String): String? {
    val url = HvWorld.Persistent.baseUrl.resolve(raw) ?: return null
    if (!HvWorld.Persistent.containsUrl(url) || url.queryParameterNames != setOf("s", "ss", "encounter") ||
        url.queryParameterValues("s") != listOf("Battle") || url.queryParameterValues("ss") != listOf("ba")) return null
    return url.queryParameterValues("encounter").singleOrNull()?.takeIf(encounterKeyPattern::matches)
}

/**
 * 从新闻事件区的属性、文本和内联脚本读取永久区入口或黎明提示。
 * @param html String，E-Hentai 新闻页 HTML。
 * @return EncounterEvent，新闻页提供的遭遇、黎明或无事件状态。
 * @throws EncounterLoginRequiredException 页面明确要求登录。
 * @throws PageParseException 无法识别新闻页或遭遇提示缺少有效入口。
 * Callers: checkEncounterNews、RandomEncounterTest。
 */
internal fun parseEncounterNews(html: String): EncounterEvent {
    val doc = Jsoup.parse(html)
    if (doc.text().contains("You must be logged in", ignoreCase = true)) throw EncounterLoginRequiredException()
    val pane = doc.getElementById("eventpane")
    if (pane == null) {
        if (doc.getElementById("newsinner") == null) throw PageParseException()
        return EncounterEvent.None
    }
    val sources = pane.getAllElements().asSequence().flatMap { element ->
        // Jsoup 已解码属性和文本中的 HTML 实体，脚本数据仍保留原文。
        element.attributes().map { it.value } + element.textNodes().map { it.text() } +
            element.dataNodes().map { Parser.unescapeEntities(it.wholeData, false) }
    }
    var hasEncounterLink = false
    for (source in sources) {
        if (!source.contains("encounter=", ignoreCase = true)) continue
        hasEncounterLink = true
        for (match in eventUrl.findAll(source)) {
            val key = encounterKey(match.groupValues[1]) ?: continue
            return EncounterEvent.Found(key)
        }
    }
    val message = pane.text()
    if (hasEncounterLink || message.contains("You have encountered a monster", ignoreCase = true)) throw PageParseException()
    if (message.contains("It is the dawn of a new day", ignoreCase = true)) return EncounterEvent.Dawn
    return EncounterEvent.None
}

/**
 * 检测新闻事件；首次无事件且服务端下发有效 event 时，对同一地址接续一次。
 * @param memberId String，当前登录账号 ID。
 * @param session CookieJar，保存已验证的 HV 凭据。
 * @param client OkHttpClient，当前应用 HTTP 客户端。
 * @param userAgent String?，设备 WebView 的默认用户代理，未安装 WebView 时为空。
 * @return EncounterEvent，新闻页提供的事件；网络或解析失败向调用方报告。
 * @throws EncounterLoginRequiredException 新闻页拒绝未登录访问或跳转至登录页。
 * Callers: EncounterAlerts.check、RandomEncounterTest.checksNewsOnceWithGalleryReferer、
 * RandomEncounterTest.followsTheNewsEventCookieOncePerCheck、RandomEncounterTest.ignoresInapplicableNewsCookies、
 * RandomEncounterTest.stopsNewsCheckOnAccountChange、RandomEncounterTest.checkNewsResponse。
 */
internal suspend fun checkEncounterNews(memberId: String, session: CookieJar, client: OkHttpClient,
    userAgent: String?): EncounterEvent {
    val request = Request.Builder().url(encounterNewsUrl)
        .header("Referer", "https://e-hentai.org")
        .apply { if (userAgent != null) header("User-Agent", userAgent) }
        .header("Accept", "text/html,application/xhtml+xml")
        .header("Accept-Language", "en-US,en;q=0.9")
        .build()
    val http = EhAccountHttp(memberId, session, client)
    val (event, state) = http.newCall(request).awaitBody { response ->
        val result = readEncounterResponse(response)
        // 首次访问可能仅下发事件状态。只在本次检测内使用，不写入账号的 CookieJar。
        val cookie = if (result == EncounterEvent.None) Cookie.parseAll(encounterNewsUrl, response.headers)
            .lastOrNull { it.name == "event" && it.matches(encounterNewsUrl) }
            ?.takeIf { it.value.isNotEmpty() && it.expiresAt > System.currentTimeMillis() } else null
        result to cookie
    }
    if (state == null) return event
    return http.newCall(request, state).awaitBody(::readEncounterResponse)
}

/** 区分登录提示、HTTP 错误与正常的新闻事件。
 * @param response Response，单次新闻请求的响应，由 awaitBody 关闭。
 * @return EncounterEvent，服务端返回的遭遇、黎明或无事件状态。
 * Callers: checkEncounterNews。
 */
private fun readEncounterResponse(response: Response): EncounterEvent {
    if (!response.isSuccessful) {
        val redirect = if (response.isRedirect) response.header("Location")?.let(encounterNewsUrl::resolve) else null
        if (response.code == 401 || (redirect?.host == encounterNewsUrl.host && redirect.encodedPath == "/bounce_login.php")) {
            throw EncounterLoginRequiredException()
        }
        throw HvHttpException(response.code)
    }
    return parseEncounterNews(response.body?.string().orEmpty())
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
