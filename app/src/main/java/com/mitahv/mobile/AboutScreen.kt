package com.mitahv.mobile

import java.io.IOException
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import android.provider.Settings
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import okhttp3.OkHttpClient
import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

private const val TELEGRAM = "https://t.me/obelisk_for_android"

/** Open a project page in a browser or report that no handler is installed.
 * @param url String project or community URL. @return Unit. Callers: AboutScreen.
 */
private fun Context.openProjectPage(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.about_no_browser, Toast.LENGTH_LONG).show()
    }
}

@Composable
internal fun ObeliskMark(iconSize: androidx.compose.ui.unit.Dp) {
    // Sky's 72-unit crop is centered on the 108-unit adaptive artwork.
    Box(Modifier.size(iconSize).clip(RoundedCornerShape(iconSize * (16f / 72f))), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.obelisk_sky), null, Modifier.fillMaxSize())
        Image(painterResource(R.drawable.obelisk_mark), null, Modifier.requiredSize(iconSize * (108f / 72f)))
    }
}

/** Display the artwork and version on the About screen.
 * @param subtitle String identifying the game or installed version. @param modifier Modifier positioning the header.
 * @return Unit. Callers: AboutScreen.
 */
@Composable
internal fun ObeliskIdentity(subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ObeliskMark(92.dp)
        Text("Obelisk", Modifier.padding(top = 16.dp), style = MaterialTheme.typography.headlineLarge)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Show the installed build, update controls and canonical source link.
 * @param updates AppUpdates shared with the foreground check. @param check () -> Unit starting a manual request.
 * @param onBack () -> Unit returning to settings. @return Unit. Callers: AppSettingsScreen.
 */
@Composable
internal fun AboutScreen(updates: AppUpdates, check: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().windowInsetsPadding(pageFrameInsets), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PageBackButton(onBack)
            Text(stringResource(R.string.about_title), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp).padding(top = 28.dp, bottom = pageBottom + 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ObeliskIdentity("v${updates.version}")
            val action = when {
                updates.checking -> R.string.update_checking
                updates.progress != null -> R.string.update_open
                updates.verified != null -> R.string.update_install
                else -> R.string.update_check
            }
            Button(check, enabled = !updates.checking) {
                if (updates.checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                Text(stringResource(action),
                    Modifier.padding(start = 8.dp))
            }
            AppSettingGroup(
                {
                    AppSettingSwitchRow(stringResource(R.string.update_auto), Icons.Outlined.Update, updates.automatic,
                        true, updates::changeAutomatic)
                },
                {
                    AppSettingChoiceRow(stringResource(R.string.about_project), PROJECT.removePrefix("https://"),
                        Icons.Outlined.Code, enabled = true, trailingIcon = Icons.AutoMirrored.Filled.OpenInNew) {
                        context.openProjectPage(PROJECT)
                    }
                },
                {
                    AppSettingChoiceRow("Telegram", TELEGRAM.removePrefix("https://"),
                        Icons.AutoMirrored.Filled.Send, enabled = true, trailingIcon = Icons.AutoMirrored.Filled.OpenInNew) {
                        context.openProjectPage(TELEGRAM)
                    }
                },
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** Present a manual check result or the release notes, download and installation controls.
 * @param updates AppUpdates retained by the activity. @param client OkHttpClient with the selected proxy.
 * @return Unit. Callers: ObeliskApp, UpdateInstallTest.
 */
@Composable
internal fun UpdatePrompt(updates: AppUpdates, client: OkHttpClient) {
    val context = LocalContext.current
    if (!updates.prompt) return
    val result = updates.result
    if (result != null && result != R.string.update_available) {
        val current = result == R.string.update_current
        AlertDialog(
            onDismissRequest = { updates.prompt = false },
            icon = { Icon(if (current) Icons.Outlined.CheckCircle else Icons.Outlined.Info, null) },
            title = { Text(stringResource(if (current) result else R.string.update_check)) },
            text = if (current) null else { { Text(stringResource(result)) } },
            confirmButton = {
                TextButton({ updates.prompt = false }) { Text(stringResource(R.string.app_close)) }
            },
        )
        return
    }
    val tag = updates.available ?: return
    val path = stringResource(R.string.update_log_path)
    var notes by remember(tag, path) { mutableStateOf<List<ReleaseLine>?>(null) }
    var notesFailed by remember(tag, path) { mutableStateOf(false) }
    var attempt by remember(tag, path) { mutableIntStateOf(0) }
    LaunchedEffect(tag, path, client, attempt) {
        notesFailed = false
        try {
            notes = updates.loadNotes(client, tag, path)
        } catch (_: IOException) {
            notesFailed = true
        }
    }
    val apk = updates.apk
    val percent = updates.progress
    val file = updates.verified
    var installError by rememberSaveable(tag) { mutableStateOf<Int?>(null) }
    val install = {
        if (file?.isFile != true) updates.missingDownload()
        else try {
            context.startActivity(context.installIntent(file))
            installError = null
        } catch (_: ActivityNotFoundException) {
            installError = R.string.update_installer_missing
        } catch (_: SecurityException) {
            installError = R.string.update_installer_missing
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) install() else installError = R.string.update_denied
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        updates.download(client)
    }
    AlertDialog(
        onDismissRequest = { updates.prompt = false },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Obelisk")
                Text("v${updates.version}  →  $tag" + if (apk == null) "" else "  ·  ${Formatter.formatFileSize(context, apk.size)}",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        notesFailed -> {
                            Text(stringResource(R.string.update_log_failed))
                            TextButton({ attempt++ }) { Text(stringResource(R.string.update_retry)) }
                        }
                        notes == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        notes.isNullOrEmpty() -> Text(stringResource(R.string.update_empty_notes))
                    }
                    for (line in notes.orEmpty()) {
                        if (line.heading) Text(line.text, style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary)
                        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (line.bullet) Text("•", color = MaterialTheme.colorScheme.primary)
                            Text(line.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                when {
                    percent != null -> {
                        if (percent == 100) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text(if (percent == 100) stringResource(R.string.update_verifying)
                            else stringResource(R.string.update_progress, percent))
                    }
                    apk == null -> Text(stringResource(R.string.update_no_apk))
                    file != null -> Text(stringResource(if (context.packageManager.canRequestPackageInstalls())
                        R.string.update_ready else R.string.update_permission))
                }
                (installError ?: updates.error)?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            when {
                percent != null -> TextButton({ updates.prompt = false }) { Text(stringResource(R.string.update_background)) }
                apk == null -> Unit
                file == null -> Button({
                    installError = null
                    if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        != PackageManager.PERMISSION_GRANTED) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else updates.download(client)
                }) { Text(stringResource(if (updates.error == null) R.string.update_download else R.string.update_retry)) }
                else -> Button({
                    if (context.packageManager.canRequestPackageInstalls()) install()
                    else try {
                        permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
                    } catch (_: ActivityNotFoundException) {
                        installError = R.string.update_installer_missing
                    } catch (_: SecurityException) {
                        installError = R.string.update_installer_missing
                    }
                }) { Text(stringResource(R.string.update_install)) }
            }
        },
        dismissButton = {
            if (percent != null) TextButton(updates::cancelDownload) { Text(stringResource(R.string.update_cancel)) }
            else TextButton({ updates.prompt = false }) { Text(stringResource(R.string.app_close)) }
        },
    )
}
