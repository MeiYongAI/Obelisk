package com.mitahv.mobile

import android.app.NotificationManager
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.model.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class FacePresenceCameraTest {
    /** First entry opens the camera without tapping Auto, then times out safely. No parameters. Returns Unit. Callers: AndroidJUnitRunner. */
    @Test fun firstRoundOpensCameraWithoutManualStart() = exerciseCheck(background = false, leaveBeforeRound = false, entry = true)

    /** An empty camera must time out and release without a start. No parameters. Returns Unit. Callers: AndroidJUnitRunner. */
    @Test fun emptyCameraTimesOutAndReleases() = exerciseCheck(background = false, leaveBeforeRound = false)

    /** A round arriving after Home must open the camera and accept notification pause.
     * No parameters. Returns Unit. Callers: AndroidJUnitRunner.
     */
    @Test fun newRoundWhileStoppedCanBePaused() = exerciseCheck(background = true, leaveBeforeRound = true)

    /** Switching apps during a check must not reset its timeout or close the camera early.
     * No parameters. Returns Unit. Callers: AndroidJUnitRunner.
     */
    @Test fun leavingDuringCheckKeepsOriginalTimeout() = exerciseCheck(background = true, leaveBeforeRound = false)

    /** Drives a real battle collector, Camera2 session and optional notification service on a virtual front camera.
     * @param background Boolean enabling the camera foreground service. @param leaveBeforeRound Boolean selecting when to go Home.
     * @param entry Boolean selecting a fresh battle instead of an automatic round transition.
     * @return Unit. Callers: the emulator tests in FacePresenceCameraTest.
     */
    private fun exerciseCheck(background: Boolean, leaveBeforeRound: Boolean, entry: Boolean = false) {
        assumeTrue(InstrumentationRegistry.getArguments().getString("facePresenceEmulator") == "true")
        assumeTrue(android.os.Build.MODEL.contains("sdk_gphone"))
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val prefs = AppPreferences(context)
        val previous = prefs.battleControls
        val previousFace = prefs.faceAutoStart
        val controller = FloatingBattleController
        val first = BattlePage("fixture", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(),
            emptyList(), emptyList(), "", 0f, round = BattleRoundFacts(current = 1, total = 3))
        val complete = first.copy(turnKey = Any(), isComplete = true, completionControl = BattleContinuation("Next round"))
        val second = first.copy(turnKey = Any(), round = BattleRoundFacts(current = 2, total = 3))
        val runner = RuleRunner().apply { if (!entry) start(first) }
        val state = mutableStateOf<RequestState>(if (entry) RequestState.Loading else RequestState.BattleBusy(first))
        val submitted = java.util.concurrent.atomic.AtomicInteger()
        val rules = potionAndAttackFixture("Fixture")
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val pause = context.getString(R.string.floating_battle_pause)
        val cameras = context.getSystemService(CameraManager::class.java)
        val front = cameras.cameraIdList.first {
            cameras.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
        }
        val opened = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val monitor = object : CameraManager.AvailabilityCallback() {
            /** Records acquisition. @param cameraId Device ID. @return Unit. Callers: CameraManager. */
            override fun onCameraUnavailable(cameraId: String) { if (cameraId == front) opened.countDown() }
            /** Records release. @param cameraId Device ID. @return Unit. Callers: CameraManager. */
            override fun onCameraAvailable(cameraId: String) { if (cameraId == front && opened.count == 0L) closed.countDown() }
        }
        cameras.registerAvailabilityCallback(monitor, android.os.Handler(android.os.Looper.getMainLooper()))
        try {
            prefs.battleNotificationsEnabled = background
            prefs.battleOverlayEnabled = false
            prefs.faceAutoStart = true
            prefs.backgroundFace = background
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        RunBattleTurns(runner, rules, { BattleSessionState(state.value) },
                            { _, _ -> submitted.incrementAndGet() }, true,
                            { state.value = RequestState.BattleReady(second) }, true)
                    }
                }
                if (!entry) await { controller.state.value.autoBattleRunning }
                if (background) {
                    scenario.onActivity { assertTrue(controller.start(it)) }
                    await { controller.state.value.cameraReady }
                }
                /** Sends the app to the launcher and waits for onStop. No parameters. Returns Unit. Callers: exerciseCheck. */
                fun leave() {
                    context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    await { scenario.state == Lifecycle.State.CREATED }
                }
                if (leaveBeforeRound) leave()
                val began = SystemClock.elapsedRealtime()
                instrument.runOnMainSync { state.value = RequestState.BattleReady(if (entry) first else complete) }
                assertTrue("Front camera never opened: "+controller.state.value, opened.await(7, TimeUnit.SECONDS))
                if (background && !leaveBeforeRound) leave()
                if (background) {
                    assertEquals(Lifecycle.State.CREATED, scenario.state)
                    await { notificationManager.activeNotifications.any { item ->
                        item.notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.contains(
                            context.getString(R.string.face_presence_waiting)) == true &&
                            item.notification.actions?.any { it.title == pause } == true
                    } }
                    assertEquals(1L, closed.count)
                }
                if (leaveBeforeRound) {
                    notificationManager.activeNotifications.flatMap { it.notification.actions.orEmpty().toList() }
                        .single { it.title == pause }.actionIntent.send()
                    assertTrue("Pause did not release camera", closed.await(3, TimeUnit.SECONDS))
                } else {
                    assertTrue("Camera still open", closed.await(13, TimeUnit.SECONDS))
                    assertTrue("Closed before timeout", SystemClock.elapsedRealtime() - began >= 9_500)
                }
                await { !controller.state.value.checkingFace && !controller.state.value.autoBattleRunning }
                assertEquals(0, submitted.get())
                assertNull(runner.presenceTarget(BattleSessionState(state.value)))
            }
        } finally {
            cameras.unregisterAvailabilityCallback(monitor)
            controller.stop(context)
            prefs.battleNotificationsEnabled = previous.notifications
            prefs.battleOverlayEnabled = previous.overlay
            prefs.faceAutoStart = previousFace
            prefs.backgroundFace = previous.backgroundFace
        }
    }

    /** Waits for a real service or battle event. @param condition Boolean predicate observed by the test thread.
     * @return Unit. Callers: exerciseCheck and leave.
     */
    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 6_000
        while (!condition()) {
            assertTrue("Timed out: " + FloatingBattleController.state.value, SystemClock.elapsedRealtime() < deadline)
            SystemClock.sleep(40)
        }
    }
}
