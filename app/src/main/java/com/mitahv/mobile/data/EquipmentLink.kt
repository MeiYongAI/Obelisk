package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** A validated public equipment URL, independent of the currently selected world and site. */
internal class EquipmentLink private constructor(val url: HttpUrl, val world: HvWorld, val site: HvSite) {
    companion object {
        private val equipmentPath = Regex("""/(isekai/)?equip/[1-9][0-9]*/[a-zA-Z0-9]+/?""")
        private val sharedUrls = Regex("""https://[^\s<>"\[\]（）【】，。；！？]+""", RegexOption.IGNORE_CASE)

        /** 用当前页面的站点和世界生成公开装备地址，移除页面查询参数。
         * @param page HttpUrl，装备所在的游戏页面。
         * @param id String?，装备编号。@param record JSONObject?，该编号对应的装备记录。
         * @return EquipmentLink?，缺少有效的公开标识或来源不受支持时为空。
         * Callers: equippedProfileLink、EquipmentReadoutParser.parseRecord、BazaarSectionsParser.Page.equipmentDetail。
         */
        fun fromRecord(page: HttpUrl, id: String?, record: JSONObject?): EquipmentLink? {
            val key = record?.opt("k") as? String ?: return null
            if (id.isNullOrBlank() || key.isBlank() || HvWorld.entries.none { it.containsUrl(page) }) return null
            val url = page.newBuilder().query(null).addPathSegment("equip").addPathSegment(id).addPathSegment(key).build()
            return parse(url.toString())
        }

        /** Resolves the world and removes URL decorations before requesting the public detail page.
         * @param text Absolute HTTPS URL entered by the user or supplied by Android.
         * @return Validated [EquipmentLink], or null for a non-equipment address.
         * Callers: MainActivity.receiveExternalIntent, fromRecord, fromSharedText, ClipData.equipmentLink and ObeliskApp.
         */
        fun parse(text: String): EquipmentLink? {
            val url = text.trim().toHttpUrlOrNull() ?: return null
            val site = HvSite.entries.find { it.host == url.host } ?: return null
            if (url.scheme != "https" || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
            val path = equipmentPath.matchEntire(url.encodedPath) ?: return null
            val world = if (path.groups[1] == null) HvWorld.Persistent else HvWorld.Isekai
            if (url.host != world.baseUrl(site).host) return null
            val target = url.newBuilder().encodedPath(url.encodedPath.trimEnd('/')).query(null).fragment(null).build()
            return EquipmentLink(target, world, site)
        }

        /** Extracts an official equipment URL from shared plain text or a forum link.
         * @param text String containing shared text or BBCode.
         * @return First supported equipment link, or null. Callers: MainActivity.receiveExternalIntent, ClipData.equipmentLink and EquipmentLinkDialog.
         */
        fun fromSharedText(text: String): EquipmentLink? = sharedUrls.findAll(text).firstNotNullOfOrNull {
            parse(it.value.trimEnd('.', ',', ';', ':', ')', ']', '。', '，', '！'))
        }
    }
}
