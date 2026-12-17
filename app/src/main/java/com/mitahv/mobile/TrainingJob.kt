package com.mitahv.mobile

import android.app.job.*
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import android.os.SystemClock
import com.mitahv.mobile.data.*
import kotlinx.coroutines.*
import okhttp3.OkHttpClient

/** 前台计时器和后台任务共用主线程上的同一份授权与提交锁。 */
internal object TrainingBackground {
    const val ID = 707
    var current: TrainingPlanner? = null
        private set
    var executing = false

    /** 获取当前账号的唯一执行器。
     * @param context Context 应用环境。@param account String 账号。@return TrainingPlanner。Callers: ObeliskApp、TrainingJob。
     */
    fun store(context: Context, account: String): TrainingPlanner {
        current?.takeIf { it.account == account }?.let { return it }
        if (current != null) logout(context)
        return TrainingPlanner(context, account).also { current = it }
    }

    /** 撤销后台任务及通知，防止退出登录后继续训练。
     * @param context Context 应用环境。@return Unit。Callers: store、ObeliskApp、PageNavigationTest。
     */
    fun logout(context: Context) {
        current?.save(TrainingPlan())
        current = null
        TrainingNotifications.clear(context)
    }

    /** 保存一次性网络任务。任务执行中由完成回调安排下一次，避免替换正在提交的任务。
     * @param context Context 应用环境。@param trainer TrainingPlanner 当前授权。
     * @param retryDelay Long 已到期任务的延迟毫秒数。@return Boolean 系统是否接受调度。Callers: TrainingPlanner.schedule。
     */
    fun schedule(context: Context, trainer: TrainingPlanner, retryDelay: Long): Boolean {
        if (executing || trainer !== current) return true
        val jobs = context.getSystemService(JobScheduler::class.java)
        if (!trainer.plan.running) {
            jobs.cancel(ID)
            return true
        }
        val wait = trainer.due - SystemClock.elapsedRealtime()
        val job = JobInfo.Builder(ID, ComponentName(context, TrainingJob::class.java))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
            .setMinimumLatency(if (wait > 0) wait else retryDelay)
            .setExtras(PersistableBundle().apply { putString("account", trainer.account) }).build()
        return jobs.schedule(job) == JobScheduler.RESULT_SUCCESS
    }
}

/** 到期时核实服务器状态，进程重建后重新读取当前会话、站点和代理。 */
class TrainingJob : JobService() {
    private var work: Job? = null

    /** 仅执行属于当前账号的授权。@param params JobParameters 调度参数。
     * @return Boolean 是否异步执行。Callers: Android JobScheduler。
     */
    override fun onStartJob(params: JobParameters): Boolean {
        val account = params.extras.getString("account") ?: return false
        val live = TrainingBackground.current
        if (live != null && live.account != account) return false
        val jar = if (live?.attachedCheck == null) PersistentCookieJar(this) else null
        if (jar != null && jar.memberId() != account) return false
        val trainer = TrainingBackground.store(this, account)
        if (!trainer.plan.running) return false
        TrainingBackground.executing = true
        work = CoroutineScope(Dispatchers.Main).launch {
            try {
                val attached = trainer.attachedCheck
                if (!FloatingBattleController.state.value.battleActive) {
                    if (attached != null) attached()
                    else if (jar != null) {
                        val site = AppPreferences(applicationContext).site
                        val http = OkHttpClient().withAppProxy(AppProxyStore(applicationContext).read())
                        trainer.checkLevel(HentaiVerseClient(jar, site, http), site) {
                            TrainingBackground.current === trainer && trainer.attachedCheck == null &&
                                !FloatingBattleController.state.value.battleActive && PersistentCookieJar(applicationContext).memberId() == account
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (trainer === TrainingBackground.current && trainer.plan.stop == null) throw failure
            } finally {
                if (isActive) {
                    TrainingBackground.executing = false
                    jobFinished(params, false)
                    val next = TrainingBackground.current
                    if (next === trainer && trainer.plan.running && trainer.due <= SystemClock.elapsedRealtime()) {
                        // 战斗或页面操作尚未结束。前台仍可在操作结束时立即检查。
                        trainer.schedule(retryDelay = 60_000L)
                    } else next?.schedule()
                }
            }
        }
        return true
    }

    /** 系统撤回网络条件时取消本次检查，下一次仍须核实持久化状态。
     * @param params JobParameters 被停止的任务。@return Boolean 是否需要重新调度。Callers: Android JobScheduler。
     */
    override fun onStopJob(params: JobParameters): Boolean {
        TrainingBackground.executing = false
        work?.cancel()
        return TrainingBackground.current?.plan?.running == true
    }
}
