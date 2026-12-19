package com.mitahv.mobile

import android.os.Build
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.view.WindowCompat
import com.mitahv.mobile.model.AppThemeMode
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal val LocalFloatingBar = compositionLocalOf { false }
internal val LocalNavigationIconsOnly = compositionLocalOf { false }
internal val LocalFadeTabs = compositionLocalOf { false }

/** Builds all Material color roles for one brightness, keeping the system palette intact in standard mode.
 * @param seed Int opaque ARGB chosen from the palette. @param style ColorStyle for tonal generation.
 * @param dark Boolean selecting dark roles. @param pureBlack Boolean requesting a black dark canvas.
 * @param system ColorScheme? supplied by Android for wallpaper colors only.
 * @return ColorScheme for the UI, previews and floating battle controls.
 * Callers: StylePalettes, ThemeColorTest.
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

/** Lazily shares the three styles for a single brightness without blocking on background preparation.
 * @param seed Int opaque ARGB used when the system palette is absent.
 * @param dark Boolean selecting dark roles. @param pureBlack Boolean selecting black dark surfaces.
 * @param system ColorScheme? from Android wallpaper colors.
 * Callers: rememberStylePalettes.
 */
internal class StylePalettes(seed: Int, val dark: Boolean, pureBlack: Boolean, system: ColorScheme?) {
    private val styles = ColorStyle.entries.associateWith { style ->
        lazy(LazyThreadSafetyMode.PUBLICATION) { appColors(seed, style, dark, pureBlack, system) }
    }

    /** Resolves one style and shares its generated roles with the app and preview.
     * @param style ColorStyle to display or prepare.
     * @return ColorScheme for this brightness. Callers: ObeliskApp, ObeliskTheme, rememberAppColors and PageNavigationTest.themeStyleUsesSharedPaletteWithoutReplacingContent.
     */
    operator fun get(style: ColorStyle): ColorScheme = styles.getValue(style).value
}

private val LocalActivePalettes = compositionLocalOf<StylePalettes?> { null }

/** Resolve the selected brightness and keep the system bars in sync on both startup and game pages.
 * @param theme Device appearance. @param window Activity window.
 * @return Palettes for the active brightness. Callers: ObeliskApp.
 */
@Composable
internal fun rememberWindowPalettes(theme: AppAppearance, window: Window): StylePalettes {
    val dark = when (theme.mode) {
        AppThemeMode.System -> isSystemInDarkTheme()
        AppThemeMode.Light -> false
        AppThemeMode.Dark -> true
    }
    LaunchedEffect(window, dark) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    return rememberStylePalettes(theme, dark)
}

/** Keeps the palettes scoped to one seed, brightness and wallpaper configuration.
 * @param settings AppAppearance containing the seed and generation options. @param dark Boolean brightness.
 * @return StylePalettes for this configuration. Callers: rememberWindowPalettes, rememberAppColors, BattleProgramScreenTest and PageNavigationTest.
 */
@Composable
internal fun rememberStylePalettes(settings: AppAppearance, dark: Boolean): StylePalettes {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val system = remember(context, configuration, settings.dynamic, dark) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && settings.dynamic) {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else null
    }
    val pureBlack = dark && settings.pureBlack
    return remember(settings.seed, pureBlack, dark, system) {
        StylePalettes(settings.seed, dark, pureBlack, system)
    }
}

/** Shares the active scheme with the matching preview and prepares the remaining styles on demand.
 * @param settings AppAppearance being previewed. @param dark Boolean brightness.
 * @param prepareStyles Boolean enabling background generation for theme previews.
 * @return ColorScheme for this brightness. Callers: ThemeModePreviews, PageNavigationTest and ProxySettingsScreenTest.
 */
@Composable
internal fun rememberAppColors(settings: AppAppearance, dark: Boolean, prepareStyles: Boolean = false): ColorScheme {
    val palettes = LocalActivePalettes.current?.takeIf { it.dark == dark } ?: rememberStylePalettes(settings, dark)
    if (prepareStyles) LaunchedEffect(palettes) {
        withContext(Dispatchers.Default) {
            for (style in ColorStyle.entries) {
                ensureActive()
                palettes[style]
            }
        }
    }
    return palettes[settings.style]
}

/** Applies appearance changes without creating another game composition or changing display density.
 * @param settings AppAppearance selected on this device. @param palettes StylePalettes for the current brightness.
 * @param icons Image loader for the active world, absent before consent. @param content Composable () -> Unit live UI.
 * @return Unit. Callers: ObeliskApp, PageNavigationTest and BattleProgramScreenTest.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ObeliskTheme(settings: AppAppearance, palettes: StylePalettes, icons: BattleIcons?, content: @Composable () -> Unit) {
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
    CompositionLocalProvider(LocalActivePalettes provides palettes, LocalBattleIcons provides icons, LocalDensity provides density,
        LocalFloatingBar provides settings.floatingBar, LocalNavigationIconsOnly provides settings.iconsOnly,
        LocalFadeTabs provides settings.fadeTabs) {
        // Only reset the color transition for a style change. Keep the live screen and selection motion.
        val scheme = key(settings.style) { animateColorScheme(palettes[settings.style], { tween(240) }) }
        MaterialExpressiveTheme(colorScheme = scheme,
            motionScheme = motion, typography = typography) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
        }
    }
}
