package com.mitahv.mobile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Equal slots in a segment picker, bottom bar or side rail. */
internal enum class SelectionTrack { Segments, Bar, Rail }

/** Moves one selection across equal slots. A second spring follows the leading edge to stretch the
 * pill during travel. Both keep their velocity on reversal and are sampled only while drawing.
 * @receiver Modifier on the row or column containing the slots, inside its outer padding.
 * @param index Int logical selection, or -1 when the server reports no selection.
 * @param count Int positive number of slots including unselected actions.
 * @param track SelectionTrack specifying the indicator geometry and orientation.
 * @return Modifier drawing the pill and, for segments, tinting only the covered parts of labels.
 * Callers: MotionSegments, SectionNavigation and ThemeNavigationPreview.
 */
@Composable
internal fun Modifier.selectionTrack(index: Int, count: Int, track: SelectionTrack): Modifier {
    if (index < 0) return this
    val colors = MaterialTheme.colorScheme
    val segments = track == SelectionTrack.Segments
    val rail = track == SelectionTrack.Rail
    val front = animateFloatAsState(index.toFloat(), spring(.85f, 330f), visibilityThreshold = .001f, label = "Selection")
    val tail = animateFloatAsState(index.toFloat(), spring(.82f, 185f), visibilityThreshold = .001f, label = "Selection tail")
    // Isolate the label mask from the track and page. Each label is measured and exposed to TalkBack once.
    val layer = if (segments) graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen } else this
    return layer.drawWithContent {
        val cellWidth = if (rail) size.width else size.width / count
        val cellHeight = if (rail) size.height / count else size.height
        val position = (front.value + tail.value) / 2f
        val logical = if (layoutDirection == LayoutDirection.Rtl) count - 1 - position else position
        val stretch = abs(front.value - tail.value).coerceAtMost(.24f)
        val width = if (segments) cellWidth - 8.dp.toPx() else minOf(64.dp.toPx(), cellWidth - 4.dp.toPx())
        val height = if (segments) cellHeight - 8.dp.toPx() else 32.dp.toPx()
        val pill = Size(width.coerceAtLeast(0f) * (if (rail) 1 - stretch * .24f else 1 + stretch),
            height.coerceAtLeast(0f) * (if (rail) 1 + stretch else 1 - stretch * .24f))
        val cx = if (rail) size.width / 2f else (logical + .5f) * cellWidth
        val cy = if (segments) size.height / 2f else (if (rail) position * cellHeight else 0f) + 28.dp.toPx()
        val origin = Offset(cx - pill.width / 2, cy - pill.height / 2)
        val radius = CornerRadius(pill.minDimension / 2)
        if (segments) {
            drawContent()
            drawRoundRect(colors.onPrimary, origin, pill, radius, blendMode = BlendMode.SrcAtop)
            drawRoundRect(colors.primary, origin, pill, radius, blendMode = BlendMode.DstOver)
        } else {
            drawRoundRect(colors.secondaryContainer, origin, pill, radius)
            drawContent()
        }
    }
}

/** Keeps a full-size selectable target while its contents respond to touch and release.
 * @receiver Modifier setting slot bounds. @param selected Boolean current selection.
 * @param enabled Boolean allowing input. @param role Role reported to accessibility services.
 * @param indication Indication? showing additional touch feedback, omitted for navigation with a moving pill.
 * @param onClick () -> Unit committing the choice immediately.
 * @return Modifier for a tab or radio button. Callers: MotionSegments, NavigationDestination, InventoryCategory, ThemeModePreviews and ThemeSwatch.
 */
@Composable
internal fun Modifier.motionChoice(
    selected: Boolean,
    enabled: Boolean,
    role: Role,
    indication: Indication? = LocalIndication.current,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) .92f else 1f, spring(.68f, 650f), label = "Choice press")
    return selectable(selected, source, indication, enabled, role, onClick).graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

/** Presents a single choice using a sliding indicator and equal touch targets with room for wrapped labels.
 * @param labels List<String> localized titles in visual start-to-end order. @param index Int selected slot or -1.
 * @param modifier Modifier defining the available width. @param enabled (Int) -> Boolean per-slot permission.
 * @param description Composable (Int) -> String? spoken label when the visual title is abbreviated.
 * @param onSelect (Int) -> Unit receiving the chosen index. @return Unit.
 * Callers: AttributeGrid, AbilitySimulator, EquipmentOverview, EquipmentReadoutContent, InventoryScreen,
 * ItemShopScreen, MarketPage, MailScreen, MonsterNavigation, MonsterGiftStats, MonsterRankTable,
 * ProxySettingsScreen, RiddleImageTools.kt:RiddleInlineTools, ThemeScreen and ShrineOfferSheet.
 */
@Composable
internal fun MotionSegments(labels: List<String>, index: Int, modifier: Modifier = Modifier.fillMaxWidth(),
    enabled: (Int) -> Boolean = { true }, description: @Composable (Int) -> String? = { null }, onSelect: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.height(IntrinsicSize.Min).selectableGroup().clip(CircleShape).background(colors.surfaceContainer)
        .selectionTrack(index, labels.size, SelectionTrack.Segments)) {
        labels.forEachIndexed { slot, text ->
            val available = enabled(slot)
            val spoken = description(slot)
            Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(CircleShape)
                .motionChoice(slot == index, available, Role.RadioButton) { onSelect(slot) }
                .semantics { if (spoken != null) contentDescription = spoken }
                .padding(horizontal = 6.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center,
                    color = colors.onSurfaceVariant.copy(alpha = if (available) 1f else .38f))
            }
        }
    }
}
