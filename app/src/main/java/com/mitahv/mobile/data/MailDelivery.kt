package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import java.math.BigDecimal
import java.math.RoundingMode
import org.jsoup.Jsoup

internal const val MAIL_MAX_COD = 999_999_999L
internal val BazaarSectionsPage.mailAttached get() = sections.firstOrNull { it.title == "附件" }?.entries.orEmpty()
internal val NativeAction.mailOperation get() = fields.firstOrNull { it.first == "action" }?.second

/** 编辑器中的数量和十进制单价。每项单独向上取整，避免浮点误差。 */
internal data class MailLine(val count: Long, val price: String) : java.io.Serializable {
    val subtotal: Long? get() {
        if (count < 1 || price.length > 20 || !decimal.matches(price)) return null
        if (price.isEmpty()) return 0
        val result = BigDecimal(price).multiply(BigDecimal.valueOf(count)).setScale(0, RoundingMode.CEILING)
        return if (result > BigDecimal.valueOf(MAIL_MAX_COD)) null else result.longValueExact()
    }
    private companion object { val decimal = Regex("""(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)?""") }
}

/** 已确认的邮件。附件标识仅用于从服务端最新表单重新匹配控件。 */
internal data class MailOrder(val values: Map<String, String>, val lines: Map<String, MailLine>,
    val amount: Long, val persistent: Boolean) {
    val recipient get() = values.getValue("message_to_name").trim()
    val additions = lines.filterKeys { it.startsWith("attach-") }
}

/** 只要任何一封信结果不明确就停止，调用方根据阶段提示用户核查。 */
internal enum class MailStage { Checking, Attaching, Billing, Billed, Sending, Sent }
internal class MailFundsInsufficient : IllegalStateException()
internal class MailDraftOccupied : IllegalStateException()
internal class MailDraftChanged : IllegalStateException()
internal class MailSendUnconfirmed(val notices: List<String>) : IllegalStateException()

/** 按已附加条目的稳定标识汇总，数量变化或意外附件均不得继续发送。
 * @receiver BazaarSectionsPage 正在编辑的邮件。无参数。@return Map<String, Long> 附件数量。
 * Callers: deliverMail、attachMailLine、setMailAmount。
 */
private fun BazaarSectionsPage.contents(): Map<String, Long> {
    if (mail?.mode != MailViewMode.Compose || mail.attachmentCount?.let { it != mailAttached.size.toLong() } == true)
        throw MailDraftChanged()
    return mailAttached.groupingBy { it.mailStockKey ?: it.title }.fold(0L) { total, item -> Math.addExact(total, item.mailCount) }
}

/** 读取当前页面上唯一的发送表单，拒绝无效的操作或缺失的表单令牌。
 * @receiver BazaarSectionsPage 写信页。无参数。@return BazaarSectionsForm 邮件表单。
 * Callers: deliverMail、attachMailLine、setMailAmount、sendMailForm。
 */
private fun BazaarSectionsPage.composeForm(): BazaarSectionsForm {
    val form = forms.singleOrNull { it.validation == "mail" } ?: throw MailDraftChanged()
    val send = form.actions.singleOrNull { it.mailOperation == "send" } ?: throw MailDraftChanged()
    if (send.method != "POST" || send.fields.toMap()["mmtoken"].isNullOrBlank()) throw MailDraftChanged()
    return form
}

/** 以当前世界的最新表单逐项添加附件，并核对服务端回显。
 * @param world HvWorld 目标世界。@param page BazaarSectionsPage 当前草稿。
 * @param key String 附件键。@param line MailLine 数量与单价。@param expected BazaarSectionsEntry 确认时的候选项。
 * @param values Map<String, String> 随附件保留的草稿正文和地址。
 * @param post 提交当前表单的挂起函数。@return BazaarSectionsPage 添加后的草稿。Callers: deliverMail。
 */
private suspend fun attachMailLine(world: HvWorld, page: BazaarSectionsPage, key: String, line: MailLine,
    expected: BazaarSectionsEntry, values: Map<String, String>, post: suspend (HvWorld, NativeAction) -> HvPageResponse): BazaarSectionsPage {
    val item = page.composeForm().attachments.singleOrNull { it.key == key } ?: throw MailDraftChanged()
    val quantity = item.quantity ?: throw MailDraftChanged()
    if (!item.enabled || item.title != expected.title || item.mailProtected != expected.mailProtected ||
        quantity.action.mailOperation != "attach_add" || line.count !in quantity.minimum..quantity.maximum) throw MailDraftChanged()
    val before = page.contents()
    val updated = post(world, page.composeForm().submit(quantity.submit(line.count), values)).draft(world)
    if (updated.contents() != before + (key to Math.addExact(before[key] ?: 0L, line.count))) throw MailDraftChanged()
    return updated
}

/** 按新表单设置整封邮件的收款额并检查附件没有变化。
 * @param world HvWorld 收款世界。@param page BazaarSectionsPage 当前草稿。@param amount Long 收款额。
 * @param values Map<String, String> 写信表单的可编辑字段。
 * @param post 提交表单的挂起函数。@return BazaarSectionsPage 校验后的草稿。Callers: deliverMail。
 */
private suspend fun setMailAmount(world: HvWorld, page: BazaarSectionsPage, amount: Long,
    values: Map<String, String>, post: suspend (HvWorld, NativeAction) -> HvPageResponse): BazaarSectionsPage {
    if (page.mail?.cod == amount) return page
    val input = page.composeForm().attachments.singleOrNull { it.key == "mail-cod" }?.quantity ?: throw MailDraftChanged()
    if (amount !in input.minimum..input.maximum) throw MailDraftChanged()
    val updated = post(world, page.composeForm().submit(input.submit(amount), values)).draft(world)
    if (updated.mail?.cod != amount || updated.contents() != page.contents()) throw MailDraftChanged()
    return updated
}

/** 按发信控件填写本次收件人、主题和正文，禁止把另一个世界的隐藏字段带入。
 * @receiver BazaarSectionsPage 发送前的草稿。@param order MailOrder 已确认内容。
 * @return NativeAction 当前世界的发送操作。Callers: deliverMail。
 */
private fun BazaarSectionsPage.sendMailForm(order: MailOrder): NativeAction {
    val form = composeForm()
    val send = form.actions.single { it.mailOperation == "send" }
    val fields = form.fields.associateBy { it.key }
    val values = order.values + ("message_to_name" to order.recipient)
    if (form.validationError(send, values) != null || values.any { (key, value) ->
        value.isNotEmpty() && (key !in fields || value.length > (fields[key]?.maxLength ?: Int.MAX_VALUE))
    }) throw MailDraftChanged()
    return form.submit(send, values)
}

/** 解析一次写信页响应。@receiver HvPageResponse 网络响应。@param world HvWorld 当前世界。
 * @return BazaarSectionsPage 仅解析邮件表单。Callers: deliverMail、attachMailLine、setMailAmount。
 */
private fun HvPageResponse.draft(world: HvWorld) = BazaarSectionsParser.parse(html, HvRoute.MoogleMail, world, url)

/** 仅认可官方发信成功提示，避免把 HTTP 200、正文或任意列表作为成功依据。
 * @receiver HvPageResponse 发送响应。无参数。@return Unit；未确认时抛出带服务器提示的异常。Callers: deliverMail。
 */
private fun HvPageResponse.requireSent() {
    val notices = Jsoup.parse(html).select("#messagebox_inner > p").map { it.hvText() }.filter(String::isNotBlank)
    if ("Your message has been sent." !in notices) throw MailSendUnconfirmed(notices)
}

/** 先检查两边草稿，再顺序添加附件和收款。主世界确认发送后才寄异世界物品，不重试或丢弃草稿。
 * @param world HvWorld 发货世界。@param initial BazaarSectionsPage 用户看到的草稿。@param order MailOrder 已确认明细。
 * @param read 读取指定世界最新写信页的挂起函数。@param post 提交指定世界操作的挂起函数。
 * @param progress 回报 MailStage。@return HvPageResponse 发货世界的最后响应。Callers: ObeliskApp.sendMail、MailDeliveryTest。
 */
internal suspend fun deliverMail(world: HvWorld, initial: BazaarSectionsPage, order: MailOrder,
    read: suspend (HvWorld) -> HvPageResponse, post: suspend (HvWorld, NativeAction) -> HvPageResponse,
    progress: (MailStage) -> Unit): HvPageResponse {
    require(order.recipient.isNotBlank() && (order.amount == 0L || order.amount in 10..MAIL_MAX_COD))
    require(!order.persistent || world == HvWorld.Isekai && order.amount > 0)
    val total = order.lines.values.sumOf { requireNotNull(it.subtotal) }
    require(order.lines.values.none { it.price.isNotEmpty() } || total == order.amount)
    val candidates = initial.composeForm().attachments.associateBy { it.key }
    val attached = initial.mailAttached.associateBy { it.key }
    val count = attached.size + order.additions.size
    if (count > (initial.mail?.attachmentLimit ?: Long.MAX_VALUE) || order.amount > 0 && count == 0) throw MailDraftChanged()
    for ((key, line) in order.lines) {
        if (key in order.additions) {
            val item = candidates[key] ?: throw MailDraftChanged()
            val range = item.quantity ?: throw MailDraftChanged()
            if (!item.enabled || line.count !in range.minimum..range.maximum || range.action.mailOperation != "attach_add")
                throw MailDraftChanged()
        } else if (attached[key]?.mailCount != line.count) throw MailDraftChanged()
    }
    val billingWorld = HvWorld.Persistent
    /** 在异世界操作前及实际收款前分别核实主世界空草稿和可用余额。
     * 无参数。@return BazaarSectionsPage 可用写信页。Callers: deliverMail。
     */
    suspend fun billingDraft(): BazaarSectionsPage {
        val draft = read(billingWorld).draft(billingWorld)
        val form = draft.composeForm()
        if (draft.contents().isNotEmpty() || draft.mail?.cod != 0L || form.fields.any { it.value.isNotEmpty() })
            throw MailDraftOccupied()
        val credit = form.attachments.singleOrNull { it.key == "attach-credits" } ?: throw MailDraftChanged()
        val funds = credit.quantity?.maximum ?: throw MailDraftChanged()
        if (!credit.enabled || funds <= (draft.mail.postage ?: 0L)) throw MailFundsInsufficient()
        draft.sendMailForm(order)
        return draft
    }
    var current = read(world).draft(world)
    if (current.contents() != initial.contents() || current.mail?.cod != initial.mail?.cod ||
        current.draftSource.initialValues != initial.draftSource.initialValues) throw MailDraftChanged()
    current.sendMailForm(order)
    val due = if (order.persistent) 0L else order.amount
    val preparing = order.additions.isNotEmpty() || (current.mail?.cod ?: 0L) != due
    if (order.persistent && preparing) billingDraft()
    for ((key, line) in order.additions) {
        progress(MailStage.Attaching)
        current = attachMailLine(world, current, key, line, candidates.getValue(key), order.values, post)
    }
    if ((current.mail?.cod ?: 0L) != due) {
        progress(MailStage.Attaching)
        current = setMailAmount(world, current, due, order.values, post)
    }
    if (order.persistent) {
        if (current.contents().isEmpty() || current.mail?.cod != 0L) throw MailDraftChanged()
        val billing = billingDraft()
        val credit = billing.composeForm().attachments.single { it.key == "attach-credits" }
        progress(MailStage.Billing)
        val receipt = attachMailLine(billingWorld, billing, credit.key, MailLine(1, ""), credit, order.values, post)
        val priced = setMailAmount(billingWorld, receipt, order.amount, order.values, post)
        post(billingWorld, priced.sendMailForm(order)).requireSent()
        progress(MailStage.Billed)
        // 收款期间另一端可能编辑了发货草稿，核对后只用最新令牌发货。
        val shipment = read(world).draft(world)
        if (shipment.contents() != current.contents() || shipment.mail?.cod != 0L) throw MailDraftChanged()
        current = shipment
    } else progress(MailStage.Sending)
    val response = post(world, current.sendMailForm(order))
    response.requireSent()
    progress(MailStage.Sent)
    return response
}
