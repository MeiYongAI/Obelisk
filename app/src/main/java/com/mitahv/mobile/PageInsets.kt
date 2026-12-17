package com.mitahv.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Keeps the side rail anchored to the window while each page supplies its own toolbar.
 * @param sideNavigation Boolean selecting a side rail instead of a bottom bar.
 * @param showNavigation Boolean allowing the destinations on this page.
 * @param navigation Composable (Boolean) -> Unit receiving the vertical layout flag.
 * @param snackbarHost Composable () -> Unit showing transient messages.
 * @param topBar Composable () -> Unit providing the current toolbar and route tabs.
 * @param content Composable (PaddingValues) -> Unit receiving the measured top and bottom edges.
 * @return Unit. Callers: MainActivity.kt:GameShell.
 */
@Composable
internal fun GameScaffold(sideNavigation: Boolean, showNavigation: Boolean, navigation: @Composable (Boolean) -> Unit,
    snackbarHost: @Composable () -> Unit, topBar: @Composable () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val frame = if (sideNavigation) Modifier.background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(pageFrameInsets) else Modifier
    Row(Modifier.fillMaxSize().imePadding().then(frame)) {
        if (sideNavigation) MotionReveal(showNavigation, horizontal = true) { navigation(true) }
        Scaffold(contentWindowInsets = pageFrameInsets, snackbarHost = snackbarHost, topBar = topBar,
            bottomBar = { if (!sideNavigation) MotionReveal(showNavigation) { navigation(false) } }, content = content)
    }
}

/** Safe edges handled by the page frame. Its bottom edge belongs to the bar or scroll content. */
internal val pageFrameInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

/** Outer margins shared by page actions and the navigation surface. */
internal val navigationMargin = 20.dp
internal val navigationGap = 8.dp

/** 键盘展开时，滚动视口要排除底部控件，保证聚焦输入框能自动滚动到控件上方。 */
@OptIn(ExperimentalLayoutApi::class)
internal val keyboardVisible: Boolean
    @Composable get() = WindowInsets.isImeVisible

/** Clearance for in-app controls, or null when the window supplies its own safe bottom edge. */
internal val LocalPageBottom = compositionLocalOf<Dp?> { null }

/** Bottom clearance for pages hosted in a game scaffold or directly in the activity window. */
internal val pageBottom: Dp
    @Composable get() = LocalPageBottom.current ?: WindowInsets.safeDrawing.exclude(WindowInsets.ime)
        .asPaddingValues().calculateBottomPadding()

/**
 * Adds clearance for navigation and fixed actions to a scrollable container's content padding.
 * @receiver PaddingValues specifying the content's own margins.
 * @return PaddingValues allowing the last item to scroll above the controls.
 * Callers: GameShell destination lists, AppSettingsScreen, BattleScreen, battle configuration and sheet lists.
 */
@Composable
internal fun PaddingValues.withPageBottom(): PaddingValues = this + PaddingValues(bottom = pageBottom)

/**
 * Measures page actions and navigation together so the last row can scroll clear of both.
 * Standalone windows and sheets reserve their own safe area within the action surface.
 * @param actions Composable controls displayed on the bottom surface.
 * @param modifier Modifier positioning the page in its host.
 * @param showActions Boolean controlling visibility and input during transitions.
 * @param containerColor Color of a standalone window's action surface.
 * @param tonalElevation Dp tonal elevation for a standalone window.
 * @param content Composable column using [pageBottom] for its scroll end padding.
 * @return Unit. Displays the page and its actions.
 * Callers: CharacterScreen, EquipmentOverview, EquipmentSelection, AbilitiesScreen, MonsterOverview, MarketPage,
 * ArmoryEquipmentList, ArmorySelectionReview, MailScreen, MailFolderBrowser, MailFolderSearch,
 * LotteryScreen, LotteryHistorySearch, GameSettingsScreen, BattleProgramScreen, BattleSessionScreen,
 * BattleLayout, InventorySlotEditor, MailAttachmentPicker, BattleStartSheet and ItemShopSheet.
 */
@Composable
internal fun PageWithActions(
    actions: @Composable () -> Unit,
    modifier: Modifier = Modifier.fillMaxSize(),
    showActions: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    tonalElevation: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clearance = pageBottom
    if (LocalPageBottom.current == null) {
        Column(modifier, verticalArrangement = Arrangement.SpaceBetween) {
            CompositionLocalProvider(LocalPageBottom provides if (showActions) 0.dp else clearance) {
                Column(Modifier.fillMaxWidth().weight(1f, fill = false), content = content)
            }
            MotionReveal(showActions) {
                Surface(color = containerColor, tonalElevation = tonalElevation) {
                    Column(Modifier.fillMaxWidth().padding(bottom = clearance)) { actions() }
                }
            }
        }
        return
    }
    Scaffold(modifier = modifier, containerColor = Color.Transparent, contentWindowInsets = WindowInsets(0),
        bottomBar = {
            Box(Modifier.fillMaxWidth().actionBackdrop(clearance).padding(bottom = clearance),
                contentAlignment = Alignment.BottomCenter) {
                MotionReveal(showActions) {
                    // The measured floating bar already includes its upper margin.
                    val gap = (navigationGap - clearance).coerceAtLeast(0.dp)
                    Surface(Modifier.padding(horizontal = navigationMargin).padding(bottom = gap)
                        .widthIn(max = 560.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
                        Column { actions() }
                    }
                }
            }
        },
    ) { padding ->
        val bottom = padding.calculateBottomPadding()
        val reserve = keyboardVisible
        CompositionLocalProvider(LocalPageBottom provides if (reserve) 0.dp else bottom) {
            Column(Modifier.fillMaxSize().padding(bottom = if (reserve) bottom else 0.dp), content = content)
        }
    }
}

/** Softens partially visible rows around the controls without intercepting list gestures.
 * @receiver Modifier covering the actions and the bottom clearance.
 * @param clearance Dp reserved by the navigation host, excluded from the reveal height.
 * @return Modifier drawing a fade only while an action panel occupies space.
 * Callers: PageWithActions.
 */
@Composable
private fun Modifier.actionBackdrop(clearance: Dp): Modifier {
    val color = MaterialTheme.colorScheme.background
    return drawWithCache {
        val height = size.height - clearance.roundToPx()
        val fade = 16.dp.toPx()
        val opacity = (height / fade).coerceIn(0f, 1f) * 0.72f
        val brush = Brush.verticalGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = opacity)),
            startY = -fade, endY = fade)
        onDrawBehind {
            if (height > 0f) drawRect(brush, topLeft = Offset(0f, -fade), size = Size(size.width, size.height + fade))
        }
    }
}

/**
 * Hosts a sheet whose scrolling content extends behind the window's gesture handle.
 * @param onDismissRequest Callback closing the sheet.
 * @param sheetState Material sheet state controlling its available heights.
 * @param modifier Modifier for the sheet container.
 * @param containerColor Background of the sheet surface.
 * @param scrimColor Color drawn behind the sheet while it is visible.
 * @param content Sheet contents using [pageBottom] from this window.
 * @return Unit. Displays the modal sheet.
 * Callers: EquipmentReadoutSheet, MobileChoiceSheet, BattleLogSheet, RuleEditorSheet, OverviewStatSheet,
 * CustomColorSheet, BattleStartSheet, game settings, inventory, mail, shop and armory selection sheets.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    modifier: Modifier = Modifier,
    containerColor: Color = BottomSheetDefaults.ContainerColor,
    scrimColor: Color = BottomSheetDefaults.ScrimColor,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier,
        containerColor = containerColor,
        scrimColor = scrimColor,
        contentWindowInsets = { BottomSheetDefaults.modalWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top) },
    ) {
        CompositionLocalProvider(LocalPageBottom provides null) { content() }
    }
}
