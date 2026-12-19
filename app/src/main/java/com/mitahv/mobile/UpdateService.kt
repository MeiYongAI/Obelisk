package com.mitahv.mobile

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.text.format.Formatter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mitahv.mobile.data.awaitBody
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.Call

/** A single main-thread transfer shared by the service and recreated activities. */
internal object UpdateTransfer {
    var asset: ReleaseApk? = null
        private set
    var call: Call? = null
        private set
    var progress by mutableStateOf<Int?>(null)
    var verified by mutableStateOf<File?>(null)
        private set
    var error by mutableStateOf<Int?>(null)
        private set

    /** Drop obsolete or evicted packages. @param next New release asset. @return Unit. Callers: AppUpdates.check. */
    fun refresh(next: ReleaseApk?) {
        if (asset != next || verified?.isFile != true) {
            asset = null
            verified = null
        }
        error = null
    }

    /** Reserve the task before Android delivers the start intent.
     * @param apk Validated asset. @param request Isolated HTTP call.
     * @return Unit. Callers: AppUpdates.download.
     */
    fun begin(apk: ReleaseApk, request: Call) {
        asset = apk
        call = request
        error = null
        progress = 0
    }

    /** Publish the terminal state. @param failure Error string ID. @param file Verified package.
     * @return Unit. Callers: UpdateService, AppUpdates.download, AppUpdates.missingDownload.
     */
    fun finish(failure: Int?, file: File? = null) {
        call = null
        error = failure
        verified = file
        progress = null
    }
}

internal class UpdateService : Service() {
    companion object {
        const val OPEN = "com.mitahv.mobile.OPEN_UPDATE"
        private const val CHANNEL = "app_updates"
        private const val ID = 40829
    }

    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private var lastPost = 0L
    private var active: Call? = null

    /** Started service only. @param intent Binding request. @return No binder. Callers: Android. */
    override fun onBind(intent: Intent?) = null

    /** Promote a user-requested download before opening the network stream.
     * @param intent Start request. @param flags Platform flags. @param startId Lifecycle ID.
     * @return Non-sticky service policy. Callers: Android.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val asset = UpdateTransfer.asset
        val call = UpdateTransfer.call
        if (asset == null || call == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (active != null) return START_NOT_STICKY
        active = call
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.update_channel),
            NotificationManager.IMPORTANCE_LOW))
        manager.cancel(ID + 1)
        startForeground(ID, notification(asset, 0))
        scope.launch {
            var file: File? = null
            var failure: Int? = null
            try {
                file = download(asset, call)
            } catch (_: InvalidApk) {
                failure = R.string.update_mismatch
            } catch (_: IOException) {
                failure = R.string.update_download_failed
            } finally {
                if (UpdateTransfer.call === call) {
                    if (call.isCanceled() || file == null && failure == null) UpdateTransfer.finish(null)
                    else UpdateTransfer.finish(failure, file)
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    if ((UpdateTransfer.verified != null || UpdateTransfer.error != null) && channelAllowed(this@UpdateService, CHANNEL)) {
                        manager.notify(ID + 1, notification(asset, null))
                    }
                }
                active = null
                stopSelf(startId)
            }
        }
        return START_NOT_STICKY
    }

    /** Stream and validate a package on OkHttp's dispatcher before publishing it.
     * @param asset Release metadata. @param call Cancellable request. @return Verified APK. Callers: onStartCommand.
     */
    private suspend fun download(asset: ReleaseApk, call: Call): File = call.awaitBody { response ->
        val body = response.body
        if (response.code != 200 || body == null) throw IOException("HTTP ${response.code}")
        val dir = File(cacheDir, "updates")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Cannot create update directory")
        val temp = File.createTempFile("download-", ".apk", dir)
        try {
            temp.outputStream().use { output ->
                asset.copyVerified(body.byteStream(), output) { percent ->
                    scope.launch { report(asset, call, percent) }
                }
            }
            scope.launch { report(asset, call, 100) }
            verifyPackage(temp, asset.version)
            if (call.isCanceled()) throw IOException("Canceled")
            val file = File(dir, "Obelisk.apk")
            if (!temp.renameTo(file)) throw IOException("Cannot publish APK")
            file
        } finally {
            if (temp.exists() && !temp.delete()) throw IOException("Cannot delete partial APK")
        }
    }

    /** Update the dialog immediately and limit notification traffic to twice per second.
     * @param asset Release metadata. @param call Owning request. @param value Percent, 100 during package verification.
     * @return Unit. Callers: download.
     */
    private fun report(asset: ReleaseApk, call: Call, value: Int) {
        if (UpdateTransfer.call !== call || call.isCanceled()) return
        UpdateTransfer.progress = value
        val now = SystemClock.elapsedRealtime()
        if (value == 100 || now - lastPost >= 500) {
            lastPost = now
            if (channelAllowed(this, CHANNEL)) manager.notify(ID, notification(asset, value))
        }
    }

    /** Build a silent notification that returns to the update dialog.
     * @param asset Release metadata. @param percent Null for a terminal result. @return Notification. Callers: onStartCommand, report.
     */
    private fun notification(asset: ReleaseApk, percent: Int?): Notification {
        val open = Intent(this, MainActivity::class.java).setAction(OPEN)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val content = PendingIntent.getActivity(this, ID, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val text = when (percent) {
            null -> getString(UpdateTransfer.error ?: R.string.update_finished)
            100 -> getString(R.string.update_verifying)
            else -> getString(R.string.update_progress, percent) + " · " + Formatter.formatFileSize(this, asset.size)
        }
        return Notification.Builder(this, CHANNEL).setContentTitle("Obelisk v${asset.version}")
            .setContentText(text).setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentIntent(content).setOnlyAlertOnce(true).setShowWhen(false)
            .setOngoing(percent != null).setAutoCancel(percent == null)
            .apply {
                if (percent != null) {
                    setSmallIcon(android.R.drawable.stat_sys_download)
                    setProgress(100, percent, percent == 100)
                    if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }
            }.build()
    }

    /** Terminate a timed-out data sync. @param startId Start ID. @param fgsType Service type. @return Unit. Callers: Android. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        active?.cancel()
        if (active != null && active === UpdateTransfer.call) UpdateTransfer.finish(R.string.update_download_failed)
        stopSelf()
    }

    /** Release the HTTP stream and coroutine scope. No parameters. @return Unit. Callers: Android. */
    override fun onDestroy() {
        active?.cancel()
        scope.cancel()
        super.onDestroy()
    }
}
