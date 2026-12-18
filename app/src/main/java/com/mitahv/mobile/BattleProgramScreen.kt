package com.mitahv.mobile

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Each visit owns a separate editor, even if the previous visit is still animating out. */
private data class LibraryPage(val bindings: Boolean, val draft: BattleProgram?, val visit: Int) {
    val root get() = !bindings && draft == null
}

private val programSaver = Saver<BattleProgram?, String>(save = { it?.record()?.toString() }, restore = { readProgramDraft(JSONObject(it)) })

/** Applies an editor action to the latest draft, including choices made before the next composition. */
internal typealias UpdateProgramDraft = ((BattleProgram) -> BattleProgram) -> Unit

/** Shows [library] (BattleProgramStore), and a single editor for new and saved programs.
 * [loadSlots] (suspend (Boolean) -> Map<Int, String>) supplies local binding choices.
 * [onBack] (() -> Unit) returns to settings. Returns Unit. Callers: AppSettingsScreen.
 */
@Composable
internal fun BattleProgramScreen(library: BattleProgramStore, loadSlots: suspend (Boolean) -> Map<Int, String> = { emptyMap() }, onBack: () -> Unit) {
    var draft by rememberSaveable(stateSaver = programSaver) { mutableStateOf<BattleProgram?>(null) }
    var initialName by rememberSaveable { mutableStateOf("") }
    var discard by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    var renaming by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var exporting by rememberSaveable { mutableStateOf<String?>(null) }
    var fileError by rememberSaveable { mutableIntStateOf(0) }
    var transferring by remember { mutableStateOf(false) }
    /** Runs [operation] for a selected document and reports provider or format failures. Returns Unit.
     * Callers: import and export picker callbacks in BattleProgramScreen.
     */
    fun transfer(operation: suspend () -> Unit) {
        scope.launch {
            transferring = true
            try {
                operation()
            } catch (_: BattleProgramFile.Invalid) {
                fileError = R.string.block_file_invalid
            } catch (_: BattleProgramFile.Version) {
                fileError = R.string.block_file_version
            } catch (_: BattleProgramFile.TooLarge) {
                fileError = R.string.block_file_large
            } catch (_: IOException) {
                fileError = R.string.block_file_io
            } catch (_: SecurityException) {
                fileError = R.string.block_file_io
            } finally {
                transferring = false
            }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) transfer {
            val program = withContext(Dispatchers.IO) {
                val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                input.use(BattleProgramFile::decode)
            }
            val name = library.availableName(program.name)
            library.save(program.copy(name = name))
            Toast.makeText(context, resources.getString(R.string.block_imported, name), Toast.LENGTH_SHORT).show()
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val program = library.programs.find { it.id == exporting }
        exporting = null
        if (uri != null && program != null) transfer {
            withContext(Dispatchers.IO) {
                val bytes = BattleProgramFile.encode(program)
                val output = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
                output.use { it.write(bytes) }
            }
            Toast.makeText(context, R.string.block_exported, Toast.LENGTH_SHORT).show()
        }
    }
    val current = draft
    val original = current?.let { program -> library.programs.find { it.id == program.id } }
    var visit by rememberSaveable { mutableIntStateOf(0) }
    val finish = { draft = null; visit += 1 }
    val change: UpdateProgramDraft = { edit -> draft = draft?.let(edit) }
    val leave: (Boolean) -> Unit = { incomplete ->
        val latest = draft
        when {
            latest == null -> onBack()
            !incomplete && latest.sameContent(original ?: BattleProgram(latest.id, initialName, emptyList())) -> finish()
            else -> discard = true
        }
    }
    val libraryList = rememberLazyListState()
    var showBindings by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = LocalPageActive.current && !showBindings && current == null, onBack = onBack)
    PageStack(LibraryPage(showBindings, current, visit), depth = { if (it.root) 0 else 1 },
        pageKey = { if (it.root) null else it.visit }) { (bindings, current) ->
        if (bindings) {
            BattleBindingsScreen(library, loadSlots) { showBindings = false; visit += 1 }
            return@PageStack
        }
        Surface(Modifier.fillMaxSize()) {
            PageWithActions(
                modifier = Modifier.fillMaxSize().windowInsetsPadding(pageFrameInsets).imePadding(),
                showActions = current == null,
                tonalElevation = 3.dp,
                actions = {
                    if (current == null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = {
                                initialName = library.availableName(resources.getString(R.string.block_default_name))
                                draft = BattleProgram(UUID.randomUUID().toString(), initialName, emptyList())
                            }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                                Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(R.string.block_new))
                            }
                            val manual = library.manualId != null
                            FilledTonalButton(
                                onClick = { if (manual) library.applyManually(null) else showBindings = true },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            ) {
                                Icon(if (manual) Icons.Default.Restore else Icons.Default.Tune, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(stringResource(if (manual) R.string.rule_resume_auto else R.string.binding_title))
                            }
                        }
                    }
                },
            ) {
                if (current == null) {
                    Row(Modifier.widthIn(max = 720.dp).fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back)) }
                        Text(stringResource(R.string.block_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(enabled = !transferring, onClick = { importer.launch(arrayOf("*/*")) }) {
                            Text(stringResource(R.string.block_import))
                        }
                    }
                    val programs = remember(library.programs, library.manualId) {
                        library.programs.sortedByDescending { it.id == library.manualId }
                    }
                    LazyColumn(Modifier.widthIn(max = 720.dp).fillMaxWidth().weight(1f), state = libraryList,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp).withPageBottom(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (library.programs.isEmpty()) item {
                            Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                                Text(stringResource(R.string.block_empty), style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        items(programs, key = { it.id }) { program ->
                            val applied = library.manualId == program.id
                            val label = stringResource(if (applied) R.string.block_applied else R.string.block_apply)
                            val description = stringResource(R.string.block_named_action, label, program.name)
                            var menu by rememberSaveable { mutableStateOf(false) }
                            val colors = MaterialTheme.colorScheme
                            Surface(onClick = { draft = program }, shape = MaterialTheme.shapes.large,
                                color = if (applied) colors.primaryContainer else colors.surfaceContainerLow) {
                                Column {
                                    Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).heightIn(min = 60.dp)
                                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalArrangement = Arrangement.Center) {
                                            Text(program.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            val count = if (program.enabledCount == program.blocks.size)
                                                pluralStringResource(R.plurals.block_count, program.blocks.size, program.blocks.size)
                                            else stringResource(R.string.flow_enabled_count, program.enabledCount, program.blocks.size)
                                            Text(count, style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        if (applied) {
                                            Row(Modifier.semantics { contentDescription = description },
                                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                                                Text(label, style = MaterialTheme.typography.labelLarge)
                                            }
                                        } else {
                                            FilledTonalButton(
                                                onClick = {
                                                    library.applyManually(program.id)
                                                    scope.launch { libraryList.scrollToItem(0) }
                                                },
                                                enabled = program.canApply,
                                                modifier = Modifier.semantics { contentDescription = description },
                                            ) { Text(label) }
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Box {
                                            IconButton(onClick = { menu = true }) {
                                                Icon(Icons.Default.MoreVert, stringResource(R.string.block_options, program.name))
                                            }
                                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                                DropdownMenuItem(text = { Text(stringResource(R.string.block_rename)) }, onClick = {
                                                    menu = false; renaming = program.id
                                                })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.block_export)) }, enabled = !transferring, onClick = {
                                                    menu = false; exporting = program.id
                                                    val filename = program.name.map { if (it.isLetterOrDigit() || it in " ._-") it else '_' }.joinToString("").take(80)
                                                    exporter.launch("$filename.obelisk.json")
                                                })
                                                DropdownMenuItem(text = { Text(stringResource(R.string.block_remove), color = MaterialTheme.colorScheme.error) },
                                                    onClick = { menu = false; deleting = program.id })
                                            }
                                        }
                                    }
                                    ProgramTags(program, Modifier.fillMaxWidth()
                                        .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp))
                                }
                            }
                        }
                    }
                } else key(current.id) {
                    ProgramWorkspace(current, change, leave) {
                        draft?.takeIf { it.canSave }?.let { latest ->
                            library.save(latest.copy(name = latest.name.trim()))
                            finish()
                        }
                    }
                }
            }
        }
    }
    if (fileError != 0) AlertDialog(onDismissRequest = { fileError = 0 },
        text = { Text(stringResource(fileError)) }, confirmButton = {
            TextButton(onClick = { fileError = 0 }) { Text(stringResource(R.string.block_ok)) }
        })
    val removal = library.programs.find { it.id == deleting }
    val renamed = library.programs.find { it.id == renaming }
    if (renamed != null) {
        var name by rememberSaveable(renamed.id) { mutableStateOf(renamed.name) }
        val close = { renaming = null }
        var missing by rememberSaveable(renamed.id) { mutableStateOf(false) }
        AlertDialog(onDismissRequest = close,
            title = { Text(stringResource(R.string.block_rename)) },
            text = { ProgramNameField(name, missing) { name = it; missing = missing && name.isBlank() } },
            confirmButton = { TextButton(onClick = {
                if (name.isBlank()) missing = true else {
                    library.save(renamed.copy(name = name.trim()))
                    close()
                }
            }) { Text(stringResource(R.string.block_save)) } },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.app_cancel)) } })
    }
    if (removal != null || discard) {
        val cancel = { discard = false; deleting = null }
        AlertDialog(onDismissRequest = cancel, title = {
            Text(if (removal == null) stringResource(R.string.block_discard) else stringResource(R.string.block_delete_program, removal.name))
        }, confirmButton = { TextButton(onClick = {
            if (removal == null) finish() else library.remove(removal.id)
            cancel()
        }) { Text(stringResource(if (removal == null) R.string.block_discard_yes else R.string.block_remove)) } },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.app_cancel)) } })
    }
}

/** Returns this numeric predicate in the UI language, including the unit used by its reading. No arguments. Returns String. Callers: RuleCanvas, RuleOrderRow and BattleProgramScreenTest.localizedPreparationAndSceneLabelsFit. */
@Composable
internal fun Predicate.label(): String {
    val threshold = value.toString() + if (reading.vital == null) "" else "%"
    return stringResource(R.string.block_condition_summary, stringResource(reading.label), stringResource(comparison.label), threshold)
}

/** Renders a tappable, labeled block socket. [label] identifies its role, [value] its content, [color] its group,
 * and [open] its editor. [position] (Int) numbers nested inputs. Returns Unit.
 * Callers: ExpressionEditor and SharedRuleSettings.
 */
@Composable
internal fun BlockSocket(label: Int, value: String, color: Color, position: Int = 0, open: () -> Unit) {
    Surface(onClick = open, color = color, shape = RoundedCornerShape(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (position == 0) stringResource(label) else stringResource(label,position), style = MaterialTheme.typography.labelMedium)
            Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.Default.ChevronRight, null, Modifier.size(16.dp))
        }
    }
}
