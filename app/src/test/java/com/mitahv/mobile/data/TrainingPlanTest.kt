package com.mitahv.mobile.data

import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import org.junit.Assert.*
import org.junit.Test

class TrainingPlanTest {
    private val boost = TrainingGoal("Ability Boost", 302)
    private val next = TrainingGoal("Assimilator", 11)
    private val running = TrainingPlan(boost, 2_000_000)
    private val idle = page("training")
    private val active = page("training-active")

    /** 解析训练样本。@param name String 资源名。@return CharacterSectionsPage 服务器状态。Callers: TrainingPlanTest 初始化。 */
    private fun page(name: String): CharacterSectionsPage {
        val html = requireNotNull(javaClass.getResource("/character-sections/$name.html")).readText()
        return CharacterSectionsParser.parse(html, HvRoute.Training, HvWorld.Persistent)
    }

    /** 构造下次核实获得的新等级与课程编号。
     * @param level Int 已达到等级。@return CharacterSectionsPage 升级后的空闲页。Callers: serialSteps、instantReceipt。
     */
    private fun updated(level: Int): CharacterSectionsPage {
        val group = idle.groups.single()
        return idle.copy(groups = listOf(group.copy(rows = group.rows.map { row ->
            if (row.title != boost.course) row else row.copy(training = row.training!!.copy(currentLevel = level),
                actions = listOf(row.actions.single().copy(fields = listOf("start_train" to "123", "cancel_train" to "0"))))
        })))
    }

    /** 把训练表的文字替换为游戏的无大小写位图，保留进度栏的普通文本。
     * @param fixture String 训练样本名。@return CharacterSectionsPage 混合字体的训练页。
     * Callers: bitmapCourseCanBePriced、bitmapReceiptRecognizesPaidLevel、fontChangeKeepsGoal。
     */
    private fun bitmapPage(fixture: String): CharacterSectionsPage {
        val html = requireNotNull(javaClass.getResource("/character-sections/$fixture.html")).readText()
        val doc = org.jsoup.Jsoup.parse(html)
        for (cell in doc.select("#train_table tr > td:first-child")) {
            val name = cell.text().lowercase()
            val word = cell.empty().appendElement("div").addClass("f4b")
            for (letter in name) word.appendElement("div").addClass(if (letter == ' ') "c59" else "c5$letter")
        }
        return CharacterSectionsParser.parse(doc, HvRoute.Training, HvWorld.Persistent)
    }

    /** 对同一课程，字体不应影响多级预算，包括名称中的小写介词。无参数。@return Unit。Callers: JUnit。 */
    @Test fun bitmapCourseCanBePriced() {
        val bitmap = bitmapPage("training")
        val rows = bitmap.groups.single().rows
        for (row in idle.groups.single().rows) {
            val target = idle.trainingTargets(row).lastOrNull() ?: continue
            val expected = requireNotNull(idle.trainingPlanForTarget(row, target))
            val other = rows.single { it.title.equals(row.title, ignoreCase = true) }
            assertEquals(row.title, expected, bitmap.trainingPlanForTarget(other, target))
        }
    }

    /** 单级扣费回执中进度和表格可能来自不同字体。无参数。@return Unit。Callers: JUnit。 */
    @Test fun bitmapReceiptRecognizesPaidLevel() {
        val page = bitmapPage("training")
        val row = page.groups.single().rows.single { it.title.equals(boost.course, ignoreCase = true) }
        val submitted = requireNotNull(page.trainingPlanForTarget(row, 301)).next(page)
        assertNotNull(submitted.action)
        val receipt = submitted.plan.next(bitmapPage("training-active"), receipt = true)
        assertNull(receipt.plan.stop)
        assertEquals(301, receipt.plan.expected)
        assertNull(receipt.action)
        assertTrue(receipt.waitSeconds > 0)
        val ongoing = bitmapPage("training-active")
        val current = ongoing.groups.single().rows.single { it.title == boost.course }
        assertEquals(302..493, ongoing.trainingTargets(current))
        assertEquals(active.trainingEstimate(boost), ongoing.trainingPlanForTarget(current, 302)?.budget)
    }

    /** 授权后切换字体，应能核实同一门课程。无参数。@return Unit。Callers: JUnit。 */
    @Test fun fontChangeKeepsGoal() {
        val saved = running.copy(goal = TrainingGoal("Ability boost", boost.level)).encode()
        val restored = TrainingPlan.decode(saved)
        assertEquals(running, restored)
        val step = restored.next(bitmapPage("training"))
        assertNull(step.plan.stop)
        assertTrue("start_train" to "80" in requireNotNull(step.action).fields)
    }

    /** 目标范围排除已付费等级及达到上限的课程。无参数。@return Unit。Callers: JUnit。 */
    @Test fun targetsExcludeCurrentTrainingAndRespectCap() {
        val row = active.groups.single().rows.single { it.title == boost.course }
        val info = requireNotNull(row.training)
        assertEquals(301..493, idle.trainingTargets(row))
        assertEquals(302..493, active.trainingTargets(row))
        assertEquals(302..302, active.trainingTargets(row.copy(training = info.copy(levelCap = 302))))
        assertTrue(active.trainingTargets(row.copy(training = info.copy(levelCap = 301))).isEmpty())
        assertTrue(idle.trainingTargets(row.copy(training = info.copy(levelCap = 300))).isEmpty())
        assertTrue(idle.trainingTargets(row.copy(training = info.copy(currentLevel = null))).isEmpty())
        assertTrue(active.trainingTargets(active.groups.single().rows.single { it.title == next.course }).isEmpty())
    }

    /** 编辑时在训一级只扣一次，重复确认不会提高目标。无参数。@return Unit。Callers: JUnit。 */
    @Test fun targetReplacesPreviousPlan() {
        val row = idle.groups.single().rows.single { it.title == boost.course }
        val inProgress = active.groups.single().rows.single { it.title == boost.course }
        val first = requireNotNull(idle.trainingPlanForTarget(row, 305))
        val edit = requireNotNull(active.trainingPlanForTarget(inProgress, 305))
        assertEquals(TrainingGoal(boost.course, 305), first.goal)
        assertNull(first.expected)
        assertEquals(first.goal, edit.goal)
        assertEquals(301, edit.expected)
        assertEquals(167_518L, first.budget!! - edit.budget!!)
        assertEquals(edit, active.trainingPlanForTarget(inProgress, 305))
        assertEquals(boost, active.trainingPlanForTarget(inProgress, 302)?.goal)
        assertNull(active.trainingPlanForTarget(inProgress, 301))
        assertNull(idle.trainingPlanForTarget(row, 300))
        assertNull(idle.trainingPlanForTarget(row, 494))
        assertEquals(493, idle.trainingPlanForTarget(row, 493)?.goal?.level)
    }

    /** 已开始的一次不重复计费，满级的目标无费用。无参数。@return Unit。Callers: JUnit。 */
    @Test fun estimateSkipsPaidLevel() {
        assertEquals(1_318_626L, idle.trainingCredits)
        assertEquals(1_183_393L, idle.trainingEstimate(next))
        assertEquals(167_518L, idle.trainingEstimate(boost)!! - active.trainingEstimate(boost)!!)
        assertEquals(0L, active.trainingEstimate(boost.copy(level = 301)))
        assertNull(idle.trainingEstimate(boost.copy(level = 494)))
    }

    /** 核实单项续练、重启恢复和到达目标后停止。无参数。@return Unit。Callers: JUnit。 */
    @Test fun serialSteps() {
        val first = running.next(idle)
        assertTrue("start_train" to "80" in first.action!!.fields)
        assertEquals(1_832_482L, first.plan.budget)
        val wait = first.plan.next(active, receipt = true)
        assertNull(wait.action)
        assertTrue(wait.waitSeconds in 7150..7203)
        val restored = TrainingPlan.decode(wait.plan.encode())
        assertEquals(wait.plan, restored)
        assertNull(restored.next(active).action)
        val second = restored.next(updated(301))
        assertTrue("start_train" to "123" in second.action!!.fields)
        assertEquals(302, second.plan.expected)
        val third = second.plan.next(updated(302))
        assertNull(third.action)
        assertEquals(TrainingPlan(), third.plan)
        assertEquals(TrainingPlan(), TrainingPlan(boost, 0).next(updated(302)).plan)
    }

    /** 服务器出现其他课程时撤销授权，不能等待后自动切换。无参数。@return Unit。Callers: JUnit。 */
    @Test fun stopsWhenAnotherCourseIsActive() {
        val other = TrainingPlan(next, 1_500_000)
        val result = other.next(active)
        assertNull(result.action)
        assertEquals(TrainingStop.Interrupted, result.plan.stop)
        assertNull(TrainingPlan.decode(result.plan.encode()).next(idle).action)
        assertEquals(TrainingStop.Interrupted, running.copy(expected = 301).next(idle).plan.stop)
    }

    /** 已确认升级的回执不得直接用于下次提交。无参数。@return Unit。Callers: JUnit。 */
    @Test fun instantReceipt() {
        val result = running.next(idle).plan.next(updated(301), receipt = true)
        assertNull(result.action)
        assertNull(result.plan.expected)
        assertTrue(result.plan.running)
    }

    /** 课程不可用、余额或预算不足时停止续练。无参数。@return Unit。Callers: JUnit。 */
    @Test fun stopsWhenUnavailable() {
        assertEquals(TrainingStop.Funds, running.next(idle.copy(trainingCredits = 100)).plan.stop)
        assertEquals(TrainingStop.Budget, running.copy(budget = 1).next(idle).plan.stop)
        assertEquals(TrainingStop.Unavailable, running.next(idle.copy(trainingCredits = null)).plan.stop)
        val blocked = running.copy(goal = TrainingGoal("Quartermaster", 16))
        assertEquals(TrainingStop.Unavailable, blocked.next(idle.copy(trainingCredits = 5_000_000)).plan.stop)
        assertEquals(TrainingStop.Unavailable, running.copy(goal = boost.copy(level = 494)).next(idle).plan.stop)
    }

    /** 检查表单只接受训练页的单一开始动作，不接受混入的取消或跨页面请求。无参数。@return Unit。Callers: JUnit。 */
    @Test fun rejectsMismatchedForms() {
        val group = idle.groups.single()
        val row = group.rows.single { it.title == boost.course }
        val action = row.actions.single()
        val bad = listOf(action.copy(method = "GET"), action.copy(url = HvRoute.Character.url(HvWorld.Persistent)),
            action.copy(fields = listOf("start_train" to "80", "cancel_train" to "1")),
            action.copy(fields = action.fields + ("start_train" to "70")))
        for (invalid in bad) {
            val page = idle.copy(groups = listOf(group.copy(rows = listOf(row.copy(actions = listOf(invalid))))))
            val result = running.next(page)
            assertEquals(TrainingStop.Unavailable, result.plan.stop)
            assertNull(result.action)
        }
    }

    /** 名称拼写接近但课程不同或同名行不唯一时，禁止推断扣款目标。无参数。@return Unit。Callers: JUnit。 */
    @Test fun ambiguousOrUnknownCourseCannotAuthorizePayment() {
        val html = requireNotNull(javaClass.getResource("/character-sections/training.html")).readText()
        for (name in listOf("Ability boost", "Ability Boost II")) {
            val page = CharacterSectionsParser.parse(html.replace("Assimilator", name), HvRoute.Training, HvWorld.Persistent)
            val goal = if (name.endsWith("II")) TrainingGoal(name, 12) else boost
            assertNull(page.trainingEstimate(goal))
            if (goal == boost) assertNull(running.next(page).action)
        }
    }

    /** 未确认结果或外部取消不能重发；停止状态跨重启保留。无参数。@return Unit。Callers: JUnit。 */
    @Test fun cancellationAndUnknownReceiptStop() {
        val submitted = running.next(idle).plan
        val rejected = submitted.next(idle, receipt = true).plan
        assertEquals(TrainingStop.Unconfirmed, rejected.stop)
        assertNull(TrainingPlan.decode(rejected.encode()).next(idle).action)
        val cancelled = submitted.next(active, receipt = true).plan.next(idle)
        assertEquals(TrainingStop.Interrupted, cancelled.plan.stop)
        assertFalse(cancelled.plan.running)
        assertNull(cancelled.action)
    }
}
