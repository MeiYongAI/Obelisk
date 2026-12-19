package com.mitahv.mobile

import android.app.*
import android.app.job.*
import android.content.*
import android.os.PersistableBundle
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.*
import kotlinx.coroutines.*
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.UUID

/** Only the first inbox page establishes a baseline. Partial lists never imply that older mail was read. */
internal data class MailSnapshot(val unread: Set<String>, val partial: Boolean, val recent: Set<String>) {
    val label get() = if (unread.isEmpty()) null else unread.size.toString() + if (partial) "+" else ""

    /** Determine new arrivals after the first successful check. @param before MailSnapshot? previous listing.
     * @return Set<String> newly seen unread IDs. Callers: MailAlerts.observe, MailSnapshotTest.
     */
    fun arrivals(before: MailSnapshot?): Set<String> = if (before == null) emptySet() else unread - before.recent - before.unread

    /** Merge an authoritative list or a confirmed detail read. @param info MailPageInfo parsed page.
     * @param id String? detail message ID. @return MailSnapshot updated counts. Callers: MailAlerts.observe, MailSnapshotTest.
     */
    fun merge(info: MailPageInfo, id: String?): MailSnapshot {
        if (info.folder !in setOf("inbox", "read")) return this
        if (info.mode == MailViewMode.Detail && id != null) return copy(unread = unread - id)
        if (info.mode != MailViewMode.List) return this
        if (info.folder == "read" || info.pageNumber != 1) {
            val read = info.rows.filterNot { it.unread }.map { it.id }.toSet()
            val confirmed = if (info.folder == "inbox") info.rows.filter { it.unread }.map { it.id } else emptyList()
            return copy(unread = (unread - read) + confirmed)
        }
        val ids = info.rows.filter { it.unread }.mapTo(linkedSetOf()) { it.id }
        val next = info.nextPage != null
        val outside = if (next) unread - info.rows.map { it.id }.toSet() else emptySet()
        return MailSnapshot(ids + outside, next, (info.rows.map { it.id } + recent).distinct().take(500).toSet())
    }
}

/** Per-account inbox state shared on the main thread by the toolbar and Android jobs. */
internal class MailAlerts private constructor(private val app: Context, val member: String) {
    private val prefs = app.getSharedPreferences("mail-alerts-$member", Context.MODE_PRIVATE)
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val jobs = app.getSystemService(JobScheduler::class.java)
    private val snapshots = mutableStateMapOf<HvWorld, MailSnapshot>()
    /** Restrict background checks to worlds visited by this account. @param world HvWorld target.
     * @return Boolean true when the game has offered mail. Callers: MailJob.onStartJob.
     */
    fun known(world: HvWorld) = world in snapshots

    private val checking = mutableSetOf<HvWorld>()
    private val checked = mutableMapOf<HvWorld, Long>()
    private var closed = false
    var enabled by mutableStateOf(prefs.getBoolean("enabled", true))
        private set
    var background by mutableStateOf(prefs.getBoolean("background", false))
        private set
    var badge by mutableStateOf(prefs.getBoolean("badge", true))
        private set
    init {
        for (world in HvWorld.entries) if (prefs.contains("seen-$world")) {
            snapshots[world] = MailSnapshot(prefs.getStringSet("unread-$world", null).orEmpty(),
                prefs.getBoolean("partial-$world", false), prefs.getStringSet("seen-$world", null).orEmpty())
        }
    }

    /** Read the visible badge. @param world HvWorld selected. @return String? count. Callers: ObeliskApp. */
    fun label(world: HvWorld) = if (badge) snapshots[world]?.label else null

    /** Select toolbar visibility. @param value Boolean enabled. @return Unit. Callers: AppSettingsScreen. */
    fun setBadgeEnabled(value: Boolean) {
        badge = value
        prefs.edit().putBoolean("badge", value).apply()
    }

    /** Configure mail delivery. @param value Boolean enabled. @return Unit. Callers: ObeliskApp. */
    fun configure(value: Boolean) {
        enabled = value
        prefs.edit().putBoolean("enabled", value).apply()
        if (!value) {
            schedule(false)
            HvWorld.entries.forEach { dismiss(it) }
        }
    }

    /** Request periodic, network-constrained checks. @param value Boolean requested. @return Boolean accepted. Callers: ObeliskApp, configure, logout. */
    fun schedule(value: Boolean): Boolean {
        if (value) {
            if (!enabled || !channelAllowed(app, CHANNEL)) return false
            val job = JobInfo.Builder(ID, ComponentName(app, MailJob::class.java))
                .setExtras(PersistableBundle().apply { putString("member", member) })
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(30 * 60_000L).setPersisted(true).build()
            if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) return false
        } else jobs.cancel(ID)
        background = value
        prefs.edit().putBoolean("background", value).apply()
        return true
    }

    /** End this session, invalidating pending results and intents. No parameters. @return Unit. Callers: ObeliskApp, forMember. */
    fun logout() {
        closed = true
        schedule(false)
        HvWorld.entries.forEach { dismiss(it) }
        current = null
    }

    /** Remove one notification and revoke its ticket. @param world HvWorld inbox. @return Unit. Callers: observe, logout, configure. */
    private fun dismiss(world: HvWorld) {
        manager.cancel(ID + world.ordinal)
        prefs.edit().remove("ticket-$world").remove("notified-$world").apply()
    }

    /** Resolve an opaque one-account ticket to an inbox or a single mail ID. @param ticket String notice token.
     * @return Pair of world and optional ID, or null for expired notices. Callers: ObeliskApp.
     */
    fun target(ticket: String): Pair<HvWorld, String?>? {
        val world = HvWorld.entries.firstOrNull { prefs.getString("ticket-$it", null) == ticket } ?: return null
        return world to prefs.getStringSet("notified-$world", null)?.singleOrNull()
    }

    /** Update only from server-confirmed pages. @param world HvWorld response scope. @param info MailPageInfo mail data.
     * @param id String? opened ID. @param automatic Boolean whether to notify. @return Unit. Callers: ObeliskApp.acceptPage, check.
     */
    fun observe(world: HvWorld, info: MailPageInfo, id: String?, automatic: Boolean = false) {
        if (closed) return
        val old = snapshots[world]
        val first = info.mode == MailViewMode.List && info.folder == "inbox" && info.pageNumber == 1
        if (old == null && !first) return
        val next = (old ?: MailSnapshot(emptySet(), false, emptySet())).merge(info, id)
        if (first) checked[world] = SystemClock.elapsedRealtime()
        if (next === old) return
        snapshots[world] = next
        prefs.edit().putStringSet("unread-$world", next.unread).putBoolean("partial-$world", next.partial)
            .putStringSet("seen-$world", next.recent).apply()
        val pending = prefs.getStringSet("notified-$world", null).orEmpty()
        val fresh = if (automatic) next.arrivals(old) else emptySet()
        val active = pending.isNotEmpty() && manager.activeNotifications.any { it.id == ID + world.ordinal }
        val remaining = if (active) pending.intersect(next.unread) else emptySet()
        if (fresh.isEmpty() && remaining == pending) return
        if (fresh.isEmpty() && remaining.isEmpty()) {
            dismiss(world)
            return
        }
        val ids = remaining + fresh
        if (!enabled || !channelAllowed(app, CHANNEL)) return dismiss(world)
        val strings = ContextCompat.getContextForLanguage(app)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, strings.getString(R.string.notice_inbox), NotificationManager.IMPORTANCE_DEFAULT))
        val token = UUID.randomUUID().toString()
        val notificationId = ID + world.ordinal
        val open = Intent(app, MainActivity::class.java).setAction(OPEN).putExtra(TICKET, token)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val tap = PendingIntent.getActivity(app, notificationId, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = strings.getString(R.string.notice_inbox) + " · " + world.label
        val body = if (ids.size > 1) strings.getString(R.string.notice_unread, ids.size.toString()) else strings.getString(R.string.notice_mail)
        val note = Notification.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_mail)
            .setContentTitle(title).setContentText(body).setVisibility(Notification.VISIBILITY_PRIVATE)
            .setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(fresh.isEmpty()).setCategory(Notification.CATEGORY_EMAIL).build()
        prefs.edit().putString("ticket-$world", token).putStringSet("notified-$world", ids).apply()
        manager.notify(notificationId, note)
    }

    /** Read only the list; ignore superseded responses and preserve unread state on failed requests.
     * @param world HvWorld inbox. @param client HentaiVerseClient active transport. @param site HvSite configured server.
     * @return Unit. Callers: ObeliskApp, MailJob.onStartJob.
     */
    suspend fun check(world: HvWorld, client: HentaiVerseClient, site: HvSite) {
        if (closed || checked[world]?.let { SystemClock.elapsedRealtime() - it < 120_000L } == true || !checking.add(world)) return
        val start = snapshots[world]
        checked[world] = SystemClock.elapsedRealtime()
        try {
            val url = HvRoute.MoogleMail.url(world, site).newBuilder().setQueryParameter("filter", "inbox").build()
            val info = client.fetchMailList(world, url, fresh = true)
            if (snapshots[world] === start && PersistentCookieJar(app).memberId() == member && !closed) observe(world, info, null, true)
        } catch (error: IOException) {
            android.util.Log.w("MailAlerts", "Inbox unavailable: ${error.javaClass.simpleName}; retaining last confirmed count")
        } catch (error: IllegalArgumentException) {
            android.util.Log.w("MailAlerts", "Not an inbox response; retaining last confirmed count")
        } finally {
            checking.remove(world)
        }
    }

    companion object {
        const val OPEN = "com.mitahv.mobile.OPEN_MAIL"
        const val TICKET = "mail_ticket"
        const val CHANNEL = "moogle_mail"
        private const val ID = 708
        private var current: MailAlerts? = null
        /** Get the main-thread session. @param context Context host. @param member String active account.
         * @return MailAlerts shared state. Callers: ObeliskApp, MailJob.onStartJob.
         */
        fun forMember(context: Context, member: String): MailAlerts {
            current?.let { if (it.member == member) return it else it.logout() }
            return MailAlerts(context.applicationContext, member).also { current = it }
        }
    }
}

class MailJob : JobService() {
    private var work: Job? = null
    /** Poll known worlds for the opted-in account. @param params JobParameters Android request.
     * @return Boolean true while running. Callers: JobScheduler.
     */
    override fun onStartJob(params: JobParameters): Boolean {
        val jar = PersistentCookieJar(this)
        val member = jar.memberId() ?: return false
        if (member != params.extras.getString("member")) return false
        val alerts = MailAlerts.forMember(this, member)
        if (!alerts.background || !alerts.enabled || !channelAllowed(this, MailAlerts.CHANNEL)) return false
        val site = AppPreferences(this).site
        val client = HentaiVerseClient(jar, site, OkHttpClient().withAppProxy(AppProxyStore(applicationContext).read()))
        work = CoroutineScope(Dispatchers.Main).launch {
            try {
                for (world in HvWorld.entries) {
                    if (!alerts.background || FloatingBattleController.state.value.battleActive || PersistentCookieJar(applicationContext).memberId() != member) break
                    if (alerts.known(world)) alerts.check(world, client, site)
                }
            } finally {
                if (isActive) jobFinished(params, false)
            }
        }
        return true
    }
    /** Stop when network constraints change. @param params JobParameters interrupted request.
     * @return Boolean false for next regular cycle. Callers: JobScheduler.
     */
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }
}
