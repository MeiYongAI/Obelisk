package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import java.io.IOException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** 使用两份独立、令牌随操作变化的写信表单验证发信顺序，不连接游戏服务器。 */
class MailDeliveryTest {
    private val source = HvWorld.Isekai
    private val main = HvWorld.Persistent
    private val order = MailOrder(mapOf("message_to_name" to " Test User ", "message_subject" to "Sale",
        "message_body" to "Line 1\nLine 2"), mapOf("attach-item-11191" to MailLine(3, "4.25")), 13, true)
    private val calls = mutableListOf<String>()
    private var stage = MailStage.Checking
    private val stock = mutableMapOf<HvWorld, String>()
    private val amounts = mutableMapOf<HvWorld, Long>()
    private var funds = 200
    private val revisions = mutableMapOf<HvWorld, Int>()

    /** 生成当前草稿。@param world HvWorld 目标世界。@param subject String 已保存主题。
     * @return HvPageResponse 写信页。Callers: run、post。
     */
    private fun draft(world: HvWorld, subject: String = ""): HvPageResponse {
        val url = HvRoute.MoogleMail.url(world).newBuilder().setQueryParameter("filter", "new").build()
        val items = stock[world].orEmpty()
        val count = org.jsoup.Jsoup.parseBodyFragment(items).body().childrenSize()
        val html = """<div id=mmail_outer><script>var attach_cod=${amounts[world] ?: 0};var send_cost=10;var attach_count=$count;</script>
            <form id=mailform method=post><input type=hidden name=mmtoken value='$world-${revisions[world] ?: 0}'>
            <input name=message_to_name><input name=message_subject value='$subject'><textarea name=message_body></textarea>
            <img onclick='mooglemail.mmail_send()'></form><div id=mmail_attachlist>$items</div>
            <input id=newcod maxlength=9><img onclick='mooglemail.set_cod()'>
            <div id=mmail_attachcredits><div>Current Funds: $funds Credits</div><img onclick='mooglemail.apply_attachment()'></div>
            <div id=mmail_attachitem><div id=item><table><tr><td><div onclick='mooglemail.set_mooglemail_item(11191)'>Health Draught</div></td>
            <td>25</td></tr><tr><td><div onclick='mooglemail.set_mooglemail_item(30016)'>ManBearPig Tail</div></td>
            <td>10</td></tr></table></div></div></div>"""
        return HvPageResponse(html, url)
    }

    /** 检查操作的世界、令牌、金额和文本，并更新测试草稿。
     * @param world HvWorld 目标世界。@param action NativeAction 请求。@return HvPageResponse 服务端响应。Callers: run。
     */
    private fun post(world: HvWorld, action: NativeAction): HvPageResponse {
        val fields = action.fields.toMap()
        val revision = revisions[world] ?: 0
        assertTrue(world.containsUrl(action.url))
        assertEquals("$world-$revision", fields["mmtoken"])
        assertEquals(order.values["message_body"], fields["message_body"])
        revisions[world] = revision + 1
        when (action.mailOperation) {
            "attach_add" -> if (world == main) {
                assertEquals("credits", fields["select_pane"])
                assertEquals("1", fields["select_count"])
                stock[world] = "<div>1 Credits</div>"
            } else {
                val id = fields.getValue("select_item")
                val name = mapOf("11191" to "Health Draught", "30016" to "ManBearPig Tail").getValue(id)
                val count = fields.getValue("select_count")
                stock[world] = stock[world].orEmpty() + "<div><div id=item_$id>${count}x $name</div></div>"
            }
            "attach_cod" -> amounts[world] = fields.getValue("action_value").toLong()
            "send" -> {
                assertEquals("Test User", fields["message_to_name"])
                return HvPageResponse("<div id=messagebox_inner><p>Your message has been sent.</p></div>", action.url)
            }
            else -> error("Unexpected action")
        }
        return draft(world)
    }

    /** 驱动发送并注入指定故障。@param plan MailOrder 待测计划。@param occupied Boolean 主世界是否有草稿。
     * @param fail String? 模拟失败阶段。@return Unit。Callers: 本类流程测试。
     */
    private fun run(plan: MailOrder = order, occupied: Boolean = false, fail: String? = null) {
        val response = draft(source)
        val initial = BazaarSectionsParser.parse(response.html, HvRoute.MoogleMail, source, response.url)
        runBlocking {
            deliverMail(source, initial, plan, read = { world ->
                if (fail == "swapped" && stage == MailStage.Billed) stock[source] = "<div>999 Credits</div>"
                if (fail == "unexpected" && world == source) stock[source] = "<div>1 Credits</div>"
                val edited = occupied || (fail == "concurrent" && calls.isNotEmpty())
                draft(world, if (world == main && edited) "Existing" else "")
            },
                post = { world, action ->
                    val name = "$world/${action.mailOperation}"
                    calls += name
                    if (name == fail) throw IOException("Interrupted")
                    if (fail == "unchanged") draft(world) else if (fail == "rejected" && action.mailOperation == "send")
                        HvPageResponse("<p>Your message has been sent.</p>", action.url) else post(world, action)
                }, progress = { stage = it })
        }
    }

    /** 验证两封信的顺序和单次计费。无参数。@return Unit。Callers: JUnit。 */
    @Test fun crossWorldChargesOnceBeforeShipping() {
        run()
        assertEquals(listOf("Isekai/attach_add", "Persistent/attach_add", "Persistent/attach_cod", "Persistent/send", "Isekai/send"), calls)
        assertEquals(mapOf(main to 13L), amounts)
        assertEquals(MailStage.Sent, stage)
    }

    /** 验证本世界收款只发一封信。无参数。@return Unit。Callers: JUnit。 */
    @Test fun sameWorldHasOneSend() {
        run(order.copy(persistent = false))
        assertEquals(listOf("Isekai/attach_add", "Isekai/attach_cod", "Isekai/send"), calls)
        assertEquals(mapOf(source to 13L), amounts)
    }

    /** 草稿冲突必须在第一项写操作前停止。无参数。@return Unit。Callers: JUnit。 */
    @Test fun refusesExistingDraft() {
        assertThrows(MailDraftOccupied::class.java) { run(occupied = true) }
        assertTrue(calls.isEmpty())
    }

    /** 发货中断不能再次寄出收款信。无参数。@return Unit。Callers: JUnit。 */
    @Test fun shippingFailureIsNotRetried() {
        assertThrows(IOException::class.java) { run(fail = "Isekai/send") }
        assertEquals(MailStage.Billed, stage)
        assertEquals(1, calls.count { it == "Persistent/send" })
        assertEquals(1, calls.count { it == "Isekai/send" })
    }

    /** 服务器未加附件时不能继续收款。无参数。@return Unit。Callers: JUnit。 */
    @Test fun refusesUnchangedAttachmentResponse() {
        assertThrows(MailDraftChanged::class.java) { run(fail = "unchanged") }
        assertEquals(listOf("Isekai/attach_add"), calls)
    }

    /** 仅凭正文中存在成功文本不能发货。无参数。@return Unit。Callers: JUnit。 */
    @Test fun refusesUnconfirmedPayment() {
        assertThrows(MailSendUnconfirmed::class.java) { run(fail = "rejected") }
        assertEquals(MailStage.Billing, stage)
        assertFalse("Isekai/send" in calls)
    }

    /** 多种道具逐行向上取整，再合并到一张收款信。无参数。@return Unit。Callers: JUnit。 */
    @Test fun multipleItemsUseSeparateRounding() {
        run(order.copy(lines = order.lines + ("attach-item-30016" to MailLine(2, "2.1")), amount = 18))
        assertEquals(2, calls.count { it == "Isekai/attach_add" })
        assertEquals(18L, amounts[main])
        assertEquals(1, calls.count { it == "Persistent/send" })
    }

    /** 若主世界余额不够支付邮费及附件，不修改异世界草稿。无参数。@return Unit。Callers: JUnit。 */
    @Test fun insufficientFundsAbortBeforeAttachment() {
        funds = 10
        assertThrows(MailFundsInsufficient::class.java) { run() }
        assertTrue(calls.isEmpty())
    }

    /** 异世界准备附件期间主世界发生编辑，不得覆盖。无参数。@return Unit。Callers: JUnit。 */
    @Test fun rechecksBillingDraftAfterAttaching() {
        assertThrows(MailDraftOccupied::class.java) { run(fail = "concurrent") }
        assertEquals(listOf("Isekai/attach_add"), calls)
    }

    /** 禁止空发货单收款或按不存在的条目计费。无参数。@return Unit。Callers: JUnit。 */
    @Test fun refusesMissingLines() {
        assertThrows(MailDraftChanged::class.java) { run(order.copy(lines = emptyMap())) }
        assertThrows(MailDraftChanged::class.java) { run(order.copy(lines = mapOf("attached-1" to MailLine(1, "13")))) }
        assertTrue(calls.isEmpty())
    }

    /** 已有到付必须在跨世界收款之前清零。无参数。@return Unit。Callers: JUnit。 */
    @Test fun clearsPreviousCharge() {
        amounts[source] = 200
        run()
        assertEquals(0L, amounts[source])
        assertEquals("Isekai/attach_cod", calls[1])
        assertEquals(13L, amounts[main])
    }

    /** 未确认的本世界发信也不应重试或写入历史。无参数。@return Unit。Callers: JUnit。 */
    @Test fun noReceiptForPlainMail() {
        assertThrows(MailSendUnconfirmed::class.java) {
            run(order.copy(lines = emptyMap(), amount = 0, persistent = false), fail = "rejected")
        }
        assertEquals(MailStage.Sending, stage)
        assertEquals(listOf("Isekai/send"), calls)
    }

    /** 主世界收款后发货草稿若被替换，应中止且不能重复收款。无参数。@return Unit。Callers: JUnit。 */
    @Test fun rechecksShipmentAfterBilling() {
        assertThrows(MailDraftChanged::class.java) { run(fail = "swapped") }
        assertEquals(MailStage.Billed, stage)
        assertEquals(1, calls.count { it == "Persistent/send" })
        assertFalse("Isekai/send" in calls)
    }

    /** 纯文本发信也必须拦截其他设备新加入的附件。无参数。@return Unit。Callers: JUnit。 */
    @Test fun refusesUnexpectedItemsOnPlainMail() {
        assertThrows(MailDraftChanged::class.java) {
            run(order.copy(lines = emptyMap(), amount = 0, persistent = false), fail = "unexpected")
        }
        assertTrue(calls.isEmpty())
    }

    /** 验证向上取整、非法单价、数量和金额边界。无参数。@return Unit。Callers: JUnit。 */
    @Test fun exactDecimalPricesAndLimits() {
        assertEquals(13L, MailLine(3, "4.25").subtotal)
        assertEquals(10L, MailLine(100, "0.1").subtotal)
        assertNull(MailLine(Long.MAX_VALUE, "99").subtotal)
        assertNull(MailLine(1, "-1").subtotal)
        assertNull(MailLine(1, "1,000").subtotal)
        assertNull(MailLine(0, "").subtotal)
        assertThrows(IllegalArgumentException::class.java) { run(order.copy(amount = 9)) }
        assertThrows(MailDraftChanged::class.java) { run(order.copy(lines = mapOf("attach-item-11191" to MailLine(26, "0.5")))) }
        assertTrue(calls.isEmpty())
    }
}
