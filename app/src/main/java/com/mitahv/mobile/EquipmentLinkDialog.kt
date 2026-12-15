package com.mitahv.mobile

import android.content.ClipboardManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.mitahv.mobile.data.EquipmentLink
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.data.HentaiVerseClient
import com.mitahv.mobile.data.LoginException
import com.mitahv.mobile.data.PageParseException
import com.mitahv.mobile.i18n.ProvideGameTextScope
import com.mitahv.mobile.model.EquipmentDetail
import java.io.IOException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private const val LOCAL_EQUIPMENT_COPY = "com.mitahv.mobile.equipmentCopy"

/** 复制纯文本并标明来源，避免返回页面时提示打开刚复制的链接。
 * @receiver Context，当前本地化界面环境。
 * @param label String，剪贴板内容标签。@param text String，装备地址或论坛代码。
 * @return Unit，Android 13 以下通过提示消息确认复制。Callers: EquipmentCopyActions。
 */
internal fun Context.copyEquipment(label: String, text: String) {
    val clip = ClipData.newPlainText(label, text)
    clip.description.extras = PersistableBundle().apply { putBoolean(LOCAL_EQUIPMENT_COPY, true) }
    requireNotNull(getSystemService(ClipboardManager::class.java)).setPrimaryClip(clip)
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, R.string.equipment_copied, Toast.LENGTH_SHORT).show()
}

/** Displays equipment clipboard actions in the active Material palette.
 * @param host State carrying the message, timeout and open action.
 * @return Unit. Callers: GameShell and ObeliskApp.
 */
@Composable
internal fun EquipmentSnackbarHost(host: SnackbarHostState) {
    val colors = MaterialTheme.colorScheme
    SnackbarHost(host) { data ->
        Snackbar(snackbarData = data, containerColor = colors.primaryContainer,
            contentColor = colors.onPrimaryContainer, actionColor = colors.onPrimaryContainer)
    }
}

/** Finds the first supported equipment link in a copied text or URI item.
 * No parameters. Receiver is the Android clipboard payload.
 * @return Validated link, or null. Callers: EquipmentClipboardPrompt and EquipmentLinkDialog.
 */
private fun ClipData.equipmentLink(): EquipmentLink? = (0 until itemCount).firstNotNullOfOrNull { index ->
    val item = getItemAt(index)
    item.text?.let { EquipmentLink.fromSharedText(it.toString()) } ?: item.uri?.let { EquipmentLink.parse(it.toString()) }
}

/** Offers an externally copied equipment link while the activity is resumed and its window has focus.
 * @param active Whether the current screen can present a clipboard prompt.
 * @param host Snackbar host shared by the application screens. @param preferences Stores the last inspected copy timestamp.
 * @param onOpen Opens the detected equipment after the user selects the action.
 * @return Unit. Callers: ObeliskApp.
 */
@Composable
internal fun EquipmentClipboardPrompt(active: Boolean, host: SnackbarHostState, preferences: AppPreferences,
    onOpen: (EquipmentLink) -> Unit) {
    if (!active || !LocalWindowInfo.current.isWindowFocused) return
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java) ?: return
    val message = stringResource(R.string.equipment_clipboard_detected)
    val action = stringResource(R.string.equipment_link_go)
    val open by rememberUpdatedState(onOpen)
    LaunchedEffect(clipboard, host, preferences, message, action) {
        callbackFlow {
            val notify = ClipboardManager.OnPrimaryClipChangedListener { trySend(clipboard.primaryClipDescription?.timestamp) }
            clipboard.addPrimaryClipChangedListener(notify)
            notify.onPrimaryClipChanged()
            awaitClose { clipboard.removePrimaryClipChangedListener(notify) }
        }.distinctUntilChanged().collectLatest { timestamp ->
            if (timestamp == null || timestamp == preferences.lastInspectedClip) return@collectLatest
            val description = clipboard.primaryClipDescription ?: return@collectLatest
            if (!description.hasMimeType("text/*") || description.extras?.getBoolean(LOCAL_EQUIPMENT_COPY) == true ||
                description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
                return@collectLatest
            val clip = clipboard.primaryClip ?: return@collectLatest
            if (clip.description.timestamp != timestamp) return@collectLatest
            preferences.lastInspectedClip = timestamp
            val link = clip.equipmentLink() ?: return@collectLatest
            if (host.showSnackbar(message, action, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) open(link)
        }
    }
}

/** Opens equipment from text entry or an explicit clipboard action in the app menu.
 * @param onOpen Receives the validated link. @param onDismiss Closes URL entry.
 * @return Unit. Callers: ObeliskApp.
 */
@Composable
internal fun EquipmentLinkDialog(onOpen: (EquipmentLink) -> Unit, onDismiss: () -> Unit) {
    var value by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<Int?>(null) }
    val context = LocalContext.current
    val useClipboard = value.isBlank()
    val open = {
        val link = if (useClipboard) {
            context.getSystemService(ClipboardManager::class.java)?.primaryClip?.equipmentLink()
        } else EquipmentLink.fromSharedText(value)
        if (link != null) onOpen(link)
        else error = if (useClipboard) R.string.equipment_link_clipboard_missing else R.string.equipment_link_invalid
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.equipment_link_open)) },
        text = {
            OutlinedTextField(value, { value = it; error = null }, Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.equipment_link_url)) }, singleLine = true, isError = error != null,
                supportingText = error?.let { message -> { Text(stringResource(message)) } },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { open() }))
        },
        confirmButton = { TextButton(onClick = open) {
            Text(stringResource(if (useClipboard) R.string.equipment_link_from_clipboard else R.string.equipment_link_go))
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_cancel)) } })
}

/** Loads the link and presents the shared native detail sheet above the current screen.
 * @param link Validated external equipment link. @param client Current account and proxy transport.
 * @param onDismiss Returns to the underlying screen.
 * @return Unit. Callers: ObeliskApp, keyed by link and client.
 */
@Composable
internal fun LinkedEquipmentViewer(link: EquipmentLink, client: HentaiVerseClient, onDismiss: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var detail by remember { mutableStateOf<EquipmentDetail?>(null) }
    var failure by remember { mutableStateOf<IOException?>(null) }
    LaunchedEffect(link, client, attempt) {
        failure = null
        try {
            detail = client.fetchLinkedEquipment(link)
        } catch (error: IOException) {
            failure = error
        }
    }
    val item = detail
    if (item != null) ProvideGameTextScope(link.url.toString()) {
        EquipmentReadoutSheet(item.name, item.originalName, item.readout, onDismiss)
    } else AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.game_ui_details)) },
        text = {
            when (val error = failure) {
                null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                is LoginException -> Text(stringResource(R.string.equipment_link_sign_in))
                is PageParseException -> Text(stringResource(R.string.equipment_link_unavailable))
                else -> Text(failureMessage(error, LocalContext.current))
            }
        },
        confirmButton = { if (failure != null) TextButton(onClick = { attempt++ }) { Text(stringResource(R.string.app_retry)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_close)) } })
}
