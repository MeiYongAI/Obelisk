package com.mitahv.mobile

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.model.AppAppearance
import kotlinx.coroutines.launch

internal val themeSwatches = mapOf(
    AppAppearance.DefaultSeed to R.string.theme_purple, 0xFF4266DB.toInt() to R.string.theme_blue,
    0xFF008FBA.toInt() to R.string.theme_cyan, 0xFF008A76.toInt() to R.string.theme_teal,
    0xFF629442.toInt() to R.string.theme_green, 0xFFD6A12C.toInt() to R.string.theme_amber,
    0xFFE26C29.toInt() to R.string.theme_orange, 0xFFD84D58.toInt() to R.string.theme_red,
    0xFFC45092.toInt() to R.string.theme_pink, 0xFF677C92.toInt() to R.string.theme_slate,
)

/** Hosts the wallpaper choice, presets and saved custom seeds in an adaptive color grid.
 * @param value AppAppearance with the selected seed. @param change (AppAppearance) -> Unit applying the palette.
 * @return Unit. Callers: ThemeScreen.
 */
@Composable
internal fun ThemePalette(value: AppAppearance, change: (AppAppearance) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val wallpaper = remember(context, configuration) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicLightColorScheme(context) else null
    }
    val seeds = themeSwatches.keys + value.customColors
    val items = if (wallpaper != null) listOf(null) + seeds else seeds.toList()
    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().selectableGroup()) {
                val capacity = (maxWidth / 48.dp).toInt().coerceIn(1, 6)
                val columns = if (capacity == 5) 4 else capacity
                Column {
                    (0..items.size).chunked(columns).forEach { slots ->
                        Row(Modifier.fillMaxWidth()) {
                            slots.forEach { index ->
                                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                    if (index == items.size) {
                                        IconButton({ picking = true }, Modifier.size(52.dp)) {
                                            Icon(Icons.Default.Add, stringResource(R.string.theme_custom),
                                                Modifier.background(colors.surfaceContainerHighest, CircleShape).size(36.dp).padding(6.dp))
                                        }
                                    } else {
                                        val seed = items[index]
                                        val label = when {
                                            seed == null -> stringResource(R.string.app_dynamic_color)
                                            seed in themeSwatches -> stringResource(themeSwatches.getValue(seed))
                                            else -> "#%06X".format(seed and 0xFFFFFF)
                                        }
                                        val selected = if (seed == null) value.dynamic else !value.dynamic && seed == value.seed
                                        val paint = if (seed == null) {
                                            val scheme = requireNotNull(wallpaper)
                                            Brush.linearGradient(listOf(scheme.primary, scheme.tertiary, scheme.secondary))
                                        } else SolidColor(Color(seed))
                                        val ink = if (seed == null || Color(seed).luminance() < .18f) Color.White else Color.Black
                                        ThemeSwatch(label, paint, ink, selected, seed == null) {
                                            change(if (seed == null) value.copy(dynamic = true) else value.copy(dynamic = false, seed = seed))
                                        }
                                    }
                                }
                            }
                            if (slots.size < columns) Spacer(Modifier.weight((columns - slots.size).toFloat()))
                        }
                    }
                }
            }
            if (!value.dynamic && value.seed in value.customColors) {
                TextButton({ change(value.copy(seed = AppAppearance.DefaultSeed, customColors = value.customColors - value.seed)) },
                    Modifier.align(Alignment.End)) { Text(stringResource(R.string.theme_remove)) }
            }
        }
    }
    if (picking) CustomColorSheet(if (value.dynamic) colors.primary.toArgb() else value.seed, { picking = false }) { seed ->
        picking = false
        val custom = if (seed in seeds) value.customColors else value.customColors + seed
        change(value.copy(dynamic = false, seed = seed, customColors = custom))
    }
}

/** Renders an accessible seed button, keeping its touch area stable while the ring moves.
 * @param label String spoken color name. @param paint Brush for the swatch. @param ink Color contrasting with the swatch.
 * @param selected Boolean checked state. @param wallpaper Boolean marking Android dynamic colors.
 * @param onSelect () -> Unit applying this choice. @return Unit. Callers: ThemePalette.
 */
@Composable
private fun ThemeSwatch(label: String, paint: Brush, ink: Color, selected: Boolean, wallpaper: Boolean, onSelect: () -> Unit) {
    val scale = animateFloatAsState(if (selected) .83f else 1f, spring(.65f, 410f))
    Box(Modifier.size(52.dp).clip(CircleShape).motionChoice(selected, true, Role.RadioButton, onClick = onSelect)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        if (selected) Spacer(Modifier.size(44.dp).border(2.dp, MaterialTheme.colorScheme.primary, CircleShape))
        Box(Modifier.size(38.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }
            .background(paint, CircleShape).border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = .3f), CircleShape),
            contentAlignment = Alignment.Center) {
            if (wallpaper || selected) Icon(if (wallpaper) Icons.Default.Colorize else Icons.Default.Check, null,
                Modifier.size(22.dp), tint = ink)
        }
    }
}

/** Edits an opaque RGB seed locally, committing once after confirmation and discarding canceled changes.
 * The sheet finishes its exit before applying the new app colors.
 * @param initial Int starting ARGB. @param dismiss () -> Unit dropping the draft.
 * @param confirm (Int) -> Unit accepting the color. @return Unit. Callers: ThemePalette.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomColorSheet(initial: Int, dismiss: () -> Unit, confirm: (Int) -> Unit) {
    val hsv = remember(initial) { FloatArray(3).also { android.graphics.Color.colorToHSV(initial, it) } }
    val hue = rememberSliderState(hsv[0], trackRange = 0f..360f)
    val saturation = rememberSliderState(hsv[1])
    val brightness = rememberSliderState(hsv[2])
    val color = Color.hsv(hue.value, saturation.value, brightness.value)
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf(false) }
    PageBottomSheet(dismiss, sheet) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = pageBottom + 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.theme_custom), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(enabled = !closing, onClick = {
                    val seed = color.toArgb()
                    closing = true
                    scope.launch {
                        sheet.hide()
                        if (sheet.isVisible) closing = false else confirm(seed)
                    }
                }) { Icon(Icons.Default.Check, stringResource(R.string.app_confirm)) }
            }
            Box(Modifier.fillMaxWidth().height(76.dp).background(color, MaterialTheme.shapes.large), contentAlignment = Alignment.Center) {
                Text("#%06X".format(color.toArgb() and 0xFFFFFF), style = MaterialTheme.typography.titleMedium,
                    color = if (color.luminance() < .18f) Color.White else Color.Black)
            }
            listOf(R.string.theme_hue to hue, R.string.theme_saturation to saturation, R.string.theme_brightness to brightness)
                .forEach { (resource, state) ->
                    val name = stringResource(resource)
                    Text(name, style = MaterialTheme.typography.labelLarge)
                    val stops = when (state) {
                        hue -> (0..6).map { Color.hsv(it * 60f, 1f, 1f) }
                        saturation -> listOf(Color.White, Color.hsv(hue.value, 1f, 1f))
                        else -> listOf(Color.Black, Color.hsv(hue.value, saturation.value, 1f))
                    }
                    Slider(state, { state.value = it }, Modifier.fillMaxWidth().semantics { contentDescription = name },
                        track = { Spacer(Modifier.fillMaxWidth().height(16.dp).background(Brush.horizontalGradient(stops), CircleShape)) })
                }
        }
    }
}
