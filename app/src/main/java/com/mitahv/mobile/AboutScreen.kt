package com.mitahv.mobile

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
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

/** Open a project page in a browser or report that no handler is installed.
 * @param url String verified GitHub URL. @return Unit. Callers: AboutScreen, UpdatePrompt.
 */
private fun Context.openProjectPage(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(this, R.string.about_no_browser, Toast.LENGTH_LONG).show()
    }
}

/** Display the adaptive artwork at the same scale in both identity headers.
 * @param subtitle String identifying the game or installed version. @param modifier Modifier positioning the header.
 * @return Unit. Callers: AboutScreen and LoginScreen.
 */
@Composable
internal fun ObeliskIdentity(subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        // Sky's 72-unit crop is centered on the 108-unit adaptive artwork.
        val iconSize = 92.dp
        Box(Modifier.size(iconSize).clip(RoundedCornerShape(iconSize * (16f / 72f))), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.obelisk_sky), null, Modifier.fillMaxSize())
            Image(painterResource(R.drawable.obelisk_mark), null, Modifier.requiredSize(iconSize * (108f / 72f)))
        }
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
    val colors = MaterialTheme.colorScheme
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
            Button(check, enabled = !updates.checking) {
                if (updates.checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Icon(Icons.Outlined.Refresh, null, Modifier.size(18.dp))
                Text(stringResource(if (updates.checking) R.string.update_checking else R.string.update_check),
                    Modifier.padding(start = 8.dp))
            }
            updates.result?.let { Text(stringResource(it, updates.available.orEmpty()), style = MaterialTheme.typography.bodyMedium,
                color = if (it in listOf(R.string.update_failed, R.string.update_limited, R.string.update_invalid)) colors.error else colors.primary) }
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
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** Present download, verification and user-confirmed installation for a newer release.
 * @param updates AppUpdates retained by the activity. @param client OkHttpClient with the selected proxy.
 * @return Unit. Callers: ObeliskApp, UpdateInstallTest.
 */
@Composable
internal fun UpdatePrompt(updates: AppUpdates, client: OkHttpClient) {
    val context = LocalContext.current
    val tag = updates.available ?: return
    if (!updates.prompt) return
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
    AlertDialog(
        onDismissRequest = { if (percent == null) updates.prompt = false },
        title = { Text(stringResource(R.string.update_available, tag)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    percent != null -> {
                        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.update_progress, percent))
                    }
                    apk == null -> Text(stringResource(R.string.update_no_apk))
                    file != null -> Text(stringResource(if (context.packageManager.canRequestPackageInstalls())
                        R.string.update_ready else R.string.update_permission))
                    else -> Text("Obelisk-${apk.version}.apk · ${Formatter.formatFileSize(context, apk.size)}")
                }
                val error = installError ?: updates.error
                if (error != null) {
                    Text(stringResource(error), color = MaterialTheme.colorScheme.error)
                }
                if (percent == null && apk != null) TextButton({ context.openProjectPage("$PROJECT/releases/tag/$tag") }) {
                    Text(stringResource(R.string.update_view))
                }
            }
        },
        confirmButton = {
            when {
                percent != null -> TextButton(updates::cancelDownload) { Text(stringResource(R.string.update_cancel)) }
                apk == null -> TextButton({ context.openProjectPage("$PROJECT/releases/tag/$tag") }) {
                    Text(stringResource(R.string.update_view))
                }
                file == null -> TextButton({ installError = null; updates.download(client) }) {
                    Text(stringResource(R.string.update_download))
                }
                else -> TextButton({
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
            if (percent == null) TextButton({ updates.prompt = false }) { Text(stringResource(R.string.app_close)) }
        },
    )
}
