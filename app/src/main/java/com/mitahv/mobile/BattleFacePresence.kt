package com.mitahv.mobile

import android.Manifest
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.view.ViewTreeObserver
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

/** Obtains explicit permission before saving the face-triggered automatic start preference.
 * @param checked Stored opt-in. @param enabled Whether settings can change.
 * @param onChange Persists the switch value. @return Unit. Callers: AppSettingsScreen.
 */
@Composable
internal fun FacePresenceSetting(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var explain by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onChange(granted)
        if (!granted) Toast.makeText(context, R.string.face_presence_permission, Toast.LENGTH_SHORT).show()
    }
    val scope = rememberCoroutineScope()
    var checking by remember { mutableStateOf(false) }
    AppSettingSwitchRow(stringResource(R.string.face_presence_setting), Icons.Filled.Visibility,
        checked, enabled && !checking) { requested ->
        if (!requested) onChange(false) else scope.launch {
            checking = true
            val available = findFaceCamera(context) != null
            checking = false
            if (available) explain = true
            else Toast.makeText(context, R.string.face_presence_unsupported, Toast.LENGTH_LONG).show()
        }
    }
    if (explain) AlertDialog(
        onDismissRequest = { explain = false },
        title = { Text(stringResource(R.string.face_presence_setting)) },
        text = { Text(stringResource(R.string.face_presence_explain)) },
        confirmButton = { TextButton(onClick = {
            explain = false
            permission.launch(Manifest.permission.CAMERA)
        }) { Text(stringResource(R.string.app_confirm)) } },
        dismissButton = { TextButton(onClick = { explain = false }) { Text(stringResource(R.string.app_cancel)) } },
    )
}

/** Requests separate consent before permitting checks while another app is visible.
 * @param checked Boolean indicating saved consent. @param enabled Boolean indicating face checks are enabled.
 * @param controls Boolean indicating notification or overlay controls. @param onChange Persists consent.
 * @return Unit. Callers: AppSettingsScreen.
 */
@Composable
internal fun BackgroundFaceSetting(checked: Boolean, enabled: Boolean, controls: Boolean, onChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    var explain by remember { mutableStateOf(false) }
    AppSettingSwitchRow(stringResource(R.string.face_background_setting), Icons.Filled.Visibility,
        checked, enabled) { requested ->
        when {
            !requested -> onChange(false)
            !controls -> Toast.makeText(context, R.string.face_background_required, Toast.LENGTH_LONG).show()
            else -> explain = true
        }
    }
    if (explain && enabled && controls) AlertDialog(
        onDismissRequest = { explain = false },
        title = { Text(stringResource(R.string.face_background_setting)) },
        text = { Text(stringResource(R.string.face_background_explain)) },
        confirmButton = { TextButton(onClick = {
            explain = false
            onChange(true)
        }) { Text(stringResource(R.string.app_confirm)) } },
        dismissButton = { TextButton(onClick = { explain = false }) { Text(stringResource(R.string.app_cancel)) } },
    )
}

/** Observes the live battle even when the stopped Activity renders no frames.
 * @param runner RuleRunner owning the one-shot start. @param session Supplies the current BattleSessionState.
 * @return Unit. Callers: RunBattleTurns, FacePresenceCameraTest.
 */
@Composable
internal fun ObserveFacePresence(runner: RuleRunner, session: () -> BattleSessionState) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    val currentSession by rememberUpdatedState(session)
    val controls = FloatingBattleController
    DisposableEffect(runner, context, view) {
        val screenOff = object : BroadcastReceiver() {
            /** Cancels the pending check on screen off. @param context Broadcast Context. @param intent Screen-off Intent.
             * @return Unit. Callers: Android broadcast dispatcher.
             */
            override fun onReceive(context: Context, intent: Intent) { runner.cancelPresence() }
        }
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (!focused && !controls.state.value.cameraReady) runner.cancelPresence()
        }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        ContextCompat.registerReceiver(context, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose {
            context.unregisterReceiver(screenOff)
            view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
            runner.cancelPresence()
        }
    }
    LaunchedEffect(runner, lifecycle, view) {
        val power = context.getSystemService(PowerManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        /** Checks current screen, command and foreground-service state before opening and confirming. No parameters.
         * @return Boolean indicating a user-authorized camera window. Callers: ObserveFacePresence collector.
         */
        fun allowed(): Boolean {
            val state = controls.state.value
            val foreground = lifecycle.currentState == Lifecycle.State.RESUMED && view.hasWindowFocus()
            return power.isInteractive && !keyguard.isKeyguardLocked && !state.pendingAutoPause &&
                !state.pendingAutoStart && (foreground || state.enabled && state.cameraReady)
        }
        withContext(Dispatchers.Main.immediate) {
            snapshotFlow { runner.presenceTarget(currentSession())?.turnKey }.collectLatest { turn ->
                if (turn == null) return@collectLatest
                if (!allowed()) {
                    runner.cancelPresence()
                    return@collectLatest
                }
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    runner.cancelPresence()
                    Toast.makeText(context, R.string.face_presence_permission, Toast.LENGTH_SHORT).show()
                    return@collectLatest
                }
                controls.checkingFace(true)
                val detected = try {
                    withTimeoutOrNull(10_000) { detectPresence(context) }
                } finally {
                    controls.checkingFace(false)
                }
                ensureActive()
                if (detected == true && allowed()) runner.confirmPresence(currentSession(), turn)
                else {
                    runner.cancelPresence()
                    if (detected == false) Toast.makeText(context, R.string.face_presence_unavailable, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
