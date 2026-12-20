package com.mitahv.mobile

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.activity.compose.setContent
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.data.HvAuthCookies
import com.mitahv.mobile.data.BattleProgramLibrary
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.data.PersistentCookieJar
import com.mitahv.mobile.model.AppThemeMode
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class FloatingBattleOverlayTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val context = instrument.targetContext
    private val automation = instrument.uiAutomation

    /** Checks window ownership across repeated fullscreen returns, including drag after re-entry.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test @SdkSuppress(minSdkVersion = 29)
    fun fullscreenReturnRemovesEveryWindowAndRestoresOneDraggablePanel() {
        withBattleSession(beforeBattle = false, overlayMode = "allow", theme = AppThemeMode.Light) { scenario, fixture, prefs ->
            val open = context.getString(R.string.floating_battle_open)
            val close = context.getString(R.string.floating_battle_close)
            await("Battle ready") { FloatingBattleController.state.value.canStartAuto }
            prefs.battleOverlayEnabled = true
            await("Overlay service ready") { FloatingBattleController.state.value.enabled }
            assertEquals(0, overlayPositions().size)
            var lastPosition: Point? = null
            repeat(2) {
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                await("Floating panel visible") { scenario.state == Lifecycle.State.CREATED && node(open) != null }
                val positions = overlayPositions()
                assertEquals(1, positions.size)
                lastPosition?.let { assertEquals(it, positions.single()) }
                val before = Rect().also { requireNotNull(node(open)).getBoundsInScreen(it) }
                val dy = before.height()
                shell("input swipe ${before.centerX()} ${before.centerY()} ${before.centerX()} ${before.centerY() + dy} 350")
                await("Dragging the fullscreen button moves the panel without opening the app") {
                    val after = Rect()
                    node(open)?.getBoundsInScreen(after)
                    after.centerY() >= before.centerY() + dy / 2
                }
                lastPosition = overlayPositions().single()
                tap(open)
                await("Fullscreen battle has no overlay") {
                    scenario.state == Lifecycle.State.RESUMED && node(close) == null &&
                        automation.rootInActiveWindow?.packageName == context.packageName
                }
                assertEquals(0, overlayPositions().size)
                assertTrue(prefs.battleOverlayEnabled && FloatingBattleController.state.value.enabled)
            }
            assertEquals(0, fixture.attacks.get())
        }
    }

    /** Reads registered overlay offsets directly, independent of accessibility animation bounds.
     * No parameters. @return List<Point> with one entry per window, including hidden or undrawn panels.
     * Callers: fullscreenReturnRemovesEveryWindowAndRestoresOneDraggablePanel.
     */
    @androidx.annotation.RequiresApi(29)
    private fun overlayPositions(): List<Point> {
        lateinit var positions: List<Point>
        instrument.runOnMainSync {
            positions = WindowInspector.getGlobalWindowViews().mapNotNull { view ->
                val params = view.layoutParams as? WindowManager.LayoutParams
                if (params?.type == WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY) Point(params.x, params.y) else null
            }
        }
        return positions
    }

    /** Shows the same confirmed turn interval in the game and in the movable controls.
     * @return Unit. Also checks compact round and resource readouts.
     * Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun overlayAndBattleHudShowConfirmedIntervalAndVitals() {
        withBattleSession(beforeBattle = false, overlayMode = "allow", theme = AppThemeMode.Light) { scenario, fixture, _ ->
            fixture.intervalProbe = true
            tap(context.getString(R.string.battle_overlay_enable))
            await("Overlay enabled for the current battle") { FloatingBattleController.state.value.canStartAuto }
            assertTrue(node(context.getString(R.string.battle_turn_interval, "—")) != null)
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val start = context.getString(R.string.floating_battle_start)
            await("Battle readouts are visible on the overlay") { node(start)?.isEnabled == true }
            tap(start)
            await("Two confirmed turns produce an interval") {
                fixture.attacks.get() >= 2 && FloatingBattleController.state.value.turnIntervalMs != null
            }
            val state = FloatingBattleController.state.value
            val intervalLabel = context.getString(R.string.battle_turn_interval, state.turnIntervalMs.toString())
            await("The overlay shows the shared interval") { node(intervalLabel) != null }
            await("The overlay shows round progress") {
                node(context.getString(R.string.battle_notification_round_total, 1, 2)) != null
            }
            await("The overlay shows measured player resources") {
                state.resources.contains("HP 100%") && node(state.resources) != null
            }
            tap(context.getString(R.string.floating_battle_open))
            await("The battle HUD shows the same interval") {
                scenario.state == Lifecycle.State.RESUMED && node(intervalLabel) != null
            }
        }
    }

    /**
     * Operates the system overlay above the launcher and returns to a manual verification form.
     * No parameters. Returns Unit after checking requests made by the real application.
     * Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun controlsOperateAboveAnotherAppAndReturnToTheManualRiddle() = exerciseOverlay(pauseAtRiddle = false)

    /** Checks that pausing from the verification prompt also cancels pending automatic turns.
     * No parameters. Returns Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun pausingAtVerificationKeepsTheNextTurnManual() = exerciseOverlay(pauseAtRiddle = true)

    /** Pauses automation while an attack is pending and checks the next confirmed turn.
     * No parameters. @return Unit after a single manual follow-up. Callers: AndroidJUnit4.
     */
    @Test fun pauseDuringAttackLeavesTheConfirmedTurnManual() {
        withBattleSession(beforeBattle = false, overlayMode = "ignore", theme = AppThemeMode.System) { _, fixture, _ ->
            tap(context.getString(R.string.block_auto_run))
            await("One attack pending") { fixture.attacks.get() == 1 }
            tap(context.getString(R.string.block_pause))
            await("Paused while awaiting the reply") { !FloatingBattleController.state.value.autoBattleRunning }
            fixture.firstReply.countDown()
            await("Next turn ready for manual input") { FloatingBattleController.state.value.canStartAuto }
            assertEquals(1, fixture.attacks.get())
            tap("Fixture foe")
            await("Manual attack advances the round") { fixture.nextRound.get() == 1 }
            assertEquals(2, fixture.attacks.get())
        }
    }

    /** Opens app settings from the active combat controls and returns to the same idle battle.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun bottomSettingsReturnsToBattle() {
        withBattleSession(beforeBattle = false, overlayMode = "ignore", theme = AppThemeMode.System) { _, fixture, _ ->
            val refresh = context.getString(R.string.stats_menu)
            val settings = context.getString(R.string.app_settings)
            await("Battle commands") { node(refresh) != null && node(settings)?.isEnabled == true }
            tap(settings)
            await("App settings account section") { node(context.getString(R.string.app_account)) != null }
            instrument.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await("Returned to battle") { node(refresh) != null && node(settings)?.isEnabled == true }
            assertEquals(0, fixture.attacks.get())
        }
    }

    /** Operates a two-round battle from the system shade with the overlay permission denied.
     * No parameters. Returns Unit after checking stale actions, manual verification and notification removal.
     * Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun notificationControlsOperateWithoutAnOverlay() {
        if (Build.VERSION.SDK_INT >= 33) automation.grantRuntimePermission(
            context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
        withBattleSession(beforeBattle = true, overlayMode = "ignore", theme = AppThemeMode.System) { scenario, fixture, prefs ->
            val manager = context.getSystemService(NotificationManager::class.java)
            tap(context.getString(R.string.app_settings))
            val notice = context.getString(R.string.battle_notification_setting)
            revealSetting(notice)
            tap(notice)
            await("Notification setting saved") { prefs.battleNotificationsEnabled }
            assertTrue(!prefs.battleOverlayEnabled && !Settings.canDrawOverlays(context))
            instrument.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            fixture.beforeBattle = false
            tap(context.getString(R.string.stats_menu))
            tap(context.getString(R.string.app_refresh_page))
            val start = context.getString(R.string.battle_notification_start)
            val pause = context.getString(R.string.floating_battle_pause)
            val solve = context.getString(R.string.battle_notification_solve)
            val first = notificationWith(start, "floating_battle", 1)
            assertEquals(1, first.extras.getInt(Notification.EXTRA_PROGRESS))
            assertEquals(2, first.extras.getInt(Notification.EXTRA_PROGRESS_MAX))
            val obsolete = first.actions.single().actionIntent
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            await("Launcher visible") { scenario.state == Lifecycle.State.CREATED }
            tapNotificationAction(start)
            await("First attack from shade") { fixture.attacks.get() == 1 }
            notificationWith(pause, "floating_battle").actions.single().actionIntent.send()
            await("Pause before the turn reply") { !FloatingBattleController.state.value.autoBattleRunning }
            fixture.firstReply.countDown()
            notificationWith(start, "floating_battle", 1).actions.single().actionIntent.send()
            val next = notificationWith(start, "floating_battle", 2)
            assertEquals(2, fixture.attacks.get())
            obsolete.send()
            instrument.waitForIdleSync()
            assertEquals(2, fixture.attacks.get())
            next.actions.single().actionIntent.send()
            val riddle = notificationWith(solve, "battle_verification")
            assertEquals(3, fixture.attacks.get())
            assertEquals(0, fixture.answers.get())
            assertTrue(riddle.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
            riddle.actions.single { it.title == pause }.actionIntent.send()
            await("Paused at verification") {
                manager.activeNotifications.singleOrNull()?.notification?.actions?.singleOrNull()?.title == solve
            }
            val alertTime = manager.activeNotifications.single().postTime
            tapNotificationAction(solve)
            await("Shade returned to the existing battle") { scenario.state == Lifecycle.State.RESUMED }
            context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            await("Same challenge in background") {
                !androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
            assertEquals(alertTime, manager.activeNotifications.single().postTime)
            context.startActivity(requireNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName)))
            await("Manual answer form in foreground") {
                scenario.state == Lifecycle.State.RESUMED && automation.rootInActiveWindow?.packageName == context.packageName
            }
            submitAnswer()
            notificationWith(start, "floating_battle", 2).actions.single().actionIntent.send()
            await("Final result removed foreground notification") {
                fixture.attacks.get() == 4 && !FloatingBattleController.state.value.enabled && manager.activeNotifications.isEmpty()
            }
            assertEquals(1, fixture.answers.get())
        }
    }

    /** Waits for a single system-posted battle notification exposing the requested action.
     * @param action Localized action title.
     * @param channel Expected Android notification channel ID.
     * @param round Expected wave number when supplied.
     * @return Notification posted by the battle service. Callers: notificationControlsOperateWithoutAnOverlay.
     */
    private fun notificationWith(action: String, channel: String, round: Int? = null): Notification {
        val manager = context.getSystemService(NotificationManager::class.java)
        var posted: Notification? = null
        await("Single $channel notification with $action in round $round") {
            posted = manager.activeNotifications.singleOrNull()?.notification
            val note = posted ?: return@await false
            note.channelId == channel && note.actions?.any { it.title == action } == true &&
                (round == null || listOf(Notification.EXTRA_SUB_TEXT, Notification.EXTRA_TEXT).count { key ->
                    note.extras.getCharSequence(key)?.toString() == context.getString(R.string.battle_notification_round_total, round, 2)
                } == 1)
        }
        return requireNotNull(posted)
    }

    /** Opens Android's notification shade, expands the battle card and presses its action.
     * @param label Localized text displayed on the action button.
     * @return Unit after sending a real system UI click. Callers: notificationControlsOperateWithoutAnOverlay.
     */
    private fun tapNotificationAction(label: String) {
        val title = context.getSystemService(NotificationManager::class.java).activeNotifications.single { it.notification.actions?.any { action -> action.title == label } == true }.notification.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        shell("cmd statusbar expand-notifications")
        var expanded = false
        await("System notification action $label") {
            if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val root = automation.rootInActiveWindow ?: return@await false
            if (root.packageName != "com.android.systemui") return@await false
            val button = descendants(root).firstOrNull {
                it.isVisibleToUser && it.text?.toString().equals(label, ignoreCase = true)
            }
            if (button != null) return@await button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (!expanded) {
                val header = descendants(root).firstOrNull { it.text == title && it.isVisibleToUser }
                val expand = generateSequence(header) { it.parent }.mapNotNull { ancestor ->
                    descendants(ancestor).firstOrNull { it.isVisibleToUser && it.viewIdResourceName == "android:id/expand_button" }
                }.firstOrNull()
                if (expand != null) {
                    expanded = expand.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
            }
            false
        }
        shell("cmd statusbar collapse")
    }

    /** Exercises a real overlay against an isolated account and a synthetic two-round encounter.
     * @param pauseAtRiddle Boolean indicating whether to cancel automation before returning to the form.
     * @return Unit after checking service, lifecycle, and request state.
     * Callers: controlsOperateAboveAnotherAppAndReturnToTheManualRiddle and pausingAtVerificationKeepsTheNextTurnManual.
     */
    private fun exerciseOverlay(pauseAtRiddle: Boolean) {
        withBattleSession(beforeBattle = !pauseAtRiddle, overlayMode = if (pauseAtRiddle) "ignore" else "allow",
            theme = if (pauseAtRiddle) AppThemeMode.Dark else AppThemeMode.Light) { scenario, fixture, prefs ->
            exerciseOverlayControls(scenario, fixture, prefs, pauseAtRiddle)
        }
    }

    /** Launches the app with an isolated account, a two-round encounter and a selected rule profile.
     * @param beforeBattle Boolean selecting whether the account initially opens outside battle.
     * @param overlayMode Android app-op mode for the test window.
     * @param theme Color scheme to exercise.
     * @param exercise Operations on the live activity, server and settings.
     * @return Unit after restoring preferences and the overlay permission.
     * Callers: exerciseOverlay, fullscreenReturnRemovesEveryWindowAndRestoresOneDraggablePanel,
     * notificationControlsOperateWithoutAnOverlay, bottomSettingsReturnsToBattle,
     * pauseDuringAttackLeavesTheConfirmedTurnManual.
     */
    private fun withBattleSession(beforeBattle: Boolean, overlayMode: String, theme: AppThemeMode,
        exercise: (ActivityScenario<MainActivity>, BattleServer, AppPreferences) -> Unit) {
        val fixture = BattleServer().also { it.beforeBattle = beforeBattle }
        val prefs = AppPreferences(context)
        val previousAutoNext = prefs.autoNextRound
        val previousOverlay = prefs.battleOverlayEnabled
        val previousNotifications = prefs.battleNotificationsEnabled
        val previousTheme = prefs.appearance
        val packageName = context.packageName
        val operation = "SYSTEM_ALERT_WINDOW"
        val currentMode = shell("appops get $packageName $operation")
        val previousMode = Regex("""SYSTEM_ALERT_WINDOW:\s*(\w+)""").find(currentMode)?.groupValues?.get(1) ?: "default"
        val flags = automation.serviceInfo.flags
        val isolated = object : ContextWrapper(context) {
            /** Keeps cookie lookups scoped to this fixture. No parameters.
             * @return Context wrapping the test's preference file. Callers: PersistentCookieJar.
             */
            override fun getApplicationContext(): Context = this

            /** Creates the preference file for the synthetic account.
             * @param name String requested by the cookie store.
             * @param mode Int containing the store's requested access mode.
             * @return SharedPreferences confined to this test. Callers: PersistentCookieJar.
             */
            override fun getSharedPreferences(name: String, mode: Int) =
                context.getSharedPreferences("floating-battle-test-$name", mode)
        }
        val jar = PersistentCookieJar(isolated)
        val member = SystemClock.elapsedRealtimeNanos().toString()
        jar.replaceHvSession(requireNotNull(HvAuthCookies.fromHeader("ipb_member_id=$member; ipb_pass_hash=test")), emptyList())
        check(jar.saveDisplayName(member, "Forum Fixture"))
        BattleProgramLibrary(context.getSharedPreferences(member, 0))[member, HvWorld.Persistent].let { library ->
            val profile = potionAndAttackFixture("Fixture")
            library.save(profile)
            library.applyManually(profile.id)
            try {
                shell("appops set $packageName $operation $overlayMode")
                automation.serviceInfo = automation.serviceInfo.apply {
                    this.flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
                        AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                }
                prefs.autoNextRound = true
                prefs.battleOverlayEnabled = false
                prefs.battleNotificationsEnabled = false
                prefs.appearance = previousTheme.copy(mode = theme)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        activity.setContent { ObeliskApp(jar, activity.window, fixture.client, programs = { _, _ -> library.shared }) }
                    }
                    exercise(scenario, fixture, prefs)
                }
            } finally {
                fixture.firstReply.countDown()
                fixture.thirdReply.countDown()
                FloatingBattleController.stop(context)
                automation.serviceInfo = automation.serviceInfo.apply { this.flags = flags }
                prefs.autoNextRound = previousAutoNext
                prefs.battleOverlayEnabled = previousOverlay
                prefs.battleNotificationsEnabled = previousNotifications
                prefs.appearance = previousTheme
                shell("appops set $packageName $operation $previousMode")
                context.deleteSharedPreferences(member)
                jar.logout()
            }
        }
    }

    /** Exercises the overlay's input, permission flow, theme, round changes and verification.
     * @param scenario Active Android test activity.
     * @param fixture Server tracking battle requests.
     * @param prefs Current app preferences.
     * @param pauseAtRiddle Whether to pause the running strategy before solving.
     * @return Unit after the floating controls are closed. Callers: exerciseOverlay.
     */
    private fun exerciseOverlayControls(scenario: ActivityScenario<MainActivity>, fixture: BattleServer,
        prefs: AppPreferences, pauseAtRiddle: Boolean) {
        val packageName = context.packageName
        val enable = context.getString(R.string.battle_overlay_enable)
        if (!pauseAtRiddle) {
            tap(context.getString(R.string.app_settings))
            val switch = context.getString(R.string.battle_overlay_setting)
            revealSetting(switch)
            tap(switch)
            await("Pre-battle setting saved") { prefs.battleOverlayEnabled }
            assertTrue(!FloatingBattleController.state.value.enabled)
            tap(switch)
            await("Pre-battle setting disabled") { !prefs.battleOverlayEnabled }
            tap(switch)
            await("Pre-battle setting restored") { prefs.battleOverlayEnabled }
            instrument.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            fixture.beforeBattle = false
            tap(context.getString(R.string.stats_menu))
            tap(context.getString(R.string.app_refresh_page))
        }
        if (pauseAtRiddle) {
            tap(enable)
            val settingsPackage = shell("cmd package resolve-activity --brief -a " +
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION).lineSequence().last { '/' in it }.substringBefore('/').trim()
            await("System overlay permission page") {
                automation.rootInActiveWindow?.packageName == settingsPackage
            }
            instrument.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            await("Declined permission leaves the toolbar available") {
                scenario.state == Lifecycle.State.RESUMED && node(enable)?.isEnabled == true
            }
            assertTrue(!FloatingBattleController.state.value.enabled)
            await("Reopen permissions from the focused battle toolbar") {
                if (automation.rootInActiveWindow?.packageName != packageName) return@await false
                generateSequence(node(enable)) { it.parent }
                    .firstOrNull { it.isEnabled && it.isClickable }
                    ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            await("System overlay permission page reopened") {
                automation.rootInActiveWindow?.packageName == settingsPackage
            }
            shell("appops set $packageName SYSTEM_ALERT_WINDOW allow")
            instrument.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        }
        val start = context.getString(R.string.floating_battle_start)
        val pause = context.getString(R.string.floating_battle_pause)
        val solve = context.getString(R.string.floating_battle_verify)
        val close = context.getString(R.string.floating_battle_close)
        await("Overlay armed while the game is visible") {
            FloatingBattleController.state.value.let { it.enabled && it.canStartAuto }
        }
        assertTrue("Battle screen has no floating window", node(close) == null)
        context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("Floating controls appear over the launcher") {
            scenario.state == Lifecycle.State.CREATED && node(start)?.isEnabled == true
        }
        val startBounds = Rect().also { requireNotNull(node(start)).getBoundsInScreen(it) }
        val appearance = FloatingBattleController.colors.value
        await("Overlay button uses the activity's primary container") {
            val bitmap = automation.takeScreenshot() ?: return@await false
            val color = bitmap.getPixel(startBounds.centerX(), startBounds.top + startBounds.height() / 5)
            bitmap.recycle()
            color == appearance.primaryContainer.toArgb()
        }
        val dy = startBounds.height()
        shell("input swipe ${startBounds.centerX()} ${startBounds.centerY()} " +
            "${startBounds.centerX()} ${startBounds.centerY() + dy} 350")
        await("Dragging the start button moves the idle overlay") {
            val moved = Rect()
            node(start)?.getBoundsInScreen(moved)
            !moved.isEmpty && moved.centerY() >= startBounds.centerY() + dy / 2
        }
        assertEquals(0, fixture.attacks.get())
        tap(start)
        await("First background attack") { fixture.attacks.get() == 1 }
        tap(pause)
        await("Pending attack paused") { !FloatingBattleController.state.value.autoBattleRunning }
        fixture.firstReply.countDown()
        await("Pause survives the turn reply") { node(start)?.isEnabled == true }
        assertEquals(1, fixture.attacks.get())
        tap(start)
        await("Next round waits for manual start") {
            fixture.nextRound.get() == 1 && node(start)?.isEnabled == true &&
                !FloatingBattleController.state.value.autoBattleRunning
        }
        assertEquals(2, fixture.attacks.get())
        tap(start)
        await("Second round reached verification in background") { node(solve)?.isEnabled == true }
        assertEquals(Lifecycle.State.CREATED, scenario.state)
        assertEquals(3, fixture.attacks.get())
        assertEquals(1, fixture.nextRound.get())
        assertEquals(0, fixture.answers.get())
        if (pauseAtRiddle) {
            tap(context.getString(R.string.floating_battle_pause_auto))
            await("Paused at verification") { !FloatingBattleController.state.value.autoBattleRunning }
        }
        tap(solve)
        await("Returning to the riddle hides the floating window") {
            scenario.state == Lifecycle.State.RESUMED && node(close) == null &&
                automation.rootInActiveWindow?.packageName == packageName
        }
        submitAnswer()
        await("Answer accepted in the foreground") { fixture.answers.get() == 1 }
        context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        await("Leaving the game a second time restores the window") {
            scenario.state == Lifecycle.State.CREATED && node(close)?.isEnabled == true
        }
        if (pauseAtRiddle) {
            await("Next turn ready for an explicit start") { node(start)?.isEnabled == true }
            assertEquals(3, fixture.attacks.get())
            tap(start)
        }
        await("Automatic attack after answering") { fixture.attacks.get() == 4 }
        assertEquals(1, fixture.answers.get())
        tap(close)
        await("Overlay removed") { node(close) == null && !FloatingBattleController.state.value.enabled }
        assertTrue(!prefs.battleOverlayEnabled)
    }

    /** 在小屏设备上向下滚动至应用设置项。
     * @param label 开关的本地化名称。
     * @return Unit，超时未找到则测试失败。Callers: notificationControlsOperateWithoutAnOverlay、exerciseOverlayControls。
     */
    private fun revealSetting(label: String) {
        await("Settings row: $label") {
            if (node(label) != null) return@await true
            val root = automation.rootInActiveWindow ?: return@await false
            val bounds = Rect().also(root::getBoundsInScreen)
            shell("input swipe ${bounds.centerX()} ${bounds.top + bounds.height() * 3 / 4} " +
                "${bounds.centerX()} ${bounds.top + bounds.height() / 3} 350")
            false
        }
    }

    /** Submits the synthetic verification form through the activity. No parameters.
     * @return Unit after pressing Submit. Callers: exerciseOverlayControls and notificationControlsOperateWithoutAnOverlay.
     */
    private fun submitAnswer() {
        val scrollPane = requireNotNull(automation.rootInActiveWindow)
        if (node("Rarity") == null) {
            val bounds = Rect().also(scrollPane::getBoundsInScreen)
            shell("input swipe ${bounds.centerX()} ${bounds.top + bounds.height() * 3 / 4} " +
                "${bounds.centerX()} ${bounds.top + bounds.height() / 4} 350")
        }
        await("Selecting the fixture choice") {
            val choice = node("Rarity") ?: return@await false
            generateSequence(choice) { it.parent }.firstOrNull { it.isCheckable && it.isEnabled }
                ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
        val submit = context.getString(R.string.game_ui_submit_answer)
        await("Submitting the selected fixture choice") {
            generateSequence(node(submit)) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
                ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }

    /** Waits for observable Android or fixture state without resuming the application.
     * @param description String naming the expected state for failures.
     * @param condition Predicate checked on the instrumentation thread.
     * @return Unit after the predicate succeeds. Callers: tap, exerciseOverlayControls, submitAnswer,
     * pauseDuringAttackLeavesTheConfirmedTurnManual, bottomSettingsReturnsToBattle, notificationWith,
     * tapNotificationAction, fullscreenReturnRemovesEveryWindowAndRestoresOneDraggablePanel and notificationControlsOperateWithoutAnOverlay.
     */
    private fun await(description: String, condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 12_000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            SystemClock.sleep(50)
        }
        throw AssertionError("$description; state=${FloatingBattleController.state.value}")
    }

    /** Looks for a visible control in all windows, including the nonfocusable overlay.
     * @param label String matching the exact visible text or content description.
     * @return Matching AccessibilityNodeInfo or null. Callers: tap, exerciseOverlayControls, fullscreenReturnRemovesEveryWindowAndRestoresOneDraggablePanel,
     * submitAnswer and bottomSettingsReturnsToBattle.
     */
    private fun node(label: String): AccessibilityNodeInfo? {
        if (Build.VERSION.SDK_INT >= 34) automation.clearCache()
        return automation.windows.mapNotNull { it.root }.filter { it.packageName == context.packageName }
            .asSequence().flatMap(::descendants).firstOrNull { it.isVisibleToUser &&
                (it.text?.toString() == label || it.contentDescription?.toString() == label) }
    }

    /** Traverses one accessibility subtree, including its root.
     * @param root Android window or card node to inspect.
     * @return Sequence of nodes in breadth-first order. Callers: node and tapNotificationAction.
     */
    private fun descendants(root: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        val nodes = ArrayDeque(listOf(root))
        while (nodes.isNotEmpty()) {
            val candidate = nodes.removeFirst()
            yield(candidate)
            for (index in 0 until candidate.childCount) candidate.getChild(index)?.let(nodes::addLast)
        }
    }

    /** Sends a real touch to the on-screen center of a visible control.
     * @param label Exact accessible String label.
     * @return Unit after Android injects the tap. Callers: exerciseOverlayControls, fullscreenReturnRemovesEveryWindowAndRestoresOneDraggablePanel,
     * notificationControlsOperateWithoutAnOverlay,
     * bottomSettingsReturnsToBattle and pauseDuringAttackLeavesTheConfirmedTurnManual.
     */
    private fun tap(label: String) {
        val bounds = Rect()
        await("Enabled control $label") {
            val button = node(label) ?: return@await false
            button.getBoundsInScreen(bounds)
            button.isEnabled && !bounds.isEmpty
        }
        shell("input tap ${bounds.centerX()} ${bounds.centerY()}")
    }

    /** Runs a test-device shell command and drains the result before continuing.
     * @param command String containing an instrumentation command.
     * @return String containing its output. Callers: tap, tapNotificationAction, withBattleSession,
     * exerciseOverlayControls, fullscreenReturnRemovesEveryWindowAndRestoresOneDraggablePanel and submitAnswer.
     */
    private fun shell(command: String): String = ParcelFileDescriptor.AutoCloseInputStream(
        automation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private class BattleServer {
        @Volatile var beforeBattle = false
        val attacks = AtomicInteger()
        val answers = AtomicInteger()
        val nextRound = AtomicInteger()
        val firstReply = CountDownLatch(1)
        val thirdReply = CountDownLatch(1)
        @Volatile var intervalProbe = false
        private val vitals = """<div id="pane_vitals"><div id="dvbh"><img style="width:414px"></div>
            <div id="dvbm"><img style="width:207px"></div><div id="dvbs"><img style="width:100px"></div>
            <div id="dvrhd">12000</div><div id="dvrm">5000</div><div id="dvrs">1000</div></div>"""
        private val monster = """<div id="mkey_7" onclick="battle.commit_target(7)"><div class="btm3">Fixture foe</div>
            <div class="chbd"><img alt="health" style="width:120px"></div></div>"""
        private val riddle = """<div id="riddlemaster"><div id="riddleimage"><img src="fixture_files/image.png"></div>
            <form id="riddleform" method="post" action=""><div id="riddler1">
            <label><input type="checkbox" name="riddleanswer[]" value="ra">Rarity</label></div>
            <input type="submit" id="riddlesubmit" name="riddlesubmit" value="Submit fixture answer"></form></div>
            <script>function check_submit_button(){return selected_count > 0 && selected_count < 2}</script>"""
        val client: OkHttpClient = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = Buffer().also { request.body?.writeTo(it) }.readUtf8()
            val reply = when {
                beforeBattle -> """<div id="mainpane"><table id="attr_table"></table></div>"""
                request.url.encodedPath == "/json" -> {
                    assertEquals("attack", JSONObject(body).getString("mode"))
                    assertEquals(7, JSONObject(body).getInt("target"))
                    when (val attack = attacks.incrementAndGet()) {
                        1 -> {
                            if (!intervalProbe) assertTrue("Fixture reply released", firstReply.await(30, TimeUnit.SECONDS))
                            JSONObject().put("pane_monster", monster).also {
                                if (intervalProbe) it.put("pane_vitals", vitals)
                            }.toString()
                        }
                        2 -> if (intervalProbe) JSONObject().put("pane_monster", monster).put("pane_vitals", vitals).toString()
                            else JSONObject().put("pane_completion", """<div id="btcp" onclick="battle.battle_continue()">Next</div>""").toString()
                        3 -> if (intervalProbe) {
                            assertTrue("Third fixture reply released", thirdReply.await(30, TimeUnit.SECONDS))
                            JSONObject().put("pane_completion", """<div id="btcp" onclick="battle.battle_continue()">Next</div>""").toString()
                        } else """{"reload":true}"""
                        4 -> if (intervalProbe) """{"reload":true}""" else """{"pane_completion":"Finished"}"""
                        5 -> """{"pane_completion":"Finished"}"""
                        else -> error("Unexpected attack $attack")
                    }
                }
                request.method == "POST" -> {
                    assertTrue("Manual choice is present", body.contains("riddleanswer%5B%5D=ra"))
                    answers.incrementAndGet()
                    battle(2)
                }
                attacks.get() == 2 -> {
                    nextRound.incrementAndGet()
                    battle(2)
                }
                attacks.get() == 3 -> riddle
                else -> battle(1)
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(reply.toResponseBody()).build()
        }.build()

        /** Supplies an active page with one targetable enemy and one enabled attack.
         * @param round Int indicating the current round.
         * @return Synthetic HTML String. Callers: BattleServer.client interceptor.
         */
        private fun battle(round: Int) = """<script>var battle_token='test'</script><div id="battle_main">
            <div id="pane_action"><img id="ckey_attack" onclick="battle.lock_action(this,0,'attack')"></div>
            <div id="pane_monster">$monster</div><table id="textlog"><tr><td>Initializing Item World (Round $round / 2) ...</td></tr></table></div>"""
    }
}
