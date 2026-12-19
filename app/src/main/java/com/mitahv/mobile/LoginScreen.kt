package com.mitahv.mobile

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.model.AppLanguage
import com.mitahv.mobile.model.AppProxySettings

/**
 * Displays the available sign-in methods and the app's network proxy entry point.
 * @param busy Boolean indicating that authentication is in progress.
 * @param error String describing an authentication error, when present.
 * @param onClearError Callback dismissing the current error.
 * @param onCredentials Callback receiving the submitted username and password strings.
 * @param onCookieImport Callback receiving a cookie header String.
 * @param onWebLogin Callback opening the forum sign-in page.
 * @param onProxy 打开登录页的代理编辑器。
 * @param proxyContent 完整代理编辑页，关闭时为空。
 * @param language AppLanguage selected for the application. @param changeLanguage (AppLanguage) -> Unit applying a selection.
 * @return Unit. Displays the sign-in form.
 * Callers: MainActivity.kt:ObeliskApp.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LoginScreen(
    consentAccepted: Boolean,
    acceptConsent: () -> Unit,
    resumeSession: (() -> Unit)?,
    busy: Boolean,
    error: String?,
    onClearError: () -> Unit,
    onCredentials: (String, String) -> Unit,
    onCookieImport: (String) -> Unit,
    onWebLogin: () -> Unit,
    onProxy: () -> Unit,
    proxyContent: (@Composable () -> Unit)? = null,
    language: AppLanguage,
    changeLanguage: (AppLanguage) -> Unit,
) {
    var showLanguages by rememberSaveable { mutableStateOf(false) }
    if (showLanguages) LanguageDialog(language, busy, changeLanguage) { showLanguages = false }
    var username by rememberSaveable { mutableStateOf("") }
    // Secrets stay in memory and are never written to saved instance state.
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var cookieDialog by remember { mutableStateOf(false) }
    var cookieText by remember { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val passwordFocus = remember { FocusRequester() }
    var checked by rememberSaveable { mutableStateOf(consentAccepted) }
    val canLogin = checked && !busy
    val canSubmit = canLogin && (resumeSession != null || username.isNotBlank() && password.isNotEmpty())

    /** Submit entered credentials once the form is ready. No parameters. @return Unit. Callers: LoginScreen button and IME. */
    fun submit() {
        if (!canSubmit) return
        focusManager.clearFocus()
        acceptConsent()
        if (resumeSession != null) resumeSession() else onCredentials(username.trim(), password)
    }
    /** Clear imported text on dismissal. No parameters. @return Unit. Callers: LoginScreen import dialog. */
    fun closeCookieDialog() {
        if (!busy) {
            cookieDialog = false
            cookieText = ""
            onClearError()
        }
    }

    // 表单状态留在同一组合中，返回时恢复输入，密码不写入保存状态。
    var reading by rememberSaveable { mutableStateOf(false) }
    val showDisclaimer = reading
    BackHandler(enabled = LocalPageActive.current && showDisclaimer) { reading = false }
    val loginScroll = rememberScrollState()
    val level = if (proxyContent != null || showDisclaimer) 1 else 0
    val frame = androidx.compose.runtime.key(level) {
        val screen: @Composable () -> Unit = screen@ {
            if (showDisclaimer) {
                DisclaimerScreen { reading = false }
                return@screen
            }
            if (proxyContent != null) {
                proxyContent()
                return@screen
            }
            BackHandler(enabled = LocalPageActive.current && busy) { }
            Scaffold(
                contentWindowInsets = pageFrameInsets,
                topBar = {
                    TopAppBar(
                        title = {},
                        actions = {
                            Row(Modifier.padding(end = 12.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape)) {
                                IconButton(onClick = { focusManager.clearFocus(); showLanguages = true }, enabled = !busy) {
                                    Icon(Icons.Filled.Language, stringResource(R.string.app_language))
                                }
                                IconButton(onClick = { focusManager.clearFocus(); onProxy() }, enabled = !busy) {
                                    Icon(Icons.Filled.Lan, stringResource(R.string.proxy_title))
                                }
                            }
                        },
                    )
                },
            ) { padding ->
                // Measure before IME padding so opening the keyboard only shrinks the scroll viewport.
                BoxWithConstraints(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
                    contentAlignment = Alignment.TopCenter) {
                    val compact = maxHeight < 620.dp
                    val margin = if (maxWidth < 360.dp) 16.dp else 24.dp
                    val formWidth = minOf(maxWidth, 480.dp) - margin * 2
                    val topSpace = ((maxHeight - 560.dp) * 0.28f).coerceIn(8.dp, 100.dp)
                    Column(
                        Modifier.widthIn(max = 480.dp).fillMaxWidth().imePadding().verticalScroll(loginScroll)
                            .padding(horizontal = margin).padding(top = topSpace, bottom = pageBottom + 24.dp),
                    ) {
                        LoginBrand(compact)
                        if (resumeSession == null) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LoginField(username, { username = it; onClearError() }, !busy,
                                    stringResource(R.string.app_username), Icons.Outlined.Person,
                                    KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                                    KeyboardActions(onNext = { passwordFocus.requestFocus() }),
                                    Modifier.semantics { contentType = ContentType.Username },
                                    RoundedCornerShape(26.dp, 26.dp, 6.dp, 6.dp))
                                LoginField(password, { password = it; onClearError() }, !busy,
                                    stringResource(R.string.app_password), Icons.Outlined.Lock,
                                    KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                                    KeyboardActions(onDone = { submit() }),
                                    Modifier.focusRequester(passwordFocus).semantics { contentType = ContentType.Password },
                                    RoundedCornerShape(6.dp, 6.dp, 26.dp, 26.dp),
                                    if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation()) {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }, enabled = !busy) {
                                        Icon(if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                            stringResource(if (passwordVisible) R.string.app_hide_password else R.string.app_show_password))
                                    }
                                }
                            }
                        }
                        Box(Modifier.padding(vertical = 10.dp)) {
                            LoginConsent(checked, enabled = !busy, onRead = { reading = true }) { checked = it }
                        }
                        if (error != null && !cookieDialog) LoginError(error, Modifier.padding(bottom = 12.dp))
                        val colors = MaterialTheme.colorScheme
                        Button(onClick = { submit() }, enabled = canSubmit,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                            shapes = ButtonDefaults.shapes(),
                            colors = ButtonDefaults.buttonColors(disabledContainerColor = colors.primaryContainer,
                                disabledContentColor = colors.onPrimaryContainer.copy(alpha = 0.64f))) {
                            if (busy && !cookieDialog) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            else Text(stringResource(if (resumeSession != null) R.string.disclaimer_continue else R.string.app_login),
                                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                        if (resumeSession == null) {
                            val stacked = formWidth < 340.dp * LocalDensity.current.fontScale
                            FlowRow(Modifier.fillMaxWidth().padding(top = 12.dp), maxItemsInEachRow = if (stacked) 1 else 2,
                                horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LoginAlternative(R.string.app_cookie_login, Icons.Filled.Cookie, canLogin, Modifier.weight(1f),
                                    if (stacked) RoundedCornerShape(24.dp, 24.dp, 6.dp, 6.dp)
                                    else RoundedCornerShape(26.dp, 6.dp, 6.dp, 26.dp)) {
                                    focusManager.clearFocus()
                                    onClearError()
                                    cookieDialog = true
                                }
                                LoginAlternative(R.string.app_web_login, Icons.Outlined.Public, canLogin, Modifier.weight(1f),
                                    if (stacked) RoundedCornerShape(6.dp, 6.dp, 24.dp, 24.dp)
                                    else RoundedCornerShape(6.dp, 26.dp, 26.dp, 6.dp)) {
                                    focusManager.clearFocus()
                                    acceptConsent()
                                    onWebLogin()
                                }
                            }
                        }
                    }
                }
            }
            if (cookieDialog) AlertDialog(
                onDismissRequest = { closeCookieDialog() },
                title = { Text(stringResource(R.string.app_cookie_login)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = cookieText,
                            onValueChange = { cookieText = it; onClearError() },
                            label = { Text("Cookie") },
                            minLines = 3,
                            maxLines = 6,
                            enabled = !busy,
                            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (error != null) LoginError(error)
                    }
                },
                confirmButton = {
                    Button(onClick = { focusManager.clearFocus(); acceptConsent(); onCookieImport(cookieText) },
                        enabled = canLogin && cookieText.isNotBlank()) { Text(stringResource(R.string.app_login)) }
                },
                dismissButton = { TextButton(onClick = { closeCookieDialog() }, enabled = !busy) { Text(stringResource(R.string.app_cancel)) } },
            )
        }
        screen
    }
    PageFrame(level, frame)
}

/** Displays the orbital emblem and wordmark, reducing their height in short windows.
 * @param compact Boolean selecting the short header.
 * @return Unit. Callers: LoginScreen.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoginBrand(compact: Boolean) {
    val size = if (compact) 72.dp else 116.dp
    Column(Modifier.fillMaxWidth().padding(bottom = if (compact) 12.dp else 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.login_orbit), null, Modifier.size(size * 2.4f, size),
                tint = MaterialTheme.colorScheme.primary)
            Box(Modifier.size(size).background(MaterialTheme.colorScheme.primaryContainer, MaterialShapes.Cookie9Sided.toShape()),
                contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.obelisk_sky), null, Modifier.size(size * 0.9f).clip(CircleShape))
                Image(painterResource(R.drawable.obelisk_mark), null, Modifier.requiredSize(size * 1.18f))
            }
        }
        Text("Obelisk", Modifier.padding(top = if (compact) 6.dp else 14.dp), fontWeight = FontWeight.Bold,
            style = if (compact) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.displayMedium)
        if (!compact) Text("HentaiVerse", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** Displays one alternate sign-in action within a connected pair.
 * @param label Int string resource for the action. @param icon ImageVector identifying the method.
 * @param enabled Boolean allowing the action. @param modifier Modifier allocating the available width.
 * @param shape Shape for the button's position. @param onClick () -> Unit opening the sign-in method.
 * @return Unit. Callers: LoginScreen.
 */
@Composable
private fun LoginAlternative(label: Int, icon: ImageVector, enabled: Boolean, modifier: Modifier, shape: Shape, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    FilledTonalButton(onClick, modifier.heightIn(min = 52.dp), enabled = enabled, shape = shape,
        colors = ButtonDefaults.filledTonalButtonColors(disabledContainerColor = colors.surfaceContainer,
            disabledContentColor = colors.onSurfaceVariant.copy(alpha = 0.72f)), contentPadding = PaddingValues(8.dp)) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(stringResource(label), Modifier.padding(start = 6.dp), textAlign = TextAlign.Center)
    }
}

/** Keeps the input baseline fixed while focus changes the field border and icon color.
 * @param value String being edited. @param onChange (String) -> Unit receiving edits.
 * @param enabled Boolean allowing edits. @param hint String for the placeholder and accessibility label.
 * @param icon ImageVector identifying the field. @param options KeyboardOptions configuring input.
 * @param actions KeyboardActions for IME events. @param modifier Modifier for focus and autofill.
 * @param shape Shape shared by the field and focus border. @param transformation VisualTransformation masking input.
 * @param trailing Optional composable action at the end of the field.
 * @return Unit. Callers: LoginScreen.
 */
@Composable
private fun LoginField(
    value: String, onChange: (String) -> Unit, enabled: Boolean, hint: String, icon: ImageVector,
    options: KeyboardOptions, actions: KeyboardActions, modifier: Modifier, shape: Shape,
    transformation: VisualTransformation = VisualTransformation.None,
    trailing: (@Composable () -> Unit)? = null,
) {
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val colors = MaterialTheme.colorScheme
    TextField(value, onChange,
        modifier = modifier.fillMaxWidth().heightIn(min = 60.dp).semantics { contentDescription = hint }
            .border(2.dp, if (focused) colors.primary else Color.Transparent, shape),
        enabled = enabled, singleLine = true, interactionSource = interactions,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text(hint, style = MaterialTheme.typography.bodyLarge) },
        leadingIcon = { Icon(icon, null) }, trailingIcon = trailing,
        keyboardOptions = options, keyboardActions = actions, visualTransformation = transformation,
        shape = shape, colors = TextFieldDefaults.colors(
            focusedContainerColor = colors.surfaceContainerHighest, unfocusedContainerColor = colors.surfaceContainerHigh,
            focusedLeadingIconColor = colors.primary, unfocusedLeadingIconColor = colors.onSurfaceVariant,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
    )
}

/**
 * Displays forum login after the configured WebView route has taken effect.
 * @param busy Boolean indicating an outstanding sign-in request.
 * @param error Localized sign-in error String, or null.
 * @param loginUrl String containing the forum's HTTPS login URL.
 * @param proxy [AppProxySettings] selected for this session.
 * @param onBack Callback returning to the login methods.
 * @param onCookiesCaptured Callback receiving the completed forum session's cookie header.
 * @return [Unit]. Displays the login browser, preparation progress, or an unavailable sign-in method.
 * Callers: MainActivity.kt:ObeliskApp.
 */
@Composable
internal fun ForumLoginScreen(
    busy: Boolean,
    error: String?,
    loginUrl: String,
    proxy: AppProxySettings,
    onBack: () -> Unit,
    onCookiesCaptured: (String) -> Unit,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    val resources = LocalResources.current
    var proxyState by remember(proxy) { mutableStateOf(ForumProxyState.Applying) }
    LaunchedEffect(proxy) {
        val configured = forumWebProxy.configure(proxy, forLogin = true)
        proxyState = if (configured == ForumProxyState.Ready && WebView.getCurrentWebViewPackage() == null)
            ForumProxyState.Unavailable else configured
    }
    val ready = proxyState == ForumProxyState.Ready
    var loading by remember { mutableStateOf(true) }
    var pageError by remember { mutableStateOf<String?>(null) }
    var lastSubmittedCookies by remember { mutableStateOf<String?>(null) }
    val initialCookies = remember(ready) { if (ready) forumAuthCookieHeader() else null }
    val currentBusy by rememberUpdatedState(busy)
    val captureCallback by rememberUpdatedState(onCookiesCaptured)

    fun captureCookies() {
        if (currentBusy) return
        val header = forumAuthCookieHeader() ?: return
        if (header == initialCookies || header == lastSubmittedCookies) return
        lastSubmittedCookies = header
        pageError = null
        CookieManager.getInstance().flush()
        captureCallback(header)
    }

    fun navigateBack() {
        if (busy) return
        val view = webView
        if (view?.canGoBack() == true) view.goBack() else onBack()
    }

    BackHandler(enabled = LocalPageActive.current) { navigateBack() }
    Scaffold(
        contentWindowInsets = pageFrameInsets,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_web_login)) },
                navigationIcon = {
                    PageBackButton(onClick = { navigateBack() }, enabled = !busy)
                },
                actions = {
                    if (ready) {
                        IconButton(onClick = { pageError = null; webView?.reload() }, enabled = !busy) {
                            Icon(Icons.Filled.Refresh, stringResource(R.string.app_refresh_login))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            if (proxyState == ForumProxyState.Applying || ready && (loading || busy)) LinearProgressIndicator(Modifier.fillMaxWidth())
            when (proxyState) {
                ForumProxyState.AuthRequired -> LoginError(stringResource(R.string.forum_proxy_auth_required), Modifier.padding(16.dp))
                ForumProxyState.Unavailable -> LoginError(stringResource(R.string.forum_proxy_unavailable), Modifier.padding(16.dp))
                else -> Unit
            }
            if (!ready) return@Column
            (error ?: pageError)?.let { message ->
                LoginError(message, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        // Use device-width layout so desktop forum tables do not shrink the login fields.
                        settings.useWideViewPort = false
                        settings.loadWithOverviewMode = false
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val uri = request.url
                                if (uri.scheme != "https") return true
                                // Forum verification may load a third-party HTTPS challenge frame.
                                return request.isForMainFrame && (currentBusy || !isForumLoginHost(uri))
                            }

                            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                                loading = true
                                pageError = null
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                loading = false
                                val uri = url?.let(Uri::parse)
                                if (pageError == null && uri?.scheme == "https" && isForumLoginHost(uri)) {
                                    if (uri.host == "forums.e-hentai.org" && uri.path == "/index.php" &&
                                        uri.getQueryParameter("act") == "Login") view.positionLoginForm()
                                    captureCookies()
                                }
                            }

                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) {
                                    loading = false
                                    pageError = resources.getString(R.string.app_forum_load_failed)
                                }
                            }

                            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                                if (request.isForMainFrame) {
                                    loading = false
                                    pageError = resources.getString(R.string.app_forum_http_error, response.statusCode)
                                }
                            }
                        }
                        webView = this
                        loadUrl(loginUrl)
                    }
                },
                update = { it.isEnabled = !busy },
                onRelease = { view ->
                    view.stopLoading()
                    view.webViewClient = WebViewClient()
                    view.destroy()
                    if (webView === view) webView = null
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun LoginError(message: String, modifier: Modifier = Modifier) {
    val localized = messageText(message)
    Text(localized, modifier.semantics { error(localized) }, color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium)
}

private fun isForumLoginHost(uri: Uri): Boolean =
    uri.host?.lowercase() in setOf("forums.e-hentai.org", "e-hentai.org", "www.e-hentai.org")

/** Position the two visible forum fields once after layout, without touching their contents or focus.
 * @return Unit. No parameters. Callers: ForumLoginScreen.onPageFinished.
 */
private fun WebView.positionLoginForm() {
    evaluateJavascript("""
        (() => {
            if (location.origin !== 'https://forums.e-hentai.org' || location.pathname !== '/index.php' ||
                new URLSearchParams(location.search).get('act') !== 'Login') return;
            const user = document.querySelector('input[name="UserName" i]');
            const pass = user && user.form && user.form.querySelector('input[type="password"]');
            if (!pass || document.documentElement.dataset.obeliskPositioned) return;
            document.documentElement.dataset.obeliskPositioned = 'true';
            requestAnimationFrame(() => {
                if (!user.isConnected || !pass.isConnected || (document.activeElement && document.activeElement.matches('input,textarea') && document.activeElement !== user)) return;
                const a = user.getBoundingClientRect(), b = pass.getBoundingClientRect();
                if (!a.width || !b.width) return;
                const left = Math.min(a.left, b.left), right = Math.max(a.right, b.right);
                const top = Math.min(a.top, b.top), bottom = Math.max(a.bottom, b.bottom);
                const x = Math.min(left - 16, (left + right - document.documentElement.clientWidth) / 2);
                const y = Math.min(top - 24, (top + bottom) / 2 - innerHeight * 0.36);
                window.scrollBy(x, y);
            });
        })();
    """.trimIndent(), null)
}

private fun forumAuthCookieHeader(): String? {
    val manager = CookieManager.getInstance()
    for (url in listOf("https://forums.e-hentai.org/", "https://e-hentai.org/")) {
        val values = manager.getCookie(url).orEmpty().split(';').mapNotNull { part ->
            val separator = part.indexOf('=')
            if (separator <= 0) null else part.substring(0, separator).trim() to part.substring(separator + 1).trim()
        }.toMap()
        val memberId = values["ipb_member_id"]?.takeIf { it.toLongOrNull()?.let { id -> id > 0 } == true }
        val passHash = values["ipb_pass_hash"]?.takeIf { it.isNotBlank() }
        if (memberId != null && passHash != null) return "ipb_member_id=$memberId; ipb_pass_hash=$passHash"
    }
    return null
}
