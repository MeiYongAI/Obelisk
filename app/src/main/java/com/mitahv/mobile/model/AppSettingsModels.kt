package com.mitahv.mobile.model

enum class AppThemeMode { System, Light, Dark }
internal enum class ColorStyle { Standard, Vivid, Muted }
internal enum class AppFont { System, Serif, Mono }

/** Device-wide appearance. Seed colors are opaque ARGB, text size is relative to the system scale. */
internal data class AppAppearance(
    val mode: AppThemeMode = AppThemeMode.System,
    val dynamic: Boolean = false,
    val seed: Int = DefaultSeed,
    val customColors: List<Int> = emptyList(),
    val style: ColorStyle = ColorStyle.Standard,
    val pureBlack: Boolean = false,
    val floatingBar: Boolean = false,
    val iconsOnly: Boolean = false,
    val fadeTabs: Boolean = false,
    val font: AppFont = AppFont.System,
    val textPercent: Int = 100,
) {
    init {
        require(textPercent in 80..130)
        require(seed ushr 24 == 255 && customColors.all { it ushr 24 == 255 })
    }

    companion object {
        const val DefaultSeed = 0xFF6750A4.toInt()
    }
}
