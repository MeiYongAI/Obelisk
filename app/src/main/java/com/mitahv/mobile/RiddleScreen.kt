package com.mitahv.mobile

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import com.mitahv.mobile.i18n.gameText

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mitahv.mobile.model.NativeAction
import com.mitahv.mobile.model.RiddleChoice
import com.mitahv.mobile.model.RiddlePage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl

private val RiddleSelectionSaver = listSaver<List<String>, String>(
    save = { it },
    restore = { it.toList() },
)

private val ponyPortraits = mapOf(
    "ts" to R.drawable.riddle_pony_ts, "ra" to R.drawable.riddle_pony_ra,
    "fs" to R.drawable.riddle_pony_fs, "rd" to R.drawable.riddle_pony_rd,
    "pp" to R.drawable.riddle_pony_pp, "aj" to R.drawable.riddle_pony_aj,
)

/**
 * Displays the current verification image and selectable character references.
 * @param page RiddlePage containing the image and answer choices.
 * @param busy Boolean indicating a pending request.
 * @param onAction (NativeAction) -> Unit receiving the manually submitted answer.
 * @param loadImage suspend (HttpUrl) -> ByteArray loading server images.
 * @param responseRevision Int identifying the current version of the form.
 * @param imageBytes ByteArray? preloaded challenge image, if available.
 * @param needsRefresh Boolean requiring a fresh form before submission.
 * @param settingsButton Composable () -> Unit opening battle settings alongside the submit button.
 * @return Unit.
 * Callers: BattleScreens.kt:BattleSessionScreen.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RiddleScreen(
    page: RiddlePage,
    busy: Boolean,
    onAction: (NativeAction) -> Unit,
    loadImage: suspend (HttpUrl) -> ByteArray,
    responseRevision: Int = 0,
    imageBytes: ByteArray? = null,
    needsRefresh: Boolean = false,
    settingsButton: @Composable () -> Unit,
) {
    var selected by rememberSaveable(page.image.source, responseRevision, stateSaver = RiddleSelectionSaver) {
        mutableStateOf<List<String>>(page.choices.filter { it.checked && it.enabled }.map { it.value })
    }
    var imageRetry by remember(page.image.source, responseRevision) { mutableIntStateOf(0) }
    var referenceRetry by remember(page.referenceImageUrl, responseRevision) { mutableIntStateOf(0) }
    var expandedImage by rememberSaveable(page.image.source, responseRevision) { mutableStateOf<String?>(null) }
    val tools = rememberSaveable(page.image.source, responseRevision, saver = RiddleAdjustments.Saver) { RiddleAdjustments() }
    val original = rememberRiddleImage(page.image.url, imageBytes, responseRevision, imageRetry, loadImage)
    val picture = if (original is RiddleImageState.Ready) rememberAdjustedImage(original, tools) else original
    val remainingSeconds = riddleRemainingSeconds(page, responseRevision)
    val selection = remember(selected) { selected.toSet() }
    val interactive = !busy && !needsRefresh
    val expand = { expandedImage = "challenge" }
    val image: @Composable (Modifier) -> Unit = { bounds ->
        RiddleImageContent(
            state = picture,
            description = stringResource(R.string.game_ui_riddle_image),
            modifier = bounds,
            onReload = { imageRetry++ },
            canReload = page.image.url != null || imageBytes != null,
            onExpand = expand,
            tools = tools,
        )
    }
    val controls: @Composable () -> Unit = {
        if (original is RiddleImageState.Ready) RiddleInlineTools(tools, expand)
    }
    val answers: @Composable (Modifier) -> Unit = { bounds ->
        RiddleChoices(page, selection, interactive, bounds,
            onToggle = { value, checked -> selected = if (checked) selected + value else selected - value },
            onReference = { expandedImage = "reference" })
    }
    val submit: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RiddleCountdown(remainingSeconds)
            Button(
                onClick = { onAction(page.submit(selection)) },
                enabled = interactive && page.validationError(selection) == null,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            ) { Text(stringResource(when {
                needsRefresh -> R.string.game_ui_refresh_first
                busy -> R.string.game_ui_submitting
                else -> R.string.game_ui_submit_answer
            }), textAlign = TextAlign.Center) }
            settingsButton()
        }
    }
    Column(Modifier.fillMaxSize().padding(bottom = pageBottom), horizontalAlignment = Alignment.CenterHorizontally) {
        if (busy && !needsRefresh) LinearProgressIndicator(Modifier.fillMaxWidth())
        key(page.image.source, responseRevision) {
            val bitmap = (original as? RiddleImageState.Ready)?.bitmap
            RiddleLayout(bitmap, image, controls, answers, submit)
        }
    }

    when (expandedImage) {
        "challenge" -> RiddleImageDialog(stringResource(R.string.game_ui_verification_image), picture, { expandedImage = null },
            onReload = { imageRetry++ }, canReload = page.image.url != null || imageBytes != null,
            remainingSeconds = remainingSeconds, tools = tools)
        "reference" -> page.referenceImageUrl?.let { url ->
            val reference = rememberRiddleImage(url, null, responseRevision, referenceRetry, loadImage)
            RiddleImageDialog(stringResource(R.string.game_ui_pony_reference), reference, { expandedImage = null },
                onReload = { referenceRetry++ }, canReload = true, remainingSeconds = remainingSeconds)
        }
    }
}

/**
 * Keeps submission in reach while the form scrolls, with independent image and answer panes in wide windows.
 * @param bitmap ImageBitmap? decoded challenge defining the natural aspect ratio.
 * @param image Composable (Modifier) -> Unit displaying the challenge inside the specified viewport.
 * @param controls Composable () -> Unit providing manual preview adjustments.
 * @param answers Composable (Modifier) -> Unit fitting the choices into the remaining space.
 * @param submit Composable () -> Unit displaying the timer and form actions.
 * @return Unit. Callers: RiddleScreen.
 */
@Composable
private fun RiddleLayout(bitmap: ImageBitmap?, image: @Composable (Modifier) -> Unit, controls: @Composable () -> Unit,
    answers: @Composable (Modifier) -> Unit, submit: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.widthIn(max = 1160.dp).fillMaxSize().padding(horizontal = 12.dp),
        contentAlignment = Alignment.TopCenter) {
        val width = maxWidth
        val height = maxHeight
        val wide = width >= 568.dp && width > height
        val preview: @Composable (Modifier) -> Unit = { bounds ->
            Surface(bounds, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                Column {
                    val viewport = if (wide) Modifier.weight(1f) else {
                        val natural = if (bitmap == null) 160.dp else minOf(width, 600.dp) * (bitmap.height.toFloat() / bitmap.width)
                        Modifier.height(minOf(natural, height * 0.42f))
                    }
                    image(viewport.fillMaxWidth().clipToBounds())
                    Column(Modifier.heightIn(max = height * 0.5f).verticalScroll(rememberScrollState())) { controls() }
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                preview(Modifier.weight(1f).fillMaxHeight().padding(vertical = 8.dp))
                Column(Modifier.width((width * 0.43f).coerceIn(280.dp, 480.dp)).fillMaxHeight()) {
                    answers(Modifier.weight(1f))
                    submit()
                }
            }
        } else {
            Column(Modifier.widthIn(max = 600.dp).fillMaxSize()) {
                preview(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp))
                answers(Modifier.weight(1f))
                submit()
            }
        }
    }
}

/**
 * Lays out selectable portraits in server order and enforces the form’s upper limit without locking selected answers.
 * @param page RiddlePage supplying choices, instructions and limits.
 * @param selected Set<String> of checked form values. @param interactive Boolean permitting edits.
 * @param modifier Modifier bounding the area between the challenge and submit controls.
 * @param onToggle (String, Boolean) -> Unit reporting a form value and its new check state.
 * @param onReference () -> Unit opening the reference image.
 * @return Unit. Callers: RiddleScreen.
 */
@Composable
private fun RiddleChoices(page: RiddlePage, selected: Set<String>, interactive: Boolean, modifier: Modifier,
    onToggle: (String, Boolean) -> Unit, onReference: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var showRules by rememberSaveable { mutableStateOf(false) }
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val compact = maxWidth < 308.dp * fontScale
        val columns = (maxWidth / (84.dp * fontScale)).toInt().coerceIn(1, minOf(3, page.choices.size))
        val rows = page.choices.chunked(columns)
        val gap = 8.dp
        val headerHeight = 48.dp
        val rowHeight = ((maxHeight - headerHeight) / rows.size - gap).coerceIn(84.dp, 164.dp)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(Modifier.fillMaxWidth().heightIn(min = headerHeight), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.game_ui_riddle_selection_count, selected.size, page.maximumSelections),
                    style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
                if (page.instruction.isNotBlank()) {
                    IconButton(onClick = { showRules = true }) {
                        Icon(Icons.Outlined.Info, stringResource(R.string.game_ui_rules), Modifier.size(20.dp))
                    }
                    if (showRules) AlertDialog(onDismissRequest = { showRules = false },
                        title = { Text(stringResource(R.string.game_ui_rules)) },
                        text = { Text(gameText(page.instruction), Modifier.verticalScroll(rememberScrollState())) },
                        confirmButton = { TextButton(onClick = { showRules = false }) { Text(stringResource(R.string.game_ui_close)) } })
                }
                Spacer(Modifier.weight(1f))
                if (page.referenceImageUrl != null) {
                    val reference = stringResource(R.string.game_ui_pony_reference)
                    if (compact) IconButton(onClick = onReference) { Icon(Icons.AutoMirrored.Filled.MenuBook, reference) }
                    else TextButton(onClick = onReference) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(reference)
                    }
                }
            }
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth().heightIn(min = rowHeight).height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { choice ->
                        val checked = choice.value in selected
                        val enabled = interactive && choice.enabled && (checked || selected.size < page.maximumSelections)
                        RiddleChoiceCard(choice, checked, enabled, Modifier.weight(1f), onToggle)
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * Exposes a portrait and its label as one checkbox with a visible check mark.
 * @param choice RiddleChoice containing the original form value and display name.
 * @param checked Boolean selection state. @param enabled Boolean allowing this choice to change.
 * @param modifier Modifier assigning equal space to each card in the row.
 * @param onToggle (String, Boolean) -> Unit receiving the original value and the requested state.
 * @return Unit. Callers: RiddleChoices.
 */
@Composable
private fun RiddleChoiceCard(choice: RiddleChoice, checked: Boolean, enabled: Boolean, modifier: Modifier,
    onToggle: (String, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier.fillMaxHeight().alpha(if (enabled || checked) 1f else 0.48f),
        shape = MaterialTheme.shapes.large,
        border = if (checked) BorderStroke(2.dp, colors.primary) else null,
        color = if (checked) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (checked) colors.onPrimaryContainer else colors.onSurface) {
        Box(Modifier.fillMaxSize()
            .toggleable(checked, enabled = enabled, role = Role.Checkbox) { onToggle(choice.value, it) },
            contentAlignment = Alignment.Center) {
            Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                ponyPortraits[choice.value]?.let { portrait ->
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 6.dp).heightIn(min = 36.dp)) {
                        Image(painterResource(portrait), null, Modifier.matchParentSize())
                    }
                }
                Text(gameText(choice.label), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
            }
            if (checked) Icon(Icons.Default.Check, null, Modifier.align(Alignment.TopEnd).padding(5.dp)
                .background(colors.primary, CircleShape).size(20.dp).padding(3.dp), tint = colors.onPrimary)
        }
    }
}

/**
 * Displays the same running countdown on the form and in the image viewer.
 * @param seconds Int? remaining time when provided by the form. @return Unit. Callers: RiddleScreen, RiddleImageDialog.
 */
@Composable
private fun RiddleCountdown(seconds: Int?) {
    if (seconds == null) return
    val colors = MaterialTheme.colorScheme
    val urgent = seconds <= 5
    Surface(shape = CircleShape, color = if (urgent) colors.errorContainer else colors.surfaceContainerHigh,
        contentColor = if (urgent) colors.onErrorContainer else colors.onSurface) {
        Row(Modifier.widthIn(min = 84.dp).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
            Icon(Icons.Default.Timer, null, Modifier.size(18.dp))
            Text(stringResource(R.string.game_ui_seconds, seconds), style = MaterialTheme.typography.titleSmall)
        }
    }
}

/**
 * Tracks the visible timer across configuration changes without submitting an answer at expiry.
 * @param page RiddlePage supplying the initial time. @param revision Int identifying the form response.
 * @return Int? remaining seconds, absent for untimed forms. Callers: RiddleScreen.
 */
@Composable
private fun riddleRemainingSeconds(page: RiddlePage, revision: Int): Int? {
    val initial = page.displayedSecondsRemaining ?: page.timeLimitSeconds ?: return null
    val startedAt = rememberSaveable(page.image.source, revision) { SystemClock.elapsedRealtime() }
    var elapsedSeconds by remember(page.image.source, revision) { mutableIntStateOf(0) }
    LaunchedEffect(page.image.source, revision, initial, startedAt) {
        do {
            elapsedSeconds = ((SystemClock.elapsedRealtime() - startedAt).coerceAtLeast(0L) / 1000L)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            if (elapsedSeconds < initial) delay(250)
        } while (elapsedSeconds < initial)
    }
    return (initial - elapsedSeconds).coerceAtLeast(0)
}

private sealed interface RiddleImageState {
    data object Loading : RiddleImageState
    data class Ready(val bitmap: ImageBitmap) : RiddleImageState
    data class Failed(val messageRes: Int) : RiddleImageState
}

/**
 * Loads the challenge or reference and reports decode and transport failures to the retry control.
 * @param url HttpUrl? server location. @param bytes ByteArray? preloaded content.
 * @param revision Int form revision. @param retry Int explicit retry count.
 * @param loader suspend (HttpUrl) -> ByteArray loading a server image.
 * @return RiddleImageState for the current request. Callers: RiddleScreen.
 */
@Composable
private fun rememberRiddleImage(
    url: HttpUrl?, bytes: ByteArray?, revision: Int, retry: Int, loader: suspend (HttpUrl) -> ByteArray,
): RiddleImageState {
    var state by remember(url, bytes, revision, retry) { mutableStateOf<RiddleImageState>(RiddleImageState.Loading) }
    val currentLoader by rememberUpdatedState(loader)
    LaunchedEffect(url, bytes, revision, retry) {
        if (url == null && bytes == null) {
            state = RiddleImageState.Failed(R.string.game_ui_image_unavailable)
            return@LaunchedEffect
        }
        state = try {
            val source = bytes ?: currentLoader(requireNotNull(url))
            val bitmap = withContext(Dispatchers.Default) {
                requireNotNull(BitmapFactory.decodeByteArray(source, 0, source.size)) { "Invalid image" }.asImageBitmap()
            }
            RiddleImageState.Ready(bitmap)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            RiddleImageState.Failed(R.string.game_ui_image_failed)
        }
    }
    return state
}

/**
 * Keeps one filtered preview for both views. Rapid edits replace queued work, never the decoded source.
 * @param source RiddleImageState.Ready decoded challenge. @param tools RiddleAdjustments applied to that challenge.
 * @return RiddleImageState.Ready latest rendered preview, initially the source. Callers: RiddleScreen.
 */
@Composable
private fun rememberAdjustedImage(source: RiddleImageState.Ready, tools: RiddleAdjustments): RiddleImageState.Ready {
    var preview by remember(source, tools) { mutableStateOf(source) }
    LaunchedEffect(source, tools) {
        withContext(Dispatchers.Default) {
            val bitmap = source.bitmap
            val filter = RiddleImageFilter(bitmap.width, bitmap.height)
            val pixels = IntArray(bitmap.width * bitmap.height)
            snapshotFlow { tools.contrast to tools.radius }.conflate().collect { (contrast, radius) ->
                val frame = if (contrast == 1f && radius == 0f) source else {
                    bitmap.readPixels(pixels)
                    filter.apply(pixels, contrast, radius)
                    val result = Bitmap.createBitmap(pixels, bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                    RiddleImageState.Ready(result.asImageBitmap())
                }
                withContext(Dispatchers.Main) { preview = frame }
            }
        }
    }
    return preview
}

/**
 * Rotates a fitted image around its centre before applying the viewer's zoom and translation.
 * @receiver Modifier sized to the image viewport. @param bitmap ImageBitmap supplying the aspect ratio.
 * @param tools RiddleAdjustments? null for the unmodified reference. @param zoom Float magnification.
 * @param offset Offset pan in pixels. @return Modifier with the view transform. Callers: RiddleImageContent, ZoomableRiddleImage.
 */
private fun Modifier.riddleTransform(bitmap: ImageBitmap, tools: RiddleAdjustments?, zoom: Float = 1f, offset: Offset = Offset.Zero) =
    graphicsLayer {
        if (size.isEmpty()) return@graphicsLayer
        rotationZ = tools?.rotation ?: 0f
        val fit = RiddleImageFit(bitmap.width.toFloat() / bitmap.height, size.width, size.height, rotationZ)
        val pan = fit.boundedPan(offset, zoom)
        scaleX = zoom * fit.scale
        scaleY = zoom * fit.scale
        translationX = pan.x
        translationY = pan.y
    }

/**
 * Shows the preview or its current loading and retry controls.
 * @param state RiddleImageState from the image loader. @param description String accessible name.
 * @param modifier Modifier sizing the viewport. @param onReload () -> Unit manually retrying an image load.
 * @param canReload Boolean indicating whether a source exists. @param onExpand Optional () -> Unit opening the viewer.
 * @param tools RiddleAdjustments? display settings for the challenge only.
 * @return Unit. Callers: RiddleScreen, RiddleImageDialog.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RiddleImageContent(
    state: RiddleImageState,
    description: String,
    modifier: Modifier = Modifier,
    onReload: () -> Unit,
    canReload: Boolean,
    onExpand: (() -> Unit)? = null,
    tools: RiddleAdjustments? = null,
) {
    when (state) {
        is RiddleImageState.Ready -> Image(
            bitmap = state.bitmap, contentDescription = description, contentScale = ContentScale.Fit,
            modifier = modifier.then(if (onExpand != null) Modifier.clickable(onClickLabel = stringResource(R.string.game_ui_enlarge_image), onClick = onExpand) else Modifier)
                .riddleTransform(state.bitmap, tools),
        )
        RiddleImageState.Loading -> Box(modifier.heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
            LoadingIndicator(Modifier.size(44.dp))
        }
        is RiddleImageState.Failed -> Column(modifier.heightIn(min = 160.dp).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(stringResource(state.messageRes), color = MaterialTheme.colorScheme.error)
            if (canReload) TextButton(onClick = onReload) { Text(stringResource(R.string.game_ui_reload)) }
        }
    }
}

/**
 * Hosts a zoomable challenge or reference image without interrupting the form's countdown.
 * @param title String image title. @param state RiddleImageState being viewed. @param onDismiss () -> Unit closing the viewer.
 * @param onReload () -> Unit retrying the image. @param canReload Boolean indicating a usable image source.
 * @param remainingSeconds Int? time on the form. @param tools RiddleAdjustments? available only for the challenge.
 * @return Unit. Callers: RiddleScreen.
 */
@Composable
private fun RiddleImageDialog(
    title: String, state: RiddleImageState, onDismiss: () -> Unit, onReload: () -> Unit, canReload: Boolean,
    remainingSeconds: Int?, tools: RiddleAdjustments? = null,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.92f), shape = MaterialTheme.shapes.extraLarge) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    RiddleCountdown(remainingSeconds)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.game_ui_close)) }
                }
                if (state is RiddleImageState.Ready) {
                    ZoomableRiddleImage(state.bitmap, title, Modifier.weight(1f).fillMaxWidth(), tools)
                } else {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        RiddleImageContent(state, title, Modifier.fillMaxWidth(), onReload, canReload)
                    }
                }
            }
        }
    }
}

/**
 * Keeps zoom and pan independent of new filter frames. Short wide windows place the controls beside the image.
 * @param bitmap ImageBitmap current preview. @param description String accessible name. @param modifier Modifier for the viewer.
 * @param tools RiddleAdjustments? shared controls, omitted for the reference.
 * @return Unit. Callers: RiddleImageDialog.
 */
@Composable
private fun ZoomableRiddleImage(bitmap: ImageBitmap, description: String, modifier: Modifier, tools: RiddleAdjustments?) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }

    /** Updates zoom and bounds translation to the viewport.
     * @param value Float requested zoom. @param pan Offset gesture movement in pixels.
     * @return Unit. Callers: ZoomableRiddleImage gesture and toolbar callbacks.
     */
    fun zoomTo(value: Float, pan: Offset = Offset.Zero) {
        scale = value.coerceIn(1f, 5f)
        if (viewport.width == 0 || viewport.height == 0) return
        val fit = RiddleImageFit(bitmap.width.toFloat() / bitmap.height, viewport.width.toFloat(),
            viewport.height.toFloat(), tools?.rotation ?: 0f)
        offset = fit.boundedPan(fit.boundedPan(offset, scale) + pan, scale)
    }
    val gesture = rememberTransformableState { _, zoom, pan, rotation ->
        tools?.rotateBy(rotation)
        zoomTo(scale * zoom, pan)
    }
    val image: @Composable (Modifier) -> Unit = { bounds ->
        Box(bounds.clipToBounds().onSizeChanged { viewport = it }.transformable(gesture)) {
            Image(bitmap, description, Modifier.fillMaxSize().riddleTransform(bitmap, tools, scale, offset), contentScale = ContentScale.Fit)
        }
    }
    val controls: @Composable (Modifier) -> Unit = { bounds ->
        Column(bounds.verticalScroll(rememberScrollState())) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.Center) {
                IconButton(onClick = { zoomTo(scale / 1.5f) }, enabled = scale > 1f) {
                    Icon(Icons.Default.ZoomOut, contentDescription = stringResource(R.string.game_ui_zoom_out))
                }
                if (tools != null) RiddleRotationButtons(tools) { zoomTo(1f) }
                else IconButton(onClick = { zoomTo(1f) }) {
                    Icon(Icons.Default.RestartAlt, contentDescription = stringResource(R.string.game_ui_reset_zoom))
                }
                IconButton(onClick = { zoomTo(scale * 1.5f) }, enabled = scale < 5f) {
                    Icon(Icons.Default.ZoomIn, contentDescription = stringResource(R.string.game_ui_zoom_in))
                }
            }
            if (tools != null) RiddleSliders(tools)
        }
    }
    BoxWithConstraints(modifier) {
        if (tools != null && maxWidth >= 540.dp && maxWidth > maxHeight) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                image(Modifier.weight(1f).fillMaxHeight())
                controls(Modifier.width(maxOf(264.dp, this@BoxWithConstraints.maxWidth * 0.38f)))
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                image(Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.fillMaxWidth().heightIn(max = this@BoxWithConstraints.maxHeight * 0.55f))
            }
        }
    }
}
