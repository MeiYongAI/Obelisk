package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val DefaultContrast = 1.2f
private const val DefaultRadius = 10f

/**
 * Fits the rotated bounding box to the viewport. Letterboxing must not increase the available pan distance.
 * @param aspect Float source width divided by height. @param width Float viewport width in pixels.
 * @param height Float viewport height in pixels. @param degrees Float clockwise angle.
 * Callers: RiddleScreen.kt:riddleTransform, ZoomableRiddleImage.zoomTo and RiddleImageFilterTest.
 */
internal class RiddleImageFit(aspect: Float, private val width: Float, private val height: Float, degrees: Float) {
    val scale: Float
    private val fittedWidth: Float
    private val fittedHeight: Float

    init {
        val radians = Math.toRadians(degrees.toDouble())
        val c = abs(cos(radians)).toFloat()
        val s = abs(sin(radians)).toFloat()
        val rotatedWidth = aspect * c + s
        val rotatedHeight = aspect * s + c
        val fit = minOf(width / rotatedWidth, height / rotatedHeight)
        scale = fit / minOf(width / aspect, height)
        fittedWidth = rotatedWidth * fit
        fittedHeight = rotatedHeight * fit
    }

    /**
     * Limits movement to axes on which the zoomed bounds extend beyond the viewer.
     * @param pan Offset requested pixel translation. @param zoom Float magnification after fitting.
     * @return Offset constrained to the visible bounds.
     * Callers: RiddleScreen.kt:riddleTransform, ZoomableRiddleImage.zoomTo and RiddleImageFilterTest.
     */
    fun boundedPan(pan: Offset, zoom: Float): Offset {
        val x = maxOf(0f, (fittedWidth * zoom - width) / 2f)
        val y = maxOf(0f, (fittedHeight * zoom - height) / 2f)
        return Offset(pan.x.coerceIn(-x, x), pan.y.coerceIn(-y, y))
    }
}

/** One challenge's display settings, shared by its inline preview and full-size viewer. */
@Stable
internal class RiddleAdjustments(angle: Float = 0f, contrast: Float = DefaultContrast, radius: Float = DefaultRadius) {
    var rotation by mutableFloatStateOf(angle)
    var contrast by mutableFloatStateOf(contrast)
    var radius by mutableFloatStateOf(radius)

    /**
     * Wraps incremental rotation across the endpoints while preserving fractional gesture movement.
     * @param delta Float clockwise degrees. @return Unit.
     * Callers: RiddleRotationButtons and RiddleScreen.kt:ZoomableRiddleImage.
     */
    fun rotateBy(delta: Float) {
        val angle = (rotation + delta) % 360f
        rotation = when {
            angle > 180f -> angle - 360f
            angle < -180f -> angle + 360f
            else -> angle
        }
    }

    /** Restores the preview defaults. No parameters. @return Unit. Callers: RiddleRotationButtons. */
    fun reset() {
        rotation = 0f
        contrast = DefaultContrast
        radius = DefaultRadius
    }

    companion object {
        val Saver = listSaver<RiddleAdjustments, Float>(
            save = { listOf(it.rotation, it.contrast, it.radius) },
            restore = { RiddleAdjustments(it[0], it[1], it[2]) },
        )
    }
}

/**
 * Keeps quarter turns and magnification within reach. The inline editor shares one slider between three settings.
 * @param tools RiddleAdjustments for the visible challenge. @param onExpand () -> Unit opening the full viewer.
 * @return Unit. Callers: RiddleScreen.kt:RiddleScreen.
 */
@Composable
internal fun RiddleInlineTools(tools: RiddleAdjustments, onExpand: () -> Unit) {
    var expanded by rememberSaveable(tools) { mutableStateOf(false) }
    var active by rememberSaveable(tools) { mutableIntStateOf(0) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
        val compact = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.3f
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            val adjust = stringResource(R.string.game_ui_image_adjust)
            if (compact) IconToggleButton(expanded, { expanded = it }) { Icon(Icons.Default.Tune, adjust) }
            else TextButton({ expanded = !expanded }, Modifier.semantics { selected = expanded }) {
                Icon(Icons.Default.Tune, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(adjust)
            }
            RiddleRotationButtons(tools)
            IconButton(onExpand) { Icon(Icons.Default.Fullscreen, stringResource(R.string.game_ui_enlarge_image)) }
        }
    }
    if (expanded) {
        MotionSegments(listOf(stringResource(R.string.game_ui_image_rotation), stringResource(R.string.game_ui_image_contrast),
            stringResource(R.string.game_ui_image_sharpen)), active) { active = it }
        RiddleSliders(tools, active)
    }
}

/**
 * Offers quarter turns and one reset action in both views.
 * @param tools RiddleAdjustments for this image. @param resetView Optional () -> Unit to reset zoom and pan.
 * @return Unit. Callers: RiddleInlineTools and RiddleScreen.kt:ZoomableRiddleImage.
 */
@Composable
internal fun RiddleRotationButtons(tools: RiddleAdjustments, resetView: (() -> Unit)? = null) {
    IconButton({ tools.rotateBy(-90f) }) {
        Icon(Icons.AutoMirrored.Filled.RotateLeft, stringResource(R.string.game_ui_rotate_left))
    }
    FilledTonalIconButton({ tools.reset(); resetView?.invoke() }) {
        Icon(Icons.Default.RestartAlt, stringResource(R.string.game_ui_image_reset))
    }
    IconButton({ tools.rotateBy(90f) }) {
        Icon(Icons.AutoMirrored.Filled.RotateRight, stringResource(R.string.game_ui_rotate_right))
    }
}

/**
 * Displays the manual image controls in degrees, contrast multiplier and blur radius.
 * @param tools RiddleAdjustments for this challenge. @param active Int? inline setting index or null for all three.
 * @return Unit.
 * Callers: RiddleInlineTools and RiddleScreen.kt:ZoomableRiddleImage.
 */
@Composable
internal fun RiddleSliders(tools: RiddleAdjustments, active: Int? = null) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        val inline = active != null
        if (active == null || active == 0) {
            RiddleSlider(stringResource(R.string.game_ui_image_rotation), tools.rotation, -180f..180f,
                "${tools.rotation.roundToInt()}°", inline = inline) { tools.rotation = it.roundToInt().toFloat() }
        }
        if (active == null || active == 1) {
            RiddleSlider(stringResource(R.string.game_ui_image_contrast), tools.contrast, 1f..2f,
                "${tools.contrast}×", steps = 9, inline = inline) { tools.contrast = (it * 10).roundToInt() / 10f }
        }
        if (active == null || active == 2) {
            RiddleSlider(stringResource(R.string.game_ui_image_sharpen), tools.radius, 0f..50f,
                tools.radius.toString(), inline = inline) { tools.radius = (it * 10).roundToInt() / 10f }
        }
    }
}

/**
 * Binds a local slider to the shared value, including changes made by gestures and reset buttons.
 * @param label String localized name. @param value Float current value. @param range ClosedFloatingPointRange<Float> limits.
 * @param display String formatted value. @param steps Int intermediate ticks. @param change (Float) -> Unit saving edits.
 * @param inline Boolean indicating the setting label is already in the segmented selector.
 * @return Unit. Callers: RiddleSliders.
 */
@Composable
private fun RiddleSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, display: String,
    steps: Int = 0, inline: Boolean, change: (Float) -> Unit) {
    val slider = rememberSliderState(value, steps, range)
    slider.value = value
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(if (inline) 60.dp else 92.dp)) {
            if (!inline) Text(label, style = MaterialTheme.typography.labelMedium)
            Text(display, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(slider, change, Modifier.weight(1f).semantics { contentDescription = label; stateDescription = display })
    }
}
