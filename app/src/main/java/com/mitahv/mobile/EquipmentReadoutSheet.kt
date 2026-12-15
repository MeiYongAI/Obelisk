package com.mitahv.mobile

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.*
import java.text.NumberFormat

internal val LocalEquipmentReader = staticCompositionLocalOf<(suspend (String, String) -> EquipmentReadout?)?> { null }

/** Opens equipment inspection using the language of the underlying screen.
 * @param name String display name. @param originalName String? game name for renamed equipment.
 * @param readout EquipmentReadout containing item stats and metadata. @param onDismiss () -> Unit closing the sheet.
 * @return Unit. Callers: EquipmentOverview, EquipmentSelection, ArmoryEquipmentList, ArmoryDetailContent,
 * BazaarDetailsDialog and LinkedEquipmentViewer.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun EquipmentReadoutSheet(name: String, originalName: String?, readout: EquipmentReadout, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val sheet = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    PageBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = MaterialTheme.colorScheme.surface) {
        CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides configuration) {
            EquipmentReadoutContent(name, originalName, readout, onDismiss)
        }
    }
}

/** Presents equipment values with a shared mode selector and quality menu.
 * @param name String display title. @param originalName String? source title. @param readout EquipmentReadout parsed statistics.
 * @param onDismiss () -> Unit closing the sheet. @param extraContent Optional composable () -> Unit for prize actions.
 * @return Unit. Callers: EquipmentReadoutSheet and LotteryPrizeDetails.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun EquipmentReadoutContent(name: String, originalName: String?, readout: EquipmentReadout,
    onDismiss: () -> Unit, extraContent: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val prefs = remember(context) { AppPreferences(context) }
    val modes = remember(readout) {
        buildList {
            add(EquipmentView.Current)
            if (readout.averageBase != null && readout.quality != null) add(EquipmentView.Percent)
            if (readout.averageBase != null) add(EquipmentView.Base)
            if (readout.maxForge != null && readout.groups.any { group -> group.rows.any { it.forged != null } })
                add(EquipmentView.Forge)
        }
    }
    var mode by rememberSaveable(name, readout.quality) { mutableStateOf(prefs.equipmentView.takeIf { it in modes } ?: EquipmentView.Current) }
    var compare by rememberSaveable(name, readout.quality) { mutableStateOf(readout.quality) }
    var precision by remember { mutableIntStateOf(prefs.rollPrecision) }
    val locale = LocalConfiguration.current.locales[0]
    val rollFormat = remember(locale, precision) {
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = precision; isGroupingUsed = false }
    }
    val number = remember(locale) {
        NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 3; isGroupingUsed = false }
    }
    val forgeFormat = remember(locale) { NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2; isGroupingUsed = false } }
    val readEquipment = LocalEquipmentReader.current
    var verified by remember(readout, readEquipment) { mutableStateOf<EquipmentReadout?>(null) }
    var failure by remember(readout) { mutableStateOf<String?>(null) }
    var attempt by remember(readout) { mutableIntStateOf(0) }
    LaunchedEffect(mode, readout, readEquipment, attempt) {
        val id = readout.equipmentId ?: return@LaunchedEffect
        if (mode != EquipmentView.Forge || verified != null || readEquipment == null ||
            readout.groups.none { group -> group.rows.any { it.estimated } }) return@LaunchedEffect
        failure = null
        try {
            verified = readEquipment(id, originalName ?: name)
        } catch (error: java.io.IOException) {
            failure = failureMessage(error, context)
        }
    }
    val shown = if (mode == EquipmentView.Forge) verified ?: readout else readout
    val basis = compare
    val average = shown.averageBase
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp).withPageBottom(),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EquipmentCandidateName(name, Modifier.weight(1f).semantics { heading() }, originalName, showOriginal = true,
                        style = MaterialTheme.typography.titleLarge)
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, stringResource(R.string.game_ui_close)) }
                }
            }
            if (readout.publicUrl != null) item { EquipmentCopyActions(readout) }
            if (extraContent != null) item { extraContent() }
            if (shown.metadata.isNotEmpty() || shown.levels != null) item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val levels = shown.levels
                    val labels = shown.metadata.map { messageText(it) }
                    val maximum = shown.maxForge?.div(2)
                    val progress = if (levels != null && maximum != null) listOf(
                        "${stringResource(R.string.assist_forge)} ${levels.forge}/$maximum", "IW ${levels.iw}/$maximum"
                    ) else emptyList()
                    (labels + progress).forEach { Text(it, style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
            if (average != null) item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(if (basis == null) R.string.equipment_base_average else R.string.equipment_average),
                                style = MaterialTheme.typography.labelMedium)
                            Text(if (basis == null) rollFormat.format(average) else rollFormat.format(basis.percentage(average)) + "%",
                                style = MaterialTheme.typography.headlineMedium)
                        }
                        if (basis != null) Column(horizontalAlignment = Alignment.End) {
                            Text(stringResource(R.string.equipment_base_average), style = MaterialTheme.typography.labelMedium)
                            Text(rollFormat.format(average), style = MaterialTheme.typography.titleMedium)
                        }
                        var precisionMenu by remember { mutableStateOf(false) }
                        val places = stringResource(R.string.equipment_precision)
                        Box {
                            IconButton(onClick = { precisionMenu = true }) { Icon(Icons.Default.MoreVert, places) }
                            DropdownMenu(expanded = precisionMenu, onDismissRequest = { precisionMenu = false }) {
                                for (digits in 0..3) DropdownMenuItem(text = { Text("$places · $digits") },
                                    trailingIcon = { if (precision == digits) Icon(Icons.Default.Check, null) },
                                    onClick = { precision = digits; prefs.rollPrecision = digits; precisionMenu = false })
                            }
                        }
                    }
                }
            }
            if (modes.size > 1) item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MotionSegments(modes.map { stringResource(it.label) }, modes.indexOf(mode)) {
                        mode = modes[it]
                        prefs.equipmentView = mode
                    }
                    if (basis != null && average != null) {
                        ReadoutMenu(stringResource(R.string.equipment_compare, gameText(basis.name)),
                            RollQuality.entries, basis, { gameText(it.name) }) { compare = it }
                    }
                }
            }
            if (mode == EquipmentView.Forge && failure != null) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(failure.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.app_retry)) }
                }
            }
            shown.groups.forEach { group ->
                item {
                    Column {
                        Text(if (group.name.isBlank()) stringResource(R.string.equipment_ui_stats) else gameText(group.name),
                            Modifier.padding(bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
                            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                                group.rows.forEachIndexed { index, stat ->
                                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                    val metric = when (mode) {
                                        EquipmentView.Current -> null
                                        EquipmentView.Base -> stat.base?.let(number::format)
                                        EquipmentView.Percent -> stat.base?.let { base -> basis?.let { rollFormat.format(it.percentage(base)) + "%" } }
                                        EquipmentView.Forge -> stat.forged?.let { total ->
                                            val gain = total - requireNotNull(stat.amount)
                                            val delta = forgeFormat.format(gain)
                                            (if (stat.estimated) "≈" else "") + forgeFormat.format(total) + stat.unit +
                                                (if (delta == forgeFormat.format(0)) "" else " (" + (if (gain > 0) "+" else "") + delta + ")")
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp).semantics(mergeDescendants = true) {},
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text(gameText(stat.label), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                        if (stat.value.isNotBlank()) Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = 152.dp)) {
                                            val percent = if (mode == EquipmentView.Percent || mode == EquipmentView.Base)
                                                stat.base?.let { basis?.percentage(it) } else null
                                            val ink = when {
                                                percent == null -> MaterialTheme.colorScheme.onSurface
                                                percent >= 70 -> MaterialTheme.colorScheme.primary
                                                percent <= 30 -> MaterialTheme.colorScheme.error
                                                else -> MaterialTheme.colorScheme.onSurface
                                            }
                                            Text(metric ?: stat.value, style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                                                color = ink, textAlign = TextAlign.End)
                                            if (metric != null && mode != EquipmentView.Current) Text(stat.value, style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
}

/** 展示公开链接和论坛代码的复制操作，始终使用原始详情。
 * @param readout EquipmentReadout，含已验证公开地址的实物属性。
 * @return Unit。Callers: EquipmentReadoutContent。
 */
@Composable
private fun EquipmentCopyActions(readout: EquipmentReadout) {
    val context = LocalContext.current
    val url = requireNotNull(readout.publicUrl).toString()
    val code = remember(readout) { readout.forumCode() }
    val linkLabel = stringResource(R.string.equipment_copy_link)
    val codeLabel = stringResource(R.string.equipment_copy_code)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { context.copyEquipment(linkLabel, url) }, contentPadding = PaddingValues(horizontal = 14.dp)) {
            Icon(Icons.Default.Link, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(linkLabel)
        }
        if (code != null) OutlinedButton(onClick = { context.copyEquipment(codeLabel, code) },
            contentPadding = PaddingValues(horizontal = 14.dp)) {
            Icon(Icons.Default.ContentCopy, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(codeLabel)
        }
    }
}

private val EquipmentView.label get() = when (this) {
    EquipmentView.Current -> R.string.equipment_mode_value
    EquipmentView.Percent -> R.string.equipment_mode_percent
    EquipmentView.Base -> R.string.equipment_mode_base
    EquipmentView.Forge -> R.string.equipment_mode_forge
}

/** Shows the active choice and anchors its menu to the same button.
 * @param title Button text. @param options Available choices. @param current Selected choice.
 * @param label Localizes a choice. @param onSelect Applies a selection.
 * @return Unit. Callers: EquipmentReadoutContent.
 */
@Composable
private fun <T> ReadoutMenu(title: String, options: List<T>, current: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(title)
            Icon(Icons.Default.ExpandMore, null, Modifier.size(18.dp).disclosureArrow(open))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, trailingIcon = { if (option == current) Icon(Icons.Default.Check, null) },
                    onClick = { onSelect(option); open = false })
            }
        }
    }
}
