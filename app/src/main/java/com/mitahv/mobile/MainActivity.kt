package com.mitahv.mobile

import com.mitahv.mobile.model.AppProxySettings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.io.InterruptedIOException
import java.io.File
import android.content.Context
import android.view.Window
import android.widget.Toast
import java.io.IOException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.saveable.Saver
import com.mitahv.mobile.data.BattleLogStore
import com.mitahv.mobile.data.BattleJournal
import com.mitahv.mobile.data.BackupStore
import com.mitahv.mobile.data.siteLatency
import com.mitahv.mobile.data.BackupScope
import com.mitahv.mobile.data.WorldStores
import com.mitahv.mobile.data.BattleCheckReader
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mitahv.mobile.data.hvPlayerLevel
import com.mitahv.mobile.data.HvScriptCaches
import com.mitahv.mobile.data.HvNetworkTiming
import com.mitahv.mobile.data.HentaiVerseClient
import com.mitahv.mobile.data.EquipmentLink
import com.mitahv.mobile.data.EncounterStore
import com.mitahv.mobile.data.GalleryAccountClient
import com.mitahv.mobile.data.GalleryDestination
import com.mitahv.mobile.data.BattleProgramStore
import com.mitahv.mobile.data.openBattlePrograms
import com.mitahv.mobile.data.BattleProgramLibrary
import com.mitahv.mobile.data.BattleLoadoutStore
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.data.BattlePageParser
import com.mitahv.mobile.data.afterRoundContinuation
import com.mitahv.mobile.data.BattleMonsterDatabase
import com.mitahv.mobile.data.monsterTargets
import com.mitahv.mobile.data.RiddlePageParser
import com.mitahv.mobile.data.CharacterAction
import com.mitahv.mobile.data.verify
import com.mitahv.mobile.data.CharacterPageParser
import com.mitahv.mobile.data.PersistentCookieJar
import com.mitahv.mobile.data.PageParseException
import com.mitahv.mobile.data.LoginSessionClient
import com.mitahv.mobile.data.LoginException
import com.mitahv.mobile.data.ForumLoginProtocol
import com.mitahv.mobile.data.resolveAccountName
import com.mitahv.mobile.data.AppProxyStore
import com.mitahv.mobile.data.withAppProxy
import com.mitahv.mobile.data.HvNavigationParser
import com.mitahv.mobile.data.HvDataScriptRequests
import com.mitahv.mobile.data.CharacterSectionsParser
import com.mitahv.mobile.data.BazaarSectionsParser
import com.mitahv.mobile.data.TrainingStop
import com.mitahv.mobile.data.MailOrder
import com.mitahv.mobile.data.MailStage
import com.mitahv.mobile.data.MailSendUnconfirmed
import com.mitahv.mobile.data.MailFundsInsufficient
import com.mitahv.mobile.data.MailDraftOccupied
import com.mitahv.mobile.data.MailDraftChanged
import com.mitahv.mobile.data.deliverMail
import com.mitahv.mobile.data.BattleModesParser
import com.mitahv.mobile.model.ArenaChallenge
import com.mitahv.mobile.model.BattleAction
import com.mitahv.mobile.model.BattleContinuation
import com.mitahv.mobile.model.BattlePage
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.RiddlePage
import com.mitahv.mobile.model.EquipmentReadout
import com.mitahv.mobile.model.CharacterPage
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvSection
import com.mitahv.mobile.model.HvNavigation
import com.mitahv.mobile.model.NativeAction
import com.mitahv.mobile.data.MonsterGiftStore
import com.mitahv.mobile.model.CharacterSectionsPage
import com.mitahv.mobile.model.BazaarSectionsPage
import com.mitahv.mobile.model.ShrineOrder
import com.mitahv.mobile.model.runShrineBatch
import com.mitahv.mobile.model.BattleModesPage
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.model.HvWallet
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.AppLanguage
import com.mitahv.mobile.i18n.ProvideLocalizedText
import com.mitahv.mobile.i18n.ProvideGameTextScope
import com.mitahv.mobile.i18n.messageText
import com.mitahv.mobile.i18n.gameText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Cache
import java.security.MessageDigest
import okhttp3.Request
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

class MainActivity : AppCompatActivity() {
    private val mailTap = mutableStateOf<String?>(null)
    internal val encounterTap = mutableStateOf<String?>(null)
    private val equipmentLinkState = mutableStateOf<String?>(null)

    /** Restore launch state and require consent before sign-in or resuming an account.
     * @param savedInstanceState Bundle containing the activity state provided by Android, if available.
     * @return Unit. Callers: Android activity lifecycle.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receiveExternalIntent(intent)
        else {
            equipmentLinkState.value = savedInstanceState.getString("equipmentLink")
            mailTap.value = savedInstanceState.getString(MailAlerts.TICKET)
            encounterTap.value = savedInstanceState.getString(EncounterAlerts.TICKET)
        }
        enableEdgeToEdge()
        val consent = getSharedPreferences("disclaimer", MODE_PRIVATE)
        setContent {
            var accepted by remember { mutableStateOf(consent.getBoolean("accepted", false)) }
            val cookieJar = remember { PersistentCookieJar(this@MainActivity) }
            val httpClient = remember {
                OkHttpClient.Builder().eventListenerFactory { HvNetworkTiming(it.request()) }.build()
            }
            ObeliskApp(cookieJar, window, httpClient, equipmentLinkState, encounterTap, mailTap,
                consentAccepted = accepted, acceptConsent = {
                    if (!accepted) {
                        consent.edit().putBoolean("accepted", true).apply()
                        accepted = true
                    }
                })
        }
    }

    /** Delivers a new battle or equipment intent to the existing task.
     * @param intent Intent delivered to the existing activity.
     * @return Unit.
     * Callers: Android activity lifecycle.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receiveExternalIntent(intent)
    }

    /** Saves the open link across activity recreation, including dismissal of the launch link.
     * @param outState Android instance-state bundle.
     * @return Unit. Callers: Android activity lifecycle.
     */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("equipmentLink", equipmentLinkState.value)
        outState.putString(MailAlerts.TICKET, mailTap.value)
        outState.putString(EncounterAlerts.TICKET, encounterTap.value)
    }

    /** Routes a supported external action to the battle screen or equipment viewer.
     * @param intent Launch or delivery intent supplied by Android.
     * @return Unit. Callers: onCreate and onNewIntent.
     */
    private fun receiveExternalIntent(intent: Intent) {
        val link = when (intent.action) {
            UpdateService.OPEN -> {
                ViewModelProvider(this)[AppUpdates::class.java].reopen = true
                return
            }
            MailAlerts.OPEN -> {
                mailTap.value = intent.getStringExtra(MailAlerts.TICKET)
                return
            }
            EncounterAlerts.OPEN -> {
                encounterTap.value = intent.getStringExtra(EncounterAlerts.TICKET)
                return
            }
            BattleNotifications.OPEN -> {
                equipmentLinkState.value = null
                FloatingBattleController.requestReturnToBattle()
                return
            }
            Intent.ACTION_VIEW -> EquipmentLink.parse(intent.dataString.orEmpty())
            Intent.ACTION_SEND -> EquipmentLink.fromSharedText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty())
            else -> return
        }
        if (link != null) equipmentLinkState.value = link.url.toString()
        else Toast.makeText(this, R.string.equipment_link_invalid, Toast.LENGTH_LONG).show()
    }
}

/**
 * Hosts the session, account training target, forum identity, primary tabs and settings shared with the battle screen.
 *
 * @param cookieJar PersistentCookieJar holding the active session cookies.
 * @param window Window whose system bars follow the selected theme.
 * @param httpClient OkHttpClient used to communicate with the game.
 * @param mailTap MutableState<String?> pending inbox notification ticket.
 * @param encounterTap MutableState<String?> holding an unconsumed notification ticket.
 * @param equipmentLinkState Shared URL, empty string for entry, or null when closed.
 * @param consentAccepted Boolean 是否已确认免责声明。
 * @param programs (Context, String) -> BattleProgramLibrary 打开共享配置库，账号仅用于首次迁移。
 * @param acceptConsent () -> Unit 保存确认结果。
 * @return Unit. Renders the current screen.
 * Callers: MainActivity.onCreate, PageNavigationTest, ProxySettingsScreenTest and FloatingBattleOverlayTest via Compose setContent.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ObeliskApp(cookieJar: PersistentCookieJar, window: Window, httpClient: OkHttpClient,
    equipmentLinkState: androidx.compose.runtime.MutableState<String?> = rememberSaveable { mutableStateOf(null) },
    encounterTap: androidx.compose.runtime.MutableState<String?> = rememberSaveable { mutableStateOf(null) },
    mailTap: androidx.compose.runtime.MutableState<String?> = rememberSaveable { mutableStateOf(null) },
    consentAccepted: Boolean = true, programs: (Context, String) -> BattleProgramLibrary = ::openBattlePrograms,
    acceptConsent: () -> Unit = {}) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    var language by remember {
        mutableStateOf(AppLanguage.fromTag(AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag()))
    }
    LaunchedEffect(configuration) {
        language = AppLanguage.fromTag(AppCompatDelegate.getApplicationLocales().get(0)?.toLanguageTag())
    }
    val changeLanguage: (AppLanguage) -> Unit = {
        language = it
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it.tag))
    }
    val preferences = remember { AppPreferences(context) }
    val clipboardHost = remember { SnackbarHostState() }
    val controls by remember(preferences) { preferences.observeBattleControls() }
        .collectAsState(initial = preferences.battleControls)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val floatingBattleState by FloatingBattleController.state.collectAsState()
    val proxyStore = remember(context) { AppProxyStore(context) }
    var proxy by remember(proxyStore) { mutableStateOf(proxyStore.read()) }
    val networkClient = remember(httpClient, proxy) { httpClient.withAppProxy(proxy) }
    if (consentAccepted) SyncWebViewProxy(proxy)
    var site by remember { mutableStateOf(preferences.site) }
    var theme by remember { mutableStateOf(preferences.appearance) }
    var faceAutoStart by remember { mutableStateOf(preferences.faceAutoStart) }
    var saveBattleLog by remember { mutableStateOf(preferences.saveBattleLog) }
    var autoNextRound by remember { mutableStateOf(preferences.autoNextRound) }
    var showMonsterData by remember { mutableStateOf(preferences.showBattleMonsterData) }
    val palettes = rememberWindowPalettes(theme, window)
    // An existing account stays dormant until the user explicitly resumes it.
    val pendingSession = remember(cookieJar, consentAccepted) { !consentAccepted && cookieJar.memberId() != null }
    var activeAccountId by remember(cookieJar) { mutableStateOf(if (consentAccepted) cookieJar.memberId() else null) }
    val hasSession = activeAccountId != null
    var forumName by remember(cookieJar, activeAccountId) { mutableStateOf(activeAccountId?.let(cookieJar::displayName)) }
    var galleryDestination by rememberSaveable(activeAccountId) { mutableStateOf<GalleryDestination?>(null) }
    val mailAlerts = remember(activeAccountId) { activeAccountId?.let { MailAlerts.forMember(context, it) } }
    var trainingEnabled by remember { mutableStateOf(preferences.trainingNotifications) }
    val encounters = remember(activeAccountId) { activeAccountId?.let { EncounterAlerts.store(context, it) } }
    val pageCache = remember(activeAccountId, site) {
        val cacheKey = MessageDigest.getInstance("SHA-256")
            .digest("${activeAccountId.orEmpty()}|${site.name}".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        Cache(File(context.cacheDir, "hv-pages/$cacheKey"), 32L * 1024L * 1024L)
    }
    val monsterGifts = remember(activeAccountId, site) { activeAccountId?.let {
        MonsterGiftStore(context.getSharedPreferences("monster-gifts-${site.name}-$it", Context.MODE_PRIVATE))
    } }
    val client = remember(cookieJar, site, activeAccountId, networkClient) {
        HentaiVerseClient(cookieJar, site, networkClient,
            scriptCache = HvScriptCaches.forAccount(File(context.cacheDir, "hv-scripts"), activeAccountId),
            pageCache = pageCache, monsterGifts = monsterGifts)
    }
    var settingsPage by rememberSaveable(activeAccountId) { mutableStateOf<SettingsPage?>(null) }
    var loginProxyOpen by rememberSaveable(hasSession) { mutableStateOf(false) }
    val showProxy = if (hasSession) settingsPage == SettingsPage.Proxy else loginProxyOpen
    var settingsError by remember { mutableStateOf<String?>(null) }
    var showWebLogin by rememberSaveable { mutableStateOf(false) }
    var loginBusy by remember { mutableStateOf(false) }
    var loginError by remember { mutableStateOf<String?>(null) }
    val loginClient = remember(cookieJar, site, networkClient) { LoginSessionClient(cookieJar, site, networkClient) }
    var selectedWorld by rememberSaveable { mutableStateOf(HvWorld.Persistent) }
    var encounterOrigin by rememberSaveable(activeAccountId) { mutableStateOf<EncounterOrigin?>(null) }
    var mailVisit by rememberSaveable(activeAccountId, site) { mutableStateOf<MailVisit?>(null) }
    val world = if (encounterOrigin != null) HvWorld.Persistent else mailVisit?.world ?: selectedWorld
    val journal = activeAccountId?.let { account ->
        val scopeKey = BackupScope(account, site).journalKey(world)
        key(scopeKey) {
            val prefs = remember { context.getSharedPreferences(scopeKey, Context.MODE_PRIVATE) }
            val logs = remember { BattleLogStore(context.filesDir.resolve("battle-logs/$scopeKey")) { preferences.saveBattleLog } }
            val sessionLines = retain(scopeKey) { mutableStateListOf<String>() }
            rememberSaveable(saver = Saver<BattleJournal, String>(save = { it.snapshot() },
                restore = { BattleJournal(prefs, it, logs, sessionLines) })) {
                BattleJournal(prefs, logs = logs, sessionLines = sessionLines)
            }
        }
    }
    var showHistory by rememberSaveable(activeAccountId, site, world) { mutableStateOf(false) }
    val openHistory: (() -> Unit)? = if (journal == null) null else ({ showHistory = true })
    val programLibrary = if (hasSession) remember { programs(context, requireNotNull(activeAccountId)) } else null
    val configLibrary = programLibrary?.get(requireNotNull(activeAccountId), world)
    val battleLoadout = remember(activeAccountId, site, world) {
        activeAccountId?.let { account -> BattleLoadoutStore(context.getSharedPreferences(
            "battle-loadout-${site.name}-$account-${world.name}", Context.MODE_PRIVATE)) }
    }
    var entryScene by rememberSaveable(activeAccountId, site, world) { mutableStateOf<String?>(null) }
    var entryIdentified by rememberSaveable(activeAccountId, site, world) { mutableStateOf(false) }
    var route by rememberSaveable { mutableStateOf(HvRoute.Character) }
    var previousSectionPages by rememberSaveable(selectedWorld, activeAccountId) { mutableStateOf(mapOf<HvSection, HvRoute>()) }
    var battleSessionActive by rememberSaveable(selectedWorld) { mutableStateOf(false) }
    // Settings replace the battle composition. Returning must not re-arm a cancelled or paused check.
    val faceEntryConsumed = rememberSaveable(activeAccountId, selectedWorld, battleSessionActive) { mutableStateOf(false) }
    /** 保存用户主动修改的类别，不发起系统授权或跳转。
     * @param kind 通知类别。@param enabled 开关目标状态。@return Unit。Callers: AppSettingsScreen。
     */
    fun changeNotifications(kind: NoticeKind, enabled: Boolean) {
        if (!hasSession) return
        val available = when (kind) {
            NoticeKind.Encounter -> EncounterAlerts.allowed(context)
            NoticeKind.Battle -> BattleNotifications.available(context)
            NoticeKind.Training -> channelAllowed(context, TrainingNotifications.CHANNEL)
            NoticeKind.Mail -> channelAllowed(context, MailAlerts.CHANNEL)
        }
        if (enabled && !available) {
            Toast.makeText(context, R.string.notice_permission_needed, Toast.LENGTH_LONG).show()
            return
        }
        when (kind) {
            NoticeKind.Encounter -> encounters?.let { EncounterAlerts.configure(context, it, enabled) }
            NoticeKind.Battle -> preferences.battleNotificationsEnabled = enabled
            NoticeKind.Mail -> mailAlerts?.configure(enabled)
            NoticeKind.Training -> {
                trainingEnabled = enabled
                preferences.trainingNotifications = enabled
                TrainingNotifications.refresh(context)
            }
        }
    }
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (hasSession) {
            preferences.battleOverlayEnabled = Settings.canDrawOverlays(context)
            if (!preferences.battleOverlayEnabled) {
                Toast.makeText(context, R.string.floating_battle_permission_needed, Toast.LENGTH_SHORT).show()
            }
        }
    }
    /** Saves the user's overlay choice or opens Android's overlay permission screen.
     * @param enabled Boolean requested by the user.
     * @return Unit. The battle session observes the saved choice and manages its window.
     * Callers: ObeliskApp's settings switch and battle toolbar.
     */
    fun setBattleOverlay(enabled: Boolean) {
        when {
            !enabled -> FloatingBattleController.disable(context)
            Settings.canDrawOverlays(context) -> preferences.battleOverlayEnabled = true
            else -> overlayPermission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")))
        }
    }
    var battleReturnUrl by rememberSaveable(world) { mutableStateOf<String?>(null) }
    var observedLevel by rememberSaveable(world, site, activeAccountId) { mutableStateOf<Int?>(null) }
    var battleReturnRoute by rememberSaveable(world) { mutableStateOf<HvRoute?>(null) }
    var currentUrl by rememberSaveable(selectedWorld, site) { mutableStateOf(route.url(world, site).toString()) }
    var nativeBackStack by rememberSaveable(selectedWorld, site, activeAccountId) { mutableStateOf(listOf<String>()) }
    var requestState by remember { mutableStateOf<RequestState>(RequestState.Idle) }
    var enteredEncounter by remember(client) { mutableStateOf<ParsedPage?>(null) }
    val pageSnapshots = remember(world, site, activeAccountId) { PageSnapshotCache() }
    var displayedRoute by remember(world, site, activeAccountId) { mutableStateOf(route) }
    var displayedUrl by remember(world, site, activeAccountId) { mutableStateOf(currentUrl) }
    var retryNonce by remember { mutableStateOf(0) }
    var forceRefresh by remember(selectedWorld, site, activeAccountId) { mutableStateOf(false) }
    var pageLoading by remember { mutableStateOf(false) }
    var pageSource by remember { mutableStateOf<LoadedPageSource?>(null) }
    var loadSerial by remember { mutableStateOf(0) }
    var characterActionBusy by remember { mutableStateOf(false) }
    var challengeBusy by remember { mutableStateOf(false) }
    var characterActionError by remember { mutableStateOf<String?>(null) }
    var characterRevision by remember { mutableStateOf(0) }
    var abilityCatalogRevision by remember(world, site, activeAccountId) { mutableStateOf(0) }
    var navigation by remember(world, client) { mutableStateOf<HvNavigation?>(null) }
    LaunchedEffect(cookieJar, activeAccountId, client) {
        val member = activeAccountId ?: return@LaunchedEffect
        if (forumName != null) return@LaunchedEffect
        val name = resolveAccountName(member, cookieJar, networkClient) {
            if (battleSessionActive) null else client.fetchEquippedMemberName(member, world)
        } ?: return@LaunchedEffect
        if (cookieJar.memberId() == member) {
            forumName = name
            withContext(Dispatchers.IO) { cookieJar.saveDisplayName(member, name) }
        }
    }
    var wallet by remember(world, client) { mutableStateOf(HvWallet(world)) }
    var staminaBusy by remember { mutableStateOf(false) }
    var staminaMessage by remember { mutableStateOf<String?>(null) }
    var staminaNeedsRefresh by remember { mutableStateOf(false) }
    var nativeBusy by remember { mutableStateOf(false) }
    var advancingAbilityId by remember { mutableStateOf<String?>(null) }
    var shrineProgress by remember(world, route, client) { mutableStateOf<String?>(null) }
    var stopOffering by remember { mutableStateOf(false) }
    var nativeError by remember { mutableStateOf<String?>(null) }
    var nativeNeedsRefresh by remember { mutableStateOf(false) }
    var nativeSubmissionUnconfirmed by remember { mutableStateOf(false) }
    val overviewPersona = (requestState as? RequestState.CharacterReady)?.page?.personaId
    var loadout by remember(client, world) { mutableStateOf<OverviewLoadout?>(null) }
    val currentLoadout = loadout?.takeIf { it.personaId == overviewPersona && it.revision == characterRevision }
    val readOverview = hasSession && route == HvRoute.Character && !overviewPersona.isNullOrBlank() &&
        !battleSessionActive && !characterActionBusy && !staminaBusy && !nativeNeedsRefresh && characterActionError == null
    /** 将角色概况的装备响应同时交给套装选择器和战斗配置，仅接受仍属于该人格的结果。
     * @param persona String，当前人格编号。@param serial Int，角色请求序号。
     * @return Unit。Callers: 角色概况加载、updateCharacter。
     */
    suspend fun loadOverviewEquipment(persona: String, serial: Int) {
        val url = HvRoute.Equipment.url(world, site)
        var errorMessage: String? = null
        val overview = try {
            client.fetchBattleEquipmentPage(world, withBonuses = configLibrary?.needsEquipmentDetails == true ||
                battleLoadout?.current?.equipment == null, withNavigation = true)
        } catch (error: IOException) {
            errorMessage = failureMessage(error, context)
            null
        }
        // A cached persona lets both reads run together. Only publish after the character response confirms it.
        if (pageLoading) snapshotFlow { pageLoading && serial == loadSerial }.first { !it }
        val confirmed = (requestState as? RequestState.CharacterReady)?.page
        if (serial != loadSerial || nativeNeedsRefresh || confirmed?.personaId != persona || route != HvRoute.Character) return
        overview?.page?.let { battleLoadout?.confirmEquipment(it) }
        overview?.navigation?.let { menu ->
            // Leave the digest unset so the foreground read can resolve any missing scripts.
            pageSnapshots.put(PageSnapshot(HvRoute.Equipment, url, menu, RequestState.CharacterSectionReady(overview.page)))
        }
        loadout = OverviewLoadout(characterRevision, persona, overview?.page, errorMessage)
    }
    LaunchedEffect(client, world, overviewPersona, loadSerial, readOverview) {
        if (!readOverview || (!pageLoading && currentLoadout != null)) return@LaunchedEffect
        loadOverviewEquipment(requireNotNull(overviewPersona), loadSerial)
    }
    val scope = rememberCoroutineScope()
    LaunchedEffect(floatingBattleState.pendingReturnToBattle) {
        if (FloatingBattleController.consumePendingReturnToBattle() && battleSessionActive) {
            settingsPage = null
        }
    }
    val finalResult = (requestState as? RequestState.BattleReady)?.page?.isFinalResult == true
    LaunchedEffect(battleSessionActive, hasSession, controls, floatingBattleState.enabled, lifecycleState, finalResult) {
        val configured = controls.notifications || controls.overlay
        val attached = FloatingBattleController.state.value.enabled
        when {
            attached && (!configured || !hasSession || !battleSessionActive || controls.notifications && finalResult) ->
                FloatingBattleController.stop(context)
            configured && lifecycleState == Lifecycle.State.RESUMED -> {
                if (controls.notifications && !BattleNotifications.available(context)) preferences.battleNotificationsEnabled = false
                else if (controls.overlay && !Settings.canDrawOverlays(context)) FloatingBattleController.disable(context)
                else if (hasSession && battleSessionActive && !attached && !(controls.notifications && finalResult)) {
                    FloatingBattleController.start(context)
                }
            }
        }
    }
    /** 开启本场战斗日志，记录入场前的精力。
     * @param requestWorld HvWorld，本场战斗所在的世界。
     * @return Unit。Callers: executeNativeAction、enterEncounter、ObeliskApp 的竞技场入场回调。
     */
    fun beginBattle(requestWorld: HvWorld) {
        if (requestWorld == world) journal?.begin(navigation?.stamina?.value)
        entryIdentified = false
    }

    /** 结束遭遇战并重新加载进入前的页面。
     * @param origin EncounterOrigin 开战前的导航状态。
     * @return 等待来源页加载的状态。Callers: displayPage、leaveBattle。
     */
    fun returnFromEncounter(origin: EncounterOrigin): RequestState {
        journal?.leave()
        entryIdentified = false
        encounterOrigin = null
        battleSessionActive = false
        battleReturnRoute = null
        battleReturnUrl = null
        route = origin.route
        currentUrl = (mailVisit?.world ?: selectedWorld).urlAtSite(origin.url.toHttpUrl(), site).toString()
        settingsPage = origin.settings
        equipmentLinkState.value = origin.equipment
        pageSource = null
        forceRefresh = true
        retryNonce++
        return RequestState.Loading
    }

    /** 将当前请求的页面应用至当前世界，记录已确认的整页战斗日志。
     * @param parsed ParsedPage 已解析的页面与补充资源。
     * @param nextRoundFrom BattlePage? 进入下一轮前的战斗页面。
     * @return 应显示的 RequestState。Callers: acceptPage、loadPage、updateCharacter。
     */
    fun displayPage(parsed: ParsedPage, nextRoundFrom: BattlePage? = null): RequestState {
        val snapshot = parsed.snapshot
        val responseRoute = snapshot.route
        val received = snapshot.state
        snapshot.playerLevel?.let { observedLevel = it }
        if (received is RequestState.CharacterReady) battleLoadout?.confirmPersona(received.page.personaId)
        if (received is RequestState.CharacterSectionReady) battleLoadout?.confirmEquipment(received.page)
        val parsedPage = if (received is RequestState.BattleReady) {
            val scene = if (entryIdentified) entryScene?.let(BattleScene::valueOf)
                else if (encounterOrigin != null) BattleScene.Encounter
                else when (battleReturnRoute) {
                    HvRoute.Tower -> BattleScene.Tower
                    HvRoute.ItemWorld -> BattleScene.Item
                    HvRoute.GrindFest -> BattleScene.Battle1000
                    HvRoute.RingOfBlood -> BattleScene.Colosseum
                    HvRoute.Battle -> BattleScene.Arena
                    else -> received.page.scene
                }
            val battle = if (nextRoundFrom == null) received.page else received.page.afterRoundContinuation(nextRoundFrom)
            val encounter = battle.copy(playerLevel = battle.playerLevel ?: observedLevel,
                equipment = battleLoadout?.current?.equipment ?: battle.currentEquipment,
                scene = scene ?: battle.scene)
            if (!entryIdentified) {
                entryScene = encounter.scene?.name
                entryIdentified = true
            }
            encounter.logTurns = received.page.logTurns
            journal?.accept(encounter, full = true)
            RequestState.BattleReady(encounter)
        } else received
        val combat = parsedPage is RequestState.BattleReady || parsedPage is RequestState.RiddleReady
        val origin = encounterOrigin
        if (!combat && origin != null) return returnFromEncounter(origin)
        if (!combat && battleSessionActive) journal?.leave()
        // A refresh resumes the battle using a regular GET; the entry key is single-use.
        val url = if (origin != null) HvRoute.Battle.url(HvWorld.Persistent, site) else snapshot.url
        if (combat) {
            pageSnapshots.clear()
            battleSessionActive = true
        } else if (battleSessionActive) {
            entryIdentified = false
            battleSessionActive = false
            battleReturnUrl = null
            battleReturnRoute = null
        }
        route = responseRoute
        displayedRoute = responseRoute
        displayedUrl = url.toString()
        navigation = snapshot.navigation
        snapshot.navigation?.let { wallet = wallet.merge(it.wallet) }
        currentUrl = url.toString()
        nativeError = null
        pageSnapshots.put(snapshot)
        pageSource = parsed.source
        return parsedPage
    }
    /** 解析服务器响应，在请求仍属于当前会话时显示页面。
     * @param requestRoute 请求的游戏页面。
     * @param requestWorld 发起请求的世界。
     * @param html 响应正文。
     * @param url 跟随重定向后的地址。
     * @param requestSerial 本次页面请求序号。
     * @param nextRoundFrom 换轮前的战斗页面。
     * @param trainingObserved Boolean 续练执行器是否已处理本次训练通知。
     * @return 可供显示的 RequestState。Callers: ObeliskApp 页面加载、提交与战斗操作。
     */
    suspend fun acceptPage(requestRoute: HvRoute, requestWorld: HvWorld, html: String,
        url: HttpUrl = requestRoute.url(requestWorld, site),
        requestSerial: Int = loadSerial, nextRoundFrom: BattlePage? = null, trainingObserved: Boolean = false): RequestState {
        val section = url.queryParameterValues("s").singleOrNull()
        val subsection = url.queryParameterValues("ss").singleOrNull()
        val responseRoute = HvRoute.entries.firstOrNull {
            it.section == section && it.subsection == subsection && it.isAvailableIn(requestWorld)
        } ?: requestRoute
        val previous = pageSnapshots[url]
        val parsed = withContext(Dispatchers.Default) {
            parsePageResponse(responseRoute, requestWorld, site, html, url, previous, client)
        }
        if (requestSerial != loadSerial) throw CancellationException("Page superseded")
        val result = displayPage(parsed, nextRoundFrom)
        (result as? RequestState.BazaarSectionReady)?.page?.mail?.let {
            mailAlerts?.observe(requestWorld, it, url.queryParameter("mid"))
        }
        val sectionPage = (result as? RequestState.CharacterSectionReady)?.page
        if (!trainingObserved && requestWorld == HvWorld.Persistent && sectionPage?.route == HvRoute.Training) {
            TrainingNotifications.observe(context, sectionPage)
        }
        return result
    }
    LaunchedEffect(pageSource, client) {
        val source = pageSource ?: return@LaunchedEffect
        try {
            val details = client.fetchSupplementalScripts(source.scripts)
            if (details.scripts.isNotEmpty()) {
                val enriched = withContext(Dispatchers.Default) {
                    parseLoadedPage(source.snapshot.route, source.world, source.document, source.snapshot.navigation != null,
                        source.snapshot.url, details.scripts)
                }
                if (pageSource == source) {
                    // Dictionary enrichment is not another turn or a new encounter.
                    val before = (requestState as? RequestState.BattleReady)?.page
                    val ready = if (before != null && enriched is RequestState.BattleReady)
                        RequestState.BattleReady(before.copy(items = enriched.page.items, itemText = enriched.page.itemText)) else enriched
                    if (ready is RequestState.CharacterSectionReady) battleLoadout?.confirmEquipment(ready.page)
                    requestState = ready
                    pageSnapshots.put(source.snapshot.copy(state = ready, bodyDigest = source.bodyDigest.takeIf { details.failures.isEmpty() }))
                }
            }
            if (pageSource == source && details.failures.isNotEmpty()) {
                nativeError = resources.getString(R.string.app_details_failed, failureMessage(details.failures.first(), context))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (pageSource == source) nativeError = resources.getString(R.string.app_details_failed, failureMessage(error, context))
        }
    }
    // Dispatch navigation independently of the next frame, including when the preview is expensive to compose.
    val pageReads = remember(world, client) { MutableStateFlow(0) }
    /** Load the selected page, ignoring superseded responses. No parameters.
     * @return Unit. Callers: the session's pageReads collector in ObeliskApp.
     */
    suspend fun loadPage() {
        val requestWorld = world
        val requestRoute = route
        val requestedUrl = currentUrl.toHttpUrl()
        val requestSerial = loadSerial
        pageSource = null
        characterActionError = null
        nativeError = null
        pageLoading = true
        if (requestState is RequestState.Idle || requestState is RequestState.Failed) requestState = RequestState.Loading
        val started = SystemClock.elapsedRealtime()
        try {
            val forceNetwork = battleSessionActive || forceRefresh || requestRoute == HvRoute.Training || requestRoute == HvRoute.MoogleMail
            forceRefresh = false
            val arrival = enteredEncounter
            if (arrival != null) {
                enteredEncounter = null
                requestState = displayPage(arrival)
            } else {
                val response = client.fetchPage(requestWorld, requestedUrl, forceNetwork)
                requestState = acceptPage(requestRoute, requestWorld, response.html, response.url, requestSerial = requestSerial)
            }
            if (route != requestRoute && requestState !is RequestState.Loading) nativeBackStack = emptyList()
            nativeNeedsRefresh = false
            nativeSubmissionUnconfirmed = false
            staminaNeedsRefresh = false
            staminaMessage = null
            characterRevision++
            abilityCatalogRevision = characterRevision
            Log.d("HvLoading", "displayed ${route.name} in ${SystemClock.elapsedRealtime() - started}ms")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (requestSerial != loadSerial) throw CancellationException("Page superseded")
            if (requestState is RequestState.Loading) requestState = RequestState.Failed(failureMessage(error, context))
            else {
                nativeNeedsRefresh = true
                nativeError = failureMessage(error, context)
            }
        } finally {
            if (requestSerial == loadSerial) {
                pageLoading = false
            }
        }
    }

    LaunchedEffect(world, client, retryNonce, hasSession) {
        if (hasSession) pageReads.collectLatest { loadPage() }
    }

    /** Select a destination and start its read while composing the cached preview.
     * @param destination HvRoute selected tab. @param url HttpUrl for this read.
     * @param forwardFrom String? previous detail URL for forward navigation.
     * @return Unit. Callers: returnToPage, executeNativeAction and ObeliskApp navigation callbacks.
     */
    fun navigatePage(destination: HvRoute, url: HttpUrl, forwardFrom: String? = null) {
        // A rapid repeated tap can arrive while the same request is already in
        // flight. Reusing that request avoids canceling it and immediately
        // issuing an identical network call.
        if (pageLoading && currentUrl == url.toString()) return
        forceRefresh = false
        loadSerial++
        pageSource = null
        if (forwardFrom != null) {
            // Only pages the user has actually seen belong in history. Superseded reads may still be pending.
            val path = if (nativeBackStack.lastOrNull() == forwardFrom) nativeBackStack else nativeBackStack + forwardFrom
            val ancestor = path.indexOfLast { it == url.toString() }
            nativeBackStack = if (ancestor >= 0) path.take(ancestor) else path.takeLast(32)
        }
        pageLoading = true
        nativeError = null
        characterActionError = null
        route = destination
        currentUrl = url.toString()
        val preview = pageSnapshots[url]
        if (preview != null) {
            displayedRoute = preview.route
            displayedUrl = preview.url.toString()
            navigation = preview.navigation
            requestState = preview.state
            Log.d("HvLoading", "preview ${preview.route.name} ready without network wait")
        } else if (displayedRoute != destination || requestState is RequestState.Idle || requestState is RequestState.Failed) {
            displayedRoute = destination
            displayedUrl = currentUrl
            requestState = RequestState.Loading
        }
        pageReads.value++
    }

    /** 跨世界由新世界的页面读取器加载，避免用旧会话请求目标地址。
     * @param destination 目标页面。@param url 完整地址。@param targetWorld 目标世界。
     * @return Unit。Callers: openMail、closeMail。
     */
    fun showDestination(destination: HvRoute, url: HttpUrl, targetWorld: HvWorld) {
        if (targetWorld == world) return navigatePage(destination, url)
        loadSerial++
        pageSource = null
        pageLoading = true
        nativeError = null
        route = destination
        currentUrl = url.toString()
        requestState = RequestState.Loading
    }

    /** 从三点菜单或已验证的通知打开邮局，重复打开时保留最初来源。
     * @param targetWorld 邮件所在世界。@param mid 单封邮件编号，空值打开收件箱。
     * @return Unit。Callers: GameShell 的 onMail、openNotice。
     */
    fun openMail(targetWorld: HvWorld, mid: String? = null) {
        val inbox = HvRoute.MoogleMail.url(targetWorld, site).newBuilder().setQueryParameter("filter", "inbox").build()
        mailVisit = mailVisit?.copy(world = targetWorld)
            ?: MailVisit(targetWorld, route, currentUrl, nativeBackStack, settingsPage)
        settingsPage = null
        nativeBackStack = if (mid == null) emptyList() else listOf(inbox.toString())
        val url = mid?.let { inbox.newBuilder().setQueryParameter("mid", it).build() } ?: inbox
        showDestination(HvRoute.MoogleMail, url, targetWorld)
    }

    /** 退出邮局并恢复来源页。无参数。@return Unit。Callers: GameShell 的 onCloseMail。 */
    fun closeMail() {
        val origin = mailVisit ?: return
        mailVisit = null
        settingsPage = origin.settings
        nativeBackStack = origin.history
        showDestination(origin.route, origin.url.toHttpUrl(), selectedWorld)
    }

    fun pageInteraction(): PageInteraction {
        val ready = route == displayedRoute && !nativeBusy && !nativeSubmissionUnconfirmed &&
            !staminaBusy && !characterActionBusy && !challengeBusy
        return PageInteraction(canNavigate = ready && !battleSessionActive, canSubmit = ready && !pageLoading && !nativeNeedsRefresh)
    }

    fun returnToPage(action: NativeAction) {
        if (!action.isPageNavigation || !pageInteraction().canNavigate) return
        val target = world.urlAtSite(action.url, site)
        // The market's root and its explicit browseitems URL show the same list.
        val implicitList = if (route == HvRoute.Market && target.queryParameter("screen") == "browseitems")
            target.newBuilder().removeAllQueryParameters("screen").build().toString() else null
        val ancestor = nativeBackStack.indexOfLast { it == target.toString() || it == implicitList }
        val previous = nativeBackStack.getOrNull(ancestor)?.toHttpUrl() ?: target
        nativeBackStack = nativeBackStack.take(ancestor.coerceAtLeast(0))
        navigatePage(route, previous)
    }

    fun executeNativeAction(action: NativeAction, startsBattle: Boolean = false) {
        if (!pageInteraction().allows(action)) return
        if (action.method == "GET") {
            // 文件夹是邮局的同级视图，只有信件与写信页需要记录上一级。
            val folder = route == HvRoute.MoogleMail && (requestState as? RequestState.BazaarSectionReady)
                ?.page?.mail?.folders?.any { it.action.url == action.url } == true
            if (folder) nativeBackStack = emptyList()
            navigatePage(route, world.urlAtSite(action.url, site), displayedUrl.takeUnless { folder })
            return
        }
        loadSerial++
        pageSource = null
        pageSnapshots.clear()
        val requestWorld = world
        val requestRoute = route
        val advanceId = if (requestRoute == HvRoute.Abilities) action.fields.firstOrNull { it.first == "unlock_ability" }?.second else null
        advancingAbilityId = advanceId
        nativeBusy = true
        nativeError = null
        scope.launch {
            try {
                if (startsBattle) beginBattle(requestWorld)
                val response = client.executeNativeAction(requestWorld, action)
                requestState = acceptPage(requestRoute, requestWorld, response.html, response.url)
                if (route != requestRoute && requestState !is RequestState.Loading) nativeBackStack = emptyList()
                characterRevision++
                val returned = (requestState as? RequestState.CharacterSectionReady)?.page
                if (requestRoute != HvRoute.Abilities || returned?.route != HvRoute.Abilities ||
                    !returned.hasAbilityActionResult(action)) {
                    abilityCatalogRevision = characterRevision
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                nativeNeedsRefresh = action.method == "GET"
                nativeSubmissionUnconfirmed = action.method == "POST"
                nativeError = if (nativeSubmissionUnconfirmed) resources.getString(R.string.app_submission_unconfirmed, failureMessage(error, context))
                    else failureMessage(error, context)
            } finally {
                advancingAbilityId = null
                nativeBusy = false
            }
        }
    }

    var mailSentRevision by rememberSaveable(activeAccountId) { mutableStateOf(0) }
    val recipients = remember(activeAccountId) { activeAccountId?.let { MailRecipients(context, it) } }

    /** 处理已确认的邮件，沿用页面提交互斥、快照失效和未确认请求保护。
     * @param order MailOrder 已确认收件人、附件和收款计划。@return Unit。Callers: MailDesk.send。
     */
    fun sendMail(order: MailOrder) {
        if (route != HvRoute.MoogleMail || !pageInteraction().canSubmit) return
        val initial = (requestState as? RequestState.BazaarSectionReady)?.page ?: return
        val history = requireNotNull(recipients)
        val account = requireNotNull(activeAccountId)
        val requestWorld = world
        val serial = ++loadSerial
        pageSource = null
        pageSnapshots.clear()
        nativeBusy = true
        nativeError = null
        scope.launch {
            var stage = MailStage.Checking
            try {
                val response = withContext(Dispatchers.Default) {
                    deliverMail(requestWorld, initial, order, read = { target ->
                        val url = if (target == requestWorld && stage == MailStage.Checking) requireNotNull(initial.mail?.draftUrl)
                            else HvRoute.MoogleMail.url(target, site).newBuilder().setQueryParameter("filter", "new").build()
                        client.fetchPage(target, url, forceNetwork = true)
                    }, post = { target, action ->
                        check(cookieJar.memberId() == account && action.method == "POST")
                        client.executeNativeAction(target, action)
                    }, progress = { stage = it })
                }
                if (stage == MailStage.Sent) {
                    mailSentRevision++
                    history.record(order.recipient)
                }
                requestState = acceptPage(HvRoute.MoogleMail, requestWorld, response.html, response.url, serial)
                characterRevision++
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                nativeSubmissionUnconfirmed = stage != MailStage.Checking
                val explanation = when {
                    stage == MailStage.Sent -> resources.getString(R.string.mail_sent_refresh)
                    stage == MailStage.Billed -> resources.getString(R.string.mail_partial)
                    stage == MailStage.Billing -> resources.getString(R.string.mail_uncertain)
                    stage == MailStage.Sending && error is MailSendUnconfirmed -> resources.getString(R.string.mail_unconfirmed)
                    error is MailFundsInsufficient -> resources.getString(R.string.mail_funds)
                    error is MailDraftOccupied -> resources.getString(R.string.mail_occupied)
                    error is MailDraftChanged -> resources.getString(R.string.mail_changed)
                    nativeSubmissionUnconfirmed -> resources.getString(R.string.app_submission_unconfirmed, failureMessage(error, context))
                    else -> failureMessage(error, context)
                }
                nativeError = (listOf(explanation) + (error as? MailSendUnconfirmed)?.notices.orEmpty()).joinToString("\n")
            } finally {
                nativeBusy = false
            }
        }
    }

    fun offerAtShrine(order: ShrineOrder) {
        if (route != HvRoute.Shrine || !pageInteraction().canSubmit || order.count < 1) return
        val initial = (requestState as? RequestState.BazaarSectionReady)?.page ?: return
        val requestWorld = world
        val serial = ++loadSerial
        pageSource = null
        pageSnapshots.clear()
        nativeBusy = true
        nativeError = null
        stopOffering = false
        var completed = 0L
        fun progress() = resources.getString(R.string.shrine_progress, completed, order.count)
        shrineProgress = progress()
        scope.launch {
            try {
                runShrineBatch(initial, order,
                    shouldStop = { stopOffering || serial != loadSerial || route != HvRoute.Shrine },
                    onCompleted = { completed = it; shrineProgress = progress() }) { action ->
                    val response = client.executeNativeAction(requestWorld, action)
                    val received = acceptPage(HvRoute.Shrine, requestWorld, response.html, response.url, serial)
                    requestState = received
                    characterRevision++
                    (received as? RequestState.BazaarSectionReady)?.page
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                nativeSubmissionUnconfirmed = true
                nativeError = resources.getString(R.string.app_submission_unconfirmed, failureMessage(error, context))
            } finally {
                if (completed < order.count) shrineProgress = resources.getString(R.string.shrine_stopped, completed, order.count)
                nativeBusy = false
            }
        }
    }

    /** 在前台读取永久区新闻事件并保存至发起请求的账号。
     * @param automatic Boolean 是否由前台提醒触发。@return Unit。Callers: EncounterControls、ObeliskApp 的提醒计时。
     */
    fun checkEncounter(automatic: Boolean) {
        val store = encounters ?: return
        scope.launch {
            if (battleSessionActive || !store.beginCheck(automatic)) return@launch
            EncounterAlerts.check(context, store, cookieJar, networkClient) {
                cookieJar.memberId() == store.member && (!automatic || store.alerts)
            }
        }
    }

    /** 检查当前游戏请求是否允许跳转到另一场战斗。
     * 无参数。@return Boolean。Callers: enterEncounter、ObeliskApp 的遭遇控件。
     */
    fun canEnterEncounter() = !battleSessionActive && !pageLoading && !nativeBusy &&
        !characterActionBusy && !challengeBusy && !staminaBusy && !nativeSubmissionUnconfirmed

    /** 手动入场，在永久区会话中显示已确认的战斗或答题页面。
     * @param fromNotification Boolean indicating entry outside the dialog. @return Unit。Callers: EncounterControls。
     */
    fun enterEncounter(fromNotification: Boolean = false) {
        val store = encounters ?: return
        val encounterKey = store.history.pending ?: return
        if (!canEnterEncounter() || store.checking || store.entering) return
        val serial = ++loadSerial
        store.entering = true
        nativeBusy = true
        store.error = null
        pageSource = null
        scope.launch {
            try {
                if (world == HvWorld.Isekai) {
                    val lobby = client.fetchPage(HvWorld.Persistent, HvRoute.Battle.url(HvWorld.Persistent, site), forceNetwork = true)
                    val occupied = withContext(Dispatchers.Default) {
                        val document = Jsoup.parse(lobby.html)
                        when {
                            BattlePageParser.isBattlePage(document) || RiddlePageParser.isRiddlePage(document) -> true
                            document.selectFirst("#navbar, #arena_list") != null -> false
                            else -> throw PageParseException()
                        }
                    }
                    if (serial != loadSerial) return@launch
                    if (occupied) {
                        store.error = resources.getString(R.string.encounter_world_busy)
                        return@launch
                    }
                }
                beginBattle(HvWorld.Persistent)
                val response = client.enterEncounter(encounterKey)
                val arrival = withContext(Dispatchers.Default) {
                    val document = Jsoup.parse(response.html, response.url.toString())
                    if (BattlePageParser.isBattlePage(document) || RiddlePageParser.isRiddlePage(document))
                        parsePageResponse(HvRoute.Battle, HvWorld.Persistent, site, response.html, response.url, null, client, document)
                    else if (document.selectFirst("#navbar, #messagebox_inner") != null) null
                    else throw PageParseException()
                }
                if (serial != loadSerial) return@launch
                EncounterAlerts.clear(context, store)
                store.save(store.history.copy(pending = null))
                if (arrival == null) {
                    store.error = resources.getString(R.string.encounter_unavailable)
                    return@launch
                }
                enteredEncounter = arrival
                encounterOrigin = EncounterOrigin(route, currentUrl, settingsPage, equipmentLinkState.value)
                settingsPage = null
                equipmentLinkState.value = null
                route = HvRoute.Battle
                currentUrl = route.url(HvWorld.Persistent, site).toString()
                battleSessionActive = true
                pageLoading = true
                retryNonce++
            } catch (error: IOException) {
                store.error = failureMessage(error, context)
            } finally {
                if (fromNotification) store.error?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show() }
                store.entering = false
                nativeBusy = false
            }
        }
    }

    /** Submits a single character operation, verifying both responses for a set change.
     * @param action CharacterAction selected on the overview.
     * @return Unit. Callers: ObeliskApp character callbacks passed to GameShell.
     */
    fun updateCharacter(action: CharacterAction) {
        if (!pageInteraction().canSubmit || characterActionError != null) return
        val before = (requestState as? RequestState.CharacterReady)?.page ?: return
        val setAction = if (action is CharacterAction.Equip) {
            loadout?.takeIf { it.revision == characterRevision && it.personaId == before.personaId }
                ?.equipment?.navigation?.singleOrNull { !it.selected && it.equipmentSet == action.set }
                ?.action?.takeIf { it.method == "POST" } ?: return
        } else null
        val serial = ++loadSerial
        pageSource = null
        pageSnapshots.clear()
        val requestWorld = world
        if (action is CharacterAction.Switch || action is CharacterAction.Equip || action is CharacterAction.Create) {
            loadout = null
        }
        characterActionBusy = true
        characterActionError = null
        scope.launch {
            try {
                var confirmed: CharacterSectionsPage? = null
                val html = when (action) {
                    is CharacterAction.Equip -> {
                        val response = client.executeNativeAction(requestWorld, requireNotNull(setAction))
                        val result = withContext(Dispatchers.Default) {
                            parsePageResponse(HvRoute.Equipment, requestWorld, site, response.html, response.url, null, client)
                        }
                        if (serial != loadSerial) throw CancellationException("Page superseded")
                        val state = result.snapshot.state
                        if (state is RequestState.BattleReady || state is RequestState.RiddleReady) {
                            requestState = displayPage(result)
                            return@launch
                        }
                        val page = (state as? RequestState.CharacterSectionReady)?.page ?: throw PageParseException()
                        val source = result.source
                        confirmed = if (source == null || page.activeEquipmentSet != action.set) page else {
                            val details = client.fetchSupplementalScripts(source.scripts.filter { it.url.pathSegments.last().startsWith("equip-") })
                            withContext(Dispatchers.Default) {
                                CharacterSectionsParser.parse(source.document, HvRoute.Equipment, requestWorld, response.url, details.scripts)
                            }
                        }
                        client.fetchPage(requestWorld, HvRoute.Character.url(requestWorld, site), forceNetwork = true).html
                    }
                    is CharacterAction.Switch -> client.submitPersonaForm(requestWorld, action.personaId)
                    is CharacterAction.Rename -> client.submitPersonaForm(requestWorld, before.personaId, rename = action.name)
                    is CharacterAction.Create -> client.submitPersonaForm(requestWorld, before.personaId, create = action.kind)
                    is CharacterAction.Allocate -> client.submitAttributeAllocation(requestWorld, action.deltas)
                }
                val loaded = acceptPage(HvRoute.Character, requestWorld, html, requestSerial = serial)
                if (loaded is RequestState.CharacterReady) {
                    characterActionError = action.verify(before, loaded.page, confirmed?.activeEquipmentSet)
                    characterRevision++
                    if (confirmed != null && characterActionError == null) {
                        battleLoadout?.confirmEquipment(confirmed)
                        loadout = OverviewLoadout(characterRevision, loaded.page.personaId, confirmed)
                    }
                }
                requestState = loaded
                if (loaded is RequestState.CharacterReady && characterActionError == null &&
                    loaded.page.personaId != before.personaId && loaded.page.personaId.isNotBlank()) {
                    loadOverviewEquipment(loaded.page.personaId, serial)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                characterActionError = resources.getString(R.string.app_submission_unconfirmed, failureMessage(error, context))
            } finally {
                characterActionBusy = false
            }
        }
    }

    fun restoreStamina() {
        val before = navigation?.stamina ?: return
        val recovery = before.recovery ?: return
        if (pageLoading || staminaBusy || staminaNeedsRefresh || characterActionBusy ||
            requestState is RequestState.Loading || requestState is RequestState.BattleBusy) return
        val requestWorld = world
        val requestRoute = route
        loadSerial++
        pageSource = null
        pageSnapshots.clear()
        staminaBusy = true
        staminaMessage = null
        scope.launch {
            try {
                val response = client.restoreStamina(requestWorld, requestRoute, recovery, currentUrl.toHttpUrl())
                requestState = acceptPage(requestRoute, requestWorld, response.html, response.url)
                characterRevision++
                val after = navigation?.stamina
                staminaMessage = navigation?.messages?.takeIf { it.isNotEmpty() }?.joinToString("\n")
                    ?: if (after != null && after.value != before.value) after.value
                    else resources.getString(R.string.app_stamina_unconfirmed)
                staminaNeedsRefresh = after == null || after.value == before.value
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                staminaNeedsRefresh = true
                staminaMessage = resources.getString(R.string.app_restorative_unconfirmed, failureMessage(error, context))
            } finally {
                staminaBusy = false
            }
        }
    }

    fun resetSessionPage() {
        mailVisit?.let { route = it.route }
        mailVisit = null
        encounterOrigin = null
        enteredEncounter = null
        battleSessionActive = false
        battleReturnUrl = null
        battleReturnRoute = null
        loadSerial++
        pageSource = null
        pageSnapshots.clear()
        pageLoading = false
        requestState = RequestState.Idle
        navigation = null
        currentUrl = route.url(selectedWorld, site).toString()
        nativeBackStack = emptyList()
        characterActionError = null
        nativeError = null
        nativeNeedsRefresh = false
        nativeSubmissionUnconfirmed = false
        staminaNeedsRefresh = false
        staminaMessage = null
        characterRevision++
        retryNonce++
        activeAccountId = cookieJar.memberId()
    }

    fun retryPage() {
        if (pageLoading || nativeBusy || challengeBusy || staminaBusy || characterActionBusy || requestState is RequestState.BattleBusy) return
        loadSerial++
        pageSource = null
        forceRefresh = true
        pageLoading = true
        pageReads.value++
    }

    fun continueBattle(continuation: BattleContinuation) {
        val page = (requestState as? RequestState.BattleReady)?.page ?: return
        if (pageLoading || nativeNeedsRefresh || nativeSubmissionUnconfirmed || !page.isComplete || page.continuation != continuation) return
        if (continuation.isNextRound) {
            val serial = ++loadSerial
            val requestWorld = world
            val requestRoute = route
            val url = currentUrl.toHttpUrl()
            pageSource = null
            nativeError = null
            pageLoading = true
            requestState = RequestState.BattleBusy(page)
            scope.launch {
                try {
                    val response = client.fetchPage(requestWorld, url, forceNetwork = true)
                    val next = acceptPage(requestRoute, requestWorld, response.html, response.url, requestSerial = serial, nextRoundFrom = page)
                    requestState = next
                    if (next is RequestState.BattleReady && next.page.isComplete && next.page.continuation?.isNextRound == true) {
                        nativeError = resources.getString(R.string.battle_still_between_rounds)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (serial == loadSerial) {
                        requestState = RequestState.BattleReady(page)
                        nativeError = failureMessage(error, context)
                    }
                } finally {
                    if (serial == loadSerial) pageLoading = false
                }
            }
            return
        }
        continuation.action?.let { action ->
            currentUrl = world.urlAtSite(action.url, site).toString()
            route = requireNotNull(continuation.destination)
            if (encounterOrigin == null) nativeBackStack = emptyList()
        }
        requestState = RequestState.Loading
        retryPage()
    }

    fun leaveBattle() {
        val page = (requestState as? RequestState.BattleReady)?.page ?: return
        if (pageLoading || nativeNeedsRefresh || nativeSubmissionUnconfirmed || !page.isComplete || page.continuation != null) return
        encounterOrigin?.let { origin ->
            requestState = returnFromEncounter(origin)
            return
        }
        val returnRoute = battleReturnRoute
        if (returnRoute != null) route = returnRoute
        currentUrl = battleReturnUrl ?: currentUrl
        nativeBackStack = emptyList()
        requestState = RequestState.Loading
        retryPage()
    }

    /** Locks the turn and records timing and statistics only for the current confirmed response.
     * @param page BattlePage being acted on. @param action BattleAction chosen manually or by a rule.
     * @param runKey Any? identifying the active automatic run, or null for manual input.
     * @return Unit. Callers: BattleSessionScreen via ObeliskApp.
     */
    fun submitBattleAction(page: BattlePage, action: BattleAction, runKey: Any?) {
        if (pageLoading || nativeNeedsRefresh || nativeSubmissionUnconfirmed ||
            (requestState as? RequestState.BattleReady)?.page?.turnKey !== page.turnKey || page.isComplete) return
        val serial = ++loadSerial
        pageSource = null
        val requestWorld = world
        val requestRoute = route
        val requestUrl = currentUrl.toHttpUrl()
        requestState = RequestState.BattleBusy(page)
        // Hand the locked turn to the worker in the input callback, before the HUD redraw.
        scope.launch(Dispatchers.Main.immediate) {
            try {
                val started = SystemClock.elapsedRealtime()
                // Use the client's dispatcher for submission and parsing. Return to the main
                // thread only once the confirmed field is ready to publish.
                val (updated, hasCombatPane) = withContext(Dispatchers.IO) {
                    val response = client.submitBattleAction(requestWorld, requestUrl, page.token, action)
                    val received = SystemClock.elapsedRealtime()
                    val refresh = response.has("error") || response.has("reload") || response.has("login")
                    val next = if (refresh) null else BattlePageParser.parseActionResponse(page, response, requestWorld, requestUrl, action)
                    if (next != null && action.mode == "magic" && page.round.monsterIdsByTarget.containsKey(action.target)) {
                        val target = page.monsterTargets().firstOrNull { it.slot == action.target }
                        val logs = response.optJSONArray("textlog")
                        if (target != null) for (i in 0 until (logs?.length() ?: 0)) {
                            val row = BattleMonsterDatabase.scan(logs?.optJSONObject(i)?.optString("t").orEmpty(), target) ?: continue
                            try { BattleMonsterDatabase.shared(context).saveScan(requestWorld.name, row) }
                            catch (_: android.database.SQLException) { /* A cache error cannot invalidate a battle reply. */ }
                        }
                    }
                    Log.d("HvLoading", "battle reply=${received - started}ms apply=${SystemClock.elapsedRealtime() - received}ms refresh=${next == null}")
                    next to BattlePageParser.hasCombatPane(response)
                }
                if (serial != loadSerial) return@launch
                if (updated == null) {
                    val refreshed = client.fetchPage(requestWorld, requestUrl, forceNetwork = true)
                    requestState = acceptPage(requestRoute, requestWorld, refreshed.html, refreshed.url, requestSerial = serial)
                } else {
                    nativeError = if (!updated.isComplete && !hasCombatPane) resources.getString(R.string.block_refresh_run) else null
                    updated.recordConfirmedTurn(page, started, runKey)
                    journal?.accept(updated, full = false)
                    requestState = RequestState.BattleReady(updated)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                // Keep the last battle visible when the action result is uncertain. The
                // user can refresh from the inline error without losing the encounter.
                if (serial != loadSerial) return@launch
                requestState = RequestState.BattleReady(page)
                nativeSubmissionUnconfirmed = true
                nativeError = resources.getString(R.string.app_submission_unconfirmed, failureMessage(error, context))
            }
        }
    }

    fun authenticate(action: suspend () -> Unit) {
        if (loginBusy) return
        loginBusy = true
        loginError = null
        scope.launch {
            try {
                action()
                resetSessionPage()
                showWebLogin = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                loginError = if (error is LoginException) error.message else failureMessage(error, context)
            } finally {
                loginBusy = false
            }
        }
    }
    /** Opens the settings home for the current account. No parameters.
     * @return Unit. Callers: GameShell and BattleSessionScreen.
     */
    fun openSettings() {
        settingsError = null
        activeAccountId = cookieJar.memberId()
        settingsPage = SettingsPage.Home
    }
    /** Restores the current game section or battle without issuing another page request. No parameters.
     * @return Unit. Callers: GameShell and AppSettingsScreen.
     */
    fun closeSettings() {
        settingsPage = null
    }

    val colorScheme = palettes[theme.style]

    LaunchedEffect(encounters, lifecycleState) {
        if (encounters?.alerts == true && lifecycleState == Lifecycle.State.RESUMED) {
            EncounterAlerts.configure(context, encounters, EncounterAlerts.allowed(context))
        }
    }
    val tap = encounterTap.value
    val ready = !pageLoading && requestState !is RequestState.Idle && requestState !is RequestState.Loading
    val requested = tap != null && encounters?.ticket == tap && encounters.alerts && encounters.history.pending != null
    val mailAvailable = navigation?.routes?.contains(HvRoute.MoogleMail) == true
    val mailEnabled = mailAlerts?.enabled == true && lifecycleState == Lifecycle.State.RESUMED && channelAllowed(context, MailAlerts.CHANNEL)
    // 邮局自己的页面响应会同步未读数，避免轮询与用户的文件夹读取并发。
    val canCheckMail = ready && mailAvailable && route != HvRoute.MoogleMail &&
        !battleSessionActive && !floatingBattleState.battleActive &&
        !requested && !nativeBusy && requestState !is RequestState.Failed && lifecycleState == Lifecycle.State.RESUMED
    if (mailAlerts != null && canCheckMail && (mailAlerts.badge || mailEnabled)) {
        LaunchedEffect(client, world, mailAlerts) {
            delay(2500L)
            while (true) {
                mailAlerts.check(world, client, site)
                delay(5 * 60_000L)
            }
        }
    }
    val mailTicket = mailTap.value
    val target = mailTicket?.let { mailAlerts?.target(it) }
    val mailBlocked = battleSessionActive || showProxy || showHistory || galleryDestination != null ||
        equipmentLinkState.value != null || settingsPage == SettingsPage.Programs || requestState is RequestState.Failed
    LaunchedEffect(mailTicket, mailBlocked, target, consentAccepted) {
        if (!consentAccepted) return@LaunchedEffect
        if (mailTicket != null && (mailBlocked || target == null)) {
            mailTap.value = null
            if (target != null) android.widget.Toast.makeText(context, R.string.notice_blocked, android.widget.Toast.LENGTH_LONG).show()
        }
    }
    val planner = remember(activeAccountId) { activeAccountId?.let { TrainingBackground.store(context, it) } }

    /** 让系统任务与前台计时器共用当前会话，且只更新仍在显示的训练页。
     * @param trainer TrainingPlanner 当前账号的唯一执行器。@return Unit。Callers: ObeliskApp、TrainingJob.onStartJob。
     */
    suspend fun checkTraining(trainer: TrainingPlanner) {
        if (!trainer.plan.running || trainer.checking || !ready || requested || requestState is RequestState.Failed ||
            !pageInteraction().canSubmit || battleSessionActive || world != HvWorld.Persistent ||
            trainer.account != cookieJar.memberId() || SystemClock.elapsedRealtime() < trainer.due) return
        val serial = loadSerial
        val trainingSite = site
        nativeBusy = true
        try {
            val response = trainer.checkLevel(client, trainingSite) {
                site == trainingSite && world == HvWorld.Persistent &&
                    serial == loadSerial && !battleSessionActive && !FloatingBattleController.state.value.battleActive &&
                    trainer === TrainingBackground.current && trainer.account == activeAccountId &&
                    trainer.account == cookieJar.memberId() && lifecycle.currentState != Lifecycle.State.DESTROYED
            } ?: return
            if (serial == loadSerial && trainer.account == activeAccountId) {
                pageSnapshots.invalidate(HvRoute.Training)
                if (route == HvRoute.Training) {
                    requestState = acceptPage(HvRoute.Training, HvWorld.Persistent, response.html, response.url, serial, trainingObserved = true)
                    characterRevision++
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (trainer.plan.stop == TrainingStop.Unconfirmed && route == HvRoute.Training) nativeSubmissionUnconfirmed = true
            val reason = trainer.plan.stop?.let { resources.getString(it.message) }
            val message = listOfNotNull(reason, failureMessage(error, context)).joinToString("\n")
            if (route == HvRoute.Training) nativeError = message
            else if (lifecycle.currentState == Lifecycle.State.RESUMED) Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        } finally {
            nativeBusy = false
        }
    }

    if (planner != null) {
        val latestCheck by rememberUpdatedState<suspend () -> Unit> { checkTraining(planner) }
        DisposableEffect(planner) {
            val attached: suspend () -> Unit = { latestCheck() }
            planner.attachedCheck = attached
            planner.schedule()
            onDispose { if (planner.attachedCheck === attached) planner.attachedCheck = null }
        }
        if (planner.plan.running && !planner.checking && world == HvWorld.Persistent && ready &&
            lifecycleState == Lifecycle.State.RESUMED && !battleSessionActive && !floatingBattleState.battleActive &&
            requestState !is RequestState.Failed && !requested && !showProxy && settingsPage == null &&
            galleryDestination == null && pageInteraction().canSubmit) {
            val due = planner.due
            LaunchedEffect(planner, due, client) {
                delay((due - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                if (lifecycle.currentState == Lifecycle.State.RESUMED) scope.launch { latestCheck() }
            }
        }
    }
    // JobScheduler can defer periodic work. While visible, also check when this account becomes eligible.
    if (encounters != null && encounters.alerts && lifecycleState == Lifecycle.State.RESUMED && ready &&
        requestState !is RequestState.Failed && !battleSessionActive && !requested && !encounters.checking && !encounters.entering) {
        val due = encounters.nextAutomaticCheckAt
        LaunchedEffect(encounters, due, networkClient) {
            var now = System.currentTimeMillis()
            while (now < due) {
                delay(due - now)
                now = System.currentTimeMillis()
            }
            if (EncounterAlerts.allowed(context)) checkEncounter(automatic = true)
        }
    }
    val blocked = battleSessionActive || showProxy || equipmentLinkState.value != null || galleryDestination != null ||
        settingsPage == SettingsPage.Programs || requestState is RequestState.Failed
    LaunchedEffect(tap, requested, blocked, hasSession, consentAccepted) {
        if (!consentAccepted) return@LaunchedEffect
        if (tap != null && (!requested || blocked || !hasSession)) {
            encounterTap.value = null
            if (requested) {
                EncounterAlerts.clear(context, encounters)
                android.widget.Toast.makeText(context, R.string.encounter_alert_blocked, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }
    val encounterControls = if (encounters != null && !battleSessionActive && enteredEncounter == null)
        EncounterControls(encounters, world, canEnterEncounter(), { checkEncounter(automatic = false) }, { enterEncounter() },
            requested && !blocked && ready && lifecycleState == Lifecycle.State.RESUMED) { draft ->
            encounterTap.value = null
            if (tap != null && encounters.ticket == tap) {
                EncounterAlerts.clear(context, encounters)
                if (draft || !canEnterEncounter() || encounters.entering || encounters.checking) {
                    android.widget.Toast.makeText(context, R.string.encounter_alert_blocked, android.widget.Toast.LENGTH_LONG).show()
                } else enterEncounter(fromNotification = true)
            }
        } else null
    androidx.compose.runtime.SideEffect { FloatingBattleController.colors.value = colorScheme }
    val battleIcons = remember(client, world, site) {
        val origin = world.baseUrl(site)
        BattleIcons { path -> client.fetchImage(world, origin, origin.newBuilder().encodedPath(path).build()) }
    }
    val activity = LocalActivity.current as ComponentActivity
    val updates = remember(activity) { ViewModelProvider(activity)[AppUpdates::class.java] }
    LaunchedEffect(consentAccepted, lifecycleState, updates.automatic, battleSessionActive, networkClient, updates.reopen) {
        if (!consentAccepted) return@LaunchedEffect
        if (lifecycleState == Lifecycle.State.RESUMED && !battleSessionActive) {
            if (updates.reopen && updates.available != null) updates.prompt = true
            else updates.check(networkClient, manual = updates.reopen)
            updates.reopen = false
        }
    }
    val appContent: @Composable () -> Unit = {
        if (consentAccepted && (!battleSessionActive || settingsPage == SettingsPage.About)) UpdatePrompt(updates, networkClient)
        // 两个入口只共享保存逻辑，返回位置由各自的页面管理。
        val saveProxy: (AppProxySettings) -> Unit = { next ->
            if (next != proxy) {
                if (next.enabled || proxy.enabled) forceRefresh = true
                proxyStore.save(next)
                proxy = next
                loginError = null
            }
        }
        val activeSettings = settingsPage
        val settingsList = key(activeAccountId, battleSessionActive) { rememberLazyListState() }
        val settingsContent: @Composable (SettingsPage) -> Unit = { page ->
            val memberId = requireNotNull(activeAccountId)
            AppSettingsScreen(
                updates = updates, checkUpdates = { scope.launch { updates.check(networkClient, manual = true) } },
                page = page,
                onPageChanged = { settingsPage = it },
                settingsList = settingsList,
                showBack = battleSessionActive,
                configLibrary = configLibrary,
                backup = remember(memberId, site, world, journal, configLibrary, monsterGifts) {
                    val scope = BackupScope(memberId, site)
                    val current = WorldStores(requireNotNull(journal), requireNotNull(configLibrary))
                    BackupStore(scope, requireNotNull(monsterGifts)) { target ->
                        if (target == world) current else WorldStores(
                            BattleJournal(context.getSharedPreferences(scope.journalKey(target), Context.MODE_PRIVATE)),
                            current.library.shared[memberId, target],
                        )
                    }
                },
                loadSlots = { persona ->
                    if (persona) client.fetchBattlePersonas(world)?.personaOptions.orEmpty().mapNotNull { option ->
                        option.id.toIntOrNull()?.let { it to option.name }
                    }.toMap()
                    else client.fetchBattleEquipmentPage(world, withBonuses = false)?.page?.navigation.orEmpty()
                        .mapNotNull { it.equipmentSet }.associateWith { "" }
                },
                siteIsAlt = site == HvSite.Alt,
                measureSite = { networkClient.siteLatency(site) },
                proxy = proxy,
                onSaveProxy = saveProxy,
                onSiteChanged = { useAlt ->
                    site = if (useAlt) HvSite.Alt else HvSite.Main
                    preferences.site = site
                    loadSerial++
                    pageSource = null
                    pageSnapshots.clear()
                    requestState = RequestState.Idle
                    navigation = null
                },
                language = language,
                onLanguageChanged = changeLanguage,
                appearance = theme,
                onThemeChanged = { theme = it; preferences.appearance = it },
                saveBattleLog = saveBattleLog,
                onSaveBattleLogChanged = { saveBattleLog = it; preferences.saveBattleLog = it },
                autoNextRound = autoNextRound,
                onAutoNextRoundChanged = { autoNextRound = it; preferences.autoNextRound = it },
                faceAutoStart = faceAutoStart,
                backgroundFace = controls.backgroundFace,
                onBackgroundFaceChanged = { preferences.backgroundFace = it },
                onFaceAutoStartChanged = { faceAutoStart = it; preferences.faceAutoStart = it },
                showMonsterData = showMonsterData,
                onMonsterDataChanged = { showMonsterData = it; preferences.showBattleMonsterData = it },
                overlayEnabled = controls.overlay,
                onOverlayChanged = ::setBattleOverlay,
                notificationsEnabled = controls.notifications,
                onNotificationsChanged = { changeNotifications(NoticeKind.Battle, it) },
                notices = mailAlerts?.let { alerts ->
                    NotificationOptions(
                        encounter = encounters?.alerts == true,
                        training = trainingEnabled && channelAllowed(context, TrainingNotifications.CHANNEL),
                        mail = alerts,
                        mailEnabled = mailEnabled,
                        change = ::changeNotifications,
                        background = { if (!alerts.schedule(it)) settingsError = resources.getString(R.string.notice_schedule_error) },
                    )
                },
                accountLabel = forumName ?: memberId,
                onSignOut = {
                    if (cookieJar.logout()) {
                        mailAlerts?.logout()
                        mailTap.value = null
                        TrainingBackground.logout(context)
                        encounters?.let { EncounterAlerts.configure(context, it, false) }
                        android.webkit.CookieManager.getInstance().removeAllCookies { android.webkit.CookieManager.getInstance().flush() }
                        settingsPage = null
                        showWebLogin = false
                        loginError = null
                        resetSessionPage()
                    }
                    else settingsError = resources.getString(R.string.app_account_logout_failed)
                },
                onBack = ::closeSettings,
                error = settingsError,
                onClearError = { settingsError = null },
            )
        }
        val historyContent: (@Composable () -> Unit)? = if (showHistory && journal != null) {
            {
                ProvideGameTextScope(displayedUrl, battle = true) {
                    BattleHistoryScreen(journal) { showHistory = false }
                }
            }
        } else null
        val destination = when {
            !hasSession -> if (consentAccepted && showWebLogin) AppPage.Forum else AppPage.Login
            battleSessionActive && historyContent != null -> AppPage.History
            battleSessionActive && activeSettings != null -> AppPage.BattleSettings
            battleSessionActive -> AppPage.Battle
            else -> AppPage.Game
        }
        val gameVisible = destination == AppPage.Game && historyContent == null && activeSettings == null && !showProxy &&
            galleryDestination == null && equipmentLinkState.value == null && lifecycleState == Lifecycle.State.RESUMED
        RequestNotificationsAfterLogin(preferences, gameVisible && ready && requestState !is RequestState.Failed && !nativeNeedsRefresh)
        val arrival = Modifier.pageArrival(destination, destination.depth)
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)
            .then(arrival)) {
            if (!hasSession) {
                if (destination == AppPage.Forum) {
                    ForumLoginScreen(
                        proxy = proxy,
                        busy = loginBusy,
                        error = loginError,
                        loginUrl = ForumLoginProtocol.LOGIN_URL,
                        onBack = { if (!loginBusy) { showWebLogin = false; loginError = null } },
                        onCookiesCaptured = { header ->
                            val requestWorld = world
                            authenticate { loginClient.importCookies(header, requestWorld) }
                        },
                    )
                } else {
                    LoginScreen(
                        consentAccepted = consentAccepted, acceptConsent = acceptConsent,
                        resumeSession = if (pendingSession) ({ resetSessionPage() }) else null,
                        language = language, changeLanguage = changeLanguage,
                        busy = loginBusy,
                        error = loginError,
                        onClearError = { loginError = null },
                        onCredentials = { username, password ->
                            val requestWorld = world
                            authenticate {
                                loginClient.signIn(username, password, requestWorld)
                            }
                        },
                        onCookieImport = { header ->
                            val requestWorld = world
                            authenticate { loginClient.importCookies(header, requestWorld) }
                        },
                        onWebLogin = { loginError = null; showWebLogin = true },
                        onProxy = { loginProxyOpen = true },
                        proxyContent = if (loginProxyOpen) { ->
                            ProxySettingsScreen(proxy, onSave = { next ->
                                saveProxy(next)
                                loginProxyOpen = false
                            }, onBack = { loginProxyOpen = false })
                        } else null,
                    )
                }
            } else if (destination == AppPage.History) {
                requireNotNull(historyContent)()
            } else if (battleSessionActive && activeSettings != null) {
                val settingsDepth = if (activeSettings == SettingsPage.Home) 0 else 1
                val settingsFrame = key(settingsDepth) {
                    val screen: @Composable () -> Unit = { settingsContent(activeSettings) }
                    screen
                }
                PageFrame(settingsDepth, settingsFrame)
            } else {
                val readEquipment: suspend (String, String) -> EquipmentReadout? = remember(client, world) {
                    { id, name -> client.fetchEquipmentReadout(world, id, name) }
                }
                val overviewReader = remember(client, world, site) {
                    OverviewReader({ client.fetchBattleEquipmentPage(world, withBonuses = true) },
                        { client.fetchAbilityTree(world, HvRoute.Abilities.url(world, site)) })
                }
                val assistantReader = remember(overviewReader) {
                    AssistantReader({ market, history -> client.fetchForgeSupply(world, market, history) }, overviewReader.abilities)
                }
                androidx.compose.runtime.CompositionLocalProvider(LocalEquipmentReader provides readEquipment,
                    LocalBattleCheck provides remember(client, world) { BattleCheckReader(client, site, world) },
                    LocalAssistantReader provides assistantReader) {
                    ProvideGameTextScope(displayedUrl,
                        battle = requestState is RequestState.BattleReady || requestState is RequestState.BattleBusy) {
                        val entrySlot = battleLoadout?.current?.slot
                        if (battleSessionActive) BattleSessionScreen(
                            journal = journal,
                            onHistory = openHistory,
                            onOpenEquipmentLink = { equipmentLinkState.value = "" },
                            session = { BattleSessionState(requestState, pageLoading, nativeBusy || challengeBusy,
                                nativeError, nativeNeedsRefresh || nativeSubmissionUnconfirmed) },
                            world = world.name,
                            program = remember(configLibrary, entrySlot, entryScene, configLibrary?.manualId,
                                configLibrary?.programs, configLibrary?.bindings) {
                                configLibrary?.forBattle(entrySlot, entryScene?.let(BattleScene::valueOf))
                            },
                            autoNextRound = autoNextRound,
                            faceAutoStart = faceAutoStart,
                            faceEntryConsumed = faceEntryConsumed,
                            showMonsterData = showMonsterData,
                            onSettings = ::openSettings,
                            settingsEnabled = !pageLoading && !nativeBusy && !challengeBusy &&
                                requestState !is RequestState.BattleBusy && requestState !is RequestState.Loading,
                            responseRevision = characterRevision,
                            loadImage = { image -> client.fetchImage(world, currentUrl.toHttpUrl(), image) },
                            onRetry = ::retryPage,
                            onRiddleAction = { executeNativeAction(it) },
                            onSubmitBattleAction = ::submitBattleAction,
                            onContinue = ::continueBattle,
                            onLeaveBattle = ::leaveBattle,
                            overlayEnabled = controls.overlay,
                            onToggleOverlay = { setBattleOverlay(!controls.overlay) },
                        ) else GameShell(
                            settingsPage = activeSettings,
                            settingsContent = settingsContent,
                            onCloseSettings = ::closeSettings,
                            encounterControls = encounterControls, onHistory = openHistory, historyContent = historyContent,
                            unread = mailAlerts?.label(world),
                            onMail = { openMail(world) },
                            onCloseMail = ::closeMail,
                            mailRequest = mailTicket?.takeIf { target != null && !mailBlocked && !requested && ready &&
                                lifecycleState == Lifecycle.State.RESUMED && canEnterEncounter() },
                            openNotice = {
                                if (target != null && mailTap.value == mailTicket && mailAlerts?.target(requireNotNull(mailTicket)) == target) {
                                    mailTap.value = null
                                    openMail(target.first, target.second)
                                }
                            },
                            cancelNotice = { mailTap.value = null },
                            clipboardHost = clipboardHost,
                            onOpenEquipmentLink = { equipmentLinkState.value = "" },
                            world = world,
                            route = displayedRoute,
                            selectedRoute = route,
                            previousSectionPages = previousSectionPages,
                            state = requestState,
                            pageLoading = pageLoading,
                            navigation = navigation,
                            wallet = wallet,
                            galleryOpen = galleryDestination != null,
                            onGallery = { galleryDestination = it },
                            onReadWallet = { availableRoutes ->
                                val result = client.fetchWallet(world, availableRoutes)
                                wallet = wallet.merge(result.wallet)
                                result.failures.map { failureMessage(it, context) }.distinct()
                                    .takeIf { it.isNotEmpty() }?.joinToString("\n")
                            },
                            nativeBusy = nativeBusy,
                            nativeError = nativeError,
                            access = pageInteraction(),
                            onNativeAction = { executeNativeAction(it) },
                            onShrineOffer = ::offerAtShrine,
                            trainingPlanner = requireNotNull(planner),
                            mailDesk = MailDesk(world, requireNotNull(recipients), mailSentRevision, ::sendMail),
                            monsterLab = remember(client, world) {
                                MonsterLabSession(client, world, monsterGifts,
                                    context.getSharedPreferences("monster-calculator-${site.name}-$activeAccountId-${world.name}", Context.MODE_PRIVATE)) {
                                    pageSource = null
                                    pageSnapshots.clear()
                                }
                            },
                            shrineProgress = shrineProgress,
                            stopShrine = if (nativeBusy && !stopOffering && shrineProgress != null) ({ stopOffering = true }) else null,
                            onReturnToPage = ::returnToPage,
                            loadAbilityTree = { url -> client.fetchAbilityTree(world, url) },
                            loadMailList = { url -> client.fetchMailList(world, url) },
                            loadArmoryCharm = { url -> client.fetchArmoryCharm(world, url) },
                            loadLottery = { url -> client.fetchLotteryDraw(world, url) },
                            hasNativeBack = nativeBackStack.isNotEmpty(),
                            onNativeBack = {
                                nativeBackStack.lastOrNull()?.let { previous ->
                                    nativeBackStack = nativeBackStack.dropLast(1)
                                    navigatePage(route, previous.toHttpUrl())
                                }
                            },
                            staminaBusy = staminaBusy,
                            staminaMessage = staminaMessage,
                            staminaNeedsRefresh = staminaNeedsRefresh,
                            onRestoreStamina = ::restoreStamina,
                            onWorldSelected = {
                                loadSerial++
                                pageSource = null
                                requestState = RequestState.Loading
                                selectedWorld = it
                                if (!route.isAvailableIn(it)) route = route.category.defaultRoute
                            },
                            onRouteSelected = {
                                if (it.category != route.category) previousSectionPages = previousSectionPages + (route.category to route)
                                nativeBackStack = emptyList()
                                navigatePage(it, it.url(world, site))
                            },
                            onSettings = ::openSettings,
                            onRetry = ::retryPage,
                            characterActionBusy = characterActionBusy,
                            challengeBusy = challengeBusy,
                            characterActionError = characterActionError,
                            characterRevision = characterRevision,
                            abilityCatalogRevision = abilityCatalogRevision,
                            advancingAbilityId = advancingAbilityId,
                            overviewLibrary = configLibrary,
                            overviewLoadout = currentLoadout,
                            overviewReader = overviewReader,
                            onSetSelected = { updateCharacter(CharacterAction.Equip(it)) },
                            onPersonaSelected = { id ->
                                updateCharacter(CharacterAction.Switch(id))
                            },
                            onPersonaRenamed = { name ->
                                updateCharacter(CharacterAction.Rename(name))
                            },
                            onPersonaCreated = { kind ->
                                updateCharacter(CharacterAction.Create(kind))
                            },
                            onApplyAttributes = { deltas ->
                                updateCharacter(CharacterAction.Allocate(deltas.toMap()))
                            },
                            onStartChallenge = { challenge ->
                                val arena = (requestState as? RequestState.ArenaReady)?.page ?: return@GameShell
                                val challengeId = challenge.id ?: return@GameShell
                                if (pageLoading || nativeNeedsRefresh || nativeSubmissionUnconfirmed || challengeBusy) return@GameShell
                                loadSerial++
                                pageSource = null
                                pageSnapshots.clear()
                                val requestWorld = world
                                val requestRoute = route
                                battleReturnUrl = currentUrl
                                battleReturnRoute = route
                                battleSessionActive = true
                                challengeBusy = true
                                scope.launch {
                                    requestState = RequestState.Loading
                                    try {
                                        beginBattle(requestWorld)
                                        val html = client.startArenaChallenge(requestRoute, requestWorld, challengeId, arena.postToken)
                                        requestState = acceptPage(requestRoute, requestWorld, html)
                                    } catch (cancelled: CancellationException) {
                                        throw cancelled
                                    } catch (error: Exception) {
                                        requestState = RequestState.Failed(failureMessage(error, context))
                                    } finally {
                                        challengeBusy = false
                                    }
                                }
                            },
                            onStartBattleMode = { action ->
                                if (pageLoading || nativeBusy || nativeNeedsRefresh || nativeSubmissionUnconfirmed || staminaBusy || characterActionBusy || challengeBusy) {
                                    return@GameShell
                                }
                                battleReturnUrl = currentUrl
                                battleReturnRoute = route
                                battleSessionActive = true
                                requestState = RequestState.Loading
                                executeNativeAction(action, startsBattle = true)
                            },
                        )
                    }
                }
            }
        }
        val gallery = galleryDestination
        if (gallery != null && activeAccountId != null && world == HvWorld.Persistent && !battleSessionActive && activeSettings == null) {
            key(activeAccountId, gallery) {
                val accountClient = remember(networkClient, cookieJar) {
                    GalleryAccountClient(requireNotNull(activeAccountId), cookieJar, networkClient)
                }
                GalleryAccountScreen(gallery, accountClient) { galleryDestination = null }
            }
        }
        EquipmentClipboardPrompt(lifecycleState == Lifecycle.State.RESUMED && equipmentLinkState.value == null && !showProxy,
            clipboardHost, preferences) { equipmentLinkState.value = it.url.toString() }
        if (!hasSession || battleSessionActive) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).imePadding(),
                contentAlignment = Alignment.BottomCenter) { EquipmentSnackbarHost(clipboardHost) }
        }
        if (hasSession) equipmentLinkState.value?.let { url ->
            if (url.isEmpty()) EquipmentLinkDialog(
                onOpen = { equipmentLinkState.value = it.url.toString() },
                onDismiss = { equipmentLinkState.value = null },
            ) else key(url, client) {
                val link = remember(url) { requireNotNull(EquipmentLink.parse(url)) }
                LinkedEquipmentViewer(link, client, onDismiss = { equipmentLinkState.value = null })
            }
        }
    }
    ObeliskTheme(theme, palettes, battleIcons) {
        ProvideLocalizedText(requireGameText = hasSession, loading = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface), contentAlignment = Alignment.Center) {
                androidx.compose.material3.LoadingIndicator(Modifier.size(44.dp))
            }
        }, content = appContent)
    }
}

/** 邮局临时使用目标世界，保留原世界的分类选择、来源地址和页内历史。 */
private data class MailVisit(val world: HvWorld, val route: HvRoute, val url: String,
    val history: List<String>, val settings: SettingsPage?) : java.io.Serializable

/** 保存遭遇战结束后应恢复的游戏页和上层窗口。 */
private data class EncounterOrigin(val route: HvRoute, val url: String, val settings: SettingsPage?,
    val equipment: String?) : java.io.Serializable

internal class LoadedPageSource(
    val snapshot: PageSnapshot,
    val bodyDigest: ByteString?,
    val world: HvWorld,
    val document: Document,
    val scripts: List<Request>,
)

internal class ParsedPage(val snapshot: PageSnapshot, val source: LoadedPageSource? = null)

/** 解析游戏页面并识别需要补充的脚本。
 * @param route 目标游戏页。@param world 目标世界。@param site 当前站点。
 * @param html HTML 正文。@param url 解析相对链接的会话地址。
 * @param previous 同地址的缓存页面。@param client 提供脚本缓存的客户端。
 * @param parsedDocument 调用方已解析的 HTML 文档。
 * @return 页面与所需脚本。Callers: acceptPage、updateCharacter、enterEncounter、页面解析测试。
 */
internal fun parsePageResponse(route: HvRoute, world: HvWorld, site: HvSite, html: String, url: HttpUrl,
    previous: PageSnapshot?, client: HentaiVerseClient, parsedDocument: Document? = null): ParsedPage {
    val digest by lazy(LazyThreadSafetyMode.NONE) { html.encodeUtf8().sha256() }
    if (previous != null && previous.url == url && previous.route == route &&
        previous.bodyDigest != null && previous.bodyDigest == digest) return ParsedPage(previous)

    val document = parsedDocument ?: Jsoup.parse(html, url.toString())
    val navigation = HvNavigationParser.parse(document, world, route, url)
    val scripts = if (RiddlePageParser.isRiddlePage(document)) emptyList()
        else HvDataScriptRequests.fromPage(document, world, site, url)
    val cached = client.cachedSupplementalScripts(scripts)
    val state = parseLoadedPage(route, world, document, navigation != null, url, cached.orEmpty())
    val sessionPage = state is RequestState.BattleReady || state is RequestState.RiddleReady
    val bodyDigest = if (sessionPage) null else digest
    val snapshot = PageSnapshot(route, url, navigation, state, bodyDigest.takeIf { cached != null }, document.hvPlayerLevel())
    return ParsedPage(snapshot, if (cached == null) LoadedPageSource(snapshot, bodyDigest, world, document, scripts) else null)
}

private enum class AppPage(val depth: Int) { Login(0), Forum(1), Game(0), Battle(1), BattleSettings(2), History(2) }

internal sealed interface RequestState {
    data object Idle : RequestState
    data object Loading : RequestState
    data class Failed(val message: String) : RequestState
    data class CharacterReady(val page: CharacterPage) : RequestState
    data class ArenaReady(val page: com.mitahv.mobile.model.ArenaPage) : RequestState
    data class BattleReady(val page: BattlePage) : RequestState
    data class BattleBusy(val page: BattlePage) : RequestState
    data class RiddleReady(val page: RiddlePage) : RequestState
    data class CharacterSectionReady(val page: CharacterSectionsPage) : RequestState
    data class BazaarSectionReady(val page: BazaarSectionsPage) : RequestState {
        init {
            // 在后台构建待显示的响应时完成长列表和邮件附件的草稿校验。
            // 不影响仅供后台操作使用的解析结果，也不提前创建可编辑状态。
            if (page.route == HvRoute.Market || page.route == HvRoute.MoogleMail) page.draftSource
        }
    }
    data class BattleModeReady(val page: BattleModesPage) : RequestState
}

internal fun parseLoadedPage(route: HvRoute, world: HvWorld, html: String, hasNavigation: Boolean,
    currentUrl: HttpUrl, supplementalScripts: List<String>): RequestState =
    parseLoadedPage(route, world, Jsoup.parse(html, currentUrl.toString()), hasNavigation, currentUrl, supplementalScripts)

internal fun parseLoadedPage(route: HvRoute, world: HvWorld, document: Document, hasNavigation: Boolean,
    currentUrl: HttpUrl, supplementalScripts: List<String>): RequestState = try {
    when {
        RiddlePageParser.isRiddlePage(document) -> RequestState.RiddleReady(RiddlePageParser.parse(document, world, currentUrl))
        BattlePageParser.isBattlePage(document) -> RequestState.BattleReady(
            BattlePageParser.parseBattle(document, supplementalScripts, world, currentUrl))
        route == HvRoute.Character -> RequestState.CharacterReady(CharacterPageParser.parse(document))
        route == HvRoute.Battle -> RequestState.ArenaReady(BattlePageParser.parseArena(document))
        hasNavigation && route.category == HvSection.Character ->
            RequestState.CharacterSectionReady(CharacterSectionsParser.parse(document, route, world, currentUrl, supplementalScripts))
        hasNavigation && route.category == HvSection.Bazaar ->
            RequestState.BazaarSectionReady(BazaarSectionsParser.parse(document, route, world, currentUrl, supplementalScripts))
        hasNavigation && route.category == HvSection.Battle ->
            RequestState.BattleModeReady(BattleModesParser.parse(document, route, world, currentUrl, supplementalScripts))
        else -> throw PageParseException()
    }
} catch (_: IllegalArgumentException) {
    throw PageParseException()
}

/**
 * Localizes a forum, game transport or page parsing failure without exposing network response contents.
 * @param error Exception from the failed operation.
 * @param context Context providing localized Android resources.
 * @return String explaining the failure to the player.
 * Callers: ObeliskApp, EncounterAlerts.check, ArmoryDetailContent, BattleBindingsScreen, EquipmentLinkDialog, EquipmentReadoutSheet, StatBreakdown and GalleryAccountScreen.
 */
internal fun failureMessage(error: Exception, context: Context): String = when (error) {
    is com.mitahv.mobile.data.HvHttpException -> context.getString(R.string.app_http_error, error.statusCode)
    is org.jsoup.select.Selector.SelectorParseException ->
        context.getString(R.string.app_selector_error, error.message.orEmpty().take(120))
    is UnknownHostException -> context.getString(R.string.app_dns_error)
    is InterruptedIOException -> context.getString(R.string.app_timeout_error)
    is SSLException -> context.getString(R.string.app_ssl_error)
    is PageParseException -> context.getString(R.string.app_parse_error)
    is IOException -> context.getString(R.string.app_network_error, error.javaClass.simpleName)
    else -> context.getString(R.string.app_page_error, error.javaClass.simpleName)
}

/**
 * Hosts the three game sections and the settings tab in one responsive navigation scaffold.
 * @param settingsPage SettingsPage? visible settings destination, null while displaying game content.
 * @param settingsContent Composable (SettingsPage) -> Unit rendering the settings list or a detail.
 * @param onCloseSettings () -> Unit deselecting the settings tab without reloading the last game route.
 *
 * @param world HvWorld currently in use.
 * @param route HvRoute represented by the displayed content.
 * @param selectedRoute HvRoute selected for navigation, including a pending page load.
 * @param previousSectionPages Map of sections to the last route visited before leaving each section.
 * @param state RequestState containing the current page or loading result.
 * @param pageLoading Boolean indicating an in-flight page read.
 * @param navigation HvNavigation supplied by the current world, when available.
 * @param wallet HvWallet containing confirmed balances for the current session and world.
 * @param galleryOpen Whether the wallet is displaying a gallery account destination.
 * @param onGallery Opens a persistent-world gallery account destination.
 * @param onReadWallet Reads balances via the supplied list of available HvRoute destinations and returns a localized error, if any.
 * @param nativeBusy Boolean indicating a pending game action.
 * @param nativeError String describing a page action failure, when available.
 * @param access PageInteraction describing currently permitted operations.
 * @param onNativeAction Submits a NativeAction from the displayed page.
 * @param onReturnToPage Navigates to the supplied parent-page NativeAction.
 * @param loadAbilityTree Loads a CharacterSectionsPage from the supplied HttpUrl.
 * @param loadArmoryCharm Reads the BazaarSectionsForm for one charm slot without navigating.
 * @param trainingPlanner TrainingPlanner for the active account on the Persistent world.
 * @param mailDesk MailDesk holding the active world, recipient history and order handler.
 * @param loadMailList Reads the MailPageInfo for a mailbox folder.
 * @param loadLottery Reads the LotteryDraw for a selected draw.
 * @param hasNativeBack Boolean indicating an available page history entry.
 * @param onNativeBack Restores the prior game page.
 * @param staminaBusy Boolean indicating an in-flight stamina recovery.
 * @param staminaMessage String describing the latest recovery result, if available.
 * @param staminaNeedsRefresh Boolean indicating that recovery needs server confirmation.
 * @param onRestoreStamina Submits the available stamina recovery action.
 * @param onWorldSelected Navigates to the selected HvWorld.
 * @param unread String? visible mail count. @param mailRequest String? validated pending ticket.
 * @param onMail Opens the standalone inbox. @param onCloseMail Restores its caller.
 * @param openNotice () -> Unit opens a validated mail target. @param cancelNotice () -> Unit rejects a pending mail tap.
 * @param onRouteSelected Navigates to the root of the selected HvRoute.
 * @param onSettings Opens application settings.
 * @param onOpenEquipmentLink Opens URL entry from the app menu.
 * @param onHistory 打开当前账号和世界的统计页面。
 * @param historyContent 统计页的完整界面，关闭时为空。
 * @param clipboardHost Displays clipboard actions above the active navigation bar.
 * @param onRetry Reloads the displayed game page.
 * @param characterActionBusy Boolean indicating an in-flight character action.
 * @param challengeBusy Boolean indicating that a challenge is starting.
 * @param characterActionError String describing a character update failure, if available.
 * @param characterRevision Int identifying the accepted revision of editable page data.
 * @param abilityCatalogRevision Revision shared by category snapshots across single-skill advances.
 * @param overviewLibrary BattleProgramStore? shared programs with the current account and world selection.
 * @param overviewReader OverviewReader for on-demand item and ability details.
 * @param overviewLoadout OverviewLoadout? associated with the current character response.
 * @param onSetSelected (Int) -> Unit submitting a numbered equipment set.
 * @param onPersonaSelected Selects the persona with the supplied String identifier.
 * @param onPersonaRenamed Sets the active persona's name to the supplied String.
 * @param onPersonaCreated Creates a persona of the supplied String type.
 * @param onApplyAttributes Submits a map of attribute names to point allocations.
 * @param onStartChallenge Starts the selected ArenaChallenge.
 * @param onStartBattleMode Submits the NativeAction for the selected battle mode.
 * @return Unit. Renders the page beneath floating navigation or within docked navigation, plus active dialogs.
 * Callers: MainActivity.kt:ObeliskApp.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GameShell(
    settingsPage: SettingsPage?,
    settingsContent: @Composable (SettingsPage) -> Unit,
    onCloseSettings: () -> Unit,
    encounterControls: EncounterControls?,
    unread: String?,
    mailRequest: String?,
    onMail: () -> Unit,
    onCloseMail: () -> Unit,
    openNotice: () -> Unit,
    cancelNotice: () -> Unit,
    onHistory: (() -> Unit)?,
    historyContent: (@Composable () -> Unit)?,
    clipboardHost: SnackbarHostState,
    onOpenEquipmentLink: () -> Unit,
    world: HvWorld,
    route: HvRoute,
    selectedRoute: HvRoute,
    previousSectionPages: Map<HvSection, HvRoute>,
    state: RequestState,
    pageLoading: Boolean,
    navigation: HvNavigation?,
    wallet: HvWallet,
    galleryOpen: Boolean,
    onGallery: (GalleryDestination) -> Unit,
    onReadWallet: suspend (List<HvRoute>) -> String?,
    nativeBusy: Boolean,
    nativeError: String?,
    access: PageInteraction,
    onNativeAction: (NativeAction) -> Unit,
    onShrineOffer: (ShrineOrder) -> Unit,
    trainingPlanner: TrainingPlanner,
    mailDesk: MailDesk,
    monsterLab: MonsterLabSession,
    shrineProgress: String?,
    stopShrine: (() -> Unit)?,
    onReturnToPage: (NativeAction) -> Unit,
    loadAbilityTree: suspend (HttpUrl) -> CharacterSectionsPage,
    loadArmoryCharm: suspend (HttpUrl) -> com.mitahv.mobile.model.BazaarSectionsForm,
    loadMailList: suspend (HttpUrl) -> com.mitahv.mobile.model.MailPageInfo,
    loadLottery: suspend (HttpUrl) -> com.mitahv.mobile.model.LotteryDraw,
    hasNativeBack: Boolean,
    onNativeBack: () -> Unit,
    staminaBusy: Boolean,
    staminaMessage: String?,
    staminaNeedsRefresh: Boolean,
    onRestoreStamina: () -> Unit,
    onWorldSelected: (HvWorld) -> Unit,
    onRouteSelected: (HvRoute) -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    characterActionBusy: Boolean,
    challengeBusy: Boolean,
    characterActionError: String?,
    characterRevision: Int,
    abilityCatalogRevision: Int,
    advancingAbilityId: String?,
    overviewLibrary: BattleProgramStore?,
    overviewLoadout: OverviewLoadout?,
    overviewReader: OverviewReader,
    onSetSelected: (Int) -> Unit,
    onPersonaSelected: (String) -> Unit,
    onPersonaRenamed: (String) -> Unit,
    onPersonaCreated: (String) -> Unit,
    onApplyAttributes: (Map<String, Int>) -> Unit,
    onStartChallenge: (ArenaChallenge) -> Unit,
    onStartBattleMode: (NativeAction) -> Unit,
) {
    // Save just the current route's view state while its content is out of composition.
    val gameState = key(world, route, overviewReader) { rememberSaveableStateHolder() }
    var characterHasDraft by remember(world, route, characterRevision) { mutableStateOf(false) }
    LaunchedEffect(encounterControls?.requested) {
        if (encounterControls?.requested == true) encounterControls.consume(characterHasDraft)
    }
    var pendingNavigation by remember { mutableStateOf<(() -> Unit)?>(null) }
    var pendingNativeAction by remember(world, route) { mutableStateOf<NativeAction?>(null) }
    var staminaOpen by rememberSaveable(world, route) { mutableStateOf(false) }
    val inMail = selectedRoute == HvRoute.MoogleMail
    val mailMode = (state as? RequestState.BazaarSectionReady)?.page?.mail?.mode
    val mailSubpage = mailMode != null && mailMode != com.mitahv.mobile.model.MailViewMode.List
    val armoryMode = (state as? RequestState.BazaarSectionReady)?.page?.armory?.mode
    var monsterTool by rememberSaveable(world, route) { mutableStateOf<MonsterTool?>(null) }
    val currentTool = monsterTool
    val monsterSubpage = currentTool != null && route == HvRoute.MonsterLab &&
        (state as? RequestState.BazaarSectionReady)?.page?.sections?.any { it.title == "Monster Lab" } == true
    val equipmentDetail = (state as? RequestState.CharacterSectionReady)?.page?.equipmentSelection == true
    val marketDetail = (state as? RequestState.BazaarSectionReady)?.page?.marketLinks?.currentItem?.isNotBlank() == true
    val gameDetail = monsterSubpage || inMail || armoryMode != null && armoryMode != com.mitahv.mobile.model.ArmoryViewMode.List
    val gameDepth = when {
        inMail && mailSubpage -> 2
        gameDetail || equipmentDetail || marketDetail -> 1
        else -> 0
    }
    val gameKey = if (gameDepth == 0) route else "${route.name}:$gameDepth"
    val focusedSubpage = if (historyContent != null) true
        else if (settingsPage != null) settingsPage != SettingsPage.Home
        else gameDetail
    // A failed GET only blocks actions that depend on the stale page. Keep the
    // shell navigable so the user can switch to another page or retry instead
    // of getting stuck behind the error state.
    val navigationEnabled = !characterActionBusy && !challengeBusy && !staminaBusy &&
        !nativeBusy
    val contentEnabled = access.canSubmit
    val canGoBack = navigationEnabled && (!pageLoading || access.canNavigate)
    val stamina = navigation?.stamina
    /**
     * Lists the selected world’s section tabs, including game preferences when offered for the character.
     * @param section HvSection whose destinations are needed.
     * @return List of HvRoute destinations in menu order.
     * Callers: GameShell route tabs and section navigation.
     */
    fun pages(section: HvSection) = (navigation?.routes ?: HvRoute.pages(section, world))
        .filter { it.category == section && it != HvRoute.MoogleMail }
    /**
     * Checks action availability and confirms departure when the current page has a draft.
     * @param action Navigation or refresh callback to execute after confirmation.
     * @return Unit. Runs or queues the callback.
     * Callers: GameShell navigation controls, recovery, and page action handlers.
     */
    fun navigate(action: () -> Unit) {
        if (!navigationEnabled) return
        if (characterHasDraft) pendingNavigation = action else action()
    }
    LaunchedEffect(mailRequest) {
        if (mailRequest != null) navigate(openNotice)
    }
    fun nativeAction(action: NativeAction) {
        if (!access.allows(action)) return
        if (action.isPageNavigation) navigate { onNativeAction(action) }
        else if (action.confirmation != null) pendingNativeAction = action else onNativeAction(action)
    }
    fun nativeBack(fallback: NativeAction) {
        if (access.canNavigate) navigate { if (hasNativeBack) onNativeBack() else onReturnToPage(fallback) }
    }
    pendingNativeAction?.let { action ->
        var checked by remember(action) { mutableStateOf<Set<Int>>(emptySet()) }
        AlertDialog(
            onDismissRequest = { pendingNativeAction = null },
            title = { Text(messageText(action.label)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(messageText(action.confirmation.orEmpty()))
                    action.confirmationChecks.forEachIndexed { index, label ->
                        Row(Modifier.fillMaxWidth().toggleable(index in checked, role = Role.Checkbox) {
                            checked = if (it) checked + index else checked - index
                        }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = index in checked, onCheckedChange = null)
                            Text(messageText(label), Modifier.weight(1f).padding(start = 8.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                pendingNativeAction = null
                onNativeAction(action)
            }, enabled = checked.size == action.confirmationChecks.size) { Text(stringResource(R.string.app_confirm)) } },
            dismissButton = { TextButton(onClick = { pendingNativeAction = null }) { Text(stringResource(R.string.app_cancel)) } },
        )
    }
    val gamePageVisible = settingsPage == null && historyContent == null
    BackHandler(enabled = gamePageVisible && !canGoBack) { }
    val mailRoot = inMail && !mailSubpage
    val backFromMail = { navigate { if (state is RequestState.Failed && hasNativeBack) onNativeBack() else onCloseMail() } }
    BackHandler(enabled = gamePageVisible && mailRoot && canGoBack, onBack = backFromMail)
    BackHandler(enabled = gamePageVisible && !inMail && canGoBack && (hasNativeBack || route != route.category.defaultRoute) &&
        !staminaOpen) {
        navigate { if (hasNativeBack) onNativeBack() else onRouteSelected(route.category.defaultRoute) }
    }
    pendingNavigation?.let { action ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingNavigation = null; cancelNotice() },
            title = { Text(if (route == HvRoute.Character) stringResource(R.string.app_discard_attributes) else stringResource(R.string.app_discard_changes)) },
            confirmButton = { TextButton(onClick = {
                pendingNavigation = null
                characterHasDraft = false
                gameState.removeState(gameKey)
                action()
            }) { Text(stringResource(R.string.app_discard)) } },
            dismissButton = { TextButton(onClick = { pendingNavigation = null; cancelNotice() }) { Text(stringResource(R.string.app_keep_editing)) } },
        )
    }
    if (staminaOpen && stamina != null) AlertDialog(
        onDismissRequest = { if (!staminaBusy) staminaOpen = false },
        title = { Text(gameText(stamina.value)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (stamina.description.isNotBlank()) Text(gameText(stamina.description))
                if (staminaBusy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                if (staminaMessage != null) Text(messageText(staminaMessage))
                else if (stamina.recovery == null) Text(stringResource(R.string.app_no_restorative))
            }
        },
        confirmButton = {
            if (staminaNeedsRefresh) TextButton(onClick = {
                staminaOpen = false
                navigate(onRetry)
            }, enabled = !staminaBusy) { Text(stringResource(R.string.app_refresh)) }
            else if (stamina.recovery != null) TextButton(
                onClick = {
                    staminaOpen = false
                    navigate { staminaOpen = true; onRestoreStamina() }
                },
                enabled = navigationEnabled && !pageLoading && state !is RequestState.Loading && state !is RequestState.Failed,
            ) { Text(stringResource(R.string.app_restorative)) }
        },
        dismissButton = { TextButton(onClick = { staminaOpen = false }, enabled = !staminaBusy) { Text(stringResource(R.string.app_close)) } },
    )
    val windowSize = LocalWindowInfo.current.containerSize
    val sideNavigation = with(LocalDensity.current) {
        windowSize.width.toDp() >= 600.dp && (windowSize.width > windowSize.height || windowSize.width.toDp() >= 840.dp)
    }
    val sectionNavigation: @Composable (Boolean) -> Unit = { vertical ->
        SectionNavigation(
            selected = selectedRoute.category.takeIf { settingsPage == null },
            onSettings = { if (settingsPage == null) navigate(onSettings) },
            settingsEnabled = settingsPage != null || access.canNavigate && state !is RequestState.Loading,
            enabled = { navigationEnabled && pages(it).isNotEmpty() },
            onSelected = { section ->
                if (settingsPage != null || section != selectedRoute.category) navigate {
                    if (settingsPage != null) onCloseSettings()
                    if (section != selectedRoute.category) {
                        val destinations = pages(section)
                        onRouteSelected(previousSectionPages[section]?.takeIf { it in destinations } ?: destinations.first())
                    }
                }
            },
            vertical = vertical,
        )
    }
    val overlayNavigation = LocalFloatingBar.current && !sideNavigation && !keyboardVisible
    val level = when {
        historyContent != null -> gameDepth + 1
        settingsPage != null -> if (settingsPage == SettingsPage.Home) 0 else 1
        else -> gameDepth
    }
    val frame = androidx.compose.runtime.key(level) {
        val screen: @Composable () -> Unit = {
            GameScaffold(
                sideNavigation = sideNavigation,
                showNavigation = !focusedSubpage,
                navigation = sectionNavigation,
                snackbarHost = { EquipmentSnackbarHost(clipboardHost) },
                topBar = {
                    if (gamePageVisible && mailRoot) {
                        MailToolbar(canGoBack, navigationEnabled && !pageLoading, backFromMail) { navigate(onRetry) }
                    } else if (gamePageVisible && !focusedSubpage) Column(
                        Modifier.fillMaxWidth().windowInsetsPadding(pageFrameInsets),
                    ) {
                        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                            val compactWorld = maxWidth < 360.dp || maxWidth < 488.dp && LocalDensity.current.fontScale > 1.3f
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CompactWorldButton(world, navigationEnabled, compact = compactWorld) { item ->
                                    navigate { onWorldSelected(item) }
                                }
                                if (stamina != null) StaminaButton(stamina.value.substringAfter(':').trim(),
                                    enabled = navigationEnabled && !pageLoading && state !is RequestState.Loading && state !is RequestState.Failed,
                                    onClick = { staminaOpen = true })
                                Spacer(Modifier.weight(1f))
                                key(world) {
                                    var walletOpen by rememberSaveable { mutableStateOf(false) }
                                    val availableRoutes = navigation?.routes.orEmpty()
                                    val walletEnabled = navigationEnabled && availableRoutes.isNotEmpty()
                                    GameActionMenu(onHistory, onOpenEquipmentLink,
                                        refreshEnabled = navigationEnabled && !pageLoading && state !is RequestState.Loading,
                                        onRefresh = { navigate(onRetry) }, encounters = encounterControls, hasDraft = characterHasDraft,
                                        onWallet = { walletOpen = true }, walletEnabled = walletEnabled,
                                        unread = unread.takeIf { HvRoute.MoogleMail in availableRoutes },
                                        onMail = if (HvRoute.MoogleMail in availableRoutes) ({ navigate(onMail) }) else null)
                                    if (walletOpen && !galleryOpen) WalletDialog(wallet, walletEnabled,
                                        onDismiss = { walletOpen = false }, onGallery = onGallery) { onReadWallet(availableRoutes) }
                                }
                            }
                        }
                        SectionRouteTabs(pages(selectedRoute.category), selectedRoute, navigationEnabled) { selected ->
                            if (selected != selectedRoute || hasNativeBack) navigate {
                                onRouteSelected(selected)
                            }
                        }
                    }
                },
            ) { padding ->
                val gameContent: @Composable () -> Unit = {
                    when (state) {
                        RequestState.Loading -> androidx.compose.material3.LoadingIndicator(
                            modifier = Modifier.size(44.dp),
                        )
                        is RequestState.Failed -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(messageText(state.message))
                            Button(onClick = onRetry) { Text(stringResource(R.string.app_retry)) }
                        }
                        is RequestState.CharacterReady -> CharacterScreen(
                            page = state.page,
                            worldKey = world.name,
                            busy = !contentEnabled,
                            actionError = characterActionError,
                            revision = characterRevision,
                            onRefresh = onRetry,
                            onDraftChanged = { characterHasDraft = it },
                            library = overviewLibrary,
                            loadout = overviewLoadout,
                            reader = overviewReader,
                            onSetSelected = onSetSelected,
                            onPersonaSelected = onPersonaSelected,
                            onRenamePersona = onPersonaRenamed,
                            onCreatePersona = onPersonaCreated,
                            onApplyAttributes = onApplyAttributes,
                        )
                        is RequestState.ArenaReady -> ArenaScreen(
                            page = state.page,
                            busy = !contentEnabled,
                            onStartChallenge = onStartChallenge,
                        )
                        is RequestState.BattleReady, is RequestState.BattleBusy, is RequestState.RiddleReady -> Unit
                        is RequestState.CharacterSectionReady -> when (state.page.route) {
                            HvRoute.Equipment -> EquipmentScreen(state.page, access, world = world, onBack = ::nativeBack,
                                onAction = ::nativeAction, onDraftChanged = { characterHasDraft = it }, responseRevision = characterRevision)
                            HvRoute.Abilities -> AbilitiesScreen(state.page, !contentEnabled, ::nativeAction, loadTree = loadAbilityTree,
                                pageFailed = nativeError != null, responseRevision = abilityCatalogRevision, advancingId = advancingAbilityId,
                                submitting = nativeBusy)
                            HvRoute.Settings -> GameSettingsScreen(state.page, access, ::nativeAction,
                                { characterHasDraft = it }, characterRevision)
                            else -> CharacterSectionsScreen(state.page, trainingPlanner,
                                access = access, onAction = ::nativeAction, responseRevision = characterRevision)
                        }
                        is RequestState.BazaarSectionReady -> {
                            if (state.page.route == HvRoute.MonsterLab && currentTool == null && pendingNativeAction == null && !nativeBusy) {
                                key(monsterLab) { MonsterGiftReceipt(monsterLab) }
                            }
                            if (state.page.route == HvRoute.Bazaar) ItemShopScreen(state.page,
                                access = access, onAction = ::nativeAction)
                            else if (state.page.route == HvRoute.WeaponLottery || state.page.route == HvRoute.ArmorLottery)
                                LotteryScreen(state.page, access, loadLottery, ::nativeAction)
                            else if (state.page.route == HvRoute.Shrine) ShrineScreen(state.page,
                                access = access, onOffer = onShrineOffer, responseRevision = characterRevision,
                                progress = shrineProgress, onStop = stopShrine)
                            else if (state.page.route == HvRoute.MoogleMail) key(mailDesk.sentRevision) {
                                MailScreen(state.page, desk = mailDesk, access = access, onAction = ::nativeAction,
                                    responseRevision = characterRevision, loadList = loadMailList, onBack = ::nativeBack,
                                    onDraftChanged = { characterHasDraft = it })
                            }
                            else if (state.page.route == HvRoute.Armory) ArmoryScreen(state.page,
                                loadCharm = loadArmoryCharm, access = access, onAction = ::nativeAction, responseRevision = characterRevision,
                                onBack = ::nativeBack)
                            else if (state.page.route == HvRoute.Market) MarketScreen(state.page, onBack = { back -> navigate { onReturnToPage(back) } },
                                access = access, onAction = ::nativeAction,
                                onDraftChanged = { characterHasDraft = it }, responseRevision = characterRevision)
                            else if (state.page.route == HvRoute.MonsterLab && state.page.sections.any { it.title == "Monster Lab" })
                                key(monsterLab) {
                                    MonsterOverview(state.page, access, monsterLab, characterRevision, currentTool,
                                        { monsterTool = it }, ::nativeAction)
                                }
                            else BazaarSectionsScreen(state.page,
                                access = access, onAction = ::nativeAction,
                                onDraftChanged = { characterHasDraft = it }, responseRevision = characterRevision)
                        }
                        is RequestState.BattleModeReady -> BattleModesScreen(state.page,
                            access = access, onAction = ::nativeAction, onStartBattle = onStartBattleMode,
                            responseRevision = characterRevision)
                        RequestState.Idle -> Unit
                    }
                }
                // 键盘收起时允许内容从悬浮栏后方滚过，输入时按底栏实测高度缩小视口。
                val frame = if (overlayNavigation) remember(padding) {
                    object : PaddingValues by padding {
                        /** Leaves the bottom edge open while delegating dynamic safe edges to Scaffold.
                         * No parameters. @return Dp equal to zero. Callers: padding and consumeWindowInsets during layout.
                         */
                        override fun calculateBottomPadding() = 0.dp
                    }
                } else padding
                val clearance = when {
                    focusedSubpage -> null
                    sideNavigation -> pageBottom
                    overlayNavigation -> padding.calculateBottomPadding()
                    else -> 0.dp
                }
                Box(Modifier.fillMaxSize().padding(frame).consumeWindowInsets(frame)) {
                    CompositionLocalProvider(LocalPageBottom provides clearance) {
                        Column(Modifier.fillMaxSize()) {
                            if (gamePageVisible) {
                                Box(Modifier.fillMaxWidth().height(4.dp)) {
                                    if ((nativeBusy && selectedRoute != HvRoute.Abilities) || pageLoading || characterActionBusy || state is RequestState.BattleBusy)
                                        androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                                if (nativeError != null) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(messageText(nativeError), Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                                    TextButton(onClick = { navigate(onRetry) },
                                        enabled = !pageLoading && state !is RequestState.Loading) { Text(stringResource(R.string.app_refresh)) }
                                }
                            }
                            val destination = when {
                                historyContent != null -> AppPage.History
                                settingsPage != null -> SettingsPage.Home
                                monsterSubpage -> currentTool
                                mailSubpage -> mailMode
                                armoryMode != null -> armoryMode
                                else -> route
                            }
                            val bodyKey = world to destination
                            val position = if (settingsPage != null) HvRoute.entries.size else route.ordinal
                            val arrival = Modifier.pageArrival(bodyKey, position = position)
                            Box(Modifier.weight(1f).fillMaxWidth().then(arrival),
                                contentAlignment = Alignment.Center) {
                                when {
                                    historyContent != null -> historyContent()
                                    settingsPage != null -> settingsContent(settingsPage)
                                    else -> gameState.SaveableStateProvider(gameKey, gameContent)
                                }
                            }
                        }
                    }
                }
            }
        }
        screen
    }
    PageFrame(level, frame)
}
