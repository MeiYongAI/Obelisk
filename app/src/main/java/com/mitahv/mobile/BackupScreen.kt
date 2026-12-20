package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.*
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.model.HvWorld
import kotlinx.coroutines.*
import java.io.IOException
import java.text.DateFormat
import java.util.Date

/** Offers document and WebDAV transfers with a shared restore preview.
 * @param store BackupStore for both worlds of the signed-in account and site.
 * @param display DisplayBackup current portable preferences. @param applyDisplay (DisplayBackup) -> Unit saving changes.
 * @param close () -> Unit returning to settings. @return Unit. Callers: AppSettingsScreen.
 */
@Composable
internal fun BackupScreen(store: BackupStore, display: DisplayBackup, applyDisplay: (DisplayBackup) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val jobs = rememberCoroutineScope()
    val scope = store.scope
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    var preview by remember { mutableStateOf<BackupData?>(null) }
    var selectedWorld by rememberSaveable { mutableStateOf<HvWorld?>(null) }
    val filename = scope.filename(selectedWorld)
    var choices by remember { mutableStateOf(emptySet<RestoreItem>()) }
    var restoreDisplay by remember { mutableStateOf(false) }
    var folder by rememberSaveable { mutableStateOf("") }
    var user by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var web by rememberSaveable { mutableStateOf(false) }
    var confirmUpload by remember { mutableStateOf(false) }

    /** Runs blocking transfers off the UI thread and reports failures without exposing credentials.
     * @param work suspend () -> Unit transfer including UI updates. @return Unit. Callers: BackupScreen action handlers.
     */
    fun transfer(work: suspend () -> Unit) {
        focus.clearFocus()
        showPassword = false
        failed = false
        busy = true
        feedback = null
        jobs.launch {
            try {
                work()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                failed = true
                feedback = when (error) {
                    is WrongBackupScope -> resources.getString(R.string.backup_scope_error)
                    is InvalidBackupAddress -> resources.getString(R.string.backup_address)
                    is BackupTooLarge -> resources.getString(R.string.backup_limit)
                    is IOException, is SecurityException -> resources.getString(R.string.backup_failure,
                        error.message?.takeIf { it.matches(Regex("HTTP [0-9]{3}")) } ?: error.javaClass.simpleName)
                    is com.google.gson.JsonParseException, is org.json.JSONException, is IllegalArgumentException,
                    is IllegalStateException, is ClassCastException, is NullPointerException, is UnsupportedOperationException,
                    is IndexOutOfBoundsException, is ArithmeticException -> resources.getString(R.string.backup_invalid)
                    else -> throw error
                }
            } finally {
                busy = false
            }
        }
    }

    /** Verifies the selected source before offering any writes.
     * @param read () -> ByteArray bounded document or HTTPS read. @return Unit. Callers: BackupScreen import handlers.
     */
    fun inspect(read: () -> ByteArray) = transfer {
        val backup = withContext(Dispatchers.IO) { decodeBackup(read(), scope) }
        if (web) require(backup.worlds.keys == (selectedWorld?.let { setOf(it) } ?: HvWorld.entries.toSet()))
        choices = backup.worlds.keys.mapTo(mutableSetOf()) { RestoreItem(it, BackupPart.History) }
        restoreDisplay = false
        preview = backup
    }

    /** Serializes the selected scope before opening the destination for writing.
     * @param write (ByteArray) -> Unit document or HTTPS writer. @return Unit. Callers: BackupScreen export handlers.
     */
    fun save(write: (ByteArray) -> Unit) = transfer {
        withContext(Dispatchers.IO) { write(store.export(display, selectedWorld)) }
        feedback = resources.getString(R.string.backup_done)
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) save { bytes ->
            val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
            stream.use { it.write(bytes) }
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) inspect { context.contentResolver.openInputStream(uri)?.use { it.readBackup() } ?: throw IOException() }
    }
    val data = preview
    val back: () -> Unit = {
        if (!busy) {
            if (data != null) {
                preview = null
                feedback = null
            } else close()
        }
    }
    BackHandler(enabled = LocalPageActive.current, onBack = back)
    if (confirmUpload) AlertDialog(
        onDismissRequest = { confirmUpload = false },
        title = { Text(stringResource(R.string.backup_upload)) },
        text = { Text(stringResource(R.string.backup_overwrite, "${folder.trim().trimEnd('/')}/${filename}")) },
        confirmButton = { TextButton(onClick = {
            confirmUpload = false
            save { BackupDav(folder, user, password, filename).upload(it) }
        }) { Text(stringResource(R.string.app_confirm)) } },
        dismissButton = { TextButton({ confirmUpload = false }) { Text(stringResource(R.string.app_cancel)) } },
    )
    val colors = MaterialTheme.colorScheme
    val styles = MaterialTheme.typography
    val scroll = rememberScrollState()
    LaunchedEffect(data, web, feedback) {
        if (feedback != null || !busy) scroll.scrollTo(0)
    }
    Scaffold(contentWindowInsets = pageFrameInsets, topBar = {
        Column {
            Row(Modifier.fillMaxWidth().windowInsetsPadding(pageFrameInsets).heightIn(min = 64.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                PageBackButton(onClick = back, enabled = !busy)
                Text(stringResource(if (data == null) R.string.backup_title else R.string.backup_preview),
                    Modifier.padding(horizontal = 8.dp), style = styles.titleLarge)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(scroll)
                .padding(PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp).withPageBottom()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                feedback?.let { message ->
                    Surface(shape = MaterialTheme.shapes.large,
                        color = if (failed) colors.errorContainer else colors.secondaryContainer) {
                        Row(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(if (failed) Icons.Default.ErrorOutline else Icons.Default.CheckCircle, null)
                            Text(message, style = styles.bodyMedium)
                        }
                    }
                }
                AppSettingCard {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(if (data == null) Icons.Default.AccountCircle else Icons.Default.Restore, null,
                            Modifier.size(32.dp), tint = colors.primary)
                        Column(Modifier.weight(1f)) {
                            Text(if (data == null) "${scope.account} · ${scope.site.host}"
                                else DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(data.created)),
                                style = styles.titleMedium)
                            Text(if (data == null) filename else "${scope.account} · ${scope.site.host}",
                                style = styles.bodyMedium, color = colors.onSurfaceVariant)
                        }
                    }
                }
                if (data != null) {
                    for ((world, content) in data.worlds) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            AppSettingsHeading(gameText(world.label))
                            for (part in BackupPart.entries) {
                                val item = RestoreItem(world, part)
                                val label = when (part) {
                                    BackupPart.History -> stringResource(R.string.backup_reports, content.reports.size)
                                    BackupPart.Library -> stringResource(R.string.backup_programs,
                                        content.library.programs.size, content.library.bindings.size)
                                    BackupPart.Gifts -> stringResource(R.string.backup_gifts,
                                        remember(content) { content.gifts.values.sumOf { it.values.sum() } })
                                }
                                AppSettingCard(part.ordinal, BackupPart.entries.size) {
                                    RestoreRow(label, when (part) {
                                        BackupPart.Library -> R.string.backup_merge_programs
                                        BackupPart.History -> R.string.backup_merge
                                        BackupPart.Gifts -> R.string.backup_replace
                                    }, item in choices, !busy) {
                                        choices = if (it) choices + item else choices - item
                                    }
                                }
                            }
                        }
                    }
                    Column {
                        AppSettingsHeading(stringResource(R.string.backup_shared))
                        AppSettingCard {
                            RestoreRow(stringResource(R.string.backup_options), R.string.backup_replace, restoreDisplay, !busy) { restoreDisplay = it }
                        }
                    }
                    val selectedCount = choices.size + if (restoreDisplay) 1 else 0
                    Button(modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled = !busy && selectedCount > 0, onClick = {
                        transfer {
                            val count = withContext(Dispatchers.IO) { store.restore(data, choices) }
                            if (restoreDisplay) applyDisplay(data.display)
                            preview = null
                            feedback = if (choices.any { it.part == BackupPart.History }) resources.getString(R.string.backup_restored, count)
                                else resources.getString(R.string.backup_applied)
                        }
                    }) { Text(stringResource(R.string.backup_restore_selected, selectedCount)) }
                } else {
                    Column {
                        AppSettingsHeading(stringResource(if (web) R.string.backup_remote_range else R.string.backup_export_range))
                        val labels = listOf(stringResource(R.string.backup_both)) + HvWorld.entries.map { gameText(it.label) }
                        MotionSegments(labels, selectedWorld?.let { it.ordinal + 1 } ?: 0, enabled = { !busy }) { index ->
                            selectedWorld = HvWorld.entries.getOrNull(index - 1)
                            feedback = null
                        }
                    }
                    MotionSegments(listOf(stringResource(R.string.backup_local), "WebDAV"), if (web) 1 else 0,
                        enabled = { !busy }) { index ->
                        if (web != (index == 1)) {
                            focus.clearFocus()
                            web = index == 1
                            showPassword = false
                            feedback = null
                        }
                    }
                    if (web) {
                        AppSettingCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(folder, { folder = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                    placeholder = { Text("https://example.org/dav/") },
                                    label = { Text(stringResource(R.string.backup_server)) })
                                OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                                    label = { Text(stringResource(R.string.backup_user)) })
                                OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = { IconButton({ showPassword = !showPassword }, enabled = !busy) {
                                        Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            stringResource(if (showPassword) R.string.backup_hide else R.string.backup_show))
                                    } }, label = { Text(stringResource(R.string.backup_password)) })
                            }
                        }
                    }
                    val ready = !busy && (!web || (folder.isNotBlank() && user.isNotBlank() && password.isNotEmpty()))
                    Button(onClick = {
                        if (web) {
                            focus.clearFocus()
                            showPassword = false
                            confirmUpload = true
                        } else create.launch(filename)
                    }, enabled = ready, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Icon(if (web) Icons.Default.CloudUpload else Icons.Default.SaveAlt, null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(if (web) R.string.backup_upload else R.string.backup_export))
                    }
                    OutlinedButton(onClick = {
                        if (web) inspect { BackupDav(folder, user, password, filename).download() }
                        else open.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
                    }, enabled = ready, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                        Icon(if (web) Icons.Default.CloudDownload else Icons.Default.FolderOpen, null)
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(if (web) R.string.backup_download else R.string.backup_import))
                    }
                    Column(Modifier.padding(horizontal = 4.dp)) {
                        AppSettingsHeading(stringResource(R.string.backup_contents))
                        Text(stringResource(R.string.backup_description), Modifier.padding(horizontal = 4.dp),
                            style = styles.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/** Shows the effect of selecting one row next to its data count.
 * @param label String category and count. @param effect Int string resource describing what this selection changes.
 * @param checked Boolean selection. @param enabled Boolean allowing changes outside transfers.
 * @param select (Boolean) -> Unit updating selection. @return Unit. Callers: BackupScreen.
 */
@Composable
private fun RestoreRow(label: String, effect: Int, checked: Boolean, enabled: Boolean, select: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(checked, enabled = enabled, role = Role.Checkbox,
        onValueChange = select).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(effect),
                style = MaterialTheme.typography.bodySmall,
                color = if (checked && effect != R.string.backup_merge) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Checkbox(checked, null, enabled = enabled)
    }
}
