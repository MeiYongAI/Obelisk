package com.mitahv.mobile

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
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
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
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
        Box(Modifier.size(92.dp).clip(MaterialTheme.shapes.extraLarge), contentAlignment = Alignment.Center) {
            Image(painterResource(R.drawable.obelisk_sky), null, Modifier.fillMaxSize())
            Image(painterResource(R.drawable.obelisk_mark), null, Modifier.requiredSize(123.dp))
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
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back)) }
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

/** Offer a verified release link after a successful version comparison.
 * @param updates AppUpdates containing the published version. @return Unit. Callers: ObeliskApp.
 */
@Composable
internal fun UpdatePrompt(updates: AppUpdates) {
    val context = LocalContext.current
    val tag = updates.available ?: return
    if (updates.prompt) AlertDialog(onDismissRequest = { updates.prompt = false },
        title = { Text(stringResource(R.string.update_available, tag)) },
        confirmButton = { TextButton({ updates.prompt = false; context.openProjectPage("$PROJECT/releases/tag/$tag") }) {
            Text(stringResource(R.string.update_view))
        } }, dismissButton = { TextButton({ updates.prompt = false }) { Text(stringResource(R.string.app_close)) } })
}
