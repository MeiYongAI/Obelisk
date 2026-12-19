package com.mitahv.mobile.data

import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.CharacterSectionRow
import com.mitahv.mobile.model.CharacterTrainingInfo
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.model.NativeAction
import org.json.JSONObject
import kotlin.math.pow
import kotlin.math.roundToLong

internal data class TrainingGoal(val course: String, val level: Int) {
    init { require(course.isNotBlank() && level > 0) }
}

internal enum class TrainingStop { Funds, Unavailable, Budget, Interrupted, Unconfirmed, ReadFailed }

/** 每个账号至多一个续练目标。budget 是剩余扣费授权，expected 是等待核实的已付费等级。 */
internal data class TrainingPlan(
    val goal: TrainingGoal? = null,
    val budget: Long? = null,
    val expected: Int? = null,
    val stop: TrainingStop? = null,
) {
    init {
        require((goal == null) == (budget == null && stop == null))
        require(budget == null || (budget >= 0 && stop == null))
        require(expected == null || budget != null && expected in 1..requireNotNull(goal).level)
    }
    val running get() = budget != null

    /** 序列化单项续练授权，不保存表单。无参数。@return String 账号状态 JSON。
     * Callers: TrainingPlanner.save、TrainingPlanner.checkLevel、TrainingPlanTest。
     */
    fun encode(): String = JSONObject().apply {
        goal?.let { put("course", it.course); put("level", it.level) }
        budget?.let { put("budget", it) }
        expected?.let { put("expected", it) }
        stop?.let { put("stop", it.name) }
    }.toString()

    companion object {
        /** 读取本账号唯一的续练目标。
         * @param json String 账号状态。@return TrainingPlan 已校验的续练授权。Callers: TrainingPlanner、TrainingPlanTest。
         */
        fun decode(json: String): TrainingPlan {
            val value = JSONObject(json)
            return TrainingPlan(
                if (value.has("course")) TrainingGoal(trainingCourseName(value.getString("course")), value.getInt("level")) else null,
                if (value.has("budget")) value.getLong("budget") else null,
                if (value.has("expected")) value.getInt("expected") else null,
                if (value.has("stop")) TrainingStop.valueOf(value.getString("stop")) else null,
            )
        }
    }
}

private data class CoursePrice(val base: Int, val increment: Int, val exponent: Double = 0.0)

// HV Utils 的训练费用曲线只用于预览后续等级；下一次扣款和操作始终读取服务器表单。
private val prices = mapOf(
    "Adept Learner" to CoursePrice(100, 50, .000417446),
    "Assimilator" to CoursePrice(50000, 50000, .0057969565),
    "Ability Boost" to CoursePrice(100, 100, .0005548607),
    "Manifest Destiny" to CoursePrice(1000000, 1000000),
    "Scavenger" to CoursePrice(500, 500, .0088310825),
    "Quartermaster" to CoursePrice(5000, 5000, .017883894),
    "Luck of the Draw" to CoursePrice(2000, 2000, .0168750623),
    "Archaeologist" to CoursePrice(25000, 25000, .030981982),
    "Metabolism" to CoursePrice(1000000, 1000000),
    "Inspiration" to CoursePrice(2000000, 2000000),
    "Scholar of War" to CoursePrice(30000, 10000),
    "Tincture" to CoursePrice(30000, 10000),
    "Pack Rat" to CoursePrice(10000, 10000),
    "Dissociation" to CoursePrice(1000000, 1000000),
    "Set Collector" to CoursePrice(12500, 12500),
)

// 游戏位图字母没有大小写，表格、进度栏和已保存目标必须使用同一个课程名。
private val courseNames = prices.keys.associateBy { it.lowercase() }

/** 按训练目录还原已知课程的标准拼写，未知名称保持原样，不推断价格或表单编号。
 * @param name String 页面或存储中的课程名称。@return String 用于计价和核对进度的课程名称。
 * Callers: CharacterSectionsParser.training、TrainingPlan.decode。
 */
internal fun trainingCourseName(name: String): String = courseNames[name.lowercase()] ?: name

private val CharacterTrainingInfo.price: Long? get() = cost?.replace(",", "")?.toLongOrNull()?.takeIf { it >= 0 }

/** 返回已获得或已付费的最高等级，避免重复计算进行中的一级。
 * @param course String 课程名。@param current Int 已获得的等级。@return Int 已付费等级。
 * Callers: trainingTargets、trainingEstimate。
 */
private fun CharacterSectionsPage.paidLevel(course: String, current: Int): Int =
    if (trainingProgress?.name == course) current + 1 else current

/** 计算尚可追加的目标等级。
 * @param row CharacterSectionRow 课程。@return IntRange 未付费的等级范围，缺少等级或达到上限时为空。
 * Callers: TrainingScreen、TrainingPlanDialog、TrainingPlanTest。
 */
internal fun CharacterSectionsPage.trainingTargets(row: CharacterSectionRow): IntRange {
    if (trainingProgress != null && trainingProgress.name != row.title) return IntRange.EMPTY
    val current = row.training?.currentLevel ?: return IntRange.EMPTY
    val cap = row.training.levelCap ?: return IntRange.EMPTY
    return (paidLevel(row.title, current) + 1)..cap
}

/** 计算单门课程到目标的未付费金额，跳过已开始的一级。
 * @param goal TrainingGoal 唯一目标。@return Long? 预计费用，资料不全时为空。
 * Callers: trainingPlanForTarget、TrainingPlanTest。
 */
internal fun CharacterSectionsPage.trainingEstimate(goal: TrainingGoal): Long? {
    val info = groups.flatMap { it.rows }.singleOrNull { it.title == goal.course }?.training ?: return null
    val current = info.currentLevel ?: return null
    if (goal.level > (info.levelCap ?: return null)) return null
    var total = 0L
    for (i in paidLevel(goal.course, current) until goal.level) {
        val price = if (i == current) info.price ?: return null else {
            val curve = prices[goal.course] ?: return null
            (curve.base + curve.increment.toDouble() * i).pow(1 + curve.exponent * i).roundToLong()
        }
        if (price > Long.MAX_VALUE - total) return null
        total += price
    }
    return total
}

/** 以最终等级重算授权，只计尚未付费的部分，编辑时不叠加旧计划。
 * @param row CharacterSectionRow 所选课程。@param level Int 最终等级。
 * @return TrainingPlan? 有效目标的授权及预算。Callers: TrainingPlanDialog、TrainingPlanTest。
 */
internal fun CharacterSectionsPage.trainingPlanForTarget(row: CharacterSectionRow, level: Int): TrainingPlan? {
    if (level !in trainingTargets(row)) return null
    val goal = TrainingGoal(row.title, level)
    val budget = trainingEstimate(goal) ?: return null
    val expected = trainingProgress?.let { requireNotNull(row.training?.currentLevel) + 1 }
    return TrainingPlan(goal, budget, expected)
}

internal data class TrainingStep(val plan: TrainingPlan, val waitSeconds: Long = 0, val action: NativeAction? = null)

/** 用新鲜的训练页裁定一次操作。回执只能确认本级，不可直接授权下一级。
 * @param page CharacterSectionsPage 当前主世界训练页。@param receipt Boolean 是否来自本次 POST。
 * @return TrainingStep 待验证的单次请求、等待时间或停止状态。Callers: TrainingPlanner.checkLevel、TrainingPlanTest。
 */
internal fun TrainingPlan.next(page: CharacterSectionsPage, receipt: Boolean = false): TrainingStep {
    if (!running) return TrainingStep(this)
    require(page.route == HvRoute.Training)
    val target = requireNotNull(goal)
    val unavailable = TrainingStep(TrainingPlan(target, stop = TrainingStop.Unavailable))
    val row = page.groups.flatMap { it.rows }.singleOrNull { it.title == target.course } ?: return unavailable
    val info = row.training ?: return unavailable
    val current = info.currentLevel ?: return unavailable
    if (current >= target.level) return TrainingStep(TrainingPlan())
    if (target.level > (info.levelCap ?: return unavailable)) return unavailable
    val progress = page.trainingProgress
    if ((progress != null && progress.name != target.course) ||
        (expected != null && current < expected && (progress == null || current + 1 != expected))) {
        return TrainingStep(TrainingPlan(target, stop = if (receipt) TrainingStop.Unconfirmed else TrainingStop.Interrupted))
    }
    if (progress != null) {
        val seconds = progress.remainingSecondsAfter(0) ?: return unavailable
        return TrainingStep(copy(expected = current + 1), waitSeconds = maxOf(5L, seconds + 1))
    }
    if (receipt) return TrainingStep(copy(expected = null), waitSeconds = 1)
    val cost = info.price ?: return unavailable
    if (cost > (page.trainingCredits ?: return unavailable)) return TrainingStep(TrainingPlan(target, stop = TrainingStop.Funds))
    if (cost > requireNotNull(budget)) return TrainingStep(TrainingPlan(target, stop = TrainingStop.Budget))
    val action = row.actions.singleOrNull() ?: return unavailable
    if (action.method != "POST" || HvRoute.fromUrl(action.url.toString(), HvWorld.Persistent) != HvRoute.Training ||
        action.fields.singleOrNull { it.first == "start_train" }?.second?.toIntOrNull()?.let { it > 0 } != true ||
        action.fields.singleOrNull { it.first == "cancel_train" }?.second != "0") return unavailable
    return TrainingStep(TrainingPlan(target, budget - cost, current + 1), action = action)
}
