package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.model.ProxyType

/**
 * 始终显示游戏与登录共用的代理表单，可在停用时编辑配置，HTTP 认证仅适用于 HTTP 代理。
 * @param initial [AppProxySettings]，打开页面时已保存的配置。
 * @param onSave (AppProxySettings) -> Unit，保存校验通过的配置并返回。
 * @param onBack () -> Unit，取消此次编辑并返回之前的界面。
 * @return [Unit]，显示带返回和保存操作的代理设置页。
 * Callers: MainActivity.kt:ObeliskApp、ProxySettingsScreenTest.kt:formKeepsItsLayoutAcrossSwitches。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProxySettingsScreen(initial: AppProxySettings, onSave: (AppProxySettings) -> Unit, onBack: () -> Unit) {
    // 原全屏对话框使用 SecureOn；嵌入页面后仅在编辑期间保护宿主窗口。
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(view) {
        val window = generateSequence(view.context) { (it as? android.content.ContextWrapper)?.baseContext }
            .filterIsInstance<android.app.Activity>().firstOrNull()?.window
        val secure = android.view.WindowManager.LayoutParams.FLAG_SECURE
        val added = window != null && window.attributes.flags and secure == 0
        if (added) window?.addFlags(secure)
        onDispose { if (added) window?.clearFlags(secure) }
    }
    var enabled by rememberSaveable(initial.enabled) { mutableStateOf(initial.enabled) }
    var type by rememberSaveable(initial.type) { mutableStateOf(initial.type) }
    var host by rememberSaveable(initial.host) { mutableStateOf(initial.host) }
    var port by rememberSaveable(initial.port) { mutableStateOf(initial.port.toString()) }
    var username by remember(initial.username) { mutableStateOf(initial.username) }
    var password by remember(initial.password) { mutableStateOf(initial.password) }
    var submitted by remember { mutableStateOf(false) }
    val hostFocus = remember { FocusRequester() }
    val portFocus = remember { FocusRequester() }
    val userFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val isHttp = type == ProxyType.HTTP
    var passwordVisible by remember(type) { mutableStateOf(false) }
    val trimmedHost = host.trim()
    val hostValid = (!enabled && trimmedHost.isEmpty()) || AppProxySettings.validHost(trimmedHost)
    val portValid = AppProxySettings.validPort(port)
    val userValid = !isHttp || (AppProxySettings.validCredentials(username, "") && (password.isEmpty() || username.isNotEmpty()))
    val passwordValid = !isHttp || !userValid || AppProxySettings.validCredentials(username, password)

    /**
     * 提交当前表单并定位第一个无效字段。停用时允许留空主机，保存 SOCKS5 时不写入 HTTP 凭据。
     * 参数：无。返回：[Unit]，由校验结果决定是否调用 onSave。
     * Callers: ProxySettingsScreen 顶栏保存按钮。
     */
    fun save() {
        submitted = true
        when {
            !hostValid -> hostFocus.requestFocus()
            !portValid -> portFocus.requestFocus()
            !userValid -> userFocus.requestFocus()
            !passwordValid -> passwordFocus.requestFocus()
            else -> onSave(AppProxySettings(
                enabled = enabled, type = type, host = trimmedHost, port = port.toInt(),
                username = if (isHttp) username else "", password = if (isHttp) password else "",
            ))
        }
    }

    BackHandler(enabled = LocalPageActive.current, onBack = onBack)
    Scaffold(
        contentWindowInsets = pageFrameInsets,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.proxy_title)) },
                navigationIcon = { PageBackButton(onClick = onBack) },
                actions = {
                    Button(onClick = ::save, modifier = Modifier.padding(end = 12.dp)) {
                        Text(stringResource(R.string.game_ui_save))
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding(),
            contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(bottom = pageBottom).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppSettingCard {
                    AppSettingSwitchRow(stringResource(R.string.proxy_enabled), Icons.Filled.Lan, enabled, true) {
                        enabled = it
                    }
                }
                AppSettingsHeading(stringResource(R.string.proxy_server))
                AppSettingCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MotionSegments(ProxyType.entries.map { it.name }, type.ordinal) { type = ProxyType.entries[it] }
                        val hostInput: @Composable (Modifier) -> Unit = { layout ->
                            OutlinedTextField(host, { host = it }, layout.focusRequester(hostFocus),
                                label = { Text(stringResource(R.string.proxy_host)) }, singleLine = true,
                                shape = MaterialTheme.shapes.large,
                                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                                isError = submitted && !hostValid,
                                supportingText = if (submitted && !hostValid) { { Text(stringResource(R.string.proxy_invalid_host)) } } else null)
                        }
                        val portInput: @Composable (Modifier) -> Unit = { layout ->
                            OutlinedTextField(port, { port = it }, layout.focusRequester(portFocus),
                                label = { Text(stringResource(R.string.proxy_port)) }, singleLine = true,
                                shape = MaterialTheme.shapes.large,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = if (isHttp) ImeAction.Next else ImeAction.Done),
                                isError = submitted && !portValid,
                                supportingText = if (submitted && !portValid) { { Text(stringResource(R.string.proxy_invalid_port)) } } else null)
                        }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            val scale = LocalDensity.current.fontScale
                            if (maxWidth < 300.dp * scale) {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    hostInput(Modifier.fillMaxWidth())
                                    portInput(Modifier.fillMaxWidth())
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    hostInput(Modifier.weight(1f))
                                    portInput(Modifier.width(104.dp * scale))
                                }
                            }
                        }
                    }
                }
                AppSettingsHeading(stringResource(R.string.proxy_http_auth))
                AppSettingCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(if (isHttp) username else "", { username = it }, Modifier.fillMaxWidth().focusRequester(userFocus),
                            label = { Text(stringResource(R.string.proxy_username)) }, singleLine = true, enabled = isHttp,
                            shape = MaterialTheme.shapes.large, leadingIcon = { Icon(Icons.Outlined.Person, null) },
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                            isError = submitted && !userValid,
                            supportingText = if (submitted && !userValid) { { Text(stringResource(
                                if (username.isEmpty()) R.string.proxy_missing_username else R.string.proxy_invalid_username)) } } else null)
                        OutlinedTextField(if (isHttp) password else "", { password = it }, Modifier.fillMaxWidth().focusRequester(passwordFocus),
                            label = { Text(stringResource(R.string.proxy_password)) }, singleLine = true, enabled = isHttp,
                            shape = MaterialTheme.shapes.large, leadingIcon = { Icon(Icons.Outlined.Lock, null) },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }, enabled = isHttp && password.isNotEmpty()) {
                                    Icon(if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        stringResource(if (passwordVisible) R.string.app_hide_password else R.string.app_show_password))
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            isError = submitted && !passwordValid,
                            supportingText = if (submitted && !passwordValid) { { Text(stringResource(R.string.proxy_invalid_password)) } } else null)
                    }
                }
            }
        }
    }
}
