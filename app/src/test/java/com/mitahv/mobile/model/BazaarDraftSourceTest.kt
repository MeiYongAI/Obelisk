package com.mitahv.mobile.model

import com.mitahv.mobile.gameNumber
import org.junit.Assert.*
import org.junit.Test

class BazaarDraftSourceTest {
    private val market = HvRoute.Market.url(HvWorld.Persistent)
    private val field = BazaarSectionsField("filter", "Stock", "1", kind = "checkbox")
    private val action = NativeAction(market, label = "Apply", fields = listOf("token" to "one", "itemid" to "1"))
    private val form = BazaarSectionsForm("stock", "Stock", listOf(field), listOf(action))
    private val page = BazaarSectionsPage(HvRoute.Market, forms = listOf(form))

    /** 验证同一响应复用只读数据，新表单、世界或交易目标独立校验。
     * 无参数。@return Unit，无返回值。Callers: JUnit 通过 Test 注解执行。
     */
    @Test fun snapshotFollowsResponse() {
        val source = page.draftSource
        assertSame(source, page.draftSource)
        assertNotSame(source, page.copy().draftSource)
        assertEquals(mapOf("stock/filter" to ""), source.initialValues)
        val rotated = action.copy(fields = listOf("token" to "two", "itemid" to "1"))
        val next = page.copy(forms = listOf(form.copy(actions = listOf(rotated))))
        assertEquals(source.snapshot, next.draftSource.snapshot)
        assertSame(rotated, next.forms.single().actions.single())
        val changed = listOf(
            form.copy(fields = listOf(field.copy(checked = true))),
            form.copy(actions = listOf(action.copy(url = HvRoute.Market.url(HvWorld.Isekai)))),
            form.copy(actions = listOf(action.copy(fields = listOf("itemid" to "2")))),
            form.copy(attachments = listOf(BazaarSectionsEntry("attachment", "Item", action = action))),
        )
        changed.forEach { assertNotEquals(source.snapshot, page.copy(forms = listOf(it)).draftSource.snapshot) }
    }

    /** 验证邮件和军械库按原始字段键恢复，忽略无关表单。
     * 无参数。@return Unit，无返回值。Callers: JUnit 通过 Test 注解执行。
     */
    @Test fun editorUsesOnlyItsOwnFields() {
        val mail = form.copy(key = "mail", validation = "mail", fields = listOf(BazaarSectionsField("body", "Body", "text")))
        val armory = form.copy(key = "armory", fields = listOf(field.copy(name = "eqids[]", key = "eq-1")))
        val forms = listOf(form, mail, armory)
        val letter = BazaarSectionsPage(HvRoute.MoogleMail, forms = forms).draftSource
        val selection = BazaarSectionsPage(HvRoute.Armory, forms = forms).draftSource
        assertSame(mail, letter.form)
        assertEquals(mapOf("body" to "text"), letter.initialValues)
        assertSame(armory, selection.form)
        assertEquals(mapOf("eq-1" to ""), selection.initialValues)
    }

    /** 相同附件位置的不同物品或数量不能共用定价草稿。无参数。@return Unit。Callers: JUnit。
     */
    @Test fun mailDraftTracksAttachmentIdentityAndCount() {
        val item = BazaarSectionsEntry("attached-0", "Potion", mailStockKey = "attach-item-1", mailCount = 3)
        val group = BazaarSectionsGroup("附件", listOf(item))
        val letter = BazaarSectionsPage(HvRoute.MoogleMail, sections = listOf(group))
        for (replacement in listOf(item.copy(mailStockKey = "attach-item-2"), item.copy(mailCount = 2))) {
            val other = letter.copy(sections = listOf(group.copy(entries = listOf(replacement))))
            assertNotEquals(letter.draftSource.snapshot, other.draftSource.snapshot)
        }
    }

    /** 核对连续显示的价格、库存和负数始终使用相同分组。
     * 无参数。@return Unit，无返回值。Callers: JUnit 通过 Test 注解执行。
     */
    @Test fun repeatedGameNumbers() {
        assertEquals("1,234,567", gameNumber(1234567L))
        assertEquals("0", gameNumber(0L))
        assertEquals("-1,000", gameNumber(-1000L))
        assertEquals("9,223,372,036,854,775,807", gameNumber(Long.MAX_VALUE))
    }
}
