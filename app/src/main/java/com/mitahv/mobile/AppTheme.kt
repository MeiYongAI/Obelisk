package com.mitahv.mobile

import android.os.Build
import androidx.compose.animation.core.tween
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamicColorScheme
import com.materialkolor.ktx.animateColorScheme
import com.mitahv.mobile.model.AppAppearance
import com.mitahv.mobile.model.AppFont
import com.mitahv.mobile.model.ColorStyle

internal val LocalFloatingBar = compositionLocalOf { false }
internal val LocalNavigationIconsOnly = compositionLocalOf { false }
internal val LocalFadeTabs = compositionLocalOf { false }

/** Builds all Material color roles for one brightness, keeping the system palette intact in standard mode.
 * @param seed Int opaque ARGB chosen from the palette. @param style ColorStyle for tonal generation.
 * @param dark Boolean selecting dark roles. @param pureBlack Boolean requesting a black dark canvas.
 * @param system ColorScheme? supplied by Android for wallpaper colors only.
 * @return ColorScheme for the UI, previews and floating battle controls.
 * Callers: rememberAppColors, ThemeColorTest.
 */
internal fun appColors(seed: Int, style: ColorStyle, dark: Boolean, pureBlack: Boolean, system: ColorScheme?): ColorScheme {
    val colors = if (system != null && style == ColorStyle.Standard) system else dynamicColorScheme(
        seedColor = system?.primary ?: Color(seed), isDark = dark, style = when (style) {
            ColorStyle.Standard -> PaletteStyle.TonalSpot
            ColorStyle.Vivid -> PaletteStyle.Vibrant
            ColorStyle.Muted -> PaletteStyle.Neutral
        },
    )
    return if (pureBlack && dark) colors.copy(background = Color.Black, surface = Color.Black,
        surfaceDim = Color.Black, surfaceContainerLowest = Color.Black) else colors
}

/** Caches the palette independently of navigation, font and tab preferences.
 * @param settings AppAppearance containing the seed and generation options. @param dark Boolean brightness.
 * @return ColorScheme matching this configuration. Callers: ObeliskApp and ThemeModePreviews.
 */
@Composable
internal fun rememberAppColors(settings: AppAppearance, dark: Boolean): ColorScheme {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val system = remember(context, configuration, settings.dynamic, dark) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.dynamic) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else null
    }
    return remember(settings.seed, settings.style, settings.pureBlack, dark, system) {
        appColors(settings.seed, settings.style, dark, settings.pureBlack, system)
    }
}

/** Applies appearance changes without creating another game composition or changing display density.
 * @param settings AppAppearance selected on this device. @param colors ColorScheme for the current brightness.
 * @param icons BattleIcons image loader for the active world. @param content Composable () -> Unit live UI.
 * @return Unit. Callers: ObeliskApp.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ObeliskTheme(settings: AppAppearance, colors: ColorScheme, icons: BattleIcons, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    val density = remember(base, settings.textPercent) {
        if (settings.textPercent == 100) base else Density(base.density, base.fontScale * settings.textPercent / 100f)
    }
    val typography = remember(settings.font) {
        when (settings.font) {
            AppFont.System -> Typography()
            AppFont.Serif -> Typography(fontFamily = FontFamily.Serif)
            AppFont.Mono -> Typography(fontFamily = FontFamily.Monospace)
        }
    }
    val motion = remember { MotionScheme.expressive() }
    CompositionLocalProvider(LocalBattleIcons provides icons, LocalDensity provides density,
        LocalFloatingBar provides settings.floatingBar, LocalNavigationIconsOnly provides settings.iconsOnly,
        LocalFadeTabs provides settings.fadeTabs) {
        MaterialExpressiveTheme(colorScheme = animateColorScheme(colors, { tween(240) }),
            motionScheme = motion, typography = typography) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
        }
    }
}
