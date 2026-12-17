package com.mitahv.mobile.model

import java.security.MessageDigest

/** 当前响应的只读草稿来源。可编辑字段仍由各页面独立持有。 */
internal class BazaarDraftSource(page: BazaarSectionsPage) {
    val form = when (page.route) {
        HvRoute.MoogleMail -> page.forms.firstOrNull { it.validation == "mail" }
        HvRoute.Armory -> page.forms.firstOrNull { form -> form.armoryStatFusion != null || form.fields.any { it.name == "eqids[]" } }
        else -> null
    }
    val initialValues = when (page.route) {
        HvRoute.MoogleMail -> form?.fields?.associate { it.key to it.value }.orEmpty()
        HvRoute.Armory -> form?.fields?.associate { it.key to it.initialValue }.orEmpty()
        else -> buildMap {
            page.forms.forEach { form -> form.fields.forEach { put("${form.key}/${it.key}", it.initialValue) } }
        }
    }
    val snapshot = bazaarDraftSnapshot(page, initialValues)
}

private val BazaarSectionsField.initialValue: String
    get() = if (kind == "checkbox" && !checked) "" else value

/** 将草稿绑定到响应中的操作地址、字段和条目，排除轮换的令牌。
 * @param page BazaarSectionsPage，当前页面响应。
 * @param initialValues Map<String, String>，页面字段的初始值。
 * @return String，按字段长度分隔的 SHA-256 十六进制摘要。
 * Callers: BazaarDraftSource.kt:BazaarDraftSource。
 */
private fun bazaarDraftSnapshot(page: BazaarSectionsPage, initialValues: Map<String, String>): String {
    val digest = MessageDigest.getInstance("SHA-256")
    /** 追加带字节长度的字段。
     * @param value String，字段内容。@return Unit，无返回值。Callers: bazaarDraftSnapshot、addAction、addEntry。
     */
    fun add(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        digest.update(bytes.size.toString().toByteArray(Charsets.UTF_8))
        digest.update(0.toByte())
        digest.update(bytes)
    }
    /** 记录操作地址、方法和非令牌字段。
     * @param action NativeAction，页面操作。@return Unit，无返回值。Callers: bazaarDraftSnapshot、addEntry。
     */
    fun addAction(action: NativeAction) {
        add(action.url.toString())
        add(action.method)
        action.fields.filterNot { it.first.contains("token", ignoreCase = true) }
            .forEach { (name, value) -> add(name); add(value) }
    }
    /** 记录条目标识和可用操作。
     * @param entry BazaarSectionsEntry，列表项或附件。@return Unit，无返回值。Callers: bazaarDraftSnapshot。
     */
    fun addEntry(entry: BazaarSectionsEntry) {
        add(entry.key)
        if (page.route == HvRoute.MoogleMail) {
            add(entry.mailStockKey ?: entry.title)
            add(entry.mailCount.toString())
            add(entry.mailProtected.toString())
        }
        entry.action?.let(::addAction)
        entry.quantity?.action?.let(::addAction)
        entry.choices.forEach(::addAction)
    }
    add(page.route.name)
    page.mail?.cod?.let { add(it.toString()) }
    page.forms.forEach { form ->
        add(form.key)
        form.actions.forEach(::addAction)
        form.attachments.forEach(::addEntry)
        form.fields.forEach { field -> add(field.key); add(field.name); add(field.kind); add(field.value) }
    }
    initialValues.toSortedMap().forEach { (name, value) -> add(name); add(value) }
    page.links.forEach { addAction(it.action) }
    page.actions.forEach(::addAction)
    page.sections.forEach { it.entries.forEach(::addEntry) }
    return digest.digest().joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
}
