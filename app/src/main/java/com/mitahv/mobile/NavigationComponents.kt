package com.mitahv.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Surface
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.data.GalleryDestination
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvSection
import com.mitahv.mobile.model.HvWallet
import com.mitahv.mobile.model.HvWorld
import java.text.NumberFormat

/**
 * Displays game sections and settings with one shared indicator and press scaling in every layout.
 *
 * @param selected HvSection? selected game section, or null for the settings tab.
 * @param enabled Predicate returning whether the player can open each [HvSection].
 * @param onSelected Callback receiving the [HvSection] activated by the player.
 * @param vertical Boolean requesting a side rail inside the shell's safe content area.
 * @param onSettings Opens app settings. @param settingsEnabled Whether settings can be opened.
 * @return Unit. Emits section navigation with the current selection.
 * Callers: MainActivity.kt:GameShell.
 */
@Composable
internal fun SectionNavigation(
    selected: HvSection?,
    enabled: (HvSection) -> Boolean,
    onSelected: (HvSection) -> Unit,
    vertical: Boolean,
    onSettings: () -> Unit,
    settingsEnabled: Boolean,
) {
    val count = HvSection.entries.size + 1
    val selectedIndex = selected?.ordinal ?: HvSection.entries.size
    val iconsOnly = LocalNavigationIconsOnly.current
    val item: @Composable (Int, Modifier) -> Unit = { index, modifier ->
        val section = HvSection.entries.getOrNull(index)
        val available = if (section == null) settingsEnabled else enabled(section)
        NavigationDestination(section, section == selected, available, iconsOnly, modifier) {
            if (section == null) onSettings() else onSelected(section)
        }
    }
    if (vertical) {
        NavigationRail(modifier = Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = pageBottom),
            windowInsets = WindowInsets(0)) {
            Column(Modifier.selectableGroup().selectionTrack(selectedIndex, count, SelectionTrack.Rail)) {
                repeat(count) { item(it, Modifier.width(80.dp)) }
            }
        }
    } else if (LocalFloatingBar.current) {
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = navigationMargin, vertical = navigationGap),
            contentAlignment = Alignment.Center) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 4.dp) {
                Row(Modifier.padding(horizontal = 6.dp).fillMaxWidth().selectableGroup()
                    .selectionTrack(selectedIndex, count, SelectionTrack.Bar)) {
                    repeat(count) { item(it, Modifier.weight(1f)) }
                }
            }
        }
    } else {
        Surface(color = MaterialTheme.colorScheme.background) {
            Row(Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .selectableGroup().selectionTrack(selectedIndex, count, SelectionTrack.Bar)) {
                repeat(count) { item(it, Modifier.weight(1f)) }
            }
        }
    }
}

/** Draws one destination with its icon centered on the selection track, with or without a label.
 * @param section HvSection? identifying a game section or null for settings.
 * @param active Boolean indicating the selected tab. @param enabled Boolean permitting selection.
 * @param iconsOnly Boolean hiding the visible label while keeping its spoken name.
 * @param modifier Modifier allocating space in the bar or rail.
 * @param preview Boolean identifying the sample controls to accessibility services.
 * @param onSelect () -> Unit activating this tab. @return Unit.
 * Callers: SectionNavigation and ThemeNavigationPreview.
 */
@Composable
internal fun NavigationDestination(section: HvSection?, active: Boolean, enabled: Boolean, iconsOnly: Boolean,
    modifier: Modifier, preview: Boolean = false, onSelect: () -> Unit) {
    val label = if (section == null) stringResource(R.string.app_settings) else gameText(section.label)
    val spoken = if (preview) stringResource(R.string.theme_preview, label) else label
    val colors = MaterialTheme.colorScheme
    val tint by animateColorAsState(when {
        !enabled -> colors.onSurface.copy(alpha = .38f)
        active -> colors.primary
        else -> colors.onSurfaceVariant
    }, tween(220), label = "Destination tint")
    val scale = animateFloatAsState(if (active) 1.08f else 1f, spring(.6f, 390f), label = "Destination icon")
    val image = when (section) {
        HvSection.Character -> Icons.Filled.Person
        HvSection.Bazaar -> Icons.Filled.Storefront
        HvSection.Battle -> Icons.Filled.Bolt
        null -> Icons.Filled.Settings
    }
    Column(modifier.motionChoice(active, enabled, Role.Tab, indication = null, onClick = onSelect)
        .semantics { if (iconsOnly || preview) contentDescription = spoken }
        .heightIn(min = if (iconsOnly) 56.dp else 76.dp).padding(top = 16.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(image, null, Modifier.size(24.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value }, tint)
        if (!iconsOnly) {
            val style = MaterialTheme.typography.labelMedium
            val autoSize = remember(style.fontSize) {
                TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = style.fontSize, stepSize = .5.sp)
            }
            Text(label, Modifier.padding(horizontal = 2.dp).then(if (preview) Modifier.clearAndSetSemantics {} else Modifier),
                style = style, autoSize = autoSize, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Displays section tabs with distinct localized labels for the character overview and game preferences.
 *
 * @param routes List of [HvRoute] destinations offered by the current section.
 * @param selectedRoute [HvRoute] selected in the game shell.
 * @param enabled Boolean indicating whether navigation is available.
 * @param onRouteSelected Callback receiving the [HvRoute] activated by the player.
 * @return Unit. Emits the scrollable tab row into the composition.
 * Callers: MainActivity.kt:GameShell.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SectionRouteTabs(
    routes: List<HvRoute>,
    selectedRoute: HvRoute,
    enabled: Boolean,
    onRouteSelected: (HvRoute) -> Unit,
) {
    if (routes.isEmpty()) return
    val selectedIndex = routes.indexOf(selectedRoute)
    PrimaryScrollableTabRow(
        modifier = Modifier.pageArrival(selectedRoute.category, position = selectedRoute.category.ordinal),
        selectedTabIndex = selectedIndex.coerceAtLeast(0),
        scrollState = key(selectedRoute.category) { rememberScrollState() },
        edgePadding = 8.dp,
        minTabWidth = 64.dp,
        containerColor = MaterialTheme.colorScheme.background,
        divider = {},
        indicator = {
            if (selectedIndex >= 0) TabRowDefaults.PrimaryIndicator(
                modifier = Modifier.tabIndicatorOffset(selectedIndex, matchContentSize = true),
            )
        },
    ) {
        routes.forEach { route ->
            Tab(
                selected = route == selectedRoute,
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                enabled = enabled,
                onClick = { onRouteSelected(route) },
                text = {
                    val label = when (route) {
                        HvRoute.Character -> stringResource(R.string.game_ui_character_overview)
                        HvRoute.Settings -> stringResource(R.string.hv_preferences)
                        else -> gameText(route.label)
                    }
                    Text(label, maxLines = 1, softWrap = false)
                },
            )
        }
    }
}

/**
 * Opens the world selector and identifies the current world in its collapsed control.
 *
 * @param world [HvWorld] currently selected by the player.
 * @param enabled Boolean indicating whether a world switch is available.
 * @param compact Boolean requesting a world-specific icon when space is limited.
 * @param onWorldSelected Callback receiving a different [HvWorld] selected by the player.
 * @return Unit. Emits the selector and its anchored menu.
 * Callers: MainActivity.kt:GameShell.
 */
@Composable
internal fun CompactWorldButton(
    world: HvWorld,
    enabled: Boolean,
    compact: Boolean = false,
    onWorldSelected: (HvWorld) -> Unit,
) {
    var expanded by remember(world, enabled) { mutableStateOf(false) }
    val worldName = gameText(world.label)
    val switchLabel = stringResource(R.string.game_ui_switch_world)
    Box {
        if (compact) {
            IconButton(
                onClick = { expanded = true },
                enabled = enabled,
                modifier = Modifier.semantics { stateDescription = worldName },
            ) {
                Icon(if (world == HvWorld.Persistent) Icons.Filled.Public else Icons.Filled.AutoAwesome, switchLabel)
            }
        } else {
            TextButton(
                onClick = { expanded = true },
                enabled = enabled,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text(worldName, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Filled.ExpandMore, switchLabel, Modifier.size(18.dp).disclosureArrow(expanded))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            HvWorld.entries.forEach { item ->
                DropdownMenuItem(
                    text = { Text(gameText(item.label)) },
                    trailingIcon = { if (item == world) Icon(Icons.Filled.Check, null) },
                    modifier = Modifier.semantics { selected = item == world },
                    onClick = {
                        expanded = false
                        if (item != world) onWorldSelected(item)
                    },
                )
            }
        }
    }
}

/**
 * Shows the current stamina beside the action that opens its details.
 *
 * @param value String containing the server's stamina value without its label.
 * @param enabled Boolean indicating whether the stamina details can be opened.
 * @param onClick Callback opening the stamina details.
 * @return Unit. Emits the stamina button into the composition.
 * Callers: MainActivity.kt:GameShell.
 */
@Composable
internal fun StaminaButton(value: String, enabled: Boolean, onClick: () -> Unit) {
    val description = stringResource(R.string.game_ui_stamina_value, value)
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = 48.dp),
        contentPadding = PaddingValues(horizontal = 6.dp),
    ) {
        Icon(Icons.Filled.Bolt, null, Modifier.size(20.dp))
        Text(value, Modifier.padding(start = 2.dp).clearAndSetSemantics { contentDescription = description },
            style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/**
 * Opens a read-only balance dialog and requests current balances when it enters the composition.
 *
 * @param wallet [HvWallet] with the latest observed values for the current account and world.
 * @param onDismiss () -> Unit returning to the game.
 * @param onGallery Opens the chosen account page.
 * @param enabled Boolean indicating whether the player may request current balances.
 * @param onRefresh Suspending callback that updates balances and returns a localized error String or null.
 * @return Unit. Emits the balance dialog.
 * Callers: MainActivity.kt:GameShell.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WalletDialog(
    wallet: HvWallet,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onGallery: (GalleryDestination) -> Unit,
    onRefresh: suspend () -> String?,
) {
    val title = stringResource(R.string.game_ui_wallet)
    var refreshAttempt by remember { mutableIntStateOf(0) }
    var loading by remember(enabled, refreshAttempt) { mutableStateOf(enabled) }
    var error by remember(enabled, refreshAttempt) { mutableStateOf<String?>(null) }
    LaunchedEffect(enabled, refreshAttempt) {
        if (enabled) {
            error = onRefresh()
            loading = false
        }
    }
    val locale = LocalConfiguration.current.locales[0]
    val numbers = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val unavailable = stringResource(R.string.game_ui_wallet_balance_unavailable)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                wallet.balances.forEach { (name, amount) ->
                    FlowRow(
                        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(name, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (amount == null) {
                            Text("—", Modifier.clearAndSetSemantics { contentDescription = unavailable })
                        } else {
                            Text(numbers.format(amount), style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
                error?.let { message ->
                    Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.error)
                }
                if (wallet.world == HvWorld.Persistent) {
                    HorizontalDivider()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GalleryDestination.entries.forEach { destination ->
                            AssistChip(onClick = { onGallery(destination) }, label = { Text(stringResource(destination.title)) })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_close)) } },
        dismissButton = {
            if (error != null) TextButton(onClick = { refreshAttempt++ }, enabled = enabled && !loading) {
                Text(stringResource(R.string.app_retry))
            }
        },
    )
}
