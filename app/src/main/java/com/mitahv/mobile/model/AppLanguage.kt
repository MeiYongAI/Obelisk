package com.mitahv.mobile.model

import java.util.Locale

enum class AppLanguage(val tag: String) {
    System(""), English("en"), SimplifiedChinese("zh-CN"), Taiwan("zh-TW"), HongKong("zh-HK"), Japanese("ja"), Korean("ko");

    companion object {
        /** Maps Android locale tags including explicit script subtags to a supported UI language.
         * @param tag String? language tag, null or blank for the device setting.
         * @return AppLanguage for the picker or text catalog. Callers: ObeliskApp, ProvideLocalizedText, rememberGalleryText.
         */
        fun fromTag(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return System
            val locale = Locale.forLanguageTag(tag)
            return when (locale.language) {
                "ja" -> Japanese
                "ko" -> Korean
                "zh" -> when {
                    locale.country == "HK" || locale.country == "MO" -> HongKong
                    locale.country == "TW" || locale.script == "Hant" -> Taiwan
                    else -> SimplifiedChinese
                }
                else -> English
            }
        }
    }
}
