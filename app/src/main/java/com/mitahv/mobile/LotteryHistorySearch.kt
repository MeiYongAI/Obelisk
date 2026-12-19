package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.data.LotteryArchive
import com.mitahv.mobile.i18n.loadGameTranslator
import java.util.Locale
import com.mitahv.mobile.i18n.LocalGameTranslator
import com.mitahv.mobile.model.LotteryDraw
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl

@Composable
internal fun LotteryJumpDialog(draw: LotteryDraw, load: suspend (HttpUrl) -> LotteryDraw, enabled: Boolean,
    dismiss: () -> Unit, open: (LotteryDraw) -> Unit) {
    var input by rememberSaveable { mutableStateOf("") }
    var fetching by remember { mutableStateOf(false) }
    var error by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val number = input.toIntOrNull()
    val invalid = input.isNotEmpty() && (number == null || number < 1 || !draw.historic && number > draw.number)
    fun jump() {
        if (number == null || invalid || fetching || !enabled) return
        if (number == draw.number) { dismiss(); return }
        fetching = true
        scope.launch {
            try {
                val result = load(draw.url(number))
                if (result.base == draw.base && result.number == number) open(result) else error = R.string.lottery_unknown_period
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = R.string.lottery_period_failed }
            finally { fetching = false }
        }
    }
    AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.lottery_jump)) }, text = {
        Column {
            OutlinedTextField(input, { input = it; error = 0 }, Modifier.fillMaxWidth().focusRequester(focus),
                singleLine = true, enabled = !fetching, label = { Text(stringResource(R.string.lottery_number)) },
                isError = invalid || error != 0, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { jump() }))
            if (invalid || error != 0) Text(stringResource(if (invalid) R.string.lottery_unknown_period else error),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            if (fetching) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }, confirmButton = { TextButton(onClick = ::jump, enabled = number != null && !invalid && !fetching && enabled) {
        Text(stringResource(R.string.mail_go))
    } }, dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(R.string.app_cancel)) } })
    LaunchedEffect(Unit) { focus.requestFocus() }
}

private data class IndexedDraw(val draw: LotteryDraw, val localized: String)

@Composable
internal fun LotteryHistorySearch(draw: LotteryDraw, query: String, edit: (String) -> Unit,
    load: suspend (HttpUrl) -> LotteryDraw, enabled: Boolean, close: () -> Unit, open: (LotteryDraw) -> Unit) {
    val context = LocalContext.current.applicationContext
    val translator = LocalGameTranslator.current
    val locale = LocalConfiguration.current.locales[0]
    val records = remember(draw.base, locale) { mutableStateMapOf<Int, IndexedDraw>() }
    var all by rememberSaveable { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var complete by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val keyword = query.trim()
    val loader by rememberUpdatedState(load)
    BackHandler(onBack = close)
    LaunchedEffect(draw, keyword.isNotEmpty(), all, retry, enabled, locale) {
        if (keyword.isEmpty() || !enabled) return@LaunchedEffect
        working = true
        failed = false
        try {
            delay(250)
            val translate: (String) -> String = if (locale.language in setOf("zh", "ja", "ko")) translator::translate else withContext(Dispatchers.Default) {
                loadGameTranslator(context.assets, Locale.SIMPLIFIED_CHINESE).forPage(draw.base.toString(), false)::translate
            }
            val terms = mutableMapOf<String, String>()
            fun indexed(d: LotteryDraw): IndexedDraw {
                val translated = equipmentNameParts(d.prize)?.joinToString(" ") { part ->
                    terms.getOrPut(part.text) { translate(part.text).trim() }
                } ?: translate(d.prize)
                return IndexedDraw(d, translated)
            }
            LotteryArchive(context).use { archive ->
                if (records.isEmpty()) {
                    val cached = withContext(Dispatchers.IO) { archive.read(draw.base).associate { it.number to indexed(it) } }
                    records.putAll(cached)
                }
                records[draw.number] = indexed(draw)
                val current = if (draw.historic) loader(draw.base) else draw
                require(current.base == draw.base && !current.historic)
                records[current.number] = indexed(current)
                var previous = current.previous
                var fetched = 0
                while (previous != null) {
                    val number = previous
                    val stored = records[number]?.draw
                    if (stored != null) {
                        previous = stored.previous
                        continue
                    }
                    if (!all && fetched >= 20) break
                    val result = loader(draw.url(number))
                    require(result.historic && result.base == draw.base && result.number == number)
                    withContext(Dispatchers.IO) { archive.store(result) }
                    records[number] = indexed(result)
                    previous = result.previous
                    fetched++
                    if (previous != null) delay(250)
                }
                complete = previous == null
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { failed = true }
        finally { working = false }
    }
    val matches by remember(keyword, records) { derivedStateOf {
        if (keyword.isEmpty()) emptyList() else records.values.filter { hit ->
            hit.draw.prize.contains(keyword, true) || hit.localized.replace(" ", "").contains(keyword.replace(" ", ""), true) ||
                hit.draw.winners.any { it.contains(keyword, true) }
        }.sortedByDescending { it.draw.number }
    } }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    PageWithActions(actions = {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            if (keyword.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (failed) stringResource(R.string.lottery_scan_failed) else stringResource(R.string.lottery_scanned, records.size),
                        Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    if (failed) TextButton(onClick = { retry++ }, enabled = enabled) { Text(stringResource(R.string.app_retry)) }
                    else if (!working && !complete) TextButton(onClick = { all = true }, enabled = enabled) { Text(stringResource(R.string.lottery_search_all)) }
                }
                if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            OutlinedTextField(query, edit, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                label = { Text(stringResource(R.string.lottery_find)) },
                leadingIcon = { IconButton(onClick = close) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.app_back)) } },
                trailingIcon = if (query.isEmpty()) null else { { IconButton(onClick = { edit("") }) {
                    Icon(Icons.Default.Close, stringResource(R.string.mail_clear_search))
                } } }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }))
        }
    }) {
        if (keyword.isNotEmpty() && matches.isEmpty() && !working && !failed) {
            Text(stringResource(R.string.lottery_no_matches), Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium)
        }
        key(keyword) {
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                items(matches, key = { it.draw.number }) { hit ->
                    Column(Modifier.fillMaxWidth().clickable(enabled = enabled) { open(hit.draw) }.heightIn(min = 48.dp)
                        .padding(horizontal = 4.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.lottery_period, hit.draw.number), style = MaterialTheme.typography.labelMedium)
                        EquipmentNameText(hit.draw.prize, style = MaterialTheme.typography.titleSmall)
                        val winners = hit.draw.winners.filter { it.contains(keyword, true) }
                        if (winners.isNotEmpty()) Text(winners.joinToString("、"), style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
