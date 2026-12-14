package com.mitahv.mobile

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val revealEase = CubicBezierEasing(.2f, 0f, 0f, 1f)
private val collapseEase = CubicBezierEasing(.4f, 0f, .35f, 1f)
private val pageEase = CubicBezierEasing(.2f, .8f, .2f, 1f)
internal val LocalPageActive = compositionLocalOf { true }

/** Prevents input or accessibility actions on disappearing content from the first exit frame.
 * @receiver Modifier on the outgoing content. @param active Boolean whether this content may receive input.
 * @return Modifier shielding inactive descendants. Callers: PageStack and MotionReveal.
 */
private fun Modifier.motionInput(active: Boolean): Modifier = if (active) this else clearAndSetSemantics {}
    .focusProperties { canFocus = false }.onPreviewKeyEvent { true }.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }

/** Changes the occupied space together with opacity, so the surrounding layout follows the disclosure.
 * @param visible Boolean target state. @param horizontal Boolean expanding a side rail along the start edge.
 * @param spacing Dp separating revealed rows. @param content Composable ColumnScope.() -> Unit shown inside the clip.
 * @return Unit. Callers: GameScaffold, PageWithActions, OverviewHeader, MonsterOverview, MonsterGiftStats,
 * MonsterRankTable, MonsterPowerCalculator and SharedRuleSettings.
 */
@Composable
internal fun MotionReveal(visible: Boolean, horizontal: Boolean = false, spacing: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit) {
    val enter = if (horizontal) expandHorizontally(tween(300, easing = revealEase), Alignment.Start)
        else expandVertically(tween(300, easing = revealEase), Alignment.Top)
    val exit = if (horizontal) shrinkHorizontally(tween(240, easing = collapseEase), Alignment.Start)
        else shrinkVertically(tween(240, easing = collapseEase), Alignment.Top)
    AnimatedVisibility(visible, enter = enter + fadeIn(tween(190)), exit = exit + fadeOut(tween(165)), label = "Disclosure") {
        Column(Modifier.motionInput(visible), verticalArrangement = Arrangement.spacedBy(spacing), content = content)
    }
}

/** Rotates the same arrow through a half turn and reverses in place on rapid taps.
 * @receiver Modifier defining the original icon size. @param expanded Boolean target disclosure state.
 * @return Modifier applying rotation only during drawing. Callers: OverviewDisclosure, OverviewHeader,
 * CompactWorldButton, CharacterChoiceMenu, ReadoutMenu, MarketPage, SharedRuleSettings, LabPanelHandle,
 * MonsterGiftStats, MonsterPowerCalculator and MonsterRankTable.
 */
@Composable
internal fun Modifier.disclosureArrow(expanded: Boolean): Modifier {
    val angle = animateFloatAsState(if (expanded) 180f else 0f,
        if (expanded) tween(300, easing = revealEase) else tween(240, easing = collapseEase), label = "Arrow")
    return graphicsLayer { rotationZ = angle.value }
}

/** Animates a local page stack with parallax on push and the reverse motion on pop.
 * @param target T containing the currently visible page and its data.
 * @param depth (T) -> Int returning navigation depth, with zero for the root.
 * @param modifier Modifier giving the stack its viewport.
 * @param pageKey (T) -> Any? stable identity independent of edits within a page.
 * @param content Composable BoxScope.(T) -> Unit rendering each page, including the outgoing one.
 * @return Unit. Callers: AppSettingsScreen, BattleProgramScreen, ProgramWorkspace and GameSettingsScreen.
 */
@Composable
internal fun <T> PageStack(target: T, depth: (T) -> Int, modifier: Modifier = Modifier.fillMaxSize(),
    pageKey: (T) -> Any? = { it }, content: @Composable BoxScope.(T) -> Unit) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    AnimatedContent(target, modifier.clipToBounds(), contentKey = pageKey, label = "Page stack", transitionSpec = {
        val change = depth(targetState).compareTo(depth(initialState))
        val duration = if (change < 0) 250 else 300
        val motion = tween<androidx.compose.ui.unit.IntOffset>(duration, easing = pageEase)
        val transform = when {
            change > 0 -> slideInHorizontally(motion) { it * direction } togetherWith
                (slideOutHorizontally(motion) { -it * direction * 3 / 10 } + fadeOut(tween(duration), targetAlpha = .86f))
            change < 0 -> (slideInHorizontally(motion) { -it * direction * 3 / 10 } + fadeIn(tween(duration), initialAlpha = .86f)) togetherWith
                slideOutHorizontally(motion) { it * direction }
            else -> fadeIn(tween(220)) togetherWith fadeOut(tween(180))
        }
        transform.targetContentZIndex = change.toFloat()
        transform.using(null)
    }) { page ->
        val active = LocalPageActive.current && pageKey(page) == pageKey(target)
        CompositionLocalProvider(LocalPageActive provides active) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).motionInput(active)) { content(page) }
        }
    }
}

/** Navigation identity for a live screen. Response revisions, turns and loading progress are excluded. */
private data class Destination(val key: Any?, val depth: Int, val position: Int)

/** Brings a live destination into view without keeping two sessions, WebViews or request effects alive.
 * @receiver Modifier on the stable host of the changing content.
 * @param key Any? logical destination, independent of the response body.
 * @param depth Int for forward and back navigation. @param position Int tab order for slide or fade transitions.
 * @return Modifier with a frame-driven graphics layer. Callers: ObeliskApp, GameShell, BattleSessionScreen, BattleScreen,
 * ProgramWorkspace, AbilitiesScreen, InventoryScreen, GalleryExchange, GalleryPerks, ArmoryDetailContent,
 * SectionRouteTabs, AbilitySimulator, MailAttachmentPicker, MarketPage, EquipmentOverview, ItemShopScreen,
 * MonsterRankTable, MonsterGiftStats and ThemeNavigationPreview.
 */
@Composable
internal fun Modifier.pageArrival(key: Any?, depth: Int = 0, position: Int = 0): Modifier {
    val destination = Destination(key, depth, position)
    val previous = remember { mutableStateOf(destination) }
    val origin = remember(destination) { previous.value }
    SideEffect { previous.value = destination }
    val progress = remember(destination) { Animatable(if (origin == destination) 1f else 0f) }
    val level = depth.compareTo(origin.depth)
    val fade = level == 0 && LocalFadeTabs.current
    val direction = if (level != 0) level else position.compareTo(origin.position)
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Ltr) direction else -direction
    LaunchedEffect(progress) {
        if (progress.value < 1f) progress.animateTo(1f, tween(if (level > 0) 280 else 220, easing = pageEase))
    }
    return clipToBounds().graphicsLayer {
        val remaining = 1f - progress.value
        alpha = 1f - remaining * .8f
        translationX = if (fade) 0f else sign * remaining * (if (level != 0) 52.dp else 32.dp).toPx()
        translationY = if (!fade && sign == 0) remaining * 10.dp.toPx() else 0f
    }
}
