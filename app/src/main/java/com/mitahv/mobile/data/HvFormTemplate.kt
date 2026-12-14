package com.mitahv.mobile.data

import com.mitahv.mobile.model.NativeAction
import okhttp3.HttpUrl

/** 单份页面响应中已校验的表单地址、方法和按文档顺序读取的初始字段。 */
internal class HvFormTemplate(
    private val url: HttpUrl,
    private val method: String,
    val fields: List<Pair<String, String>>,
) {
    /** 按字段名替换本次操作的参数，保留其他同名控件的顺序，不修改表单。
     * @param label String，操作名称。
     * @param changes List<Pair<String, String>>，需要替换或追加的字段。
     * @param confirmation String?，提交前的确认文字。
     * @return NativeAction，使用当前响应表单的独立操作。
     * Callers: BazaarSectionsParser.Page.post、CharacterSectionsParser.equipment、training、inventory、settings、abilities.action。
     */
    fun action(label: String, changes: List<Pair<String, String>> = emptyList(), confirmation: String? = null): NativeAction {
        val submitted = if (changes.isEmpty()) fields else buildList(fields.size + changes.size) {
            for (field in fields) if (changes.none { it.first == field.first }) add(field)
            addAll(changes)
        }
        return NativeAction(url, method, submitted, label, confirmation)
    }
}
