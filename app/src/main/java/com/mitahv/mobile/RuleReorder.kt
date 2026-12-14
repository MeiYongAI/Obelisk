package com.mitahv.mobile

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.RuleBlock
import kotlin.math.abs
import kotlin.math.roundToInt

/** The floating row is independent of the lazy list, including when the source scrolls off screen. */
internal class RuleDrag(val rule: RuleBlock, val from: Int, val grab: Float, top: Float, val pitch: Int) {
    var top by mutableFloatStateOf(top)
    var slot by mutableIntStateOf(from)
    var settling by mutableStateOf(false)

    /** Locates the preview slot in [list] (LazyListState) even outside the visible range.
     * Returns Float in viewport pixels. Callers: RuleDrag.track and rememberRuleDrag.
     */
    fun slotTop(list: LazyListState): Float = (list.layoutInfo.beforeContentPadding - list.firstVisibleItemScrollOffset +
        (slot - list.firstVisibleItemIndex) * pitch).toFloat()

    /** Tracks [y] (Float, touch position in pixels) in [list] (LazyListState), preserving the scroll anchor.
     * Returns Unit. Callers: ruleDrag and rememberRuleDrag.
     */
    fun track(list: LazyListState, y: Float) {
        top = y - grab
        val next = (slot + ((top - slotTop(list)) / pitch).roundToInt()).coerceIn(0, list.layoutInfo.totalItemsCount - 1)
        if (next != slot) {
            list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
            slot = next
        }
    }
}

/** Drives proportional edge scrolling and the final snap for [list] (LazyListState).
 * Returns MutableState<RuleDrag?> shared by the gesture and the floating row. Callers: RuleOrder.
 */
@Composable
internal fun rememberRuleDrag(list: LazyListState): MutableState<RuleDrag?> {
    val active = remember(list) { mutableStateOf<RuleDrag?>(null) }
    val drag = active.value
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    LaunchedEffect(drag, drag?.settling) {
        if (drag == null) return@LaunchedEffect
        if (drag.settling) {
            val start = drag.top
            animate(0f, 1f, animationSpec = tween(180)) { fraction, _ ->
                drag.top = start + (drag.slotTop(list) - start) * fraction
            }
            active.value = null
        } else {
            var last = withFrameNanos { it }
            while (!drag.settling) {
                val now = withFrameNanos { it }
                val dt = (now - last).coerceAtMost(40_000_000L) / 1_000_000_000f
                last = now
                if (drag.settling) break
                val y = drag.top + drag.grab
                val height = list.layoutInfo.viewportSize.height
                val band = edge.coerceAtMost(height / 3f)
                val speed = when {
                    y < band -> (y - band).coerceAtLeast(-band)
                    y > height - band -> (y - height + band).coerceAtMost(band)
                    else -> 0f
                }
                if (speed != 0f && list.scrollBy(speed * 14f * dt) != 0f) drag.track(list, y)
            }
        }
    }
    return active
}

/** Starts immediately on the trailing handle or after a long press on a row. Only a clean up commits.
 * @receiver Modifier on the list viewport, excluding its side margins.
 * @param list LazyListState providing visible item bounds.
 * @param blocks List<RuleBlock> in draft order.
 * @param active MutableState<RuleDrag?> for the current gesture and its settling animation.
 * @param move (Int, Int) -> Unit applying a drop once to the draft.
 * @return Modifier with the pointer handler. Callers: RuleOrder.
 */
@Composable
internal fun Modifier.ruleDrag(list: LazyListState, blocks: List<RuleBlock>, active: MutableState<RuleDrag?>,
    move: (Int, Int) -> Unit): Modifier {
    val drop by rememberUpdatedState(move)
    val direction = LocalLayoutDirection.current
    val haptics = LocalHapticFeedback.current
    return pointerInput(list, blocks, direction) {
        if (blocks.size < 2) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (active.value?.settling == true) active.value = null
            val info = list.layoutInfo
            val offset = down.position.y + info.viewportStartOffset
            val row = info.visibleItemsInfo.firstOrNull { offset >= it.offset && offset < it.offset + it.size }
                ?: return@awaitEachGesture
            val end = if (direction == LayoutDirection.Ltr) size.width - down.position.x else down.position.x
            val start = if (end <= 48.dp.toPx()) {
                var point = down
                while (abs(point.position.y - down.position.y) < viewConfiguration.touchSlop) {
                    point = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
                        ?.takeIf { it.pressed && !it.isConsumed && it.id == down.id } ?: return@awaitEachGesture
                }
                point
            } else {
                awaitPointerEvent(PointerEventPass.Main)
                awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            }
            if (start.id != down.id || list.isScrollInProgress) return@awaitEachGesture
            val drag = RuleDrag(blocks[row.index], row.index, offset - row.offset,
                (row.offset - info.viewportStartOffset).toFloat(), row.size + info.mainAxisItemSpacing)
            start.consume()
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            active.value = drag
            drag.track(list, start.position.y)
            var accepted = false
            try {
                while (true) {
                    val point = awaitPointerEvent(PointerEventPass.Initial).changes.singleOrNull()
                        ?.takeIf { it.id == down.id && !it.isConsumed } ?: break
                    point.consume()
                    drag.track(list, point.position.y)
                    if (!point.pressed) {
                        accepted = true
                        if (drag.slot != drag.from) drop(drag.from, drag.slot)
                        break
                    }
                }
            } finally {
                if (!accepted) {
                    list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
                    drag.slot = drag.from
                }
                drag.settling = true
            }
        }
    }
}
