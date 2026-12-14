package com.mitahv.mobile.data

import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** A validated public equipment URL, independent of the currently selected world and site. */
internal class EquipmentLink private constructor(val url: HttpUrl, val world: HvWorld, val site: HvSite) {
    companion object {
        private val equipmentPath = Regex("""/(isekai/)?equip/[1-9][0-9]*/[a-zA-Z0-9]+/?""")
        private val sharedUrls = Regex("""https://[^\s<>"（）【】，。；！？]+""", RegexOption.IGNORE_CASE)

        /** Resolves the world and removes URL decorations before requesting the public detail page.
         * @param text Absolute HTTPS URL entered by the user or supplied by Android.
         * @return Validated [EquipmentLink], or null for a non-equipment address.
         * Callers: MainActivity.receiveExternalIntent, fromSharedText, ClipData.equipmentLink and ObeliskApp.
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

        /** Extracts an official equipment URL from the title and text shared by another app.
         * @param text Shared plain text, optionally containing surrounding prose.
         * @return First supported equipment link, or null. Callers: MainActivity.receiveExternalIntent, ClipData.equipmentLink and EquipmentLinkDialog.
         */
        fun fromSharedText(text: String): EquipmentLink? = sharedUrls.findAll(text).firstNotNullOfOrNull {
            parse(it.value.trimEnd('.', ',', ';', ':', ')', ']', '。', '，', '！'))
        }
    }
}
