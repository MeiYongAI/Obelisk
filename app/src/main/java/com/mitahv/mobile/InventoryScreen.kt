package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*

/**
 * Displays inventory categories and the character's battle-item slots.
 *
 * @param page [CharacterSectionsPage] containing inventory rows and slot forms.
 * @param access [PageInteraction] permissions for inspecting and equipping items.
 * @param onAction Callback that submits the selected [NativeAction].
 * @return [Unit].
 * Callers: CharacterSectionsScreen.kt:CharacterSectionsScreen.
 */
@Composable
internal fun InventoryScreen(page: CharacterSectionsPage, access: PageInteraction,
    onAction: (NativeAction) -> Unit) {
    val busy = !access.canSubmit
    val rows = remember(page.groups) { page.groups.flatMap { it.rows } }
    val groups = remember(rows) { rows.groupBy { it.inventory?.category.orEmpty() } }
    val slots = page.forms.filter { it.inventorySlot != null }
    val equippedItems = remember(slots) { slots.mapNotNull { it.fields.firstOrNull()?.value }.toSet() }
    val families = slots.map { it.inventorySlot!!.kind }.distinct()
    var showingSlots by rememberSaveable { mutableStateOf(false) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var browsingItems by rememberSaveable { mutableStateOf(false) }
    val inItemList = browsingItems && (category == null || category in groups)
    val currentCategory = category
    var family by rememberSaveable { mutableStateOf(CharacterInventoryKind.General) }
    val currentFamily = family.takeIf { it in families } ?: families.firstOrNull()
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var slotId by rememberSaveable { mutableStateOf<String?>(null) }
    val listStates = rememberSaveableStateHolder()

    BackHandler(enabled = !showingSlots && inItemList && detailId == null) { browsingItems = false }

    val selectedSlot = slots.firstOrNull { it.inventorySlot?.id == slotId }
    if (selectedSlot != null) {
        BackHandler { slotId = null }
        InventorySlotEditor(selectedSlot, busy, onDismiss = { slotId = null },
            onAction = { slotId = null; onAction(it) })
        return
    }

    Column(Modifier.fillMaxSize()) {
        MotionSegments(listOf(stringResource(R.string.game_ui_items), stringResource(R.string.game_ui_battle_slots)),
            if (showingSlots) 1 else 0, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            showingSlots = it == 1
        }
        if (showingSlots) {
            Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 12.dp)) {
                CharacterInventoryKind.entries.forEach { kind ->
                    InventoryCategory(stringResource(kind.label), currentFamily == kind,
                        modifier = Modifier.weight(1f), enabled = kind in families) { family = kind }
                }
            }
        } else if (inItemList) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { browsingItems = false }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.inventory_ui_categories))
                }
                Text(inventoryCategoryName(currentCategory), Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium)
            }
        }
        val viewKey = when {
            showingSlots -> "slots:$currentFamily"
            !inItemList -> "directory"
            currentCategory == null -> "all-items"
            else -> "category:$currentCategory"
        }
        Box(Modifier.weight(1f).fillMaxWidth().pageArrival(viewKey, depth = if (!showingSlots && inItemList) 1 else 0,
            position = if (showingSlots) 1 + (currentFamily?.ordinal ?: 0) else 0)) {
            listStates.SaveableStateProvider(viewKey) {
                val padding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp).withPageBottom()
                if (showingSlots) {
                    val visibleSlots = slots.filter { it.inventorySlot?.kind == currentFamily }
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding,
                        verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (page.notices.isNotEmpty()) item { InventoryNotices(page.notices) }
                        if (visibleSlots.isEmpty()) item { InventoryEmpty(R.string.game_ui_no_slots) }
                        items(visibleSlots, key = { it.inventorySlot!!.id }) { slot ->
                            InventorySlotTile(slot, !access.canNavigate) { slotId = slot.inventorySlot!!.id }
                        }
                    }
                } else if (!inItemList) {
                    LazyVerticalGrid(GridCells.Adaptive(148.dp), Modifier.fillMaxSize(), contentPadding = padding,
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (page.notices.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { InventoryNotices(page.notices) }
                        if (rows.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { InventoryEmpty(R.string.game_ui_no_items) }
                        else {
                            item(key = "all") {
                                InventoryCategoryTile(null, rows) { category = null; browsingItems = true }
                            }
                            groups.forEach { (group, entries) ->
                                item(key = "category:$group") {
                                    InventoryCategoryTile(group, entries) { category = group; browsingItems = true }
                                }
                            }
                        }
                    }
                } else {
                    val entries = if (currentCategory == null) rows else groups[currentCategory].orEmpty()
                    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding) {
                        if (page.notices.isNotEmpty()) item { InventoryNotices(page.notices) }
                        if (entries.isEmpty()) item { InventoryEmpty(R.string.game_ui_no_items) }
                        items(entries, key = { it.inventory?.id ?: it.title }) { row ->
                            InventoryItemRow(row, row.inventory?.id in equippedItems) { detailId = row.inventory?.id ?: row.title }
                        }
                    }
                }
            }
        }
    }
    rows.firstOrNull { (it.inventory?.id ?: it.title) == detailId }?.let { row ->
        InventoryItemDetails(row, busy, onDismiss = { detailId = null },
            onAction = { detailId = null; onAction(it) })
    }
}

private val CharacterInventoryKind.label: Int
    get() = when (this) {
        CharacterInventoryKind.General -> R.string.inventory_ui_general
        CharacterInventoryKind.Scroll -> R.string.inventory_ui_scrolls
        CharacterInventoryKind.Infusion -> R.string.inventory_ui_infusions
    }

@Composable
private fun InventoryNotices(notices: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        notices.forEach { notice ->
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(messageText(notice), Modifier.fillMaxWidth().padding(12.dp),
                    color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }
}

@Composable
private fun InventoryEmpty(label: Int) {
    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun InventoryQuantity(count: String) {
    if (count.isBlank()) return
    val description = stringResource(R.string.inventory_ui_quantity, count)
    Text("× $count", Modifier.semantics { contentDescription = description },
        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Animates the selected inventory family and its underline.
 * @param label String family name. @param selected Boolean active family. @param modifier Modifier defining its slot.
 * @param enabled Boolean availability. @param onClick () -> Unit selecting this family. @return Unit. Callers: InventoryScreen.
 */
@Composable
private fun InventoryCategory(label: String, selected: Boolean, modifier: Modifier = Modifier,
    enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.motionChoice(selected, enabled, Role.Tab, onClick = onClick)
        .heightIn(min = 48.dp).widthIn(min = 48.dp), contentAlignment = Alignment.Center) {
        val color by animateColorAsState(when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
            selected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }, label = "Category tint")
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge, color = color)
        val width = animateFloatAsState(if (selected) 1f else 0f, label = "Category underline")
        HorizontalDivider(Modifier.align(Alignment.BottomCenter).width(24.dp).graphicsLayer { scaleX = width.value },
            thickness = 2.dp, color = color)
    }
}

@Composable
private fun inventoryCategoryName(group: String?): String = when (group) {
    null -> stringResource(R.string.game_ui_all)
    "" -> stringResource(R.string.ability_ui_other)
    else -> gameText(group)
}

@Composable
private fun InventoryCategoryTile(group: String?, entries: List<CharacterSectionRow>, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (group == null) Icon(Icons.Default.Inventory2, null, Modifier.size(30.dp), tint = MaterialTheme.colorScheme.primary)
            else ItemArtwork(entries.first().title, group, Modifier.size(30.dp))
            Text(inventoryCategoryName(group), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.inventory_ui_kind_count, entries.size),
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun InventoryItemRow(row: CharacterSectionRow, equipped: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        ItemArtwork(row.title, row.inventory?.category.orEmpty(), Modifier.size(28.dp))
        Text(gameText(row.title), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (equipped) Icon(Icons.Default.Check, stringResource(R.string.inventory_ui_equipped),
            Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        InventoryQuantity(row.value)
    }
}

@Composable
private fun InventoryItemDetails(row: CharacterSectionRow, busy: Boolean, onDismiss: () -> Unit,
    onAction: (NativeAction) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ItemArtwork(row.title, row.inventory?.category.orEmpty(), Modifier.size(36.dp))
                Text(gameText(row.title))
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                InventoryQuantity(row.value)
                if (row.expandedDetail.isNotBlank()) Text(gameText(row.expandedDetail))
            }
        },
        confirmButton = {
            row.actions.firstOrNull()?.let { action ->
                Button(onClick = { onAction(action) }, enabled = !busy) { Text(stringResource(R.string.inventory_ui_equip)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.game_ui_close)) } },
    )
}

@Composable
private fun InventorySlotTile(form: CharacterSectionForm, busy: Boolean, onClick: () -> Unit) {
    val field = form.fields.first()
    val option = field.options.firstOrNull { it.value == field.value }
    val empty = field.value == "0"
    Surface(onClick = onClick, enabled = !busy && field.enabled, shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (empty) Icon(Icons.Default.Add, null, Modifier.size(24.dp))
            else if (option != null) ItemArtwork(option.itemName, "", Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(characterLabel(form.title), style = MaterialTheme.typography.labelSmall)
                Text(if (empty) stringResource(R.string.character_ui_empty) else gameText(option?.itemName.orEmpty()),
                    style = MaterialTheme.typography.titleSmall)
            }
            if (!empty && option != null) InventoryQuantity(option.itemCount)
        }
    }
}

// The parser keeps the original option label for other form consumers.
private val CharacterFieldOption.itemName: String get() = label.substringBeforeLast(" · ", label)
private val CharacterFieldOption.itemCount: String get() = label.substringAfterLast(" · ", "")

@Composable
private fun InventorySlotEditor(form: CharacterSectionForm, busy: Boolean, onDismiss: () -> Unit,
    onAction: (NativeAction) -> Unit) {
    val field = form.fields.first()
    var selected by rememberSaveable(form.inventorySlot?.id, field.value) { mutableStateOf(field.value) }
    val title = characterLabel(form.title)
    val choices = remember(field) { field.options.sortedBy { if (it.value == field.value) 0 else 1 } }
    val values = mapOf(field.name to selected)
    PageWithActions(modifier = Modifier.fillMaxSize(), containerColor = MaterialTheme.colorScheme.surfaceContainerLow, actions = {
        Button(onClick = { onAction(form.actionWith(values, emptyMap())) },
            enabled = !busy && field.enabled && selected != field.value && form.canSubmit(values),
            modifier = Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp)) {
            Text(stringResource(if (selected == "0" && field.value != "0") R.string.inventory_ui_remove else R.string.inventory_ui_equip))
        }
    }) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.inventory_ui_back_to_slots)) }
            Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).selectableGroup(),
            contentPadding = PaddingValues(horizontal = 16.dp).withPageBottom(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(choices, key = { it.value }) { option ->
                val chosen = selected == option.value
                Surface(selected = chosen, onClick = { selected = option.value },
                    enabled = !busy && field.enabled && option.enabled,
                    shape = MaterialTheme.shapes.large,
                    color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                    contentColor = if (chosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Row(Modifier.heightIn(min = 48.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (option.value != "0") ItemArtwork(option.itemName, "", Modifier.size(28.dp))
                            Text(if (option.value == "0") stringResource(R.string.character_ui_empty) else gameText(option.itemName),
                                Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                            InventoryQuantity(option.itemCount)
                            if (chosen) Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                        }
                        if (chosen && option.detail.isNotBlank()) Text(gameText(option.detail), Modifier.padding(bottom = 12.dp),
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
