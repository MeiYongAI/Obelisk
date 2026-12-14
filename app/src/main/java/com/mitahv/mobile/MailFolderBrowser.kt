package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.model.MailPageInfo
import com.mitahv.mobile.model.NativeAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl

@Composable
internal fun MailFolderBrowser(mail: MailPageInfo, access: PageInteraction,
    loadList: suspend (HttpUrl) -> MailPageInfo, onAction: (NativeAction) -> Unit, list: @Composable () -> Unit) {
    val archive = mail.folder == "read" || mail.folder == "sent"
    var searching by rememberSaveable { mutableStateOf(false) }
    var jumping by rememberSaveable(mail.pageNumber) { mutableStateOf(false) }
    if (archive && searching) {
        BackHandler { searching = false }
        MailFolderSearch(mail, access, loadList, onAction) { searching = false }
        return
    }
    val hasControls = archive || mail.previousPage != null || mail.nextPage != null
    PageWithActions(showActions = hasControls, actions = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (archive) TextButton(onClick = { searching = true }) {
                Icon(Icons.Default.Search, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.mail_search))
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { mail.previousPage?.let(onAction) }, enabled = access.allows(mail.previousPage)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.mail_previous))
            }
            TextButton(onClick = { jumping = true }, enabled = access.canNavigate &&
                (mail.previousPage != null || mail.nextPage != null || mail.pageNumber > 1)) {
                Text(stringResource(R.string.mail_page, mail.pageNumber))
            }
            IconButton(onClick = { mail.nextPage?.let(onAction) }, enabled = access.allows(mail.nextPage)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.mail_next))
            }
        }
    }) { list() }
    if (jumping) MailPageDialog(mail, access.canNavigate, loadList, onDismiss = { jumping = false }) {
        jumping = false
        onAction(it)
    }
}

@Composable
private fun MailPageDialog(mail: MailPageInfo, enabled: Boolean, loadList: suspend (HttpUrl) -> MailPageInfo,
    onDismiss: () -> Unit, onGo: (NativeAction) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val number = input.toIntOrNull()
    val invalid = input.isNotEmpty() && (number == null || number <= 0 || mail.nextPage == null && number > mail.pageNumber)
    fun go() {
        if (number == null || invalid || checking || !enabled) return
        if (number == mail.pageNumber) { onDismiss(); return }
        val target = mail.pageAction(number)
        if (number < mail.pageNumber || number == mail.pageNumber + 1 && mail.nextPage != null) {
            onGo(target)
            return
        }
        checking = true
        scope.launch {
            try {
                val page = loadList(target.url)
                if (page.pageNumber == number && page.rows.isNotEmpty()) onGo(target) else error = R.string.mail_missing_page
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = R.string.mail_load_failed }
            finally { checking = false }
        }
    }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.mail_jump)) },
        text = {
            Column {
                OutlinedTextField(input, { input = it; error = 0 }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    label = { Text(stringResource(R.string.mail_page_number)) }, enabled = !checking, singleLine = true,
                    isError = invalid || error != 0, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { go() }))
                if (invalid || error != 0) Text(stringResource(if (invalid) R.string.mail_invalid_page else error),
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = ::go, enabled = number != null && !invalid && !checking && enabled) {
            Text(stringResource(R.string.mail_go))
        } }, dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_cancel)) } })
    LaunchedEffect(Unit) { focus.requestFocus() }
}

@Composable
private fun MailFolderSearch(mail: MailPageInfo, access: PageInteraction, loadList: suspend (HttpUrl) -> MailPageInfo,
    onAction: (NativeAction) -> Unit, close: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val keyword = query.trim()
    val pages = remember(mail) { mutableStateMapOf(mail.pageNumber to mail) }
    var complete by remember(mail) { mutableStateOf(false) }
    var failed by remember(mail) { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val loader by rememberUpdatedState(loadList)
    LaunchedEffect(mail, keyword.isNotEmpty(), access.canNavigate, retry) {
        if (keyword.isEmpty() || !access.canNavigate || complete) return@LaunchedEffect
        failed = false
        delay(250)
        try {
            var number = 1
            var url = mail.pageAction(number).url
            while (true) {
                val page = pages[number] ?: loader(url).also {
                    require(it.pageNumber == number && it.folder == mail.folder)
                    pages[number] = it
                }
                val next = page.nextPage ?: break
                number++
                require(next.url.queryParameter("page")?.toIntOrNull() == number - 1 &&
                    next.url.queryParameter("filter") == mail.folder && next.url.queryParameter("mid") == null)
                url = next.url
            }
            complete = true
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
    }
    val rows by remember(pages) {
        derivedStateOf { pages.toSortedMap().values.flatMap { it.rows }.distinctBy { it.id } }
    }
    val matches = remember(rows, keyword) {
        if (keyword.isEmpty()) emptyList() else rows.filter {
            it.subject.contains(keyword, ignoreCase = true) || it.correspondent.contains(keyword, ignoreCase = true)
        }
    }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    PageWithActions(actions = {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).focusRequester(focus),
            singleLine = true, label = { Text(stringResource(if (mail.folder == "sent") R.string.mail_find_sent else R.string.mail_find_read)) },
            leadingIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back)) } },
            trailingIcon = if (query.isEmpty()) null else { { IconButton(onClick = { query = "" }) {
                Icon(Icons.Default.Close, stringResource(R.string.mail_clear_search))
            } } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }))
    }) {
        if (keyword.isNotEmpty()) {
            if (failed) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.mail_partial_search), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { retry++ }, enabled = access.canNavigate) { Text(stringResource(R.string.app_retry)) }
            } else if (!complete && access.canNavigate) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 4.dp))
            if (complete && matches.isEmpty()) Text(stringResource(R.string.mail_no_matches), Modifier.padding(20.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            key(keyword) {
                LazyColumn(contentPadding = PaddingValues(bottom = 12.dp).withPageBottom()) {
                    items(matches, key = { it.id }) { row ->
                        MailListItem(row, mail.folder == "sent", !access.allows(row.action)) { onAction(row.action) }
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
}
