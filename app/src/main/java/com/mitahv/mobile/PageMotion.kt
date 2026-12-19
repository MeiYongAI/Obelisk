package com.mitahv.mobile

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.Dp
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.round
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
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
 * @return Unit. Callers: PageWithActions, OverviewHeader, MonsterOverview, MonsterGiftStats,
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

private val cardSlide = spring<IntOffset>(dampingRatio = 1f, stiffness = 440f, visibilityThreshold = IntOffset(1, 1))
/** One fixed button per outer stack. Nested stacks share it and retain only their layout offsets. */
private class BackLayer {
    var action by mutableStateOf<BackAction?>(null)
    var position by mutableStateOf(IntOffset.Zero)
}

private class BackAction(val click: State<() -> Unit>, val enabled: State<Boolean>, val label: State<String>) {
    var position by mutableStateOf<IntOffset?>(null)
}

private class PageOrigin(val layer: BackLayer, val parent: PageOrigin?) {
    var surface: LayoutCoordinates? = null
    var viewport: LayoutCoordinates? = null

    /** Sum toolbar offsets within pages, excluding each card's slide relative to its viewport.
     * @param child LayoutCoordinates inside this page. @return IntOffset in the outer viewport. Callers: PageBackButton, offset.
     */
    fun offset(child: LayoutCoordinates): IntOffset {
        val local = requireNotNull(surface).localPositionOf(child, Offset.Zero).round()
        return if (parent == null) local else parent.offset(requireNotNull(viewport)) + local
    }
}

private val LocalPageOrigin = compositionLocalOf<PageOrigin?> { null }

/** Reserves the toolbar slot and routes only the active page's action to the stationary layer.
 * @param onClick Current navigation action. @param enabled Whether navigation is allowed.
 * @param description Accessible action label. @return Unit. Callers: settings, mail, login, battle and game toolbars.
 */
@Composable
internal fun PageBackButton(onClick: () -> Unit, enabled: Boolean = true,
    description: String = stringResource(R.string.app_back)) {
    val origin = LocalPageOrigin.current
    if (origin == null) {
        IconButton(onClick = onClick, enabled = enabled) { Icon(Icons.AutoMirrored.Filled.ArrowBack, description) }
        return
    }
    val click = rememberUpdatedState(onClick)
    val available = rememberUpdatedState(enabled)
    val label = rememberUpdatedState(description)
    val action = remember { BackAction(click, available, label) }
    if (LocalPageActive.current) DisposableEffect(origin, action) {
        origin.layer.action = action
        onDispose { if (origin.layer.action === action) origin.layer.action = null }
    }
    Spacer(Modifier.size(48.dp).onGloballyPositioned { action.position = origin.offset(it) })
}

/** Draws and hit-tests above the moving cards. @param layer Outer stack state. @return Unit. Callers: PageStack. */
@Composable
private fun BoxScope.BackOverlay(layer: BackLayer) {
    val action = layer.action
    val position = action?.position
    if (position != null) SideEffect { layer.position = position }
    val presence = animateFloatAsState(if (position != null) 1f else 0f,
        spring(dampingRatio = .75f, stiffness = 230f), label = "Back arrow")
    if (position == null && presence.value <= 0f) return
    Box(Modifier.align(AbsoluteAlignment.TopLeft).absoluteOffset { position ?: layer.position }.size(48.dp), contentAlignment = Alignment.Center) {
        val icon = Modifier.graphicsLayer {
            alpha = presence.value.coerceIn(0f, 1f)
            scaleX = 1f + .2f * (1f - presence.value)
            scaleY = scaleX
        }
        if (action != null && position != null) {
            IconButton(onClick = { if (layer.action === action) action.click.value() }, enabled = action.enabled.value) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, action.label.value, icon)
            }
        } else Icon(Icons.AutoMirrored.Filled.ArrowBack, null, icon)
    }
}

/** Keeps the departing layout intact while its replacement takes over the viewport.
 * @param level Int navigation depth. A change at equal depth updates the existing composition.
 * @param content Composable () -> Unit capturing this destination's toolbar, body and navigation.
 * @return Unit. Callers: ObeliskApp, GameShell, BattleHistoryScreen and LoginScreen.
 */
@Composable
internal fun PageFrame(level: Int, content: @Composable () -> Unit) {
    PageStack(level, depth = { it }) { page ->
        // Capture only the last committed layout, never a second copy of the incoming page.
        val committed = remember { mutableStateOf(content) }
        if (page == level) SideEffect { committed.value = content }
        val render = if (page == level) content else committed.value
        render()
    }
}

/** Slides the upper page over its parent, with both surfaces moving on the same spring.
 * @param target T containing the currently visible page and its data.
 * @param depth (T) -> Int returning navigation depth, with zero for the root.
 * @param modifier Modifier giving the stack its viewport.
 * @param pageKey (T) -> Any? stable identity independent of edits within a page.
 * @param content Composable BoxScope.(T) -> Unit rendering each page, including the outgoing one.
 * @return Unit. Callers: PageFrame, BattleProgramScreen, ProgramWorkspace and GameSettingsScreen.
 */
@Composable
internal fun <T> PageStack(target: T, depth: (T) -> Int, modifier: Modifier = Modifier.fillMaxSize(),
    pageKey: (T) -> Any? = { it }, content: @Composable BoxScope.(T) -> Unit) {
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1 else -1
    val initialDepth = remember { depth(target) }
    val stack = androidx.compose.animation.core.updateTransition(target, label = "Page stack")
    val parent = LocalPageOrigin.current
    val layer = parent?.layer ?: remember { BackLayer() }
    val viewport = remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(modifier.clipToBounds().onPlaced { viewport.value = it }) {
        stack.AnimatedContent(Modifier.fillMaxSize(), contentKey = pageKey, transitionSpec = {
            val change = depth(targetState).compareTo(depth(initialState))
            val transform = when {
                change > 0 -> slideInHorizontally(cardSlide) { direction * it } togetherWith
                    slideOutHorizontally(cardSlide) { -direction * it * 3 / 10 }
                change < 0 -> slideInHorizontally(cardSlide) { -direction * it * 3 / 10 } togetherWith
                    slideOutHorizontally(cardSlide) { direction * it }
                else -> fadeIn(tween(220)) togetherWith fadeOut(tween(180))
            }
            transform.targetContentZIndex = (depth(targetState) - initialDepth).toFloat()
            transform.using(null)
        }) { page ->
            val active = LocalPageActive.current && pageKey(page) == pageKey(target)
            val origin = remember(layer, parent) { PageOrigin(layer, parent) }
            val shade = stack.animateFloat(transitionSpec = { spring(stiffness = 440f) }, label = "Covered page") {
                if (depth(it) > depth(page)) .1f else 0f
            }
            CompositionLocalProvider(LocalPageActive provides active, LocalPageOrigin provides origin) {
                Box(Modifier.fillMaxSize().onPlaced {
                    origin.surface = it
                    origin.viewport = viewport.value
                }.background(MaterialTheme.colorScheme.surface).motionInput(active)
                    .drawWithContent {
                        drawContent()
                        if (shade.value > 0f) drawRect(Color.Black, alpha = shade.value)
                    }) { content(page) }
            }
        }
        if (parent == null) BackOverlay(layer)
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
