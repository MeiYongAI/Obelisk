package com.mitahv.mobile

import android.app.AppOpsManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.view.WindowInsets
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.toArgb
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.data.BattleControls
import com.mitahv.mobile.model.BattlePage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Live battle capabilities and outstanding actions shared by the window and the battle session. */
internal data class FloatingBattleOverlayState(
    val enabled: Boolean = false,
    val autoBattleRunning: Boolean = false,
    val cameraReady: Boolean = false,
    val checkingFace: Boolean = false,
    val battleActive: Boolean = false,
    val verificationRequired: Boolean = false,
    val canStartAuto: Boolean = false,
    val pendingAutoStart: Boolean = false,
    val pendingAutoPause: Boolean = false,
    val pendingReturnToBattle: Boolean = false,
    val round: ControlRound? = null,
    val scene: com.mitahv.mobile.model.BattleScene? = null,
    val resources: String = "",
    val turnIntervalMs: Long? = null,
    val commandVersion: Long = 0L,
    val finished: Boolean = false,
) {
    val canPause get() = autoBattleRunning || checkingFace
}

/** Identifies the encounter and wave that own a start command. */
internal data class ControlRound(val encounter: Any, val number: Int?, val floor: Int?, val total: Int?) {
    /** Captures the identity and available progress of a battle wave.
     * @param page BattlePage accepted from the game.
     * @return ControlRound for commands and notification progress. Callers: RunBattleTurns.
     */
    constructor(page: BattlePage) : this(page.encounterKey, page.round.current, page.round.floor, page.round.total)

    /** Formats known round or tower progress without inventing a missing total.
     * @param strings Context using the app's language.
     * @return String? suitable for compact controls, or null without progress data.
     * Callers: BattleNotifications.show and BattleOverlayWindow.render.
     */
    fun progressText(strings: Context): String? = when {
        number != null && total != null -> strings.getString(R.string.battle_notification_round_total, number, total)
        number != null -> strings.getString(R.string.battle_notification_round, number)
        floor != null -> strings.getString(R.string.game_ui_battle_floor, floor)
        else -> null
    }
}

internal object FloatingBattleController {
    val colors = MutableStateFlow(lightColorScheme())
    private val mutableState = MutableStateFlow(FloatingBattleOverlayState())
    val state: StateFlow<FloatingBattleOverlayState> = mutableState.asStateFlow()

    /** Starts the service for the selected notification or floating controls.
     * @param context Context of the requesting activity.
     * @return Boolean indicating that the service start was dispatched.
     * Callers: MainActivity.kt:ObeliskApp, when entering an enabled battle session.
     */
    fun start(context: Context): Boolean {
        val controls = AppPreferences(context).battleControls
        if (!controls.notifications && !(controls.overlay && Settings.canDrawOverlays(context))) return false
        context.startForegroundService(Intent(context, FloatingBattleOverlayService::class.java))
        return true
    }

    /** Cancels pending commands and removes the floating window.
     * @param context Context that requests the service stop.
     * @return Unit.
     * Callers: MainActivity.kt:ObeliskApp, FloatingBattleController.disable and FloatingBattleOverlayTest.
     */
    fun stop(context: Context) {
        clear()
        context.stopService(Intent(context, FloatingBattleOverlayService::class.java))
    }

    /** Turns off the saved preference and closes the current window.
     * @param context Context of the settings screen, toolbar or service requesting the change.
     * @return Unit. Future battles wait for the user to enable the overlay again.
     * Callers: ObeliskApp and the overlay service's close and permission-revocation handlers.
     */
    fun disable(context: Context) {
        val preferences = AppPreferences(context)
        preferences.battleOverlayEnabled = false
        if (!preferences.battleNotificationsEnabled) stop(context)
    }

    /** Shares the current controls, vitals and confirmed interval without expiring commands on readout changes.
     * @param autoBattleRunning Boolean indicating that the user wants automatic turns.
     * @param battleActive Boolean indicating that a battle session is open.
     * @param verificationRequired Boolean indicating that the player must answer a riddle.
     * @param canStartAuto Boolean indicating that the current turn accepts automation.
     * @param round Encounter and wave used to validate commands.
     * @param page BattlePage? supplying presentation data independent of command identity.
     * @param finished Whether the final battle result has arrived.
     * @return Unit.
     * Callers: the app's battle session state publisher.
     */
    fun publishBattleState(autoBattleRunning: Boolean, battleActive: Boolean, verificationRequired: Boolean,
        canStartAuto: Boolean = false, round: ControlRound? = null, finished: Boolean = false, page: BattlePage? = null) {
        val resources = page?.playerVitals.orEmpty().mapNotNull { vital ->
            val unit = when (vital.name) {
                "Health" -> "HP"
                "Mana" -> "MP"
                "Spirit" -> "SP"
                else -> return@mapNotNull null
            }
            if (vital.measured) "$unit ${kotlin.math.round(vital.fraction * 100).toInt()}%" else "$unit ${vital.value}"
        }.joinToString("   ·   ")
        mutableState.update {
            val changed = it.round != round || it.canStartAuto != canStartAuto || it.autoBattleRunning != autoBattleRunning ||
                it.verificationRequired != verificationRequired || it.battleActive != battleActive
            it.copy(autoBattleRunning = autoBattleRunning, battleActive = battleActive,
                verificationRequired = verificationRequired, canStartAuto = canStartAuto,
                round = round, finished = finished, scene = page?.scene, resources = resources,
                turnIntervalMs = page?.turnIntervalMs,
                commandVersion = if (changed) android.os.SystemClock.elapsedRealtimeNanos() else it.commandVersion,
                pendingAutoStart = it.pendingAutoStart && canStartAuto && it.round == round)
        }
    }

    /** Marks the battle service available for background execution. No parameters.
     * @return Unit.
     * Callers: FloatingBattleOverlayService.onStartCommand.
     */
    internal fun markServiceStarted() = mutableState.update { it.copy(enabled = true) }

    /** Publishes camera eligibility only after Android accepts the foreground service type.
     * @param ready Boolean indicating permission to continue checks in the background.
     * @return Unit. Callers: BattleNotifications.post.
     */
    fun cameraReady(ready: Boolean) = mutableState.update { it.copy(cameraReady = it.enabled && ready) }

    /** Exposes the active check to both pause controls, expiring any previous start action.
     * @param active Boolean indicating a pending camera result.
     * @return Unit. Callers: ObserveFacePresence.
     */
    fun checkingFace(active: Boolean) = mutableState.update {
        if (it.checkingFace == active) it else it.copy(checkingFace = active,
            commandVersion = android.os.SystemClock.elapsedRealtimeNanos())
    }

    /** Releases the window and its outstanding commands. No parameters.
     * @return Unit.
     * Callers: stop and FloatingBattleOverlayService.onDestroy.
     */
    internal fun clear() { mutableState.value = FloatingBattleOverlayState() }

    /** Requests automatic turns for the currently playable encounter. No parameters.
     * @return Unit.
     * Callers: BattleOverlayWindow button handlers and BattleNotificationReceiver.onReceive.
     */
    fun requestAutoBattleStart() = mutableState.update {
        if (it.enabled && !it.checkingFace && it.canStartAuto && it.battleActive && !it.verificationRequired)
            it.copy(pendingAutoStart = true, pendingAutoPause = false) else it
    }

    /** Cancels a queued start and asks the current battle to pause. No parameters.
     * @return Unit.
     * Callers: BattleOverlayWindow button handlers and BattleNotificationReceiver.onReceive.
     */
    fun requestAutoBattlePause() = mutableState.update { it.copy(pendingAutoStart = false, pendingAutoPause = true) }

    /** Signals the app to show the active battle or verification page. No parameters.
     * @return Unit.
     * Callers: FloatingBattleOverlayService.returnToBattle, MainActivity.onCreate and MainActivity.onNewIntent.
     */
    fun requestReturnToBattle() = mutableState.update { it.copy(pendingReturnToBattle = true) }

    /** Acknowledges a queued start. No parameters.
     * @return Boolean indicating whether the start was pending.
     * Callers: the app's battle session command collector.
     */
    fun consumePendingAutoStart(): Boolean = mutableState.getAndUpdate { it.copy(pendingAutoStart = false) }.pendingAutoStart

    /** Acknowledges a queued pause. No parameters.
     * @return Boolean indicating whether the pause was pending.
     * Callers: the app's battle session command collector.
     */
    fun consumePendingAutoPause(): Boolean = mutableState.getAndUpdate { it.copy(pendingAutoPause = false) }.pendingAutoPause

    /** Acknowledges a request to display the battle. No parameters.
     * @return Boolean indicating whether a return was pending.
     * Callers: the app's battle session command collector.
     */
    fun consumePendingReturnToBattle(): Boolean =
        mutableState.getAndUpdate { it.copy(pendingReturnToBattle = false) }.pendingReturnToBattle
}

/** Routes taps to their buttons and moves the entire window when a touch becomes a drag. */
private class BattleOverlayPanel(context: Context, private val moveBy: (Int, Int) -> Unit) : LinearLayout(context) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var lastX = 0
    private var lastY = 0
    private var dragging = false

    /** Tracks screen-space motion independently of the child that received the initial press.
     * @param event MotionEvent supplied by the window input dispatcher.
     * @return Boolean indicating the overlay owns the gesture through release.
     * Callers: Android ViewGroup input dispatch.
     */
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val x = event.rawX.roundToInt()
        val y = event.rawY.roundToInt()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = x
                lastY = y
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = x - lastX
                val dy = y - lastY
                if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                    dragging = true
                    val cancel = MotionEvent.obtain(event)
                    cancel.action = MotionEvent.ACTION_CANCEL
                    super.dispatchTouchEvent(cancel)
                    cancel.recycle()
                }
                if (dragging) {
                    moveBy(dx, dy)
                    lastX = x
                    lastY = y
                }
            }
        }
        if (!dragging) super.dispatchTouchEvent(event)
        return true
    }
}

/** Foreground service for a user-controlled, draggable battle window. */
internal class FloatingBattleOverlayService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val appVisibility = ProcessLifecycleOwner.get().lifecycle.currentStateFlow
    private val strings get() = ContextCompat.getContextForLanguage(this)
    // addView registers a window before the first layout dispatches View attachment.
    private var overlay: BattleOverlayWindow? = null
    private var lastPosition: Point? = null
    private val notifications by lazy { BattleNotifications(this, scope) }
    private val preferences by lazy { AppPreferences(this) }
    private var observing = false
    private val permissionListener = AppOpsManager.OnOpChangedListener { _, _ ->
        scope.launch {
            if (!Settings.canDrawOverlays(this@FloatingBattleOverlayService)) {
                FloatingBattleController.disable(this@FloatingBattleOverlayService)
            }
        }
    }

    /** Observes changes to this app's overlay permission while the controls are active. No parameters.
     * @return Unit.
     * Callers: Android service lifecycle.
     */
    override fun onCreate() {
        super.onCreate()
        notifications.registerChannels()
        getSystemService(AppOpsManager::class.java).startWatchingMode(
            AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, packageName, permissionListener)
    }

    /** Starts the battle controls and observes activity visibility, preferences and battle state.
     * @param intent Intent sent by the toolbar.
     * @param flags Android start flags.
     * @param startId Identifier for this start.
     * @return Int indicating that the service should stop if its process is killed.
     * Callers: Android service lifecycle.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (observing) return START_NOT_STICKY
        observing = true
        FloatingBattleController.markServiceStarted()
        render(FloatingBattleController.state.value, appVisibility.value, preferences.battleControls)
        scope.launch {
            combine(FloatingBattleController.state, appVisibility, preferences.observeBattleControls(), ::Triple)
                .collect { (state, visibility, controls) ->
                    render(state, visibility, controls)
                }
        }
        scope.launch { FloatingBattleController.colors.collect { overlay?.applyColors(it) } }
        return START_NOT_STICKY
    }

    /** Rebuilds density, font, locale and theme dependent controls in the new display frame.
     * @param newConfig Framework configuration after a display or resource change.
     * @return Unit.
     * Callers: Android service lifecycle.
     */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (!observing) return
        removeOverlay()
        render(FloatingBattleController.state.value, appVisibility.value, preferences.battleControls)
    }

    /** Updates the notification and renders live readouts and controls only while the panel is visible.
     * @param state Current battle state published by the rule runner.
     * @param visibility Lifecycle.State of the app's activities, independent of the foreground service.
     * @param controls User-selected notification and overlay preferences.
     * @return Unit.
     * Callers: onStartCommand and onConfigurationChanged.
     */
    private fun render(state: FloatingBattleOverlayState, visibility: Lifecycle.State, controls: BattleControls) {
        if ((!controls.overlay && !controls.notifications) || (state.finished && controls.notifications)) {
            removeOverlay()
            stopSelf()
            return
        }
        val background = !visibility.isAtLeast(Lifecycle.State.STARTED)
        val allowCamera = controls.backgroundFace && !state.finished &&
            (state.cameraReady || visibility == Lifecycle.State.RESUMED) &&
            checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
        notifications.show(state, controls.notifications, background, allowCamera)
        if (!controls.overlay || !state.enabled || !state.battleActive || !background) {
            removeOverlay()
            return
        }
        val window = overlay ?: attachOverlay()
        if (window == null) {
            FloatingBattleController.disable(this)
            return
        }
        window.render(state)
    }

    /** Registers the single background window, including permission checks during registration. No parameters.
     * @return BattleOverlayWindow? registered with Android, or null if permission is unavailable.
     * Callers: render.
     */
    private fun attachOverlay(): BattleOverlayWindow? {
        if (!Settings.canDrawOverlays(this)) return null
        return try {
            BattleOverlayWindow(this, lastPosition, ::returnToBattle).also { overlay = it }
        } catch (error: WindowManager.BadTokenException) {
            if (Settings.canDrawOverlays(this)) throw error
            Toast.makeText(strings, R.string.floating_battle_permission_needed, Toast.LENGTH_SHORT).show()
            null
        }
    }

    /** Removes the registered window even before its first layout, retaining only its position. No parameters.
     * @return Unit. Callers: render, onConfigurationChanged and onDestroy.
     */
    private fun removeOverlay() {
        val window = overlay ?: return
        overlay = null
        lastPosition = window.remove()
    }

    /** Disposes window state when the toolbar, OS or close button stops the service. No parameters.
     * @return Unit.
     * Callers: Android service lifecycle.
     */
    override fun onDestroy() {
        getSystemService(AppOpsManager::class.java).stopWatchingMode(permissionListener)
        scope.cancel()
        removeOverlay()
        FloatingBattleController.clear()
        super.onDestroy()
    }

    /** Handles Android binding requests.
     * @param intent Intent used by the framework for binding.
     * @return Null because controls communicate through the controller.
     * Callers: Android service lifecycle.
     */
    override fun onBind(intent: Intent?): IBinder? = null

    /** Builds an intent that brings the existing task's main activity forward. No parameters.
     * @return Intent targeting Obelisk.
     * Callers: returnToBattle.
     */
    private fun activityIntent(): Intent = Intent(this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)

    /** Returns to the current battle, including its manual verification screen. No parameters.
     * @return Unit.
     * Callers: BattleOverlayWindow open and riddle actions via attachOverlay.
     */
    private fun returnToBattle() {
        FloatingBattleController.requestReturnToBattle()
        startActivity(activityIntent())
    }
}

/** Owns one registered window and its gesture callbacks for a single background visit.
 * @param context Context of the battle service.
 * @param previousPosition Point? containing the last screen offsets in pixels.
 * @param returnToBattle Action that brings the battle activity forward.
 * Callers: FloatingBattleOverlayService.attachOverlay.
 */
private class BattleOverlayWindow(context: Context, previousPosition: Point?, returnToBattle: () -> Unit) {
    private val strings = ContextCompat.getContextForLanguage(context)
    private val panel: LinearLayout
    private val windowManager: WindowManager
    private val params: LayoutParams
    private val progress: TextView
    private val interval: TextView
    private val vitals: TextView
    private val actions: LinearLayout
    private val primary: Button
    private val pause: ImageButton

    init {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val displayContext = context.createDisplayContext(display)
        val ui = if (Build.VERSION.SDK_INT >= 30) {
            displayContext.createWindowContext(LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else displayContext
        windowManager = ui.getSystemService(WindowManager::class.java)
        val density = ui.resources.displayMetrics.density
        val size = (48 * density).roundToInt()
        val spacing = (4 * density).roundToInt()
        val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        val width = (256 * density).roundToInt().coerceAtMost(ui.resources.displayMetrics.widthPixels)
        params = LayoutParams(width, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = previousPosition?.x ?: size / 4
            y = previousPosition?.y ?: ui.resources.displayMetrics.heightPixels / 3
        }
        panel = BattleOverlayPanel(ui) { dx, dy -> moveTo(params.x + dx, params.y + dy) }.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(spacing * 2, spacing * 3, spacing * 2, spacing * 2)
        }
        val header = LinearLayout(ui).apply {
            setPadding(spacing * 2, 0, spacing * 2, 0)
            gravity = Gravity.CENTER_VERTICAL
        }
        progress = TextView(ui).apply {
            textSize = 14f
            typeface = medium
            fontFeatureSettings = "tnum"
            setPadding(0, 0, spacing, 0)
        }
        interval = TextView(ui).apply {
            textSize = 14f
            typeface = medium
            fontFeatureSettings = "tnum"
            gravity = Gravity.END
        }
        header.addView(progress, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        header.addView(interval, LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
        panel.addView(header, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        vitals = TextView(ui).apply {
            textSize = 13f
            fontFeatureSettings = "tnum"
            setPadding(spacing * 2, spacing, spacing * 2, 0)
        }
        panel.addView(vitals, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        actions = LinearLayout(ui).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, spacing * 2, 0, 0)
        }
        panel.addView(actions, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)

        /** Inserts a square, accessible action into the panel.
         * @param icon Android drawable resource.
         * @param label String resource naming the action.
         * @param click Action invoked by a click.
         * @return ImageButton used for visibility updates.
         * Callers: BattleOverlayWindow initializer.
         */
        fun iconButton(icon: Int, label: Int, click: () -> Unit): ImageButton {
            val button = ImageButton(ui).apply {
                setImageResource(icon)
                contentDescription = strings.getString(label)
                tooltipText = contentDescription
                setOnClickListener { click() }
            }
            actions.addView(button, size, size)
            return button
        }
        iconButton(R.drawable.ic_overlay_return, R.string.floating_battle_open, returnToBattle)
        primary = Button(ui).apply {
            isAllCaps = false
            stateListAnimator = null
            typeface = medium
            textSize = 14f
            minWidth = size
            minHeight = size
            setPadding(spacing, 0, spacing, 0)
            setOnClickListener {
                val state = FloatingBattleController.state.value
                when {
                    state.verificationRequired -> returnToBattle()
                    state.canPause -> FloatingBattleController.requestAutoBattlePause()
                    state.battleActive && state.canStartAuto -> FloatingBattleController.requestAutoBattleStart()
                }
            }
        }
        actions.addView(primary, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        pause = iconButton(R.drawable.ic_overlay_pause, R.string.floating_battle_pause_auto,
            FloatingBattleController::requestAutoBattlePause)
        pause.visibility = View.GONE
        iconButton(R.drawable.ic_overlay_close, R.string.floating_battle_close) {
            FloatingBattleController.disable(context)
        }
        applyColors(FloatingBattleController.colors.value)

        panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> moveTo(params.x, params.y) }
        windowManager.addView(panel, params)
    }

    /** Unregisters this panel from its own window manager. No parameters.
     * @return Point containing the final offsets in pixels. Callers: FloatingBattleOverlayService.removeOverlay.
     */
    fun remove(): Point {
        windowManager.removeViewImmediate(panel)
        return Point(params.x, params.y)
    }

    /** Updates progress, vitals and available actions for the current turn.
     * @param state FloatingBattleOverlayState published by the battle session.
     * @return Unit. Callers: FloatingBattleOverlayService.render.
     */
    fun render(state: FloatingBattleOverlayState) {
        val heading = when {
            state.verificationRequired -> strings.getString(R.string.battle_notification_riddle)
            state.checkingFace -> strings.getString(R.string.face_presence_waiting)
            state.finished -> strings.getString(R.string.game_ui_battle_complete)
            else -> state.round?.progressText(strings) ?: strings.getString(R.string.battle_notification_active)
        }
        if (progress.text != heading) progress.text = heading
        interval.visibility = if (state.verificationRequired) View.GONE else View.VISIBLE
        val timing = strings.getString(R.string.battle_turn_interval, state.turnIntervalMs?.toString() ?: "—")
        if (interval.text != timing) interval.text = timing
        vitals.visibility = if (state.resources.isEmpty()) View.GONE else View.VISIBLE
        if (vitals.text != state.resources) vitals.text = state.resources
        val label = when {
            state.verificationRequired -> R.string.floating_battle_verify
            state.canPause -> R.string.floating_battle_pause
            else -> R.string.floating_battle_start
        }
        val action = strings.getString(label)
        if (primary.text != action) primary.text = action
        primary.isEnabled = state.verificationRequired || state.canPause ||
            (state.battleActive && state.canStartAuto)
        primary.alpha = if (primary.isEnabled) 1f else 0.55f
        pause.visibility = if (state.verificationRequired && state.autoBattleRunning) View.VISIBLE else View.GONE
    }

    /** Applies the app's current Material palette to the window and each control.
     * @param colors ColorScheme used by the current Obelisk activity.
     * @return Unit.
     * Callers: BattleOverlayWindow initializer and FloatingBattleOverlayService.onStartCommand.
     */
    fun applyColors(colors: ColorScheme) {
        val density = panel.resources.displayMetrics.density
        val radius = 24 * density
        panel.background = GradientDrawable().apply {
            setColor(colors.surfaceContainerHigh.toArgb())
            cornerRadius = radius
        }
        panel.elevation = 6 * density
        progress.setTextColor(colors.onSurface.toArgb())
        interval.setTextColor(colors.primary.toArgb())
        vitals.setTextColor(colors.onSurfaceVariant.toArgb())
        val iconRipple = ColorStateList.valueOf(colors.onSurfaceVariant.copy(alpha = 0.12f).toArgb())
        for (index in 0 until actions.childCount) {
            val child = actions.getChildAt(index)
            if (child is ImageButton) {
                child.imageTintList = ColorStateList.valueOf(colors.onSurfaceVariant.toArgb())
                child.background = RippleDrawable(iconRipple, null, null)
            }
        }
        primary.backgroundTintList = null
        primary.background = RippleDrawable(
            ColorStateList.valueOf(colors.onPrimaryContainer.copy(alpha = 0.12f).toArgb()),
            GradientDrawable().apply {
                setColor(colors.primaryContainer.toArgb())
                cornerRadius = radius
            }, null)
        primary.setTextColor(colors.onPrimaryContainer.toArgb())
    }

    /** Positions the panel inside its usable display frame after a drag or size change.
     * @param x Requested horizontal offset in pixels.
     * @param y Requested vertical offset in pixels.
     * @return Unit.
     * Callers: BattleOverlayWindow drag and layout callbacks.
     */
    private fun moveTo(x: Int, y: Int) {
        if (!panel.isAttachedToWindow) return
        val frame = if (Build.VERSION.SDK_INT >= 30) {
            val metrics = windowManager.maximumWindowMetrics
            val safe = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val bounds = metrics.bounds
            Rect(bounds.left + safe.left, bounds.top + safe.top, bounds.right - safe.right, bounds.bottom - safe.bottom)
        } else {
            @Suppress("DEPRECATION")
            Rect().also { windowManager.defaultDisplay.getRectSize(it) }
        }
        val left = x.coerceIn(0, (frame.width() - panel.width).coerceAtLeast(0))
        val top = y.coerceIn(0, (frame.height() - panel.height).coerceAtLeast(0))
        if (params.x == left && params.y == top) return
        params.x = left
        params.y = top
        windowManager.updateViewLayout(panel, params)
    }

}
