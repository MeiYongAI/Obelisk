package com.mitahv.mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Backup
import com.mitahv.mobile.data.BackupStore
import com.mitahv.mobile.data.DisplayBackup
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Lan
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.mitahv.mobile.model.AppAppearance
import com.mitahv.mobile.model.AppThemeMode
import com.mitahv.mobile.data.BattleProgramStore
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Radar
import com.mitahv.mobile.model.AppLanguage
import com.mitahv.mobile.model.AppProxySettings
import com.mitahv.mobile.i18n.messageText

internal enum class SettingsPage { Home, Programs, Theme, Disclaimer, About, Backup, Proxy }

/**
 * Displays the settings tab and its nested editors, or a standalone settings stack during battle.
 * @param page SettingsPage currently selected by the host.
 * @param onPageChanged (SettingsPage) -> Unit opening a detail or restoring the settings list.
 * @param settingsList LazyListState preserving the list position across tab changes.
 * @param showBack Boolean showing the title and back button only in standalone settings.
 * @param backup BackupStore for both worlds of this account and site when available.
 * @param configLibrary BattleProgramStore for the shared collection and current account and world selection, when signed in.
 * @param loadSlots Reads persona or equipment slot choices for the local binding editor.
 * @param siteIsAlt Boolean selecting the alternate game site.
 * @param measureSite suspend () -> Long measuring the selected site in milliseconds, negative on failure.
 * @param onSiteChanged Callback accepting the new site selection.
 * @param proxy AppProxySettings used to display the current connection mode.
 * @param onSaveProxy 保存已校验的代理配置。
 * @param faceAutoStart Whether the front camera may trigger automatic battle on entry and on later rounds.
 * @param backgroundFace Whether camera checks may continue with background controls.
 * @param onBackgroundFaceChanged Persists the explicit background camera opt-in.
 * @param onFaceAutoStartChanged Persists the user's camera opt-in.
 * @param autoNextRound Boolean controlling automatic continuation.
 * @param saveBattleLog 是否保存新战斗日志。@param onSaveBattleLogChanged 持久化开关。
 * @param showMonsterData Displays monster class, attack and power in battle.
 * @param onMonsterDataChanged Saves the display preference.
 * @param onAutoNextRoundChanged Callback accepting a new continuation preference.
 * @param overlayEnabled Boolean indicating whether to show floating controls during battles.
 * @param onOverlayChanged Callback accepting the requested overlay preference.
 * @param notices NotificationOptions? channel switches and actions for this session.
 * @param notificationsEnabled Boolean selecting Android battle notifications.
 * @param onNotificationsChanged Callback accepting the requested notification preference.
 * @param appearance AppAppearance for the whole app.
 * @param onThemeChanged (AppAppearance) -> Unit applying and saving a single edit.
 * @param updates AppUpdates tracking the installed and published versions.
 * @param checkUpdates () -> Unit starting a manual check.
 * @param language AppLanguage selecting the interface language.
 * @param onLanguageChanged Callback accepting an AppLanguage.
 * @param accountLabel String showing the forum display name or the verified ID while the name is unavailable.
 * @param onSignOut Callback confirming the sign-out request.
 * @param onBack () -> Unit returning to the previous game tab or active battle.
 * @param busy Boolean disabling changes during a pending operation.
 * @param error String containing a settings error when present.
 * @param onClearError Callback dismissing the settings error.
 * @return Unit. Displays settings, the theme editor or the configuration library.
 * Callers: MainActivity.kt:ObeliskApp and BattleProgramScreenTest.
 */
@Composable
internal fun AppSettingsScreen(
    page: SettingsPage,
    updates: AppUpdates,
    checkUpdates: () -> Unit,
    onPageChanged: (SettingsPage) -> Unit,
    settingsList: LazyListState,
    showBack: Boolean,
    configLibrary: BattleProgramStore?,
    loadSlots: suspend (Boolean) -> Map<Int, String> = { emptyMap() },
    siteIsAlt: Boolean,
    measureSite: suspend () -> Long,
    onSiteChanged: (Boolean) -> Unit,
    proxy: AppProxySettings,
    onSaveProxy: (AppProxySettings) -> Unit,
    autoNextRound: Boolean,
    onAutoNextRoundChanged: (Boolean) -> Unit,
    faceAutoStart: Boolean = false,
    backgroundFace: Boolean = false,
    onBackgroundFaceChanged: (Boolean) -> Unit = {},
    onFaceAutoStartChanged: (Boolean) -> Unit = {},
    showMonsterData: Boolean,
    onMonsterDataChanged: (Boolean) -> Unit,
    overlayEnabled: Boolean,
    onOverlayChanged: (Boolean) -> Unit,
    notificationsEnabled: Boolean,
    onNotificationsChanged: (Boolean) -> Unit,
    appearance: AppAppearance,
    onThemeChanged: (AppAppearance) -> Unit,
    language: AppLanguage,
    onLanguageChanged: (AppLanguage) -> Unit,
    accountLabel: String,
    onSignOut: () -> Unit,
    onBack: () -> Unit,
    busy: Boolean = false,
    error: String? = null,
    onClearError: () -> Unit = {},
    backup: BackupStore? = null,
    saveBattleLog: Boolean = false,
    onSaveBattleLogChanged: (Boolean) -> Unit = {},
    notices: NotificationOptions? = null,
) {
    var sitePickerOpen by rememberSaveable { mutableStateOf(false) }
    var languagePickerOpen by rememberSaveable { mutableStateOf(false) }
    var signOutOpen by rememberSaveable { mutableStateOf(false) }
    val target = when {
        page == SettingsPage.Programs && configLibrary == null -> SettingsPage.Home
        page == SettingsPage.Backup && backup == null -> SettingsPage.Home
        else -> page
    }
    var latency by remember(siteIsAlt, proxy) { mutableStateOf<Long?>(null) }
    var testing by remember(siteIsAlt, proxy) { mutableStateOf(false) }
    val latencyScope = key(siteIsAlt, proxy) { rememberCoroutineScope() }
    val returnToSettings = { onPageChanged(SettingsPage.Home) }
    BackHandler(enabled = LocalPageActive.current && target != SettingsPage.Programs && target != SettingsPage.Backup && target != SettingsPage.Proxy) {
        if (target == SettingsPage.Home) onBack() else returnToSettings()
    }

    SettingsDestination(target) { destination ->
        if (destination == SettingsPage.Proxy) {
            ProxySettingsScreen(proxy, onSave = { next ->
                onSaveProxy(next)
                returnToSettings()
            }, onBack = returnToSettings)
            return@SettingsDestination
        }
        if (destination == SettingsPage.Disclaimer) {
            DisclaimerScreen(returnToSettings)
            return@SettingsDestination
        }
        if (destination == SettingsPage.About) {
            AboutScreen(updates, checkUpdates, returnToSettings)
            return@SettingsDestination
        }
        if (destination == SettingsPage.Theme) {
            ThemeScreen(appearance, onThemeChanged, returnToSettings)
            return@SettingsDestination
        }
        if (destination == SettingsPage.Backup) {
            if (backup != null) key(backup.scope) {
                BackupScreen(backup, DisplayBackup(appearance, autoNextRound, showMonsterData), {
                    onAutoNextRoundChanged(it.autoNextRound)
                    onMonsterDataChanged(it.showMonsterData)
                    onThemeChanged(it.appearance)
                }, returnToSettings)
            }
            return@SettingsDestination
        }
        if (destination == SettingsPage.Programs) {
            configLibrary?.let { library ->
                key(library) {
                    Box(Modifier.fillMaxSize()) {
                        BattleProgramScreen(library, loadSlots) { returnToSettings() }
                    }
                }
            }
            return@SettingsDestination
        }
        Scaffold(
            contentWindowInsets = pageFrameInsets,
            topBar = {
                if (showBack) Surface {
                    Row(
                        Modifier.fillMaxWidth()
                            .windowInsetsPadding(pageFrameInsets)
                            .heightIn(min = 64.dp).padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PageBackButton(onClick = onBack)
                        Text(stringResource(R.string.app_settings), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    state = settingsList,
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp).withPageBottom(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (busy) item("progress") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                    if (error != null) item("error") {
                        Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.large) {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(messageText(error), Modifier.weight(1f), color = MaterialTheme.colorScheme.onErrorContainer)
                                IconButton(onClick = onClearError) { Icon(Icons.Filled.Close, stringResource(R.string.app_dismiss_error)) }
                            }
                        }
                    }
                    item("account") {
                        SettingsSection(R.string.app_account) {
                            val count = if (backup == null) 1 else 2
                            AppSettingCard(index = 0, count = count) {
                                PreferenceRow(Icons.Filled.Person) {
                                    Text(accountLabel, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                    TextButton(onClick = { signOutOpen = true }, enabled = !busy) {
                                        Text(stringResource(R.string.app_logout))
                                    }
                                }
                            }
                            if (backup != null) AppSettingCard(index = 1, count = count) {
                                AppSettingChoiceRow(stringResource(R.string.backup_title), null, Icons.Filled.Backup, !busy) {
                                    onPageChanged(SettingsPage.Backup)
                                }
                            }
                        }
                    }
                    item("network") {
                        SettingsSection(R.string.proxy_network) {
                            AppSettingGroup(
                                {
                                    AppSettingChoiceRow(stringResource(R.string.app_site), if (siteIsAlt) "alt.hentaiverse.org" else "hentaiverse.org",
                                        Icons.Filled.Public, !busy, action = {
                                            SiteLatencyButton(latency, testing, !busy) {
                                                if (!testing) {
                                                    testing = true
                                                    latencyScope.launch {
                                                        latency = measureSite()
                                                        testing = false
                                                    }
                                                }
                                            }
                                        }) { sitePickerOpen = true }
                                },
                                {
                                    AppSettingChoiceRow(stringResource(R.string.proxy_title),
                                        if (proxy.enabled) proxy.type.name else stringResource(R.string.proxy_off),
                                        Icons.Filled.Lan, !busy) { onPageChanged(SettingsPage.Proxy) }
                                },
                            )
                        }
                    }
                    item("notifications") {
                        SettingsSection(R.string.notice_heading) {
                            AppSettingGroup(
                                { AppSettingSwitchRow(stringResource(R.string.battle_notification_setting), Icons.Filled.Notifications,
                                    notificationsEnabled, !busy, onNotificationsChanged) },
                                { AppSettingSwitchRow(stringResource(R.string.encounter_alert), Icons.Outlined.Radar,
                                    notices?.encounter == true, !busy && notices != null) { notices?.change?.invoke(NoticeKind.Encounter, it) } },
                                { AppSettingSwitchRow(stringResource(R.string.training_channel), Icons.Filled.Schedule,
                                    notices?.training == true, !busy && notices != null) { notices?.change?.invoke(NoticeKind.Training, it) } },
                            )
                            if (notices != null) {
                                val mail = notices.mail
                                AppSettingGroup(
                                    { AppSettingSwitchRow(stringResource(R.string.notice_mail), Icons.Filled.Email,
                                        notices.mailEnabled, !busy) { notices.change(NoticeKind.Mail, it) } },
                                    { AppSettingSwitchRow(stringResource(R.string.notice_background), Icons.Filled.Sync,
                                        mail.background, !busy && notices.mailEnabled, notices.background) },
                                    { AppSettingSwitchRow(stringResource(R.string.notice_badge), Icons.Filled.MarkEmailUnread,
                                        mail.badge, !busy, mail::setBadgeEnabled) },
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                    item("battle") {
                        SettingsSection(R.string.hv_settings_battle) {
                            AppSettingGroup(
                                {
                                    AppSettingChoiceRow(stringResource(R.string.block_title),
                                        if (configLibrary == null) stringResource(R.string.block_sign_in) else null,
                                        Icons.Filled.FolderOpen, configLibrary != null && !busy) { onPageChanged(SettingsPage.Programs) }
                                },
                                {
                                    AppSettingSwitchRow(stringResource(R.string.battle_auto_next_round), Icons.Filled.SkipNext,
                                        autoNextRound, !busy, onAutoNextRoundChanged)
                                },
                                {
                                    AppSettingSwitchRow(stringResource(R.string.battle_overlay_setting), Icons.Filled.PictureInPictureAlt,
                                        overlayEnabled, !busy, onOverlayChanged)
                                },
                                {
                                    AppSettingSwitchRow(stringResource(R.string.battle_monster_display), Icons.Filled.Tune,
                                        showMonsterData, !busy, onMonsterDataChanged)
                                },
                                {
                                    AppSettingSwitchRow(stringResource(R.string.battle_save_log), Icons.Filled.Save,
                                        saveBattleLog, !busy, onSaveBattleLogChanged)
                                },
                            )
                            AppSettingGroup(
                                { FacePresenceSetting(faceAutoStart, !busy, onFaceAutoStartChanged) },
                                { BackgroundFaceSetting(backgroundFace, !busy && faceAutoStart,
                                    notificationsEnabled || overlayEnabled, onBackgroundFaceChanged) },
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                    item("appearance") {
                        SettingsSection(R.string.app_appearance) {
                            AppSettingGroup(
                                {
                                    AppSettingChoiceRow(stringResource(R.string.app_language), language.title, Icons.Filled.Language, !busy) { languagePickerOpen = true }
                                },
                                {
                                    AppSettingChoiceRow(stringResource(R.string.app_theme), appearance.mode.title,
                                        Icons.Filled.Palette, !busy) { onPageChanged(SettingsPage.Theme) }
                                },
                            )
                        }
                    }
                    item("other") {
                        SettingsSection(R.string.settings_other) {
                            AppSettingGroup(
                                {
                                    AppSettingChoiceRow(stringResource(R.string.disclaimer_title), null, Icons.Outlined.Description, !busy) {
                                        onPageChanged(SettingsPage.Disclaimer)
                                    }
                                },
                                {
                                    AppSettingChoiceRow(stringResource(R.string.about_title), null, Icons.Outlined.Info, !busy) {
                                        onPageChanged(SettingsPage.About)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (sitePickerOpen) AppSettingsChoiceDialog(
        title = stringResource(R.string.app_site),
        choices = listOf(AppSettingsChoice(stringResource(R.string.app_main_site), "hentaiverse.org"), AppSettingsChoice(stringResource(R.string.app_alt_site), "alt.hentaiverse.org")),
        selected = if (siteIsAlt) 1 else 0,
        busy = busy,
        onDismiss = { sitePickerOpen = false },
        onSelect = { index -> sitePickerOpen = false; if ((index == 1) != siteIsAlt) onSiteChanged(index == 1) },
    )
    if (languagePickerOpen) LanguageDialog(language, busy, onLanguageChanged) { languagePickerOpen = false }
    if (signOutOpen) AlertDialog(
        onDismissRequest = { signOutOpen = false },
        title = { Text(stringResource(R.string.app_sign_out_question)) },
        text = { Text(accountLabel) },
        confirmButton = { TextButton(onClick = { signOutOpen = false; onSignOut() }, enabled = !busy) { Text(stringResource(R.string.app_sign_out)) } },
        dismissButton = { TextButton(onClick = { signOutOpen = false }) { Text(stringResource(R.string.app_cancel)) } },
    )
}

/** 按页面隔离设置子页状态，转场进度由外层保存。
 * @param target 当前设置页面。@param content 该页面的界面内容。
 * @return Unit。Callers: AppSettingsScreen。
 */
@Composable
private fun SettingsDestination(target: SettingsPage, content: @Composable (SettingsPage) -> Unit) {
    key(target) { content(target) }
}

internal val PreferenceSpacing = 4.dp

/** 将设置首页的标题和控件放在同一个列表项内，保持分组间距一致。
 * @param title 分组标题资源 ID。
 * @param content 分组内按顺序排列的卡片或设置组。
 * @return [Unit]，呈现带无障碍标题的设置分组。Callers: AppSettingsScreen。
 */
@Composable
private fun SettingsSection(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(PreferenceSpacing)) {
        AppSettingsHeading(stringResource(title), Modifier.padding(start = 12.dp))
        content()
    }
}

/** 显示应用设置和游戏偏好的分组标题，并标记无障碍标题语义。
 * @param title [String]，当前语言的分组名称。
 * @param modifier [Modifier]，调整标题在分组内的位置。
 * @return [Unit]，在对应分组前显示标题。
 * Callers: AppSettingsScreen.kt:SettingsSection、GameSettingsScreen.kt:GameSettingsScreen、ProxySettingsScreen.kt:ProxySettingsScreen。
 */
@Composable
internal fun AppSettingsHeading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.padding(horizontal = 4.dp, vertical = 6.dp).semantics { heading() },
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

/** 根据条目在组中的位置为外侧和相邻边设置圆角。
 * @param index [Int]，从零开始的条目位置。
 * @param count [Int]，本组的条目总数。
 * @return [RoundedCornerShape]，用于条目背景和点击反馈的裁剪形状。
 * Callers: AppSettingsScreen.kt:AppSettingCard、GameSettingsScreen.kt:SettingsNavigationRow、SettingsSwitch、SettingsChoiceSheet。
 */
internal fun preferenceShape(index: Int, count: Int): RoundedCornerShape {
    val top = if (index == 0) 22.dp else 5.dp
    val bottom = if (index == count - 1) 22.dp else 5.dp
    return RoundedCornerShape(top, top, bottom, bottom)
}

/** 为单独的设置、表单或组内条目提供独立的背景和圆角。
 * @param index [Int]，条目在组内从零开始的位置。
 * @param count [Int]，组内条目数，独立卡片为一项。
 * @param content 组合函数 `() -> Unit`，卡片内的控件。
 * @return [Unit]，显示占满可用宽度的设置卡片。
 * Callers: AppSettingsScreen.kt:AppSettingsScreen、AppSettingGroup、ProxySettingsScreen.kt:ProxySettingsScreen。
 */
@Composable
internal fun AppSettingCard(index: Int = 0, count: Int = 1, content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = preferenceShape(index, count),
        color = MaterialTheme.colorScheme.surfaceContainerLow, content = content)
}

/** 按顺序排列同组设置，在条目之间露出页面背景。
 * @param rows 可变数量的组合函数 `() -> Unit`，每项提供一行设置控件。
 * @param modifier [Modifier]，控制整组在页面中的位置。
 * @return [Unit]，显示自动计算首尾圆角的设置组。
 * Callers: AppSettingsScreen.kt:AppSettingsScreen、AboutScreen.kt:AboutScreen。
 */
@Composable
internal fun AppSettingGroup(vararg rows: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(PreferenceSpacing)) {
        rows.forEachIndexed { index, row -> AppSettingCard(index, rows.size, row) }
    }
}

/** 对齐游戏偏好和应用设置的主色图标、文字与行尾控件。
 * @param icon [ImageVector]，标识当前设置的功能图标。
 * @param modifier [Modifier]，整行使用的交互和无障碍修饰符。
 * @param content 组合函数 `RowScope.() -> Unit`，图标右侧的文字和控件。
 * @return [Unit]，显示最小高度为 64 dp 的设置行。
 * Callers: AppSettingsScreen.kt:AppSettingsScreen、AppSettingSwitchRow、AppSettingChoiceRow、GameSettingsScreen.kt:SettingsNavigationRow。
 */
@Composable
internal fun PreferenceRow(icon: ImageVector, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
        content()
    }
}

/** 将整行作为开关的单个无障碍操作目标。
 * @param title [String]，设置名称。
 * @param icon [ImageVector]，行首功能图标。
 * @param checked [Boolean]，当前选中状态。
 * @param enabled [Boolean]，是否允许切换。
 * @param onChange (Boolean) -> Unit，提交用户选择的开关状态。
 * @return [Unit]，显示带文字和图标的开关。
 * Callers: AppSettingsScreen.kt:AppSettingsScreen、ThemeScreen.kt:ThemeScreen、ProxySettingsScreen.kt:ProxySettingsScreen、
 * AboutScreen.kt:AboutScreen、BattleFacePresence.kt:FacePresenceSetting and BackgroundFaceSetting。
 */
@Composable
internal fun AppSettingSwitchRow(title: String, icon: ImageVector, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    PreferenceRow(icon, Modifier.toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** 显示可打开的设置项及其当前值。
 * @param title [String]，设置名称。
 * @param value [String]?，当前值、地址或不可用原因，空值时仅显示标题。
 * @param icon [ImageVector]，行首功能图标。
 * @param enabled [Boolean]，是否允许打开此项。
 * @param trailingIcon [ImageVector]，行尾的导航或外部链接图标。
 * @param action 可选的独立行尾操作，类型为 Composable () -> Unit。
 * @param onClick () -> Unit，打开该设置的操作。
 * @return [Unit]，显示可整行点击的设置项。
 * Callers: AppSettingsScreen.kt:AppSettingsScreen、AboutScreen.kt:AboutScreen。
 */
@Composable
internal fun AppSettingChoiceRow(title: String, value: String?, icon: ImageVector, enabled: Boolean,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    action: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    PreferenceRow(icon, Modifier.clickable(enabled = enabled, onClick = onClick)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        action?.invoke()
        Icon(trailingIcon, null, Modifier.size(20.dp), tint = colors.onSurfaceVariant)
    }
}

/** Shows an inline action that becomes a repeatable latency reading.
 * @param latency Long? milliseconds, null before testing and negative on failure.
 * @param testing Boolean indicating an active request. @param enabled Boolean allowing interaction.
 * @param onTest () -> Unit starting a measurement. @return Unit. Callers: AppSettingsScreen.
 */
@Composable
private fun SiteLatencyButton(latency: Long?, testing: Boolean, enabled: Boolean, onTest: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .5f
    val label = when {
        testing -> stringResource(R.string.site_testing)
        latency == null -> stringResource(R.string.site_test)
        latency < 0 -> stringResource(R.string.site_failed)
        else -> stringResource(R.string.site_latency, latency)
    }
    val tint = when {
        testing || latency == null -> colors.primary
        latency < 0 -> colors.error
        latency < 600 -> if (dark) Color(0xFF80DEA0) else Color(0xFF146C39)
        else -> if (dark) Color(0xFFFFD65A) else Color(0xFF805B00)
    }
    TextButton(onClick = onTest, enabled = enabled && !testing,
        modifier = Modifier.widthIn(min = 72.dp).semantics { liveRegion = LiveRegionMode.Polite },
        colors = ButtonDefaults.textButtonColors(contentColor = tint, containerColor = tint.copy(alpha = .09f)),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
        Text(label, maxLines = 1)
    }
}

private data class AppSettingsChoice(val title: String, val detail: String = "")

@Composable
private fun AppSettingsChoiceDialog(
    title: String,
    choices: List<AppSettingsChoice>,
    selected: Int,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).selectableGroup()) {
                items(choices.size) { index ->
                    val choice = choices[index]
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .selectable(selected = selected == index, enabled = !busy, role = Role.RadioButton,
                            onClick = { onSelect(index) }).padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RadioButton(selected = selected == index, onClick = null, enabled = !busy)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(choice.title, style = MaterialTheme.typography.bodyLarge)
                            if (choice.detail.isNotBlank()) Text(choice.detail, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.app_cancel)) } },
    )
}

internal val AppThemeMode.title: String
    @Composable get() = when (this) {
        AppThemeMode.System -> stringResource(R.string.app_system)
        AppThemeMode.Light -> stringResource(R.string.app_light)
        AppThemeMode.Dark -> stringResource(R.string.app_dark)
    }

/** Shared endonym list for the login and settings pages.
 * @param language AppLanguage currently selected. @param busy Boolean locking selection during submission.
 * @param onLanguageChanged (AppLanguage) -> Unit applying the new locale. @param onDismiss () -> Unit closing the list.
 * @return Unit. Callers: LoginScreen, AppSettingsScreen.
 */
@Composable
internal fun LanguageDialog(language: AppLanguage, busy: Boolean, onLanguageChanged: (AppLanguage) -> Unit, onDismiss: () -> Unit) {
    AppSettingsChoiceDialog(
        title = stringResource(R.string.app_language),
        choices = AppLanguage.entries.map { AppSettingsChoice(it.title) },
        selected = AppLanguage.entries.indexOf(language),
        busy = busy,
        onDismiss = onDismiss,
        onSelect = { index ->
            onDismiss()
            if (AppLanguage.entries[index] != language) onLanguageChanged(AppLanguage.entries[index])
        },
    )
}

private val AppLanguage.title: String
    @Composable get() = when (this) {
        AppLanguage.System -> stringResource(R.string.app_system)
        AppLanguage.English -> stringResource(R.string.app_english)
        AppLanguage.SimplifiedChinese -> "简体中文"
        AppLanguage.Taiwan -> "繁體中文（台灣）"
        AppLanguage.HongKong -> "繁體中文（香港）"
        AppLanguage.Japanese -> "日本語"
        AppLanguage.Korean -> "한국어"
    }
