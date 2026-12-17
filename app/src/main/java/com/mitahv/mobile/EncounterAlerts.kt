package com.mitahv.mobile

import android.app.*
import android.app.job.*
import android.content.*
import android.webkit.WebSettings
import android.webkit.WebView
import androidx.core.content.ContextCompat
import com.mitahv.mobile.data.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.UUID

/** Schedules network-constrained news checks. Only a user tap may request entry. */
internal object EncounterAlerts {
    const val OPEN = "com.mitahv.mobile.OPEN_ENCOUNTER"
    const val TICKET = "encounter_notice"
    private const val ID = 706
    private const val CHANNEL = "encounters"
    private var session: EncounterStore? = null

    /** Share the same observable history and in-flight flags on the main thread.
     * @param context Context for preferences. @param member String current account ID.
     * @return EncounterStore for that account. Callers: ObeliskApp, EncounterJob.onStartJob, PageNavigationTest.checkEncounterPanel.
     */
    fun store(context: Context, member: String): EncounterStore = session?.takeIf { it.member == member }
        ?: EncounterStore(context, member).also { session = it }

    /** Check app and channel permissions independently of battle controls.
     * @param context Context of the caller. @return Boolean indicating permission. Callers: ObeliskApp, EncounterJob, post.
     */
    fun allowed(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    /** Reconcile the per-account switch with Android scheduling and any outstanding notice.
     * @param context Context used to obtain system services. @param store EncounterStore for the current account.
     * @param enabled Boolean requested switch state. @return Unit. Callers: ObeliskApp, EncounterJob.onStartJob, PageNavigationTest.checkEncounterPanel.
     */
    fun configure(context: Context, store: EncounterStore, enabled: Boolean) {
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (!enabled) {
            store.alerts = false
            jobs.cancel(ID)
            clear(context, store)
            return
        }
        val strings = ContextCompat.getContextForLanguage(context)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(
            CHANNEL, strings.getString(R.string.encounter_alert), NotificationManager.IMPORTANCE_DEFAULT))
        if (jobs.getPendingJob(ID) == null) {
            val job = JobInfo.Builder(ID, ComponentName(context, EncounterJob::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(ENCOUNTER_CHECK_INTERVAL)
                .setPersisted(true).build()
            if (jobs.schedule(job) != JobScheduler.RESULT_SUCCESS) {
                store.alerts = false
                store.error = strings.getString(R.string.encounter_schedule_failed)
                return
            }
        }
        val first = !store.alerts
        store.alerts = true
        if (first && store.history.pending != null) post(context, store)
    }

    /** Remove a consumed or cancelled invitation and invalidate its unique tap.
     * @param context Context of the caller. @param store EncounterStore owning the ticket.
     * @return Unit. Callers: configure, record, ObeliskApp.
     */
    fun clear(context: Context, store: EncounterStore) {
        store.ticket = null
        context.getSystemService(NotificationManager::class.java).cancel(ID)
    }

    /** Check news for the initiating account and report sign-in failures without recording an empty result.
     * @param context Context for localized errors and notifications. @param store EncounterStore owning the check.
     * @param session PersistentCookieJar for the current app or scheduled job. @param client OkHttpClient with app proxy.
     * @param current Boolean callback confirming the account and any required opt-in after the response.
     * @return Unit. Callers: ObeliskApp.checkEncounter, EncounterJob.onStartJob.
     */
    suspend fun check(context: Context, store: EncounterStore, session: PersistentCookieJar, client: OkHttpClient,
        current: () -> Boolean) {
        var failure: String? = null
        try {
            val userAgent = withContext(Dispatchers.IO) {
                WebView.getCurrentWebViewPackage()?.let { WebSettings.getDefaultUserAgent(context.applicationContext) }
            }
            val event = checkEncounterNews(store.member, session, client, userAgent)
            if (current()) record(context, store, event)
        } catch (error: IOException) {
            if (current()) {
                val strings = ContextCompat.getContextForLanguage(context)
                failure = if (error is EncounterLoginRequiredException) strings.getString(R.string.encounter_login_required)
                    else failureMessage(error, strings)
            }
        } finally {
            store.finishCheck(failure)
        }
    }

    /** Update the count once per distinct invitation, even across process restarts.
     * @param context Context used to post. @param store EncounterStore holding the previous history.
     * @param event EncounterEvent from the news page. @return Unit. Callers: check.
     */
    private fun record(context: Context, store: EncounterStore, event: EncounterEvent) {
        val previous = store.history.pending
        val next = store.history.observe(event, System.currentTimeMillis())
        store.save(next)
        if (previous != next.pending) {
            if (next.pending == null) clear(context, store) else if (store.alerts) post(context, store)
        }
    }

    /** Issue an immutable one-shot tap without embedding the game link or account data.
     * @param context Context of the caller. @param store EncounterStore owning this invitation.
     * @return Unit. Callers: configure, record.
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun post(context: Context, store: EncounterStore) {
        if (!allowed(context)) return
        val strings = ContextCompat.getContextForLanguage(context)
        val ticket = UUID.randomUUID().toString()
        store.ticket = ticket
        val intent = Intent(context, MainActivity::class.java).setAction(OPEN).putExtra(TICKET, ticket)
        val tap = PendingIntent.getActivity(context, ID, intent,
            PendingIntent.FLAG_CANCEL_CURRENT or PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
        val note = Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_encounter)
            .setContentTitle(strings.getString(R.string.encounter_ready))
            .setContentText(strings.getString(R.string.encounter_alert_text))
            .setSubText(strings.getString(R.string.block_scene_encounter))
            .setContentIntent(tap).setAutoCancel(true).setCategory(Notification.CATEGORY_EVENT).build()
        context.getSystemService(NotificationManager::class.java).notify(ID, note)
    }
}

/** Android may defer a check while idle. Enforce the game cooldown independently of scheduling jitter. */
class EncounterJob : JobService() {
    private var work: Job? = null

    /** Query news only when the current account is eligible. Never starts a battle.
     * @param params JobParameters supplied by Android. @return Boolean indicating asynchronous work.
     * Callers: Android JobScheduler.
     */
    override fun onStartJob(params: JobParameters): Boolean {
        val jar = PersistentCookieJar(this)
        val member = jar.memberId() ?: return false
        val store = EncounterAlerts.store(this, member)
        if (!store.alerts || !EncounterAlerts.allowed(this)) {
            EncounterAlerts.configure(this, store, false)
            return false
        }
        if (FloatingBattleController.state.value.battleActive) return false
        val client = OkHttpClient().withAppProxy(AppProxyStore(applicationContext).read())
        if (!store.beginCheck(automatic = true)) return false
        work = CoroutineScope(Dispatchers.Main.immediate).launch {
            try {
                EncounterAlerts.check(applicationContext, store, jar, client) {
                    store.alerts && PersistentCookieJar(applicationContext).memberId() == member
                }
            } finally {
                if (isActive) jobFinished(params, false)
            }
        }
        return true
    }

    /** Cancel network work when Android withdraws its constraints.
     * @param params JobParameters for the interrupted check. @return Boolean false, next periodic check remains scheduled.
     * Callers: Android JobScheduler.
     */
    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return false
    }
}
