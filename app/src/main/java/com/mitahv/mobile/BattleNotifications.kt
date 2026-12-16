package com.mitahv.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import androidx.core.content.ContextCompat
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.model.BattleScene
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/** Receives the immutable start and pause actions attached to the current battle notification. */
internal class BattleNotificationReceiver : BroadcastReceiver() {
    /** Delivers a notification action to the live battle controller.
     * @param context Context receiving the private broadcast.
     * @param intent Intent containing the action and the published controls' version.
     * @return Unit. Obsolete actions expire when the state changes.
     * Callers: Android dispatches the notification's PendingIntent.
     */
    override fun onReceive(context: Context, intent: Intent) {
        val controller = FloatingBattleController
        val current = controller.state.value
        if (!current.enabled || !current.battleActive || !AppPreferences(context).battleNotificationsEnabled ||
            intent.data?.lastPathSegment?.toLongOrNull() != current.commandVersion) return
        when (intent.action) {
            BattleNotifications.START -> controller.requestAutoBattleStart()
            BattleNotifications.PAUSE -> if (current.canPause) controller.requestAutoBattlePause()
        }
    }
}

/** Publishes one foreground notification with actions for the current wave. */
internal class BattleNotifications(private val service: Service, scope: CoroutineScope) {
    private val manager = service.getSystemService(NotificationManager::class.java)
    private val displays = MutableStateFlow<Display?>(null)
    private var alerted = false
    private var camera = false

    private data class Display(
        val channel: String,
        val text: String,
        val progress: String?,
        val version: Long,
        val start: Boolean,
        val pause: Boolean,
        val solve: Boolean,
        val title: String,
        val current: Int?,
        val total: Int?,
    )

    init {
        scope.launch {
            displays.filterNotNull().collect { display ->
                post(display)
                // Android drops bursts of notification updates. Deliver the latest controls after each interval.
                delay(500)
            }
        }
    }

    /** Registers the quiet status channel and the user-configurable verification alert channel. No parameters.
     * @return Unit.
     * Callers: FloatingBattleOverlayService.onCreate.
     */
    fun registerChannels() {
        val strings = ContextCompat.getContextForLanguage(service)
        manager.createNotificationChannels(listOf(
            NotificationChannel(STATUS, strings.getString(R.string.floating_battle_notification_channel), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(VERIFICATION, strings.getString(R.string.battle_notification_riddle), NotificationManager.IMPORTANCE_HIGH),
        ))
    }

    /** Updates the service notification when its visible state or actionable round changes.
     * @param state Current encounter and accepted controls.
     * @param interactive Whether the user enabled notification controls.
     * @param background Whether Obelisk's activity is hidden.
     * @param allowCamera Whether consent, permission and service lifecycle allow background camera use.
     * @return Unit. The verification channel alerts once per background challenge.
     * Callers: FloatingBattleOverlayService.onStartCommand and render.
     */
    fun show(state: FloatingBattleOverlayState, interactive: Boolean, background: Boolean, allowCamera: Boolean) {
        val strings = ContextCompat.getContextForLanguage(service)
        val solve = interactive && state.verificationRequired
        alerted = solve && (alerted || background) &&
            manager.getNotificationChannel(VERIFICATION)?.importance != NotificationManager.IMPORTANCE_NONE
        val start = interactive && state.canStartAuto && !solve && !state.canPause
        val pause = interactive && state.canPause
        val message = when {
            state.verificationRequired -> R.string.floating_battle_notification_verify
            state.checkingFace -> R.string.face_presence_waiting
            state.autoBattleRunning -> R.string.floating_battle_notification_running
            start -> R.string.battle_notification_waiting
            interactive -> R.string.battle_notification_active
            else -> R.string.floating_battle_notification_text
        }
        val round = state.round
        val progress = if (interactive) round?.progressText(strings) else null
        val scene = when (state.scene) {
            BattleScene.Arena -> R.string.notification_arena
            BattleScene.Colosseum -> R.string.notification_ring
            BattleScene.Battle1000 -> R.string.notification_grind
            BattleScene.Item -> R.string.notification_item
            BattleScene.Tower -> R.string.notification_tower
            BattleScene.Encounter -> R.string.block_scene_encounter
            else -> null
        }
        val status = strings.getString(message)
        val title = when {
            solve -> strings.getString(R.string.battle_notification_riddle)
            !interactive -> strings.getString(R.string.floating_battle_notification_title)
            scene != null -> "${strings.getString(scene)}  ·  $status"
            else -> status
        }
        val text = if (interactive && !solve) state.resources.ifBlank { progress.orEmpty() } else status
        val display = Display(if (alerted) VERIFICATION else STATUS, text, progress?.takeUnless { it == text },
            if (start || pause) state.commandVersion else 0L, start, pause, solve, title,
            round?.number.takeIf { interactive && !solve }, round?.total)
        val typeChanged = camera != allowCamera
        camera = allowCamera
        if (typeChanged || displays.value == null) post(display)
        displays.value = display
    }

    /** Posts the current controls on the selected channel and promotes the service to the foreground.
     * @param display Display snapshot of the latest game state.
     * @return Unit. Callers: show and the service-scoped notification collector.
     */
    private fun post(display: Display) {
        val strings = ContextCompat.getContextForLanguage(service)
        val open = PendingIntent.getActivity(service, 0, Intent(service, MainActivity::class.java)
            .setAction(OPEN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(service, display.channel)
            .setSmallIcon(R.drawable.ic_stat_battle).setContentTitle(display.title)
            .setContentText(display.text).setSubText(display.progress).setContentIntent(open)
            .setShowWhen(false).setOnlyAlertOnce(true).setOngoing(true)
            .setColor(if (display.solve) 0xFFAC5322.toInt() else 0xFF6750A4.toInt())
            .setCategory(if (display.solve) Notification.CATEGORY_REMINDER else Notification.CATEGORY_PROGRESS)
        if (display.current != null && display.total != null && display.total > 1) {
            builder.setProgress(display.total, display.current, false)
        }
        if (Build.VERSION.SDK_INT >= 31) builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (display.solve) builder.addAction(Notification.Action.Builder(null, strings.getString(R.string.battle_notification_solve), open).build())
        if (display.start) builder.addAction(command(START, R.string.battle_notification_start, display.version))
        if (display.pause) builder.addAction(command(PAUSE, R.string.floating_battle_pause, display.version))
        val notification = builder.build()
        val id = if (display.channel == VERIFICATION) VERIFICATION_ID else STATUS_ID
        val base = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        if (Build.VERSION.SDK_INT < 30) {
            service.startForeground(id, notification)
        } else if (!camera) {
            service.startForeground(id, notification, base)
        } else {
            try {
                service.startForeground(id, notification, base or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
            } catch (error: SecurityException) {
                // Permission or visibility may change between the consent check and Android's promotion.
                android.util.Log.w("FacePresence", "Camera service type denied", error)
                camera = false
                service.startForeground(id, notification, base)
                android.widget.Toast.makeText(service, R.string.face_presence_unavailable, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        FloatingBattleController.cameraReady(camera)
    }

    /** Creates an action bound to the exact version of the displayed controls.
     * @param action String identifying the start or pause command.
     * @param label Localized string resource for its button.
     * @param version Long identifying the displayed round and capabilities.
     * @return Notification.Action for Android to deliver to the private receiver.
     * Callers: post.
     */
    private fun command(action: String, label: Int, version: Long): Notification.Action {
        val intent = Intent(service, BattleNotificationReceiver::class.java).setAction(action)
            .setData(Uri.Builder().scheme("obelisk").authority("battle").appendPath(version.toString()).build())
        return Notification.Action.Builder(null, ContextCompat.getContextForLanguage(service).getString(label),
            PendingIntent.getBroadcast(service, 0, intent, PendingIntent.FLAG_IMMUTABLE)).build()
    }

    companion object {
        private const val STATUS_ID = 704
        private const val VERIFICATION_ID = 705
        private const val STATUS = "floating_battle"
        private const val VERIFICATION = "battle_verification"
        const val OPEN = "com.mitahv.mobile.OPEN_BATTLE"
        const val START = "com.mitahv.mobile.START_ROUND"
        const val PAUSE = "com.mitahv.mobile.PAUSE_ROUND"

        /** Checks whether the app's ordinary battle controls may appear in the notification shade.
         * @param context Context for accessing Android notification settings.
         * @return Boolean indicating app and channel posting access.
         * Callers: ObeliskApp's settings and foreground lifecycle handlers.
         */
        fun available(context: Context): Boolean {
            val manager = context.getSystemService(NotificationManager::class.java)
            return manager.areNotificationsEnabled() && manager.getNotificationChannel(STATUS)?.importance != NotificationManager.IMPORTANCE_NONE
        }
    }
}
