package com.mitahv.mobile

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.*
import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import kotlinx.coroutines.*
import org.jsoup.Jsoup

/** 前台与系统任务在主线程共用一个账号状态。重启后以服务器等级为准。 */
internal class TrainingPlanner(context: Context, val account: String) {
    private val app = context.applicationContext
    private val storage = app.getSharedPreferences("training-plan-$account", Context.MODE_PRIVATE)
    var plan by mutableStateOf(storage.getString("target", null)?.let(TrainingPlan::decode) ?: TrainingPlan())
        private set
    var due by mutableLongStateOf(0)
        private set
    var checking by mutableStateOf(false)
        private set
    var scheduleFailed by mutableStateOf(false)
        private set
    var attachedCheck: (suspend () -> Unit)? = null

    /** 保存单项授权并同步系统任务。取消续练不取消已经付费的当前一级。
     * @param value TrainingPlan 单项续练状态。@param waitSeconds Long 等待秒数。@return Unit。
     * Callers: TrainingScreen、TrainingPlanner.checkLevel、ObeliskApp、PageNavigationTest。
     */
    fun save(value: TrainingPlan, waitSeconds: Long = 0) {
        storage.edit().putString("target", value.encode()).apply()
        due = SystemClock.elapsedRealtime() + waitSeconds * 1000
        plan = value
        if (TrainingBackground.current === this) schedule()
    }

    /** 为当前授权安排下一次核实。@param retryDelay Long 已到期任务的延迟毫秒数。@return Unit。Callers: save、TrainingJob、ObeliskApp。 */
    fun schedule(retryDelay: Long = 5000L) {
        scheduleFailed = !TrainingBackground.schedule(app, this, retryDelay)
    }

    /** 校验课程、授权和最新表单，每次最多提交一级。提交前持久化未确认状态，绝不重试不明确的扣款。
     * @param client HentaiVerseClient 账号客户端。@param site HvSite 游戏站点。
     * @param current () -> Boolean 本次读取仍属于当前账号且允许提交。
     * @return HvPageResponse? 最新训练页，暂时不可执行时为空。Callers: ObeliskApp.checkTraining、TrainingJob.onStartJob。
     */
    suspend fun checkLevel(client: HentaiVerseClient, site: HvSite, current: () -> Boolean): HvPageResponse? {
        if (checking || !plan.running || SystemClock.elapsedRealtime() < due || !current()) return null
        checking = true
        val original = plan
        var submitting = false
        try {
            var response = client.fetchPage(HvWorld.Persistent, HvRoute.Training.url(HvWorld.Persistent, site), forceNetwork = true)
            var page = response.trainingPage()
            if (plan !== original || !current()) return null
            if (page == null) {
                save(original, 60)
                return null
            }
            var step = original.next(page)
            val action = step.action
            if (action != null) {
                val marker = TrainingPlan(original.goal, stop = TrainingStop.Unconfirmed)
                withContext(NonCancellable + Dispatchers.IO) {
                    check(storage.edit().putString("target", marker.encode()).commit())
                }
                if (!currentCoroutineContext().isActive || plan !== original || !current()) {
                    save(plan, 5)
                    return null
                }
                submitting = true
                response = client.executeNativeAction(HvWorld.Persistent, action)
                page = requireNotNull(response.trainingPage())
                if (plan !== original || TrainingBackground.current !== this) return null
                step = step.plan.next(page, receipt = true)
            }
            save(step.plan, step.waitSeconds)
            val stopped = step.plan.stop
            if (stopped != null) TrainingNotifications.failure(app, stopped.message)
            else TrainingNotifications.observe(app, page)
            return response
        } catch (error: CancellationException) {
            if (submitting && plan === original) {
                save(TrainingPlan(original.goal, stop = TrainingStop.Unconfirmed))
                TrainingNotifications.failure(app, TrainingStop.Unconfirmed.message)
            }
            throw error
        } catch (error: Exception) {
            if (plan === original) {
                val reason = if (submitting) TrainingStop.Unconfirmed else TrainingStop.ReadFailed
                save(TrainingPlan(original.goal, stop = reason))
                TrainingNotifications.failure(app, reason.message)
            }
            throw error
        } finally {
            checking = false
        }
    }
}

/** 战斗或验证中延后核实，其他非训练响应不能用于扣款。
 * 无参数。@return CharacterSectionsPage? 服务器训练页。Callers: TrainingPlanner.checkLevel。
 */
private suspend fun HvPageResponse.trainingPage(): CharacterSectionsPage? = withContext(Dispatchers.Default) {
    val doc = Jsoup.parse(html, url.toString())
    if (BattlePageParser.isBattlePage(doc) || RiddlePageParser.isRiddlePage(doc)) return@withContext null
    require(HvRoute.fromUrl(url.toString(), HvWorld.Persistent) == HvRoute.Training)
    CharacterSectionsParser.parse(doc, HvRoute.Training, HvWorld.Persistent, url)
}
