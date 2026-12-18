package com.mitahv.mobile

import android.os.Build
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.model.*
import kotlin.math.roundToInt

/** Displays the device theme, keeping the header accessible while the controls scroll.
 * @param value AppAppearance currently applied. @param change (AppAppearance) -> Unit saving each choice.
 * @param onBack () -> Unit returning to the same settings list position.
 * @return Unit. Callers: AppSettingsScreen.
 */
@Composable
internal fun ThemeScreen(value: AppAppearance, change: (AppAppearance) -> Unit, onBack: () -> Unit) {
    var reset by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().windowInsetsPadding(pageFrameInsets), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back)) }
            Text(stringResource(R.string.app_theme), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            IconButton({ reset = true }) { Icon(Icons.Default.RestartAlt, stringResource(R.string.theme_reset)) }
        }
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(bottom = pageBottom + 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ThemeGroup(R.string.theme_mode) {
                ThemeModePreviews(value, change)
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                    AppSettingSwitchRow(stringResource(R.string.theme_black), Icons.Default.DarkMode, value.pureBlack, true) {
                        change(value.copy(pureBlack = it))
                    }
                }
            }
            ThemeGroup(R.string.theme_colors) { ThemePalette(value, change) }
            ThemeGroup(R.string.theme_style) {
                MotionSegments(listOf(stringResource(R.string.theme_standard), stringResource(R.string.theme_vivid),
                    stringResource(R.string.theme_muted)), value.style.ordinal) { change(value.copy(style = ColorStyle.entries[it])) }
            }
            ThemeGroup(R.string.theme_navigation) {
                ThemeNavigationPreview(value.floatingBar, value.iconsOnly)
                MotionSegments(listOf(stringResource(R.string.theme_docked), stringResource(R.string.theme_floating)),
                    if (value.floatingBar) 1 else 0) { change(value.copy(floatingBar = it == 1)) }
                Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                    AppSettingSwitchRow(stringResource(R.string.theme_icons_only), Icons.Default.ViewModule, value.iconsOnly, true) {
                        change(value.copy(iconsOnly = it))
                    }
                }
            }
            ThemeGroup(R.string.theme_motion) {
                MotionSegments(listOf(stringResource(R.string.theme_slide), stringResource(R.string.theme_fade)),
                    if (value.fadeTabs) 1 else 0) { change(value.copy(fadeTabs = it == 1)) }
            }
            ThemeGroup(R.string.theme_font) {
                MotionSegments(listOf(stringResource(R.string.theme_system_font), stringResource(R.string.theme_serif),
                    stringResource(R.string.theme_mono)), value.font.ordinal) { change(value.copy(font = AppFont.entries[it])) }
            }
            ThemeGroup(R.string.theme_size) {
                val label = stringResource(R.string.theme_size)
                key(value.textPercent) {
                    val slider = rememberSliderState(value.textPercent.toFloat(), steps = 9, trackRange = 80f..130f)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Slider(slider, { slider.value = it }, Modifier.weight(1f).semantics { contentDescription = label },
                            onValueChangeFinished = { change(value.copy(textPercent = slider.value.roundToInt())) })
                        Text("${slider.value.roundToInt()}%", style = MaterialTheme.typography.labelLarge, color = colors.primary)
                    }
                }
            }
        }
    }
    if (reset) AlertDialog(onDismissRequest = { reset = false }, title = { Text(stringResource(R.string.theme_reset)) },
        text = { Text(stringResource(R.string.theme_reset_message)) },
        dismissButton = { TextButton({ reset = false }) { Text(stringResource(R.string.app_cancel)) } },
        confirmButton = { TextButton({
            reset = false
            change(AppAppearance(dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S))
        }) { Text(stringResource(R.string.app_confirm)) } })
}

/** Groups related choices under a single accessible heading.
 * @param title Int localized heading resource. @param content Composable ColumnScope.() -> Unit controls.
 * @return Unit. Callers: ThemeScreen.
 */
@Composable
private fun ThemeGroup(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(title), Modifier.padding(start = 8.dp, top = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

/** Compares both palettes and a split preview for system mode using equal radio targets.
 * @param value AppAppearance including the navigation and black canvas options.
 * @param change (AppAppearance) -> Unit applying a mode. @return Unit. Callers: ThemeScreen, BattleProgramScreenTest.
 */
@Composable
internal fun ThemeModePreviews(value: AppAppearance, change: (AppAppearance) -> Unit) {
    val light = rememberAppColors(value, false, prepareStyles = true)
    val dark = rememberAppColors(value, true, prepareStyles = true)
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AppThemeMode.entries.forEach { mode ->
            val selected = value.mode == mode
            val border by animateColorAsState(if (selected) colors.primary else colors.outlineVariant, tween(180))
            val shape = MaterialTheme.shapes.large
            Column(Modifier.weight(1f).fillMaxHeight().clip(shape)
                .motionChoice(selected, true, Role.RadioButton) { change(value.copy(mode = mode)) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.fillMaxWidth().height(108.dp).clip(shape).border(if (selected) 2.dp else 1.dp, border, shape)) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawMiniPage(if (mode == AppThemeMode.Dark) dark else light, value.floatingBar, value.iconsOnly)
                        if (mode == AppThemeMode.System) {
                            clipPath(Path().apply {
                                moveTo(size.width * .68f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height)
                                lineTo(size.width * .32f, size.height); close()
                            }) { drawMiniPage(dark, value.floatingBar, value.iconsOnly) }
                        }
                    }
                    if (selected) Icon(Icons.Default.Check, null, Modifier.align(Alignment.TopEnd).padding(6.dp)
                        .background(colors.primary, CircleShape).size(21.dp).padding(3.dp), tint = colors.onPrimary)
                }
                Text(if (mode == AppThemeMode.System) stringResource(R.string.theme_system_short) else mode.title,
                    color = if (selected) colors.primary else colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Draws a miniature overview with a level card, attribute columns and navigation.
 * @receiver DrawScope bounded preview canvas. @param scheme ColorScheme for this portion.
 * @param floating Boolean showing an inset navigation pill.
 * @param iconsOnly Boolean selecting the compact row without label strokes. @return Unit. Callers: ThemeModePreviews.
 */
private fun DrawScope.drawMiniPage(scheme: ColorScheme, floating: Boolean, iconsOnly: Boolean) {
    val w = size.width
    val h = size.height
    drawRect(scheme.surface)
    drawRoundRect(scheme.primary, Offset(w * .1f, h * .12f), Size(w * .33f, h * .05f), CornerRadius(3.dp.toPx()))
    drawRoundRect(scheme.primaryContainer, Offset(w * .1f, h * .24f), Size(w * .8f, h * .26f), CornerRadius(7.dp.toPx()))
    drawRoundRect(scheme.onPrimaryContainer, Offset(w * .17f, h * .32f), Size(w * .29f, h * .038f), CornerRadius(2.dp.toPx()))
    drawRoundRect(scheme.primary, Offset(w * .17f, h * .41f), Size(w * .56f, h * .026f), CornerRadius(2.dp.toPx()))
    repeat(2) { i -> drawRoundRect(scheme.surfaceContainerHigh, Offset(w * (.1f + .42f * i), h * .55f),
        Size(w * .38f, h * .16f), CornerRadius(5.dp.toPx())) }
    val inset = if (floating) w * .08f else 0f
    val bottom = h * if (floating) .96f else 1f
    val height = h * (if (iconsOnly) .145f else .205f) + if (floating) 0f else h * .04f
    val top = bottom - height
    drawRoundRect(scheme.surfaceContainerHigh, Offset(inset, top), Size(w - 2 * inset, height),
        CornerRadius(if (floating) height / 2 else 0f))
    val cell = (w - 2 * inset) / 4
    repeat(4) { i ->
        val center = inset + cell * (i + .5f)
        val y = top + h * .069f
        val color = if (i == 0) scheme.onSecondaryContainer else scheme.onSurfaceVariant
        if (i == 0) drawRoundRect(scheme.secondaryContainer, Offset(center - cell * .39f, y - h * .049f),
            Size(cell * .78f, h * .098f), CornerRadius(h * .05f))
        drawCircle(color, h * .03f, Offset(center, y))
        if (!iconsOnly) drawRoundRect(color, Offset(center - cell * .24f, top + h * .144f),
            Size(cell * .48f, h * .023f), CornerRadius(h * .012f))
    }
}

/** Previews the navigation surface, selection and press motion without opening a game page.
 * @param floating Boolean choosing the inset pill. @param iconsOnly Boolean hiding tab labels.
 * @return Unit. Callers: ThemeScreen.
 */
@Composable
private fun ThemeNavigationPreview(floating: Boolean, iconsOnly: Boolean) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val colors = MaterialTheme.colorScheme
    val inset by animateDpAsState(if (floating) 12.dp else 0.dp, tween(230))
    val radius by animateDpAsState(if (floating) 42.dp else 0.dp, tween(230))
    val labels = HvSection.entries.map { gameText(it.label) } + stringResource(R.string.app_settings)
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(colors.surfaceContainerLow),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).pageArrival(index, position = index), contentAlignment = Alignment.Center) {
            Text(labels[index], Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleMedium)
        }
        Row(Modifier.padding(horizontal = inset).padding(bottom = inset).clip(RoundedCornerShape(radius))
            .background(if (floating) colors.surfaceContainerHigh else colors.background)
            .animateContentSize(tween(220)).selectableGroup().selectionTrack(index, labels.size, SelectionTrack.Bar)) {
            repeat(labels.size) { slot ->
                NavigationDestination(HvSection.entries.getOrNull(slot), slot == index, true, iconsOnly,
                    Modifier.weight(1f), preview = true) { index = slot }
            }
        }
    }
}
