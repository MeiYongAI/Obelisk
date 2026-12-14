package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.model.BattleScene
import org.json.JSONArray
import java.io.IOException

private val assignmentSaver = Saver<Map<BindingScope, String>, String>(
    save = { it.bindingRecords().toString() }, restore = { JSONArray(it).sceneAssignments() })

internal val overviewScenes = listOf(
    BattleScene.Arena to Icons.Outlined.EmojiEvents,
    BattleScene.Battle1000 to Icons.Outlined.AllInclusive,
    BattleScene.Item to Icons.Outlined.Diamond,
    BattleScene.Tower to Icons.Outlined.Castle,
    BattleScene.Colosseum to Icons.Outlined.WaterDrop,
)

private val assignmentScenes = overviewScenes + (BattleScene.Encounter to Icons.Outlined.Bolt)

/** Formats one roster entry without translating the player's custom name.
 * @param persona Boolean selecting persona or equipment set numbering.
 * @param id Int, positive slot number. @param name String?, game label if available.
 * @return String identifying the slot. Callers: BattleBindingsScreen.
 */
@Composable
private fun slotLabel(persona: Boolean, id: Int, name: String?): String {
    val number = stringResource(if (persona) R.string.rule_persona_number else R.string.rule_set_number, id)
    return if (name.isNullOrBlank() || name == number) number else "$number · $name"
}

/** Edits a draft of the scene assignments without changing the game's active persona or set.
 * @param library BattleProgramStore for the current account and world.
 * @param loadSlots Suspend function returning persona (true) or equipment set (false) labels by ID.
 * @param onBack Callback closing the editor after saving or discarding.
 * @return Unit. Callers: BattleProgramScreen.
 */
@Composable
internal fun BattleBindingsScreen(library: BattleProgramStore, loadSlots: suspend (Boolean) -> Map<Int, String>, onBack: () -> Unit) {
    var draft by rememberSaveable(library, stateSaver = assignmentSaver) { mutableStateOf(library.bindings) }
    val first = library.bindings.keys.firstOrNull()?.slot
    var persona by rememberSaveable(library) { mutableStateOf(first?.personaId) }
    var equipmentSet by rememberSaveable(library) { mutableStateOf(first?.equipmentSet) }
    var picker by rememberSaveable { mutableStateOf("") }
    val rosters = remember(library) { mutableStateMapOf<Boolean, Map<Int, String>>() }
    val slot = persona?.let { id -> equipmentSet?.let { BattleSlot(id, it) } }
    val available = library.programs.filter { it.canApply }.associateBy { it.id }
    val dirty = draft != library.bindings
    val back = { if (dirty) picker = "discard" else onBack() }
    val dismiss = { picker = "" }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    BackHandler(enabled = LocalPageActive.current, onBack = back)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(pageFrameInsets), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back)) }
                Text(stringResource(R.string.binding_title), Modifier.semantics { heading() }, style = type.titleLarge)
            }
            BoxWithConstraints(Modifier.widthIn(max = 720.dp).fillMaxWidth().weight(1f).padding(horizontal = 16.dp)) {
                val stacked = maxWidth < 328.dp * LocalDensity.current.fontScale
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp)) {
                    library.manualProgram?.let { manual ->
                        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.binding_manual, manual.name), Modifier.weight(1f), style = type.bodyMedium)
                            TextButton(onClick = { library.applyManually(null) }) { Text(stringResource(R.string.rule_resume_auto)) }
                        }
                    }
                    FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (stacked) 1 else 2,
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SlotSelector(Modifier.weight(1f), Icons.Outlined.Person,
                            persona?.let { slotLabel(true, it, rosters[true]?.get(it)) } ?: stringResource(R.string.binding_select_persona),
                        ) { picker = "persona" }
                        SlotSelector(Modifier.weight(1f), Icons.Outlined.Layers,
                            equipmentSet?.let { slotLabel(false, it, rosters[false]?.get(it)) } ?: stringResource(R.string.binding_select_set),
                            enabled = persona != null) { picker = "set" }
                    }
                    Text(stringResource(R.string.binding_scenes), Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp)
                        .semantics { heading() }, color = colors.primary, style = type.titleSmall)
                    if (available.isEmpty()) Text(stringResource(R.string.binding_need_program),
                        Modifier.padding(start = 4.dp, bottom = 12.dp), style = type.bodyMedium, color = colors.onSurfaceVariant)
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = colors.surfaceContainerLow) {
                        Column {
                            assignmentScenes.forEachIndexed { index, (scene, icon) ->
                                if (index > 0) HorizontalDivider(Modifier.padding(start = 56.dp, end = 16.dp), color = colors.outlineVariant)
                                val program = slot?.let { draft[BindingScope(it, scene)] }?.let(available::get)
                                SceneAssignment(icon, battleSceneLabel(scene), program?.name, stacked,
                                    enabled = slot != null && available.isNotEmpty()) { picker = scene.name }
                            }
                        }
                    }
                }
            }
            Button(onClick = { library.saveBindings(draft); onBack() }, enabled = dirty,
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp,
                    bottom = pageBottom + 8.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.block_save)) }
        }
    }
    when (picker) {
        "" -> Unit
        "persona", "set" -> {
            val choosingPersona = picker == "persona"
            val selected = if (choosingPersona) persona else equipmentSet
            val roster = rosters[choosingPersona]
            var loading by remember(choosingPersona) { mutableStateOf(roster == null) }
            var error by remember(choosingPersona) { mutableStateOf<String?>(null) }
            val context = LocalContext.current
            LaunchedEffect(choosingPersona) {
                if (roster != null) return@LaunchedEffect
                try {
                    val options = loadSlots(choosingPersona).filterKeys { it > 0 }
                    if (options.isNotEmpty()) rosters[choosingPersona] = options
                } catch (failure: IOException) {
                    error = failureMessage(failure, context)
                } finally {
                    loading = false
                }
            }
            val ids = (library.bindings.keys + draft.keys).mapNotNull { key ->
                if (choosingPersona) key.slot.personaId else key.slot.equipmentSet.takeIf { key.slot.personaId == persona }
            }.toMutableSet()
            ids += roster.orEmpty().keys
            selected?.let(ids::add)
            MobileChoiceSheet(
                title = stringResource(if (choosingPersona) R.string.binding_select_persona else R.string.binding_select_set),
                choices = ids.sorted().map { MobileChoice(it.toString(), slotLabel(choosingPersona, it, roster?.get(it))) },
                selectedValue = selected?.toString(), onDismiss = dismiss, searchable = false, translateLabels = false,
                listStatus = when {
                    loading -> ({ LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) })
                    error != null -> ({ Text(requireNotNull(error), Modifier.padding(16.dp), color = colors.error) })
                    ids.isEmpty() -> ({ Text(stringResource(if (choosingPersona) R.string.binding_no_personas else R.string.binding_no_sets),
                        Modifier.padding(16.dp), color = colors.onSurfaceVariant) })
                    else -> null
                },
                onSelect = { value ->
                    val id = value.toInt()
                    if (choosingPersona) {
                        if (id != persona) equipmentSet = draft.keys.firstOrNull { it.slot.personaId == id }?.slot?.equipmentSet
                        persona = id
                    } else equipmentSet = id
                },
            )
        }
        "discard" -> AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.block_discard)) },
            confirmButton = { TextButton(onClick = onBack) { Text(stringResource(R.string.block_discard_yes)) } },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.app_cancel)) } })
        else -> {
            val key = BindingScope(requireNotNull(slot), BattleScene.valueOf(picker))
            AssignmentSheet(key, available.values.toList(), draft, dismiss) { draft = it }
        }
    }
}

/** Selects one program or clears just the selected scene, leaving every other assignment intact.
 * @param key BindingScope identifying the exact scene, persona and set.
 * @param available List<BattleProgram> of runnable configurations. @param assignments Map<BindingScope, String> of program IDs.
 * @param dismiss () -> Unit closing the sheet. @param save (Map<BindingScope, String>) -> Unit receiving the edited table.
 * @return Unit. Callers: BattleBindingsScreen and OverviewHeader.
 */
@Composable
internal fun AssignmentSheet(key: BindingScope, available: List<BattleProgram>, assignments: Map<BindingScope, String>,
    dismiss: () -> Unit, save: (Map<BindingScope, String>) -> Unit) {
    val programs = listOf(null) + available
    val unset = stringResource(R.string.binding_unset)
    MobileChoiceSheet(
        title = stringResource(R.string.binding_program, battleSceneLabel(key.scene)),
        choices = programs.mapIndexed { index, program -> MobileChoice(index.toString(), program?.name ?: unset) },
        selectedValue = programs.indexOfFirst { it?.id == assignments[key] }.toString(),
        onDismiss = dismiss, searchable = false, translateLabels = false,
        onSelect = { value ->
            val program = programs[value.toInt()]
            save(if (program == null) assignments - key else assignments + (key to program.id))
        },
    )
}

/** Shows one selector with the current name or the selection prompt.
 * @param modifier Modifier sizing the control. @param icon ImageVector identifying the roster.
 * @param label String displayed on the control. @param enabled Boolean controlling access.
 * @param open Callback opening the roster. @return Unit. Callers: BattleBindingsScreen.
 */
@Composable
private fun SlotSelector(modifier: Modifier, icon: ImageVector, label: String, enabled: Boolean = true, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(onClick = open, modifier = modifier, enabled = enabled, shape = MaterialTheme.shapes.large,
        color = if (enabled) colors.secondaryContainer else colors.surfaceContainer,
        contentColor = if (enabled) colors.onSecondaryContainer else colors.onSurfaceVariant) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(24.dp))
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (enabled) Icon(Icons.Default.ExpandMore, null, Modifier.size(20.dp))
        }
    }
}

/** Displays a scene and the draft configuration, with a stacked layout for narrow screens.
 * @param icon ImageVector for this scene. @param title String, localized scene name.
 * @param program String?, the assigned name. @param stacked Boolean placing the name below the scene.
 * @param enabled Boolean controlling access. @param open Callback opening the configuration list.
 * @return Unit. Callers: BattleBindingsScreen and OverviewHeader.
 */
@Composable
internal fun SceneAssignment(icon: ImageVector, title: String, program: String?, stacked: Boolean, enabled: Boolean, open: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Surface(onClick = open, enabled = enabled, color = colors.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, Modifier.size(24.dp), tint = if (enabled) colors.primary else colors.onSurfaceVariant)
            FlowRow(Modifier.weight(1f), maxItemsInEachRow = if (stacked) 1 else 2, itemVerticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, Modifier.weight(1f), style = type.titleMedium)
                Text(program ?: stringResource(R.string.binding_unset), Modifier.weight(1.3f),
                    style = if (program == null) type.bodyMedium else type.titleSmall,
                    textAlign = if (stacked) TextAlign.Start else TextAlign.End,
                    color = if (program == null) colors.onSurfaceVariant else colors.primary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (enabled) Icon(Icons.Default.ChevronRight, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
        }
    }
}
