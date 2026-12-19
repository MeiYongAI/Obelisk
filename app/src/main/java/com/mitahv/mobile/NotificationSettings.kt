package com.mitahv.mobile

import android.app.NotificationManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import com.mitahv.mobile.data.AppPreferences

/** 首次进入已加载的游戏页面后统一申请一次通知权限。授权结果不修改任何通知偏好。
 * @param preferences 应用级询问记录。@param gameVisible 已登录且游戏主界面可交互。
 * @return Unit。Callers: ObeliskApp。
 */
@Composable
internal fun RequestNotificationsAfterLogin(preferences: AppPreferences, gameVisible: Boolean) {
    if (android.os.Build.VERSION.SDK_INT < 33) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && preferences.trainingNotifications) TrainingNotifications.refresh(context)
    }
    LaunchedEffect(gameVisible) {
        if (!gameVisible || preferences.notificationPromptHandled) return@LaunchedEffect
        withFrameNanos { }
        val permission = android.Manifest.permission.POST_NOTIFICATIONS
        val granted = context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
        handleNotificationEntry(preferences.notificationPromptHandled, granted,
            markHandled = { preferences.notificationPromptHandled = true }, request = { launcher.launch(permission) })
    }
}

/** 在显示系统对话框前记录已处理，避免拒绝、页面重建或切换账号后重复询问。
 * @param handled 是否已处理过。@param granted 当前权限状态。
 * @param markHandled 保存应用级记录。@param request 发起授权。@return Unit。Callers: RequestNotificationsAfterLogin。
 */
internal fun handleNotificationEntry(handled: Boolean, granted: Boolean, markHandled: () -> Unit, request: () -> Unit) {
    if (handled) return
    markHandled()
    if (!granted) request()
}

internal enum class NoticeKind { Battle, Encounter, Training, Mail }
internal class NotificationOptions(val encounter: Boolean, val training: Boolean, val mail: MailAlerts,
    val mailEnabled: Boolean, val change: (NoticeKind, Boolean) -> Unit,
    val background: (Boolean) -> Unit)

/** Checks the Android application and channel gates. @param context Context app. @param channel String channel ID.
 * @return Boolean whether posting is possible. Callers: MailAlerts, ObeliskApp, TrainingNotifications.
 */
internal fun channelAllowed(context: Context, channel: String): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java)
    return manager.areNotificationsEnabled() && manager.getNotificationChannel(channel)?.importance != NotificationManager.IMPORTANCE_NONE
}
