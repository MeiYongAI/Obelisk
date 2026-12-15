package com.mitahv.mobile

import android.text.format.DateUtils
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.HvWorld
import kotlinx.coroutines.delay

/** 主界面顶栏使用的遭遇状态和操作。 */
internal class EncounterControls(val store: EncounterStore, val world: HvWorld, val canEnter: Boolean,
    val check: () -> Unit, val enter: () -> Unit, val changeAlerts: (Boolean) -> Unit,
    val requested: Boolean, val consume: (Boolean) -> Unit)

/** 展示本机今日次数、冷却与手动操作。
 * @param controls EncounterControls 当前登录会话的遭遇状态和操作。
 * @param hasDraft Boolean 入场前是否提示放弃编辑。
 * @param onDismiss () -> Unit 关闭面板，保留来源页面。
 * @return Unit。Callers: GameActionMenu。
 */
@Composable
internal fun EncounterDialog(controls: EncounterControls, hasDraft: Boolean, onDismiss: () -> Unit) {
    val store = controls.store
    val history = store.history
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(System.currentTimeMillis(), history, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val time = System.currentTimeMillis()
                value = time
                val today = history.today(time)
                val untilMidnight = UTC_DAY - time % UTC_DAY
                val ticking = today.cooldown(time) > 0
                delay(if (ticking) minOf(1000L, untilMidnight) else untilMidnight)
            }
        }
    }
    val today = history.today(now)
    val canEnter = today.pending != null
    val full = today.keys.size >= ENCOUNTER_LIMIT
    val remaining = today.cooldown(now)
    val cooling = remaining > 0
    val status = when {
        cooling -> stringResource(when {
            full -> R.string.encounter_reset
            today.sawDawn && today.keys.isEmpty() -> R.string.encounter_dawn
            else -> R.string.encounter_cooldown
        }, DateUtils.formatElapsedTime((remaining + 999) / 1000))
        !canEnter && !store.checking && store.error == null && today.checkedAt > today.lastEvent ->
            stringResource(R.string.encounter_none)
        else -> null
    }
    AlertDialog(
        onDismissRequest = { if (!store.entering) onDismiss() },
        title = { Text(stringResource(R.string.block_scene_encounter)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.encounter_count, today.keys.size, ENCOUNTER_LIMIT),
                    style = MaterialTheme.typography.titleMedium)
                if (status != null) Text(status, style = MaterialTheme.typography.bodyMedium)
                AppSettingSwitchRow(stringResource(R.string.encounter_alert), Icons.Outlined.Radar,
                    store.alerts, !store.entering, controls.changeAlerts)
                if (hasDraft && canEnter) Text(stringResource(R.string.app_discard_changes))
                store.error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            if (canEnter) Button(onClick = controls.enter, enabled = controls.canEnter && !store.checking && !store.entering) {
                Text(stringResource(when {
                    store.entering -> R.string.encounter_entering
                    controls.world == HvWorld.Isekai -> R.string.encounter_enter_persistent
                    else -> R.string.encounter_enter
                }))
            }
            else Button(onClick = controls.check, enabled = !store.checking && !cooling) {
                Text(stringResource(if (store.checking) R.string.encounter_checking else R.string.encounter_check))
            }
        },
        dismissButton = {
            if (canEnter && !cooling) TextButton(onClick = controls.check, enabled = !store.checking && !store.entering) {
                Text(stringResource(if (store.checking) R.string.encounter_checking else R.string.encounter_check))
            } else TextButton(onClick = onDismiss, enabled = !store.entering) { Text(stringResource(R.string.app_close)) }
        },
    )
}
