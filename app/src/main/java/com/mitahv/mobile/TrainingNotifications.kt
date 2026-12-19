package com.mitahv.mobile

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.mitahv.mobile.i18n.loadGameTranslator
import com.mitahv.mobile.model.*
import kotlinx.coroutines.*

/** 系统独立显示倒计时。进程存活时仅按本地时间更新进度，不轮询服务器。 */
internal object TrainingNotifications {
    const val CHANNEL = "training"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var ticker: Job? = null
    private var sample: CharacterTrainingProgress? = null
    private var level: Int? = null
    private var sampledAt = 0L

    /** 清除已结束训练的通知和计时器。
     * @param context Context 应用环境。@return Unit。Callers: observe、failure、TrainingBackground。
     */
    fun clear(context: Context) {
        ticker?.cancel()
        sample = null
        context.getSystemService(NotificationManager::class.java).cancel(TrainingBackground.ID)
    }

    /** 记录最新服务器进度，授权通知后也使用原采样时间。
     * @param context Context 应用环境。@param page CharacterSectionsPage 训练页。
     * @return Unit。Callers: ObeliskApp.acceptPage、TrainingPlanner.checkLevel。
     */
    fun observe(context: Context, page: CharacterSectionsPage) {
        val progress = page.trainingProgress ?: return clear(context)
        sample = progress
        sampledAt = SystemClock.elapsedRealtime()
        level = page.groups.asSequence().flatMap { it.rows }.firstOrNull { it.title == progress.name }
            ?.training?.currentLevel?.plus(1)
        refresh(context)
    }

    /** 为可用的训练频道创建静默通知，点击返回应用。
     * @param context Context 本地化环境。@return Notification.Builder? 频道不可用时为空。
     * Callers: refresh、failure。
     */
    private fun builder(context: Context): Notification.Builder? {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!com.mitahv.mobile.data.AppPreferences(context).trainingNotifications || !channelAllowed(context, CHANNEL)) return null
        manager.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.training_channel),
            NotificationManager.IMPORTANCE_LOW))
        val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_stat_training)
            .setContentIntent(PendingIntent.getActivity(context, TrainingBackground.ID, open, PendingIntent.FLAG_IMMUTABLE))
            .setOnlyAlertOnce(true)
    }

    /** 在训练期间同步进度条，系统在预计结束时间自动撤下通知。
     * @param context Context 应用环境。@return Unit。Callers: observe、TrainingScreen、ObeliskApp。
     */
    fun refresh(context: Context) {
        ticker?.cancel()
        if (!com.mitahv.mobile.data.AppPreferences(context).trainingNotifications) {
            context.getSystemService(NotificationManager::class.java).cancel(TrainingBackground.ID)
            return
        }
        val progress = sample ?: return
        val app = ContextCompat.getContextForLanguage(context.applicationContext)
        val builder = builder(app) ?: return
        val manager = app.getSystemService(NotificationManager::class.java)
        ticker = scope.launch {
            val name = withContext(Dispatchers.Default) {
                loadGameTranslator(app.assets, app.resources.configuration.locales[0])
                    .forPage(HvRoute.Training.url(HvWorld.Persistent).toString(), false).translate(progress.name)
            }
            val title = level?.let { name + " · " + app.getString(R.string.training_ui_level, it.toString()) } ?: name
            builder.setContentTitle(title).setCategory(Notification.CATEGORY_PROGRESS).setOngoing(true)
            while (isActive) {
                val elapsed = SystemClock.elapsedRealtime() - sampledAt
                val remaining = progress.remainingSecondsAfter(elapsed)
                if (remaining == 0L) {
                    manager.cancel(TrainingBackground.ID)
                    break
                }
                if (remaining != null) {
                    builder.setWhen(System.currentTimeMillis() + remaining * 1000).setUsesChronometer(true)
                        .setChronometerCountDown(true).setTimeoutAfter(remaining * 1000)
                }
                val percent = progress.percentAfter(elapsed).toInt()
                builder.setProgress(100, percent, false).setContentText("$percent%")
                manager.notify(TrainingBackground.ID, builder.build())
                if (remaining == null) break
                delay(minOf(remaining * 1000, maxOf(5000L, requireNotNull(progress.totalSeconds) * 10)))
            }
        }
    }

    /** 告知用户后台续练需要处理的原因。
     * @param context Context 应用环境。@param message Int 原因资源。@return Unit。
     * Callers: TrainingPlanner.checkLevel。
     */
    fun failure(context: Context, message: Int) {
        clear(context)
        val app = ContextCompat.getContextForLanguage(context.applicationContext)
        val notice = builder(app)?.setContentTitle(app.getString(R.string.training_channel))
            ?.setContentText(app.getString(message))?.setAutoCancel(true)?.build() ?: return
        app.getSystemService(NotificationManager::class.java).notify(TrainingBackground.ID, notice)
    }
}
