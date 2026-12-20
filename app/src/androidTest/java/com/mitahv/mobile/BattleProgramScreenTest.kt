package com.mitahv.mobile

import android.app.Activity
import android.view.MotionEvent
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.core.app.ActivityOptionsCompat
import java.io.File
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.*
import com.mitahv.mobile.i18n.ProvideGameTextScope
import com.mitahv.mobile.i18n.ProvideLocalizedText
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.model.*
import androidx.compose.runtime.mutableStateOf
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** Creates a fully tagged potion and attack fixture for the battle editor and overlay instrumentation tests.
 * @param name Display name to store in the fixture library.
 * @return An independent [BattleProgram]. Callers: BattleProgramScreenTest and FloatingBattleOverlayTest.
 */
internal fun potionAndAttackFixture(name: String) = BattleProgram(UUID.randomUUID().toString(), name, listOf(
    RuleBlock(conditions = listOf(Predicate()), move = Move.Item, choice = "Health Potion"), RuleBlock()),
    worldTags = setOf(HvWorld.Persistent), buildTags = setOf("OneHandedMage"), sceneTags = setOf(BattleScene.General))

@RunWith(AndroidJUnit4::class)
class BattleProgramScreenTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val context = instrument.targetContext

    /** 打开独立的测试配置库。@param name String 测试文件名。@return BattleProgramLibrary 测试库。
     * Callers: BattleProgramScreenTest 的配置编辑、导入与选择测试。
     */
    private fun testLibrary(name: String) = BattleProgramLibrary(context.getSharedPreferences(name, android.content.Context.MODE_PRIVATE))

    /**
     * Checks the order of battle settings, navigation to the library, and saving monster visibility.
     * Parameters: None.
     * @return [Unit]. Fails if the group or its controls are misplaced, or Back leaves settings.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun battleSettingsGroupOpensConfigurationsAndReturnsToTheRoundSwitch() {
        val filename = "battle-settings-ui-${UUID.randomUUID()}.db"
        val preferences = AppPreferences(context)
        val initialVisibility = preferences.showBattleMonsterData
        try {
            testLibrary(filename)[filename, HvWorld.Isekai].let { library ->
                val autoNext = mutableStateOf(false)
                val overlay = mutableStateOf(false)
                val showMonsters = mutableStateOf(initialVisibility)
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    lateinit var resources: android.content.res.Resources
                    scenario.onActivity { activity ->
                        resources = activity.resources
                        activity.setContent {
                            ProvideLocalizedText {
                                MaterialTheme {
                                    val page = androidx.compose.runtime.remember { mutableStateOf(SettingsPage.Home) }
                                    AppSettingsScreen(
                                        updates = androidx.compose.runtime.remember { AppUpdates(activity.application) }, checkUpdates = {},
                                        page = page.value, onPageChanged = { page.value = it },
                                        settingsList = androidx.compose.foundation.lazy.rememberLazyListState(),
                                        showBack = true, configLibrary = library,
                                        siteIsAlt = false, measureSite = { 120L }, onSiteChanged = {}, proxy = AppProxySettings(), onSaveProxy = {},
                                        autoNextRound = autoNext.value,
                                        showMonsterData = showMonsters.value, onMonsterDataChanged = {
                                            showMonsters.value = it
                                            preferences.showBattleMonsterData = it
                                        },
                                        overlayEnabled = overlay.value, onOverlayChanged = { overlay.value = it },
                                        notificationsEnabled = false, onNotificationsChanged = {},
                                        onAutoNextRoundChanged = { autoNext.value = it }, appearance = AppAppearance(),
                                        onThemeChanged = {}, language = AppLanguage.System, onLanguageChanged = {},
                                        accountLabel = "fixture",
                                        onSignOut = {}, onBack = { fail("Back should return to settings") },
                                    )
                                }
                            }
                        }
                    }
                    val heading = resources.getString(R.string.hv_settings_battle)
                    val configurations = resources.getString(R.string.block_title)
                    val roundSwitch = resources.getString(R.string.battle_auto_next_round)
                    val overlaySwitch = resources.getString(R.string.battle_overlay_setting)
                    // 通知组排在战斗组前面，小屏需要先滚动到战斗控件。
                    find(resources.getString(R.string.app_settings))
                    revealBattleSetting(overlaySwitch)
                    val bounds = listOf(heading, configurations, roundSwitch, overlaySwitch).map { label ->
                        android.graphics.Rect().also(find(label)::getBoundsInScreen)
                    }
                    assertTrue("Expected battle heading, configurations, round switch and overlay switch: $bounds",
                        bounds.zipWithNext().all { (before, after) -> before.bottom <= after.top })
                    click(roundSwitch)
                    await { autoNext.value }
                    click(overlaySwitch)
                    await { overlay.value }
                    assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any { it.text == resources.getString(R.string.binding_title) })
                    click(configurations)
                    click(resources.getString(R.string.binding_title))
                    find(resources.getString(R.string.binding_select_persona))
                    instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                    find(resources.getString(R.string.block_new))
                    find(configurations)
                    instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                    find(resources.getString(R.string.app_settings))
                    find(heading)
                    assertTrue(generateSequence(find(roundSwitch)) { it.parent }.any { it.isChecked })
                    val monsterSwitch = resources.getString(R.string.battle_monster_display)
                    revealBattleSetting(monsterSwitch)
                    click(monsterSwitch)
                    await { showMonsters.value != initialVisibility }
                    assertEquals(!initialVisibility, AppPreferences(context).showBattleMonsterData)
                }
            }
        } finally {
            preferences.showBattleMonsterData = initialVisibility
            context.deleteSharedPreferences(filename)
        }
    }

    /** 小幅滚动设置页，让待点击项和相邻控件同时留在视口中。
     * @param label 目标开关的本地化名称。
     * @return Unit，找不到目标时测试失败。Callers: battleSettingsGroupOpensConfigurationsAndReturnsToTheRoundSwitch。
     */
    private fun revealBattleSetting(label: String) {
        val automation = instrument.uiAutomation
        await({ "Missing setting '$label'" }) {
            automation.waitForIdle(150, 1500)
            if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val root = automation.rootInActiveWindow ?: return@await false
            if (flattened(root).any { it.isVisibleToUser && it.text?.toString() == label }) return@await true
            val list = flattened(root).firstOrNull { it.isScrollable } ?: return@await false
            val bounds = android.graphics.Rect().also(list::getBoundsInScreen)
            val x = bounds.centerX()
            val start = bounds.centerY() + bounds.height() / 4
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(
                "input swipe $x $start $x ${bounds.centerY()} 350")).use { it.readBytes() }
            false
        }
    }

    /** Chooses the required world, build and scene before saving. No inputs. Returns Unit.
     * Callers: backOnlyConfirmsRealUnsavedChanges, createRenameAndDeleteSavedPrograms and sharedConditionsUseDraftVariables.
     */
    private fun chooseTags() {
        val builds = context.resources.getStringArray(R.array.tactic_builds)
        val isekai = if (context.resources.configuration.locales[0].language == "zh") "异世界" else "Isekai"
        find(context.getString(R.string.block_tags))
        val staff = builds[BattleEquipment.builds.indexOf("Staff") + 1]
        val general = context.getString(R.string.block_scene_general)
        for (label in listOf(isekai, staff, general)) {
            click(label)
            await({ "Tag not selected: $label" }) { checked(label) }
        }
        find(context.getString(R.string.block_save))
    }

    /** Checks that the row grows and shrinks without reversing direction or overshooting.
     * No inputs. Returns Unit. Callers: AndroidJUnit4.
     */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test fun togglingProgramTagsExpandsAndRestoresRowWidth() {
        val draft = mutableStateOf(BattleProgram("test", "Tags", emptyList()))
        val widths = java.util.concurrent.CopyOnWriteArrayList<Int>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                ProvideLocalizedText {
                    MaterialExpressiveTheme {
                        // Measure the full row so even a one-frame change is observable at any screen width.
                        Box(Modifier.safeDrawingPadding().horizontalScroll(rememberScrollState())
                            .onSizeChanged { widths.add(it.width) }) {
                            ProgramFieldEditor(draft.value, ProgramField.Scene, missing = false) { update ->
                                draft.value = update(draft.value)
                            }
                        }
                    }
                }
            } }
            val general = context.getString(R.string.block_scene_general)
            find(general)
            val initial = widths.last()
            for (selected in listOf(true, false)) {
                val start = widths.lastIndex
                click(general)
                await { checked(general) == selected }
                instrument.uiAutomation.waitForIdle(350, 5000)
                val frames = widths.drop(start)
                assertTrue("Tag widths with selected=$selected: $frames", frames.zipWithNext().all { (a, b) ->
                    if (selected) a <= b else a >= b
                })
                if (selected) assertTrue(frames.last() > initial) else assertEquals(initial, frames.last())
            }
        }
    }

    /** Creates a rule, variable and shared condition in one draft and tests both execution outcomes.
     * No inputs. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun sharedConditionsUseDraftVariables() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                val save = context.getString(R.string.block_save)
                val ok = context.getString(R.string.block_ok)
                val variable = "Enabled"
                val addVariable = context.getString(R.string.rule_add_variable)
                val addGuard = context.getString(R.string.rule_add_guard)
                click(context.getString(R.string.block_new))
                click(context.getString(R.string.block_add))
                click(context.getString(R.string.block_attack))
                find(context.getString(R.string.block_rule, 1))
                click(save)
                val label = context.getString(R.string.tactic_build)
                find(context.getString(R.string.block_tag_required, label))
                chooseTags()
                assertTrue(library.programs.isEmpty())
                click(context.getString(R.string.flow_back_canvas))
                click(context.getString(R.string.flow_shared))
                click(addVariable)
                find(context.getString(R.string.rule_var_name))
                val args = android.os.Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, variable)
                }
                await {
                    flattened(instrument.uiAutomation.rootInActiveWindow).firstOrNull { it.isEditable && it.isVisibleToUser }
                        ?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) == true
                }
                click(context.getString(R.string.rule_set_value))
                find(context.getString(R.string.rule_replace))
                click(ok)
                find(context.getString(R.string.rule_variables, 1))
                click(addGuard)
                find(context.getString(R.string.rule_builder))
                click(context.resources.getStringArray(R.array.rule_categories).last())
                click(variable)
                click(ok)
                find(namedAction(R.string.rule_variable_used, variable))
                assertTrue(library.programs.isEmpty())
                click(save)
                await { library.programs.size == 1 }
                val saved = testLibrary(account)[account, HvWorld.Isekai].programs.single()
                val shared = saved.variables.getValue("")
                assertEquals(variable, shared.values.single().name)
                assertEquals(TacticExpr.Field(variable), shared.guards.single())
                val page = BattlePage("fixture", emptyList(), listOf(BattleEnemy(7, "Fixture", "1", 1f, targetable = true)),
                    emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f, controls = listOf(BattleControl("attack", true)))
                assertEquals(RuleTurn.NoAction, saved.next(page))
                find(namedAction(R.string.block_apply, saved.name))
                click(saved.name)
                click(context.getString(R.string.flow_shared))
                click(context.getString(R.string.block_remove_condition))
                click(namedAction(R.string.block_remove, variable))
                await { flattened(instrument.uiAutomation.rootInActiveWindow).none {
                    it.text?.toString() == context.getString(R.string.rule_variables, 1)
                } }
                click(save)
                await { library.programs.single().variables.isEmpty() }
                assertEquals(RuleTurn.Submit(BattleAction("attack", 7)), library.programs.single().next(page))
            }
        } finally {
            context.deleteSharedPreferences(account)
        }
    }

    /** Checks unmodified new and saved programs, undone edits and genuinely unsaved changes.
     * No inputs. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun backOnlyConfirmsRealUnsavedChanges() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                val back = context.getString(R.string.app_back)
                val new = context.getString(R.string.block_new)
                val save = context.getString(R.string.block_save)
                click(new)
                find(context.getString(R.string.block_add))
                val scene = context.getString(R.string.block_scene_tags)
                click(save)
                find(context.getString(R.string.block_tags))
                find(context.getString(R.string.block_tag_required, scene))
                assertTrue(library.programs.isEmpty())
                click(back)
                click(back)
                find(context.getString(R.string.block_title))
                assertTrue(library.programs.isEmpty())
                click(new)
                click(context.getString(R.string.block_tags))
                chooseTags()
                click(back)
                click(back)
                find(context.getString(R.string.block_discard))
                click(context.getString(R.string.app_cancel))
                assertTrue(library.programs.isEmpty())
                click(save)
                await { library.programs.size == 1 }
                val program = library.programs.single()
                assertEquals(setOf(HvWorld.Isekai), program.worldTags)
                assertEquals(setOf("Staff"), program.buildTags)
                assertEquals(setOf(BattleScene.General), program.sceneTags)
                val name = program.name
                find(namedAction(R.string.block_apply, name))
                click(name)
                find(save)
                click(context.getString(R.string.block_tags))
                val sceneTitle = context.getString(R.string.block_scene_tags)
                find(sceneTitle)
                click(context.getString(R.string.block_scene_general))
                find(sceneTitle)
                click(save)
                find(context.getString(R.string.block_tag_required, sceneTitle))
                assertEquals(program, library.programs.single())
                click(back)
                click(back)
                find(context.getString(R.string.block_discard))
                click(context.getString(R.string.app_cancel))
                click(context.getString(R.string.block_tags))
                click(context.getString(R.string.block_scene_general))
                find(save)
                click(back)
                click(back)
                find(new)
                click(name)
                click(context.getString(R.string.block_add))
                click(context.getString(R.string.block_attack))
                find(save)
                click(back)
                find(context.getString(R.string.block_discard))
                click(context.getString(R.string.app_cancel))
                click(context.getString(R.string.block_order, 1))
                click(context.getString(R.string.block_remove))
                find(context.getString(R.string.block_add))
                click(back)
                find(new)
            }
        } finally {
            context.deleteSharedPreferences(account)
        }
    }

    /** Keeps creation and automatic matching available while the configuration list scrolls.
     * No inputs. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun libraryActionsStayPinnedWhileConfigurationsScroll() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val names = (0 until 24).map { "Pinned $it" }
        names.forEach { library.save(potionAndAttackFixture(it)) }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                val new = context.getString(R.string.block_new)
                val autoMatch = context.getString(R.string.binding_title)
                val resume = context.getString(R.string.rule_resume_auto)
                val tag = context.getString(R.string.block_scene_general)
                val card = generateSequence(find(names.first())) { it.parent }.first { it.isClickable }
                assertEquals(card, generateSequence(find(tag)) { it.parent }.first { it.isClickable })
                click(tag)
                find(context.getString(R.string.block_rule, 1))
                click(context.getString(R.string.app_back))
                fun buttonBounds(label: String) = android.graphics.Rect().also { bounds ->
                    generateSequence(find(label)) { it.parent }.first { it.isClickable }.getBoundsInScreen(bounds)
                }
                val matchBounds = buttonBounds(autoMatch)
                click(namedAction(R.string.block_apply, names.first()))
                assertEquals(matchBounds, buttonBounds(resume))
                val list = generateSequence(find(names.first())) { it.parent }.first { it.isScrollable }
                assertTrue("Configuration list should scroll", list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))
                await {
                    val visible = instrument.uiAutomation.rootInActiveWindow?.let { root ->
                        flattened(root).filter { it.isVisibleToUser }.mapNotNull { it.text?.toString() }.toSet()
                    }.orEmpty()
                    names.first() !in visible && new in visible && autoMatch !in visible && resume in visible
                }
                click(resume)
                await { library.manualId == null }
                find(new)
                assertEquals(matchBounds, buttonBounds(autoMatch))
                click(autoMatch)
                find(context.getString(R.string.binding_select_persona))
                instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                click(new)
                find(context.getString(R.string.block_add))
            }
        } finally {
            context.deleteSharedPreferences(account)
        }
    }

    /** Creates two programs and manages them by name, including cancelling a removal and deleting the active one.
     * No inputs. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun createRenameAndDeleteSavedPrograms() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        /** Adds [move] (Move) to the saved program [name] (String). Returns Unit. Callers: createRenameAndDeleteSavedPrograms. */
        fun addRule(name: String, move: Move) {
            // The draft's editable name can still be visible while the library is recomposing.
            find(namedAction(R.string.block_apply, name))
            click(name)
            click(context.getString(R.string.block_add))
            click(context.getString(move.label))
            find(context.getString(R.string.block_rule, 1))
            click(context.getString(R.string.block_save))
            find(context.getString(R.string.block_title))
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                val new = context.getString(R.string.block_new)
                val save = context.getString(R.string.block_save)
                val remove = context.getString(R.string.block_remove)
                val empty = context.getString(R.string.block_empty)
                find(empty)
                click(new)
                click(context.getString(R.string.block_tags))
                chooseTags()
                click(save)
                await { library.programs.size == 1 }
                val firstName = library.programs.single().name
                assertTrue(library.programs.single().blocks.isEmpty())
                val applyButton = find(namedAction(R.string.block_apply, firstName))
                // The disabled Apply control is nested in the enabled editor card.
                val applyControl = generateSequence(applyButton) { it.parent }.first { !it.isEnabled || it.isClickable }
                assertFalse("Empty program must have a disabled Apply control: $applyControl", applyControl.isEnabled)
                addRule(firstName, Move.Attack)
                val first = library.programs.single()
                assertNull(library.forBattle(null, null))
                click(namedAction(R.string.block_apply, firstName))
                await { library.manualId == first.id }
                click(new)
                click(context.getString(R.string.block_tags))
                chooseTags()
                click(save)
                await { library.programs.size == 2 }
                val secondName = library.programs.last().name
                assertTrue(library.programs.last().blocks.isEmpty())
                addRule(secondName, Move.Defend)
                val second = library.programs.last()
                assertEquals(first, library.forBattle(null, null))
                click(namedAction(R.string.block_apply, secondName))
                await { library.forBattle(null, null) == second }
                assertEquals(second, testLibrary(account)[account, HvWorld.Isekai].forBattle(null, null))
                assertEquals(listOf(Move.Defend), second.blocks.map { it.move })
                find(namedAction(R.string.block_apply, firstName))
                val applied = find(namedAction(R.string.block_applied, secondName))
                assertEquals(generateSequence(find(secondName)) { it.parent }.first { it.isClickable },
                    generateSequence(applied) { it.parent }.first { it.isClickable })

                click(context.getString(R.string.block_options, first.name))
                click(context.getString(R.string.block_rename))
                find(context.getString(R.string.block_name))
                val args = android.os.Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Daily")
                }
                await {
                    instrument.uiAutomation.rootInActiveWindow?.let { root ->
                        flattened(root).firstOrNull { it.isEditable && it.isVisibleToUser }
                            ?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    } == true
                }
                click(save)
                await { library.programs.first() == first.copy(name = "Daily") }
                assertEquals(second, library.forBattle(null, null))
                find(second.name)

                click(context.getString(R.string.block_options, "Daily"))
                click(context.getString(R.string.block_remove))
                find(context.getString(R.string.block_delete_program, "Daily"))
                click(context.getString(R.string.app_cancel))
                find("Daily")
                assertEquals(2, library.programs.size)
                click(context.getString(R.string.block_options, "Daily"))
                click(context.getString(R.string.block_remove))
                find(context.getString(R.string.block_delete_program, "Daily"))
                click(remove)
                await { library.forBattle(null, null) == second && library.programs == listOf(second) }
                click(context.getString(R.string.block_options, second.name))
                click(context.getString(R.string.block_remove))
                find(context.getString(R.string.block_delete_program, second.name))
                click(remove)
                find(empty)
                find(new)
                assertNull(testLibrary(account)[account, HvWorld.Isekai].manualId)
                assertTrue(testLibrary(account)[account, HvWorld.Isekai].programs.isEmpty())
            }
        } finally {
            context.deleteSharedPreferences(account)
        }
    }

    /** 验证导入一次即可跨世界共享，手动选择和自动匹配各自持久化，编辑和删除同步生效。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun sharedProgramsAndIndependentSelections() {
        val file = UUID.randomUUID().toString()
        try {
            val shared = testLibrary(file)
            val first = shared[file, HvWorld.Persistent]
            val second = shared[file, HvWorld.Isekai]
            val a = BattleProgramFile.decode(BattleProgramFile.encode(potionAndAttackFixture("A")).inputStream())
            val b = potionAndAttackFixture("B")
            val cell = BindingScope(BattleSlot(1, 1), BattleScene.Arena)
            first.save(a)
            assertEquals(a, second.programs.single())
            second.save(b)
            first.saveBindings(mapOf(cell to a.id))
            second.saveBindings(mapOf(cell to b.id))
            first.applyManually(b.id)
            second.applyManually(a.id)
            val reopened = testLibrary(file)
            val persistent = reopened[file, HvWorld.Persistent]
            val isekai = reopened[file, HvWorld.Isekai]
            assertEquals(b, persistent.forBattle(cell.slot, cell.scene))
            assertEquals(a, isekai.forBattle(cell.slot, cell.scene))
            persistent.applyManually(null)
            assertEquals(a, persistent.forBattle(cell.slot, cell.scene))
            assertEquals(a.id, isekai.manualId)
            val renamed = a.copy(name = "A2")
            persistent.save(renamed)
            assertEquals(renamed, isekai.manualProgram)
            isekai.remove(a.id)
            assertNull(isekai.manualId)
            assertNull(persistent.forBattle(cell.slot, cell.scene))
            assertEquals(b, isekai.forBattle(cell.slot, cell.scene))
            persistent.applyManually(b.id)
            isekai.save(b.copy(blocks = emptyList()))
            val saved = testLibrary(file)
            for (world in HvWorld.entries) {
                assertNull(saved[file, world].manualId)
                assertTrue(saved[file, world].bindings.isEmpty())
                assertTrue(saved[file, world].programs.single().blocks.isEmpty())
            }
        } finally { context.deleteSharedPreferences(file) }
    }

    /** 恢复两个同名、同编号但规则不同的备份，验证重复恢复保持选择和配置数量稳定。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun repeatedRestorePreservesConflictingPrograms() {
        val file = UUID.randomUUID().toString()
        try {
            val shared = testLibrary(file)
            val original = potionAndAttackFixture("Strategy")
            val changed = original.copy(blocks = listOf(RuleBlock(move = Move.Wait)))
            val cell = BindingScope(BattleSlot(2, 1), BattleScene.Arena)
            val choices = mapOf(HvWorld.Persistent to ProgramBackup(listOf(original), emptyMap(), original.id),
                HvWorld.Isekai to ProgramBackup(listOf(changed), mapOf(cell to changed.id), null))
            shared.restore(file, choices)
            val alternate = shared[file, HvWorld.Isekai].bindings.getValue(cell)
            assertNotEquals(original.id, alternate)
            val restarted = testLibrary(file)
            restarted.restore(file, choices)
            restarted.restore(file, choices.filterKeys { it == HvWorld.Isekai })
            assertEquals(listOf("Strategy", "Strategy (2)"), restarted.programs.map { it.name })
            assertEquals(original, restarted[file, HvWorld.Persistent].manualProgram)
            assertEquals(alternate, restarted[file, HvWorld.Isekai].bindings[cell])
            assertEquals(Move.Wait, restarted[file, HvWorld.Isekai].forBattle(cell.slot, cell.scene)?.blocks?.single()?.move)
        } finally { context.deleteSharedPreferences(file) }
    }

    /** 相同人格、套装和场景在不同账号下独立匹配，手动覆盖、恢复和重启互不干扰。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun accountSelectionsStayIndependent() {
        val file = UUID.randomUUID().toString()
        try {
            val library = testLibrary(file)
            val world = HvWorld.Persistent
            val first = library["first", world]
            val second = library["second", world]
            val a = potionAndAttackFixture("A")
            val b = potionAndAttackFixture("B")
            val cell = BindingScope(BattleSlot(1, 1), BattleScene.Arena)
            first.save(a)
            first.save(b)
            first.saveBindings(mapOf(cell to a.id))
            first.applyManually(b.id)
            assertEquals(listOf(a, b), second.programs)
            assertNull(second.forBattle(cell.slot, cell.scene))
            second.saveBindings(mapOf(cell to b.id))
            second.applyManually(a.id)
            val reopened = testLibrary(file)
            val left = reopened["first", world]
            val right = reopened["second", world]
            assertEquals(b, left.forBattle(cell.slot, cell.scene))
            assertEquals(a, right.forBattle(cell.slot, cell.scene))
            left.applyManually(null)
            assertEquals(a, left.forBattle(cell.slot, cell.scene))
            assertEquals(a, right.manualProgram)
            right.applyManually(null)
            assertEquals(b, right.forBattle(cell.slot, cell.scene))
            reopened.restore("first", mapOf(world to ProgramBackup(listOf(a), emptyMap(), a.id)))
            val saved = testLibrary(file)
            assertEquals(a, saved["first", world].manualProgram)
            assertTrue(saved["first", world].bindings.isEmpty())
            assertNull(saved["second", world].manualId)
            assertEquals(b, saved["second", world].forBattle(cell.slot, cell.scene))
            assertNull(saved["first", HvWorld.Isekai].forBattle(cell.slot, cell.scene))
        } finally { context.deleteSharedPreferences(file) }
    }

    /** 多账号首次升级合并相同导入，保留同名异规则，切换账号重新打开时不再加载源文件。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun accountsShareMigratedLibrary() {
        val member = UUID.randomUUID().toString()
        val other = UUID.randomUUID().toString()
        val names = listOf("battle-blocks-$member-Persistent", "battle-blocks-$other-Persistent", "battle-blocks-$other-Isekai")
        val folder = java.io.File(context.cacheDir, member)
        val root = java.io.File(folder, "shared_prefs")
        check(root.mkdirs())
        val isolated = object : android.content.ContextWrapper(context) {
            /** 提供隔离目录。无参数。@return File 测试根目录。Callers: openBattlePrograms。 */
            override fun getDataDir() = folder
            /** 隔离共享库。@param name String 文件名。@param mode Int 访问模式。
             * @return SharedPreferences 测试文件。Callers: openBattlePrograms、migratePrograms。
             */
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences(if (name == "battle-program-library") member else name, mode)
        }
        try {
            val a = potionAndAttackFixture("same")
            val b = a.copy(blocks = listOf(RuleBlock(move = Move.Wait)))
            val copy = BattleProgramFile.decode(BattleProgramFile.encode(a).inputStream())
            val cell = BindingScope(BattleSlot(1, 1), BattleScene.Arena)
            for ((name, program) in names.zip(listOf(a, b, copy))) {
                check(java.io.File(root, "$name.xml").createNewFile())
                context.getSharedPreferences(name, 0).edit().putString("programs", org.json.JSONArray().put(program.record()).toString())
                    .putString("sceneBindings", mapOf(cell to program.id).bindingRecords().toString())
                    .putString("manual", program.id).apply()
            }
            val first = openBattlePrograms(isolated, member)
            val active = first[member, HvWorld.Persistent]
            assertEquals(listOf("same", "same (2)"), active.programs.map { it.name })
            assertEquals(a, active.manualProgram)
            assertEquals(a.id, active.bindings[cell])
            assertNull(first[member, HvWorld.Isekai].manualId)
            assertTrue(first[member, HvWorld.Isekai].bindings.isEmpty())
            val alternative = active.programs.last()
            assertNotEquals(a.id, alternative.id)
            val switched = openBattlePrograms(isolated, other)
            assertEquals(alternative, switched[other, HvWorld.Persistent].manualProgram)
            assertEquals(alternative.id, switched[other, HvWorld.Persistent].bindings[cell])
            assertEquals(a, switched[other, HvWorld.Isekai].manualProgram)
            assertEquals(a.id, switched[other, HvWorld.Isekai].bindings[cell])
            switched[other, HvWorld.Isekai].remove(a.id)
            val again = openBattlePrograms(isolated, member)
            assertEquals(alternative, again[member, HvWorld.Persistent].programs.single())
            assertNull(again[member, HvWorld.Persistent].manualId)
            assertTrue(again[member, HvWorld.Persistent].bindings.isEmpty())
            assertNull(again[other, HvWorld.Isekai].manualId)
            assertEquals(alternative, again[other, HvWorld.Persistent].manualProgram)
        } finally {
            for (name in names) {
                context.deleteSharedPreferences(name)
                java.io.File(root, "$name.xml").delete()
            }
            context.deleteSharedPreferences(member)
            root.delete()
            folder.delete()
        }
    }


    /** Verifies independent persona, set and scene bindings with identical weapons, persisted manual override
     * and restoration after removal. No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun personaSetsSelectBySceneAndManualOverrideSurvivesReopening() {
        val account = UUID.randomUUID().toString()
        val store = testLibrary(account)[account, HvWorld.Persistent]
        try {
            val primary = BattleSlot(1, 1)
            val scopes = listOf(BindingScope(primary, BattleScene.Arena), BindingScope(primary, BattleScene.Item),
                BindingScope(BattleSlot(1, 2), BattleScene.Arena), BindingScope(BattleSlot(2, 1), BattleScene.Arena))
            val configs = scopes.indices.map { index -> potionAndAttackFixture("Strategy ${index + 1}").also(store::save) }
            val before = configs.map(BattleProgramFile::encode)
            store.saveBindings(scopes.zip(configs.map { it.id }).toMap())
            scopes.zip(configs).forEachIndexed { index, (scope, config) ->
                assertEquals(config, store.forBattle(scope.slot, scope.scene))
                assertArrayEquals(before[index], BattleProgramFile.encode(store.programs[index]))
            }
            val extra = BindingScope(BattleSlot(4, 5), BattleScene.Item)
            store.saveBindings(store.bindings + (extra to configs.first().id))
            assertEquals(configs.first(), store.forBattle(extra.slot, extra.scene))
            val changed = extra.copy(slot = BattleSlot(4, 6))
            store.saveBindings(store.bindings - extra + (changed to configs.first().id))
            assertNull(store.forBattle(extra.slot, extra.scene))
            assertEquals(configs.first(), store.forBattle(changed.slot, changed.scene))
            store.saveBindings(store.bindings - changed)
            val file = BattleProgramFile.encode(configs.first())
            val shared = org.json.JSONObject(file.toString(Charsets.UTF_8)).getJSONObject("program")
            assertEquals(setOf("name", "blocks", "variables", "worldTags", "buildTags", "sceneTags"), shared.keys().asSequence().toSet())
            val recipient = testLibrary(account + "-recipient")[account + "-recipient", HvWorld.Persistent]
            val imported = BattleProgramFile.decode(file.inputStream())
            recipient.save(imported)
            assertTrue(recipient.bindings.isEmpty())
            assertNull(recipient.forBattle(primary, BattleScene.Arena))
            recipient.applyManually(imported.id)
            assertEquals(imported, recipient.forBattle(null, BattleScene.Item))
            recipient.applyManually(null)
            recipient.saveBindings(mapOf(extra to imported.id))
            assertEquals(imported, recipient.forBattle(extra.slot, extra.scene))
            assertNull(store.forBattle(extra.slot, extra.scene))
            assertNull(store.forBattle(null, BattleScene.Arena))
            assertNull(store.forBattle(primary, null))
            store.applyManually(configs.last().id)
            val reopened = testLibrary(account)[account, HvWorld.Persistent]
            assertEquals(configs.last(), reopened.forBattle(null, BattleScene.Item))
            assertEquals(configs.last(), reopened.forBattle(primary, BattleScene.Item))
            reopened.applyManually(null)
            assertEquals(configs[1], reopened.forBattle(primary, BattleScene.Item))
            assertNull(reopened.forBattle(null, BattleScene.Item))
            reopened.applyManually(configs.first().id)
            reopened.remove(configs.first().id)
            assertNull(reopened.manualId)
            assertEquals(configs.last(), reopened.forBattle(BattleSlot(2, 1), BattleScene.Arena))
            assertNull(testLibrary(account)[account, HvWorld.Isekai].forBattle(BattleSlot(2, 1), BattleScene.Arena))

            // Reject an incomplete local record together with its selections, preserving other programs.
            reopened.applyManually(configs.last().id)
            val preferences = context.getSharedPreferences(account, android.content.Context.MODE_PRIVATE)
            val records = org.json.JSONArray(preferences.getString("programs", null))
            records.getJSONObject(records.length() - 1).remove("sceneTags")
            preferences.edit().putString("programs", records.toString()).apply()
            val valid = testLibrary(account)[account, HvWorld.Persistent]
            assertEquals(configs.subList(1, 3), valid.programs)
            assertNull(valid.manualId)
            assertTrue(configs.last().id !in valid.bindings.values)
            assertEquals(configs[1], valid.forBattle(primary, BattleScene.Item))
        } finally {
            context.deleteSharedPreferences(account)
            context.deleteSharedPreferences(account + "-recipient")
        }
    }

    /** Checks all three picker types with enough entries to trigger search in a general-purpose list.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun autoMatchUsesDirectChoiceEvenForLongLists() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val first = potionAndAttackFixture("Fire")
        library.save(first)
        (2..14).forEach { library.save(potionAndAttackFixture("Profile $it")) }
        val scope = BindingScope(BattleSlot(1, 1), BattleScene.Arena)
        library.saveBindings(mapOf(scope to first.id))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var resources: android.content.res.Resources
                val ready = java.util.concurrent.CountDownLatch(1)
                scenario.onActivity { activity ->
                    resources = activity.resources
                    activity.setContent { ProvideLocalizedText { MaterialTheme(
                        colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
                    ) {
                        Box(Modifier.onSizeChanged { ready.countDown() }) {
                            BattleBindingsScreen(library, { persona ->
                                (1..14).associateWith { if (persona) "Frost $it" else "" }
                            }) {}
                        }
                    } } }
                }
                assertTrue("Scene picker layout", ready.await(30, java.util.concurrent.TimeUnit.SECONDS))
                val persona = resources.getString(R.string.rule_persona_number, 1)
                val equipment = resources.getString(R.string.rule_set_number, 1)
                val arena = if (resources.configuration.locales[0].language == "zh") "竞技场" else HvRoute.Battle.label
                val close = resources.getString(R.string.game_ui_close_menu)
                for ((field, selection) in listOf(persona to "$persona · Frost 1", equipment to equipment, arena to first.name)) {
                    click(field)
                    find(close)
                    find(selection)
                    instrument.uiAutomation.waitForIdle(250, 5000)
                    assertTrue("Missing selected state for $selection", checked(selection))
                    val nodes = flattened(requireNotNull(instrument.uiAutomation.rootInActiveWindow)).filter { it.isVisibleToUser }
                    assertFalse("No text input or confirmation is needed for $field", nodes.any {
                        it.isEditable || it.text?.toString() == resources.getString(R.string.block_ok)
                    })
                    click(selection)
                    find(resources.getString(R.string.binding_title))
                }
                assertEquals(mapOf(scope to first.id), library.bindings)
            }
        } finally { context.deleteSharedPreferences(account) }
    }

    /** Keeps assigned slots accessible on load failure and labels an empty roster before the first binding.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun autoMatchEmptyAndFailedRostersStayDismissible() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val program = potionAndAttackFixture("Custom")
        library.save(program)
        val scope = BindingScope(BattleSlot(2, 3), BattleScene.Arena)
        library.saveBindings(mapOf(scope to program.id))
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var resources: android.content.res.Resources
                var setReads = 0
                scenario.onActivity { activity ->
                    resources = activity.resources
                    activity.setContent { ProvideLocalizedText { MaterialTheme {
                        BattleBindingsScreen(library, { persona ->
                            if (persona) mapOf(0 to "Invalid", 1 to "Frost")
                            else if (++setReads == 1) throw PageParseException() else emptyMap()
                        }) {}
                    } } }
                }
                val equipment = resources.getString(R.string.rule_set_number, 3)
                click(equipment)
                find(resources.getString(R.string.app_parse_error))
                assertTrue(checked(equipment))
                click(resources.getString(R.string.game_ui_close_menu))
                click(resources.getString(R.string.rule_persona_number, 2))
                click(resources.getString(R.string.rule_persona_number, 1) + " · Frost")
                click(resources.getString(R.string.binding_select_set))
                find(resources.getString(R.string.binding_no_sets))
                assertFalse(flattened(requireNotNull(instrument.uiAutomation.rootInActiveWindow)).any {
                    it.isEditable || it.text?.toString() == equipment
                })
                click(resources.getString(R.string.game_ui_close_menu))
                find(resources.getString(R.string.binding_title))
                assertEquals(mapOf(scope to program.id), library.bindings)
            }
        } finally { context.deleteSharedPreferences(account) }
    }

    /** Exercises all six scenes, changing both selectors before saving, clearing a cell, and discarding changes.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun editMultipleSceneTablesAndClearOneAssignment() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val arena = potionAndAttackFixture("竞技场专用")
        val grind = potionAndAttackFixture("压榨专用")
        val other = potionAndAttackFixture("套装二专用")
        val first = BattleSlot(1, 1)
        val second = BattleSlot(1, 2)
        val another = BattleSlot(2, 1)
        listOf(arena, grind, other).forEach(library::save)
        library.applyManually(other.id)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var resources: android.content.res.Resources
                scenario.onActivity { activity ->
                    resources = activity.resources
                    activity.setContent { ProvideLocalizedText { MaterialTheme {
                        BattleProgramScreen(library, { persona ->
                            if (persona) mapOf(1 to "甲", 2 to "乙") else mapOf(1 to "", 2 to "")
                        }) {}
                    } } }
                }
                val chinese = resources.configuration.locales[0].language == "zh"
                val scenes = if (chinese) listOf("竞技场", "压榨界", "道具界", "塔楼", "浴血擂台") else
                    listOf(HvRoute.Battle, HvRoute.GrindFest, HvRoute.ItemWorld, HvRoute.Tower, HvRoute.RingOfBlood).map { it.label }
                val auto = resources.getString(R.string.binding_title)
                val save = resources.getString(R.string.block_save)
                val clear = resources.getString(R.string.binding_unset)
                val persona1 = resources.getString(R.string.rule_persona_number, 1)
                val persona2 = resources.getString(R.string.rule_persona_number, 2)
                val set1 = resources.getString(R.string.rule_set_number, 1)
                val set2 = resources.getString(R.string.rule_set_number, 2)
                click(resources.getString(R.string.rule_resume_auto))
                await { library.manualId == null }
                click(auto)
                click(resources.getString(R.string.binding_select_persona)); click("$persona1 · 甲")
                click(resources.getString(R.string.binding_select_set)); click(set1)
                scenes.forEach { find(it) }
                find(resources.getString(R.string.block_scene_encounter))
                click(scenes[0]); click(arena.name)
                click(scenes[1]); click(grind.name)
                click(set1); click(set2)
                click(scenes[0]); click(other.name)
                click(persona1); click("$persona2 · 乙")
                click(resources.getString(R.string.binding_select_set)); click(set1)
                click(scenes[2]); click(arena.name)
                click(persona2); click("$persona1 · 甲")
                find(set1); find(arena.name); find(grind.name)
                assertTrue(library.bindings.isEmpty())
                click(save)
                await { library.bindings.size == 4 }
                val saved = testLibrary(account)[account, HvWorld.Isekai]
                assertEquals(arena, saved.forBattle(first, BattleScene.Arena))
                assertEquals(grind, saved.forBattle(first, BattleScene.Battle1000))
                assertEquals(other, saved.forBattle(second, BattleScene.Arena))
                assertEquals(arena, saved.forBattle(another, BattleScene.Item))
                assertNull(saved.forBattle(first, BattleScene.Item))
                // The editor also contains several rows labelled "Not set". Wait for the target sheet first.
                val grindPicker = resources.getString(R.string.binding_program, scenes[1])
                click(auto); click(scenes[1]); find(grindPicker)
                assertTrue(checked(grind.name))
                click(clear); find(auto)
                click(resources.getString(R.string.app_back)); click(resources.getString(R.string.block_discard_yes))
                assertEquals(saved.bindings, library.bindings)
                click(auto); click(scenes[1]); find(grindPicker)
                assertTrue(checked(grind.name))
                click(clear); find(auto); click(save)
                await { library.bindings.size == 3 }
                val reopened = testLibrary(account)[account, HvWorld.Isekai]
                assertEquals(saved.bindings - BindingScope(first, BattleScene.Battle1000), reopened.bindings)
                assertNull(reopened.forBattle(first, BattleScene.Battle1000))
            }
        } finally { context.deleteSharedPreferences(account) }
    }

    /** Checks that startup imports only complete cells, and that clearing a table remains effective after restart.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun exactSceneAssignmentsSurviveUpgradeWithoutBroadeningOtherConditions() {
        val account = UUID.randomUUID().toString()
        val file = "battle-blocks-$account-Persistent"
        val preferences = context.getSharedPreferences(file, android.content.Context.MODE_PRIVATE)
        val program = potionAndAttackFixture("Explicit cells")
        try {
            val records = org.json.JSONArray()
            val scenes = BattleScene.entries.filterNot { it == BattleScene.General }
            for (scene in scenes) {
                records.put(org.json.JSONObject().put("persona", 1).put("set", 1).put("scene", scene.name)
                    .put("program", program.id).put("main", "").put("off", "").put("school", "").put("minimum", 0))
            }
            val fields = mapOf("main" to "Rapier", "off" to "Empty", "school" to "Fire", "build" to "Staff")
            fields.forEach { (field, value) ->
                records.put(org.json.JSONObject(records.getJSONObject(0).toString()).put("persona", 2).put(field, value))
            }
            for (missing in listOf("persona", "set", "scene")) {
                records.put(org.json.JSONObject(records.getJSONObject(0).toString()).put("persona", 3).apply { remove(missing) })
            }
            preferences.edit().putString("programs", org.json.JSONArray().put(program.record()).toString())
                .putString("bindings", records.toString()).apply()
            val library = testLibrary(account)
            migratePrograms(context, library, listOf(java.io.File("$file.xml")), account)
            val store = library[account, HvWorld.Persistent]
            assertEquals(6, store.bindings.size)
            assertFalse(store.needsEquipmentDetails)
            for (scene in scenes) assertEquals(program, store.forBattle(BattleSlot(1, 1), scene))
            assertNull(store.forBattle(BattleSlot(2, 1), BattleScene.Arena))
            assertNull(store.forBattle(BattleSlot(1, 1), BattleScene.General))
            store.saveBindings(emptyMap())
            assertTrue(testLibrary(account)[account, HvWorld.Persistent].bindings.isEmpty())
            assertEquals(records.toString(), preferences.getString("bindings", null))
        } finally { context.deleteSharedPreferences(file); context.deleteSharedPreferences(account) }
    }

    /** Checks the fixed picker options in a Chinese composition against game navigation, actions and equipment.
     * No inputs. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun chineseRuleChoicesUseGameTermsAndPreserveUserNames() {
        val result = java.util.concurrent.atomic.AtomicReference<Map<Pair<String,String>,String>>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val config = android.content.res.Configuration(activity.resources.configuration).apply { setLocale(java.util.Locale.SIMPLIFIED_CHINESE) }
                val localized = activity.createConfigurationContext(config)
                activity.setContent {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides localized,
                        androidx.compose.ui.platform.LocalConfiguration provides config) {
                        ProvideLocalizedText {
                            val labels = mutableMapOf<Pair<String,String>,String>()
                            for (field in listOf("build","style","scene","world","difficulty","damage","mainHand","family","category","attackType","ready","effect")) {
                                for (value in namedChoices(field, RuleVariables())) labels[field to value] = namedLabel(field, value)
                            }
                            labels["name" to "Dragonkin"] = namedLabel("name","Dragonkin")
                            labels["prior" to "Fire"] = namedLabel("prior","Fire")
                            androidx.compose.runtime.SideEffect { result.set(labels) }
                        }
                    }
                }
            }
            await { result.get() != null }
            val labels = result.get()
            assertEquals("杖法", labels["build" to "Staff"])
            assertEquals("法杖", labels["style" to "Staff"])
            assertEquals("法杖", labels["mainHand" to "Staff"])
            assertEquals("龙类", labels["family" to "Dragonkin"])
            assertEquals("塔楼", labels["scene" to "Tower"])
            assertEquals("浴血擂台", labels["scene" to "Colosseum"])
            assertEquals("压榨界", labels["scene" to "Battle1000"])
            assertEquals("灵动架势", labels["ready" to "Spirit"])
            assertEquals("Dragonkin", labels["name" to "Dragonkin"])
            assertEquals("Fire", labels["prior" to "Fire"])
            val missing = labels.filter { (term, shown) -> term.first !in setOf("name", "prior") &&
                shown.none { it in '㐀'..'鿿' } && !(term.first == "difficulty" && shown == "I Wanna") }
            assertTrue("Untranslated choices: $missing", missing.isEmpty())
        }
    }

    /** Samples the status and navigation bar bands on the actual condition editor in both app themes.
     * No inputs. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun conditionEditorDrawsItsSurfaceBehindBothSystemBars() {
        val dark = mutableStateOf(false)
        val lightSurface = Color(0xffe7effa)
        val darkSurface = Color(0xff243042)
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val fixture = potionAndAttackFixture("Inset fixture").copy(blocks = listOf(RuleBlock(
            fields = RuleFields(condition = TacticExpr.Field("stance")))))
        library.save(fixture)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                var statusTop = 0
                var navigation = androidx.core.graphics.Insets.NONE
                scenario.onActivity { activity ->
                    val insets = requireNotNull(ViewCompat.getRootWindowInsets(activity.window.decorView))
                    statusTop = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
                    navigation = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
                    activity.setContent {
                        ProvideLocalizedText {
                            val scheme = if (dark.value) darkColorScheme(surface = darkSurface) else lightColorScheme(surface = lightSurface)
                            MaterialTheme(colorScheme = scheme) {
                                BattleProgramScreen(library) {}
                            }
                        }
                    }
                }
                click(fixture.name)
                click(context.getString(R.string.block_when))
                find(context.getString(R.string.rule_replace))
                assertTrue("System bars must be visible", statusTop > 0 && maxOf(navigation.bottom, navigation.left, navigation.right) > 0)
                for (night in listOf(false, true)) {
                    scenario.onActivity { dark.value = night }
                    val surface = (if (night) darkSurface else lightSurface).toArgb()
                    var status = 0
                    var nav = 0
                    await({ "Expected surface %08x, status %08x, navigation %08x".format(surface, status, nav) }) {
                        val screen = instrument.uiAutomation.takeScreenshot() ?: return@await false
                        status = screen.getPixel(screen.width * 2 / 5, statusTop / 2)
                        // Sample the bar background away from navigation buttons and the gesture handle.
                        nav = when {
                            navigation.bottom > 0 -> screen.getPixel(screen.width / 10, screen.height - 1 - navigation.bottom / 2)
                            navigation.left > 0 -> screen.getPixel(navigation.left / 2, screen.height / 10)
                            else -> screen.getPixel(screen.width - 1 - navigation.right / 2, screen.height / 10)
                        }
                        screen.recycle()
                        status == surface && nav == surface
                    }
                }
            }
        } finally {
            context.deleteSharedPreferences(account)
        }
    }

    /** Builds and reopens a scoped monster-targeting rule using only selection controls.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Test fun createAndReopenVisualRule() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val program = BattleProgram("native", "Tower fixture", emptyList(), worldTags = setOf(HvWorld.Isekai),
            buildTags = setOf("OneHandedMage"), sceneTags = setOf(BattleScene.Tower))
        library.save(program)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialExpressiveTheme(
                    colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
                ) {
                    BattleProgramScreen(library, { persona -> if (persona) mapOf(2 to "Frost") else mapOf(3 to "") }) {}
                } } } }
                click(program.name)
                val chinese = context.resources.configuration.locales[0].language == "zh"
                val tower = if (chinese) "塔楼" else HvRoute.Tower.label
                click(context.getString(R.string.block_add))
                click(context.getString(R.string.block_attack))
                click(context.getString(R.string.rule_all_targets))
                click(context.resources.getStringArray(R.array.rule_term_labels)[ruleTermKeys.indexOf("family")])
                click(if (chinese) "龙类" else "Dragonkin")
                click(context.getString(R.string.block_ok))
                click(context.getString(R.string.block_first))
                click(context.getString(R.string.rule_choose_metric))
                find(context.getString(R.string.rule_replace))
                click(context.getString(R.string.block_ok))
                find(context.getString(R.string.rule_highest))
                click(context.getString(R.string.block_ok))
                click(context.getString(R.string.block_save))
                click(context.getString(R.string.binding_title))
                assertTrue(library.bindings.isEmpty())
                click(context.getString(R.string.binding_select_persona))
                click(context.getString(R.string.rule_persona_number, 2) + " · Frost")
                click(context.getString(R.string.binding_select_set))
                click(context.getString(R.string.rule_set_number, 3))
                click(tower)
                click(program.name)
                click(context.getString(R.string.block_save))
                await { library.bindings.size == 1 }
                val loaded = testLibrary(account)[account, HvWorld.Isekai]
                val selected = requireNotNull(loaded.forBattle(BattleSlot(2, 3), BattleScene.Tower))
                assertNull(loaded.forBattle(BattleSlot(2, 3), BattleScene.Arena))
                assertNull(loaded.forBattle(BattleSlot(1, 3), BattleScene.Tower))
                val rule = selected.blocks.single()
                assertEquals(TacticExpr.Named("family", "Dragonkin"), rule.fields.target)
                assertEquals(listOf(TacticExpr.Field("power")), rule.fields.scores)
                click(context.getString(R.string.binding_title))
                find(context.getString(R.string.rule_persona_number, 2))
                find(context.getString(R.string.rule_set_number, 3))
                find(program.name)
                find(tower)
                assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any {
                    it.text == context.getString(R.string.tactic_build)
                })
                click(context.getString(R.string.app_back))
                click(namedAction(R.string.block_apply, program.name))
                await { library.manualId == program.id }
                click(context.getString(R.string.rule_resume_auto))
                await { library.manualId == null }
                find(namedAction(R.string.block_apply, program.name))
                click(program.name)
                find(context.getString(R.string.block_rule, 1))
                assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any {
                    it.text?.toString() == context.getString(R.string.binding_select_persona)
                })
            }
        } finally { context.deleteSharedPreferences(account) }
    }

    /** Exercises physical block movement, wire drop, tap-to-connect, partial drafts and persisted OR logic.
     * No arguments. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun dragAndReconnectGraph() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val original = potionAndAttackFixture("回合补给")
        library.save(original)
        val health = context.getString(R.string.block_condition_summary, context.getString(R.string.block_health), context.getString(R.string.block_below), "40%")
        val output = context.getString(R.string.flow_output, health)
        val action = if (context.resources.configuration.locales[0].language == "zh") "生命药水" else "Health Potion"
        val input = context.getString(R.string.flow_add_input, action)
        val save = context.getString(R.string.block_save)
        /** Finds [label] (String) on the screen. Returns Rect in pixels. Callers: dragAndReconnectGraph. */
        fun bounds(label: String) = android.graphics.Rect().also { find(label).getBoundsInScreen(it) }
        /** Drags [start] (Rect) to [end] (Rect) with a touchscreen gesture. Returns Unit. Callers: dragAndReconnectGraph. */
        fun drag(start: android.graphics.Rect, end: android.graphics.Rect) {
            val command = "input swipe ${start.centerX()} ${start.centerY()} ${end.centerX()} ${end.centerY()} 400"
            android.os.ParcelFileDescriptor.AutoCloseInputStream(instrument.uiAutomation.executeShellCommand(command)).use { it.readBytes() }
            instrument.uiAutomation.waitForIdle(150, 3000)
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                click(original.name)
                val before = bounds(health)
                drag(before, android.graphics.Rect(before).apply { offset(width() / 4, -height()) })
                assertTrue(bounds(health).centerX() > before.centerX() + before.width() / 8)
                click(context.getString(R.string.flow_arrange))
                click(context.getString(R.string.flow_node_options, health))
                click(context.getString(R.string.flow_disconnect))
                find(context.getString(R.string.flow_detached))
                assertFalse(generateSequence(find(save)) { it.parent }.any { it.isClickable && it.isEnabled })
                assertEquals(original, library.programs.single())
                drag(bounds(output), bounds(input))
                find(context.getString(R.string.flow_hint))
                click(context.getString(R.string.flow_node_options, health))
                click(context.getString(R.string.flow_disconnect))
                click(output)
                click(context.getString(R.string.flow_input, action))
                find(context.getString(R.string.flow_hint))
                click(context.getString(R.string.flow_add_logic))
                val any = context.resources.getStringArray(R.array.rule_term_labels)[ruleTermKeys.indexOf("or")]
                click(any)
                find(context.getString(R.string.flow_missing))
                click(context.getString(R.string.block_add_condition))
                click(context.getString(R.string.block_mana))
                click(context.getString(R.string.block_ok))
                find(context.getString(R.string.flow_wired, 2))
                click(save)
                await { library.programs.single().blocks.first().fields.condition != always }
                val saved = testLibrary(account)[account, HvWorld.Isekai].programs.single()
                assertEquals("((hp < 40) or (mp < 40))", saved.blocks.first().fields.condition.source())
                click(saved.name)
                find(any)
                find(context.getString(R.string.flow_wired, 2))
            }
        } finally { context.deleteSharedPreferences(account) }
    }

    /** Captures the translated action/condition canvas for documentation and layout review.
     * No arguments. Returns Unit. Callers: AndroidJUnit4; writes rule-canvas-zh.png to the target external files directory.
     */
    @Test fun captureChineseRuleCanvas() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val program = potionAndAttackFixture("画布示例")
        library.save(program)
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                /** Rejects document picker launches, which this screenshot test never needs.
                 * No arguments are used. Returns Nothing. Callers: AndroidX activity-result launchers.
                 */
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
                    options: ActivityOptionsCompat?) = error("Document picker is not used in the screenshot test")
            }
        }
        try { ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var localized: android.content.Context
            scenario.onActivity { activity ->
                val config = android.content.res.Configuration(activity.resources.configuration)
                    .apply { setLocale(java.util.Locale.SIMPLIFIED_CHINESE) }
                localized = activity.createConfigurationContext(config)
                activity.setContent {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides localized,
                        androidx.compose.ui.platform.LocalConfiguration provides config) {
                        ProvideLocalizedText { MaterialTheme {
                            CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                                BattleProgramScreen(library) {}
                            }
                        } }
                    }
                }
            }
            click(program.name)
            find(localized.getString(R.string.block_rule, 1))
            instrument.uiAutomation.waitForIdle(250, 5000)
            val screenshot = requireNotNull(instrument.uiAutomation.takeScreenshot())
            val directory = requireNotNull(context.getExternalFilesDir(null))
            check(directory.exists() || directory.mkdirs())
            File(directory, "rule-canvas-zh.png").outputStream().use {
                check(screenshot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            screenshot.recycle()
        } } finally { context.deleteSharedPreferences(account) }
    }

    /** Keeps target filter and priority editing anchored to the visible rule canvas.
     * Parameters: None.
     * @return [Unit]. Fails if either editor replaces the rule strip or cannot be dismissed.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun targetEditorsStayOnRuleCanvas() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val fixture = potionAndAttackFixture("Target editor fixture")
        val attack = fixture.blocks.last()
        val program = fixture.copy(blocks = fixture.blocks.dropLast(1) + attack.copy(fields = attack.fields.copy(
            target = TacticExpr.Named("family", "Dragonkin"), scores = listOf(TacticExpr.Field("power")))))
        library.save(program)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                click(program.name)
                click(context.getString(R.string.block_rule, 2))
                click(context.getString(R.string.rule_filter))
                find(context.getString(R.string.rule_replace))
                find(context.getString(R.string.app_cancel))
                click(context.getString(R.string.app_cancel))
                find(context.getString(R.string.block_rule, 2))
                find(context.getString(R.string.rule_sort))
                click(context.getString(R.string.rule_sort))
                find(context.getString(R.string.rule_more_score))
                find(context.getString(R.string.rule_highest))
                click(context.getString(R.string.app_cancel))
                find(context.getString(R.string.block_rule, 2))
            }
        } finally { context.deleteSharedPreferences(account) }
    }
    /** Checks that item, skill and spell pickers use compact, search-free choices.
     * No arguments. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun actionChoiceSheetsAreCompactAndSearchFree() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val program = potionAndAttackFixture("Compact action fixture").copy(blocks = emptyList())
        val selections = listOf(
            Triple(Move.Item, "Health Gem", "Health Draught"),
            Triple(Move.Skill, "Shield Bash", "Vital Strike"),
            Triple(Move.Spell, "Cure", "Full-Cure"),
        )
        library.save(program)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                click(program.name)
                for ((move, first, second) in selections) {
                    click(context.getString(R.string.block_add))
                    click(context.getString(move.label))
                    find(first)
                    find(second)
                    instrument.uiAutomation.waitForIdle(250, 5000)
                    if (android.os.Build.VERSION.SDK_INT >= 34) instrument.uiAutomation.clearCache()
                    val choiceRoot = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
                    val choiceNodes = flattened(choiceRoot).filter { it.isVisibleToUser }
                    val firstChoice = choiceNodes.first { it.text?.toString() == first }
                    val secondChoice = choiceNodes.first { it.text?.toString() == second }
                    val firstBounds = android.graphics.Rect().also(firstChoice::getBoundsInScreen)
                    val secondBounds = android.graphics.Rect().also(secondChoice::getBoundsInScreen)
                    assertNotEquals("Choices should share a row, not consume full-width rows", firstBounds.left, secondBounds.left)
                    assertTrue("Choice labels should align in a compact row: $firstBounds / $secondBounds",
                        kotlin.math.abs(firstBounds.centerY() - secondBounds.centerY()) < 40)
                    val sheetNodes = instrument.uiAutomation.rootInActiveWindow?.let { flattened(it).toList() }.orEmpty()
                    assertFalse("Action choice sheets must not show a search field",
                        sheetNodes.any { it.isVisibleToUser && it.isEditable })
                    click(first)
                }
                click(context.getString(R.string.block_save))
                find(context.getString(R.string.block_title))
                assertEquals(selections.map { it.first to it.second },
                    library.programs.single().blocks.map { it.move to it.choice })
            }
        } finally { context.deleteSharedPreferences(account) }
    }

    /** Exercises touch sorting with a cancelled gesture, a long press, a direct grip and edge scrolling.
     * No arguments. Returns Unit. Callers: AndroidJUnit4. The optional capture argument saves example frames.
     */
    @Test fun ruleOrderDragTracksSlotsAndCancels() {
        val rules = listOf(
            RuleBlock(conditions = listOf(Predicate()), move = Move.Item, choice = "Health Potion"),
            RuleBlock(conditions = listOf(Predicate(value = 65)), move = Move.Spell, choice = "Cure"),
            RuleBlock(conditions = listOf(Predicate(Reading.Mana, value = 30)), move = Move.Item, choice = "Mana Draught"),
            RuleBlock(conditions = listOf(Predicate(value = 80), Predicate(Reading.Enemies, Comparison.AtLeast, 3),
                Predicate(Reading.Mana, Comparison.AtLeast, 20)), move = Move.Spell, choice = "Spark of Life"),
            RuleBlock(move = Move.Spell, choice = "Haste", enabled = false),
            RuleBlock(move = Move.Spell, choice = "Protection"),
            RuleBlock(move = Move.Spell, choice = "Regen"),
            RuleBlock(move = Move.Defend), RuleBlock(),
        ) + List(28) { RuleBlock(move = Move.Wait) }
        val draft = mutableStateOf(potionAndAttackFixture("示例").copy(blocks = rules))
        val capture = InstrumentationRegistry.getArguments().getString("capture")
        lateinit var localized: android.content.Context
        /** Saves [name] (String) as a PNG when capture is requested. Returns Unit. Callers: ruleOrderDragTracksSlotsAndCancels. */
        fun frame(name: String) {
            if (capture == null) return
            val bitmap = requireNotNull(instrument.uiAutomation.takeScreenshot())
            File(context.getExternalFilesDir(null), "$capture-$name.png").outputStream().use {
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
        /** Returns the grip's Rect for one-based [number] (Int). Callers: ruleOrderDragTracksSlotsAndCancels. */
        fun grip(number: Int) = android.graphics.Rect().also(find(localized.getString(R.string.block_order, number))::getBoundsInScreen)
        /** Injects a touch at [x], [y] (Int pixels) using [action] (Int) for [time] (Long down time).
         * Returns Unit. Callers: ruleOrderDragTracksSlotsAndCancels.
         */
        fun touch(time: Long, action: Int, x: Int, y: Int) {
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
            event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            instrument.sendPointerSync(event)
            event.recycle()
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val config = android.content.res.Configuration(activity.resources.configuration)
                    .apply { setLocale(java.util.Locale.SIMPLIFIED_CHINESE) }
                localized = activity.createConfigurationContext(config)
                activity.setContent {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides localized,
                        androidx.compose.ui.platform.LocalConfiguration provides config) {
                        ProvideLocalizedText { MaterialTheme(colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme())
                            darkColorScheme() else lightColorScheme()) {
                            androidx.compose.material3.Surface(Modifier.safeDrawingPadding()) {
                                ProgramWorkspace(draft.value, { draft.value = it(draft.value) }, {}, {})
                            }
                        } }
                    }
                }
            }
            click(localized.getString(R.string.flow_order))
            find(localized.getString(R.string.flow_toggle, 2))
            instrument.uiAutomation.waitForIdle(400, 5000)
            frame("order")
            click(localized.getString(R.string.block_order, 2))
            find(localized.getString(R.string.block_remove))
            instrument.uiAutomation.waitForIdle(250, 5000)
            frame("menu")
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            instrument.uiAutomation.waitForIdle(250, 5000)
            val first = grip(1)
            val step = grip(2).centerY() - first.centerY()
            val height = localized.resources.displayMetrics.heightPixels
            if (height < localized.resources.displayMetrics.widthPixels) return@use
            for (i in 2..6) assertEquals(step, grip(i).centerY() - grip(i - 1).centerY())
            val x = first.centerX()
            val y = first.centerY()
            val time = SystemClock.uptimeMillis()
            touch(time, MotionEvent.ACTION_DOWN, x, y)
            touch(time, MotionEvent.ACTION_MOVE, x, y + step)
            touch(time, MotionEvent.ACTION_MOVE, x, y + 3 * step + step / 4)
            SystemClock.sleep(320)
            frame("drag")
            assertEquals(rules, draft.value.blocks)
            touch(time, MotionEvent.ACTION_CANCEL, x, y + 3 * step)
            instrument.uiAutomation.waitForIdle(320, 5000)
            assertEquals(rules, draft.value.blocks)
            val hold = SystemClock.uptimeMillis()
            touch(hold, MotionEvent.ACTION_DOWN, x / 2, y)
            SystemClock.sleep(android.view.ViewConfiguration.getLongPressTimeout().toLong() + 150)
            touch(hold, MotionEvent.ACTION_MOVE, x / 2, y + step * 3)
            touch(hold, MotionEvent.ACTION_UP, x / 2, y + step * 3)
            await({ "Long pressing the row did not move it to slot 4" }) { draft.value.blocks[3] == rules[0] }
            instrument.uiAutomation.waitForIdle(320, 5000)
            await { grip(4).centerY() == y + 3 * step && grip(1).centerY() == y }
            frame("drop")
            val direct = SystemClock.uptimeMillis()
            touch(direct, MotionEvent.ACTION_DOWN, x, y + step * 3)
            touch(direct, MotionEvent.ACTION_MOVE, x, y + step)
            touch(direct, MotionEvent.ACTION_UP, x, y)
            await({ "Direct drag did not restore the original order" }) { draft.value.blocks == rules }
            instrument.uiAutomation.waitForIdle(320, 5000)
            val edge = SystemClock.uptimeMillis()
            touch(edge, MotionEvent.ACTION_DOWN, x, y)
            touch(edge, MotionEvent.ACTION_MOVE, x, height - 10)
            SystemClock.sleep(1200)
            touch(edge, MotionEvent.ACTION_UP, x, height - 10)
            await({ "Expected edge scrolling, got slot ${draft.value.blocks.indexOf(rules[0])}" }) {
                draft.value.blocks.indexOf(rules[0]) > height / step
            }
            assertEquals(rules.drop(1), draft.value.blocks.filterNot { it == rules.first() })
        }
    }

    /** Toggles an individual rule, persists priority and condition data, and retains local assignments when all are paused.
     * No arguments. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun ruleSwitchesKeepTheirSettingsPriorityAndBindings() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val original = potionAndAttackFixture("Rule switch fixture")
        val bindings = mapOf(BindingScope(BattleSlot(1, 2), BattleScene.Tower) to original.id)
        library.save(original)
        library.saveBindings(bindings)
        library.applyManually(original.id)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                click(original.name)
                click(context.getString(R.string.flow_order))
                val first = context.getString(R.string.flow_toggle, 1)
                val second = context.getString(R.string.flow_toggle, 2)
                click(first)
                assertEquals(original, library.programs.single())
                click(context.getString(R.string.block_save))
                await { !library.programs.single().blocks.first().enabled }
                assertEquals(listOf(original.blocks.first(), original.blocks.last()), library.programs.single().blocks.map {
                    it.copy(enabled = true)
                })
                assertEquals(RuleTurn.Submit(BattleAction("attack", 7)), library.programs.single().next(
                    BattlePage("token", listOf(BattleVital("Health", "30", .3f)), listOf(BattleEnemy(7, "Dragon", "1", .8f,
                        targetable = true)), emptyList(), emptyList(), emptyList(), listOf(BattleActionOption("slot", "Health Potion",
                        "items", 4, false)), emptyList(), "", 0f, controls = listOf(BattleControl("attack", true)))))
                assertEquals(original.id, library.manualId)
                assertEquals(bindings, library.bindings)

                click(library.programs.single().name)
                click(context.getString(R.string.flow_order))
                click(first)
                click(context.getString(R.string.block_save))
                await { library.programs.single().blocks.first().enabled }
                assertEquals("Health Potion", library.programs.single().blocks.first().choice)
                assertEquals(original.id, library.manualId)
                assertEquals(bindings, library.bindings)

                click(library.programs.single().name)
                click(context.getString(R.string.flow_order))
                click(first)
                click(second)
                click(context.getString(R.string.block_save))
                await { library.programs.single().enabledCount == 0 }
                assertTrue(library.programs.single().canApply)
                assertEquals(original.id, library.manualId)
                assertEquals(bindings, library.bindings)
                assertEquals(RuleTurn.NoAction, library.programs.single().next(
                    BattlePage("token", emptyList(), listOf(BattleEnemy(7, "Dragon", "1", .8f, targetable = true)),
                        emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f,
                        controls = listOf(BattleControl("attack", true)))))
            }
        } finally { context.deleteSharedPreferences(account) }
    }

    /** Builds a program through its sockets and reopens its saved selection. No inputs. Returns Unit. Callers: AndroidJUnit4. */
    @Test fun editBlockProgramAndEnableIt() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val original = potionAndAttackFixture("Fixture")
        library.save(original)
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    BattleProgramScreen(library) {}
                } } } }
                click(original.name)
                click(context.getString(R.string.block_rule, 2))
                find(context.getString(R.string.rule_all_targets))
                click(context.getString(R.string.block_rule, 1))
                find(context.getString(R.string.block_condition_summary, context.getString(R.string.block_health), context.getString(R.string.block_below), "40%"))
                await { flattened(instrument.uiAutomation.rootInActiveWindow).none {
                    it.isVisibleToUser && it.text?.toString() == context.getString(R.string.rule_all_targets)
                } }
                click(context.getString(R.string.block_add_condition))
                click(context.getString(R.string.block_enemies))
                click(context.getString(R.string.block_at_least))
                click(context.getString(R.string.block_ok))
                find(context.getString(R.string.block_condition_summary, context.getString(R.string.block_enemies), context.getString(R.string.block_at_least), "1"))
                click(context.getString(R.string.flow_all_inputs))
                click(context.getString(R.string.block_wait))
                assertNull(library.forBattle(null, null))
                click(context.getString(R.string.block_save))
                await { library.programs.single().blocks.first().move == Move.Wait }
                assertNull(library.forBattle(null, null))
                click(namedAction(R.string.block_apply, original.name))
                await { library.forBattle(null, null) != null }
                val program = requireNotNull(testLibrary(account)[account, HvWorld.Isekai].forBattle(null, null))
                assertEquals(Move.Wait, program.blocks.first().move)
                assertEquals(listOf(Predicate(), Predicate(Reading.Enemies, Comparison.AtLeast, 1)), program.blocks.first().conditions)
                find(namedAction(R.string.block_applied, original.name))
                click(program.name)
                find(context.getString(R.string.block_rule, 1))
                click(context.getString(R.string.block_order, 1))
                click(context.getString(R.string.block_down))
                click(context.getString(R.string.block_save))
                await { library.forBattle(null, null)?.blocks?.first()?.move == Move.Attack }
                assertNull(testLibrary(account)[account, HvWorld.Persistent].forBattle(null, null))
                find(context.getString(R.string.block_title))
                click(program.name)
                click(context.getString(R.string.block_rule, 2))
                click(context.getString(R.string.block_order, 2))
                click(context.getString(R.string.block_remove))
                await { instrument.uiAutomation.rootInActiveWindow?.let { root -> flattened(root).none {
                    it.contentDescription?.toString() == context.getString(R.string.block_rule, 2)
                } } == true }
                click(context.getString(R.string.block_order, 1))
                click(context.getString(R.string.block_remove))
                find(context.getString(R.string.block_add))
                click(context.getString(R.string.block_save))
                find(context.getString(R.string.block_title))
                val restored = testLibrary(account)[account, HvWorld.Isekai]
                assertNull(restored.manualId)
                assertTrue(restored.programs.single().blocks.isEmpty())
            }
        } finally {
            context.deleteSharedPreferences(account)
        }
    }

    /** Edits world, build and scene tags, checks the library and shares the configuration through the document pickers.
     * No inputs. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun exportAndImportCreateAnIndependentProgram() {
        val account = UUID.randomUUID().toString()
        val library = testLibrary(account)[account, HvWorld.Isekai]
        val original = potionAndAttackFixture("Transfer fixture").copy(worldTags = setOf(HvWorld.Isekai),
            buildTags = setOf("Staff"))
        library.save(original)
        library.applyManually(original.id)
        val file = File.createTempFile("battle-", ".json", context.cacheDir)
        val actions = java.util.concurrent.CopyOnWriteArrayList<String>()
        val owner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                /** Delivers the fixture URI for [contract] and [input] under [requestCode]; [options] are unused.
                 * Returns Unit. Callers: AndroidX registered picker launchers.
                 */
                override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I,
                    options: ActivityOptionsCompat?) {
                    actions.add(requireNotNull(contract.createIntent(context, input).action))
                    dispatchResult(requestCode, Activity.RESULT_OK, Intent().setData(Uri.fromFile(file)))
                }
            }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) { BattleProgramScreen(library) {} }
                } } } }
                val chinese = context.resources.configuration.locales[0].language == "zh"
                val persistent = if (chinese) "永久区" else "Persistent"
                val isekai = if (chinese) "异世界" else "Isekai"
                val builds = context.resources.getStringArray(R.array.tactic_builds)
                val general = context.getString(R.string.block_scene_general)
                val tower = if (chinese) "塔楼" else HvRoute.Tower.label
                val item = if (chinese) "道具界" else HvRoute.ItemWorld.label
                val tagged = original.copy(worldTags = setOf(HvWorld.Persistent), buildTags = setOf("OneHandedMage", "Staff"),
                    sceneTags = setOf(BattleScene.Item, BattleScene.Tower))
                click(original.name)
                click(context.getString(R.string.block_tags))
                await({ "The saved world should be checked" }) { checked(isekai) }
                click(persistent)
                await({ "Selecting Persistent should keep both world chips checked" }) {
                    checked(persistent) && checked(isekai)
                }
                click(isekai)
                await({ "Clearing Isekai should keep Persistent selected" }) {
                    checked(persistent) && !checked(isekai)
                }
                click(builds[BattleEquipment.builds.indexOf("OneHandedMage") + 1])
                assertTrue(checked(builds[BattleEquipment.builds.indexOf("Staff") + 1]))
                find(context.getString(R.string.block_scene_tags))
                click(tower)
                click(general)
                await { checked(general) && !checked(tower) }
                click(item)
                click(tower)
                await { !checked(general) && checked(item) && checked(tower) }
                click(context.getString(R.string.flow_back_canvas))
                click(context.getString(R.string.app_back))
                find(context.getString(R.string.block_discard))
                click(context.getString(R.string.app_cancel))
                click(context.getString(R.string.block_save))
                find(context.getString(R.string.block_new))
                find(persistent)
                find(builds[BattleEquipment.builds.indexOf("OneHandedMage") + 1])
                find(builds[BattleEquipment.builds.indexOf("Staff") + 1])
                find(item)
                find(tower)
                assertEquals(tagged, testLibrary(account)[account, HvWorld.Isekai].programs.single())
                click(context.getString(R.string.block_options, original.name))
                click(context.getString(R.string.block_export))
                await { file.length() > 0L }
                click(context.getString(R.string.block_import))
                await { library.programs.size == 2 }
                assertEquals(listOf(Intent.ACTION_CREATE_DOCUMENT, Intent.ACTION_OPEN_DOCUMENT), actions.toList())
                assertEquals(tagged, library.forBattle(null, null))
                val imported = library.programs.last()
                assertNotEquals(original.id, imported.id)
                assertEquals("Transfer fixture (2)", imported.name)
                assertEquals(tagged.worldTags, imported.worldTags)
                assertEquals(tagged.buildTags, imported.buildTags)
                assertEquals(tagged.sceneTags, imported.sceneTags)
                assertTrue(library.bindings.isEmpty())
                library.applyManually(null)
                assertNull(library.forBattle(null, BattleScene.Tower))
                assertEquals(original.blocks.map { it.move }, imported.blocks.map { it.move })
            }
        } finally {
            file.delete()
            context.deleteSharedPreferences(account)
        }
    }

    @Test fun battleOnlySubmitsAfterStartAndWaitsForFreshAcknowledgedTurn() = verifyTurnLoop()

    /** Verifies menu placement and refresh permissions across busy and idle states.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun battleRefreshIsAvailableWithoutAnErrorAndWaitsForInFlightRequests() {
        val page = BattlePage("fixture", emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f)
        val state = mutableStateOf<RequestState>(RequestState.BattleReady(page))
        val loading = mutableStateOf(false)
        val refreshes = java.util.concurrent.atomic.AtomicInteger()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                BattleSessionScreen({ BattleSessionState(state.value, loading.value) }, "Isekai", null,
                    {}, true, false, 0, { byteArrayOf() },
                    onRetry = { refreshes.incrementAndGet(); loading.value = true }, onRiddleAction = {},
                    onSubmitBattleAction = { _, _, _ -> error("Refresh must not submit a battle action") },
                    onContinue = {}, onLeaveBattle = {})
            } } } }
            val label = context.getString(R.string.app_refresh_page)
            /** Returns true when the visible refresh action accepts a tap. No inputs.
             * @return Boolean. Callers: battleRefreshIsAvailableWithoutAnErrorAndWaitsForInFlightRequests.
             */
            fun enabled() = generateSequence(find(label)) { it.parent }.any { it.isClickable && it.isEnabled }
            val buttons = listOf(R.string.battle_overlay_enable, R.string.stats_menu)
                .map { android.graphics.Rect().also(find(context.getString(it))::getBoundsInScreen) }
            assertTrue("Battle toolbar order: $buttons", buttons.zipWithNext().all { (left, right) -> left.right <= right.left })
            click(context.getString(R.string.stats_menu))
            find(context.getString(R.string.equipment_link_open))
            click(label)
            await { refreshes.get() == 1 }
            click(context.getString(R.string.stats_menu))
            await { !enabled() }
            scenario.onActivity { loading.value = false; state.value = RequestState.BattleBusy(page) }
            await { !enabled() }
            scenario.onActivity { state.value = RequestState.BattleReady(page) }
            await { enabled() }
            click(label)
            await { refreshes.get() == 2 }
        }
    }

    /** Verifies display and autonomous targeting use the same world data with independent visibility.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun monsterDataDisplayAndHiddenRulesShareTheWorldSnapshot() {
        val filename = "battle-monster-display-${UUID.randomUUID()}.db"
        val finishRefresh = java.util.concurrent.CountDownLatch(1)
        val calls = java.util.concurrent.CopyOnWriteArrayList<String>()
        val submissions = java.util.concurrent.CopyOnWriteArrayList<BattleAction>()
        val db = BattleMonsterDatabase(context, filename) { world ->
            calls += world
            check(finishRefresh.await(30, java.util.concurrent.TimeUnit.SECONDS))
            listOf(MonsterRecord(1, "Frost Wolf", "Beast", "Cold", 400, "2026-11-01"),
                MonsterRecord(2, "Ember Wyrm", "Dragonkin", "Fire", 1700, "2026-11-01"))
        }
        val show = mutableStateOf(false)
        val program = mutableStateOf<BattleProgram?>(null)
        val enemies = listOf("Frost Wolf", "Ember Wyrm", "Unknown Wisp").mapIndexed { i, name ->
            BattleEnemy(i + 1, name, "100", 1f, targetable = true)
        }
        val page = BattlePage("fixture", emptyList(), enemies,
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f, world = HvWorld.Isekai,
            round = BattleRoundFacts(monsterIdsByTarget = mapOf(1 to 1L, 2 to 2L, 3 to 3L)), controls = listOf(BattleControl("attack", true)))
        val state = mutableStateOf<RequestState>(RequestState.BattleReady(page))
        try {
            db.saveScan("Isekai", MonsterRecord(1, "Frost Wolf", "Beast", "Cold", 400, "2026-11-01"))
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var summary: String
                lateinit var cached: String
                lateinit var detail: String
                scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                    cached = context.getString(R.string.battle_monster_summary, namedLabel("family","Beast"), namedLabel("attackType","Cold"), 400L)
                    summary = context.getString(R.string.battle_monster_summary, namedLabel("family","Dragonkin"), namedLabel("attackType","Fire"), 1700L)
                    detail = context.getString(R.string.battle_monster_details, namedLabel("family","Dragonkin"), namedLabel("attackType","Fire"), 1700L)
                    BattleSessionScreen({ BattleSessionState(state.value) }, "Isekai", program.value, {}, true, false, 0,
                        { byteArrayOf() }, {}, {}, { p, action, _ -> submissions += action; state.value = RequestState.BattleBusy(p) },
                        {}, {}, showMonsterData = show.value, monsterDatabase = db)
                } } } }
                find("Frost Wolf")
                assertTrue(calls.isEmpty())
                scenario.onActivity { show.value = true }
                find(cached)
                click(context.getString(R.string.game_ui_named_details, "Unknown Wisp"))
                find(context.getString(R.string.game_ui_close))
                val missing = context.getString(R.string.battle_monster_unknown)
                assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any { it.text?.contains(missing) == true })
                finishRefresh.countDown()
                find(missing)
                click(context.getString(R.string.game_ui_close))
                find(summary)
                click(context.getString(R.string.game_ui_named_details, "Ember Wyrm"))
                detail.lines().forEach { find(it) }
                click(context.getString(R.string.game_ui_close))
                assertEquals(listOf("isekai"), calls.toList())
                scenario.onActivity { show.value = false }
                await { instrument.uiAutomation.rootInActiveWindow?.let { root -> flattened(root).none { it.text?.contains(summary) == true } } == true }
                scenario.onActivity {
                    program.value = BattleProgram("native", "Auto", listOf(RuleBlock(fields = RuleFields(
                        target = emptyVariables.parse("family(\"Dragonkin\") and attackType(\"Fire\") and power >= 1500"),
                        scores = listOf(TacticExpr.Field("power"))))))
                }
                click(context.getString(R.string.block_auto_run))
                await { submissions.size == 1 }
                assertEquals(BattleAction("attack", 2), submissions.single())
                assertEquals(listOf("isekai"), calls.toList())
            }
        } finally {
            finishRefresh.countDown()
            db.close()
            context.deleteDatabase(filename)
        }
    }

    /** Exercises automation across a replayed acknowledgement, pause, resume and new round.
     * No parameters. @return Unit. Callers: battleOnlySubmitsAfterStartAndWaitsForFreshAcknowledgedTurn.
     */
    private fun verifyTurnLoop() {
        val enemy = BattleEnemy(7,"Fixture", "1", 1f, targetable = true)
        val initial = BattlePage("fixture", emptyList(), listOf(enemy), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f,
            controls = listOf(BattleControl("attack", true)))
        val strategy = potionAndAttackFixture("Fixture")
        val state = mutableStateOf<RequestState>(RequestState.BattleReady(initial))
        val calls = java.util.concurrent.CopyOnWriteArrayList<BattleAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                BattleSessionScreen({ BattleSessionState(state.value) }, "Isekai", strategy, {}, true, false, 0,
                    { byteArrayOf() }, {}, {}, { page, action, _ -> calls.add(action); state.value = RequestState.BattleBusy(page) }, {}, {})
            } } } }
            val start = context.getString(R.string.block_auto_run); val pause = context.getString(R.string.block_pause)
            val refresh = context.getString(R.string.app_refresh_page)
            /** Checks the refresh action and closes the popup before returning to battle.
             * No parameters. @return Boolean enabled state. Callers: verifyTurnLoop.
             */
            fun refreshEnabled(): Boolean {
                click(context.getString(R.string.stats_menu))
                val enabled = generateSequence(find(refresh)) { it.parent }.any { it.isClickable && it.isEnabled }
                instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                find(context.getString(R.string.stats_menu))
                return enabled
            }
            find(start); assertTrue(calls.isEmpty()); click(start); await { calls.size == 1 }
            val second = initial.copy(turnKey = Any())
            scenario.onActivity { state.value = RequestState.BattleReady(second) }; await { calls.size == 2 }
            await { !refreshEnabled() } // Confirm Busy was rendered before replaying the last acknowledgement.
            scenario.onActivity { state.value = RequestState.BattleReady(second) } // Replay must not submit twice.
            find(start); assertEquals(2, calls.size)
            scenario.onActivity { state.value = RequestState.BattleReady(initial.copy(turnKey = Any())) }
            click(start); await { calls.size == 3 }; click(pause)
            find(start)
            scenario.onActivity { state.value = RequestState.BattleReady(initial.copy(turnKey = Any())) }
            await { refreshEnabled() }; assertEquals(List(3) { BattleAction("attack", 7) }, calls.toList())
            click(start); await { calls.size == 4 }
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.onActivity { state.value = RequestState.BattleReady(initial.copy(turnKey = Any())) }
            scenario.moveToState(Lifecycle.State.RESUMED)
            find(start); await { refreshEnabled() }; assertEquals(4, calls.size)
            click(start); await { calls.size == 5 }
            // A fresh round may arrive without the UI ever displaying a completion page.
            val nextRound = initial.copy(round = BattleRoundFacts(current = 2), turnKey = Any())
            scenario.onActivity { state.value = RequestState.BattleReady(nextRound) }
            find(context.getString(R.string.game_ui_battle_round, "2", "—"))
            find(start); await { refreshEnabled() }; assertEquals(5, calls.size)
            click(start); await { calls.size == 6 }
            scenario.onActivity { state.value = RequestState.BattleReady(nextRound.copy(isComplete = true, turnKey = Any())) }
            find(context.getString(R.string.app_back)); assertEquals(6, calls.size)
        }
    }

    @Test fun stopRuleAllowsManualHealingAndReevaluatesOnlyInTheSameArmedRound() {
        val strategy = BattleProgram("test", "Manual heal", listOf(RuleBlock(conditions = listOf(Predicate()), move = Move.Wait), RuleBlock()))
        val heal = BattleActionOption("311", "Fixture heal", "magic", 311, false)
        val initial = BattlePage("fixture", listOf(BattleVital("Health", "10", 0.1f)),
            listOf(BattleEnemy(1, "Fixture foe", "1", 1f, targetable = true)), listOf(heal),
            emptyList(), emptyList(), emptyList(), emptyList(), "", 0f,
            controls = listOf(BattleControl("attack", true)), round = BattleRoundFacts(current = 1))
        val state = mutableStateOf<RequestState>(RequestState.BattleReady(initial))
        val calls = java.util.concurrent.CopyOnWriteArrayList<BattleAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                BattleSessionScreen({ BattleSessionState(state.value) }, "Isekai", strategy, {}, true, false, 0,
                    { byteArrayOf() }, {}, {}, { page, action, _ -> calls.add(action); state.value = RequestState.BattleBusy(page) }, {}, {})
            } } } }
            val start = context.getString(R.string.block_auto_run)
            val pause = context.getString(R.string.block_pause)
            val stopped = context.getString(R.string.block_halt, 1)
            /** Displays the acknowledged [page] (BattlePage). Returns Unit.
             * Callers: stopRuleAllowsManualHealingAndReevaluatesOnlyInTheSameArmedRound.
             */
            fun acknowledge(page: BattlePage) = scenario.onActivity { state.value = RequestState.BattleReady(page) }
            click(start); find(stopped); find(pause)
            assertTrue(calls.isEmpty())
            click(heal.name); await { calls.size == 1 }
            assertEquals(BattleAction("magic", skill = 311), calls.single())
            acknowledge(initial) // A replay of the stopped turn cannot submit.
            find(pause); find(stopped)
            val healthy = initial.copy(turnKey = Any(), playerVitals = listOf(BattleVital("Health", "80", 0.8f)))
            acknowledge(healthy); await { calls.size == 2 }
            assertEquals(BattleAction("attack", 1), calls.last())

            acknowledge(initial.copy(turnKey = Any())); find(stopped); click(pause); find(start)
            acknowledge(healthy.copy(turnKey = Any())); find(start); assertEquals(2, calls.size)
            acknowledge(initial.copy(turnKey = Any())); click(start); find(stopped); find(pause)
            acknowledge(healthy.copy(round = BattleRoundFacts(current = 2), turnKey = Any()))
            find(start); assertEquals(2, calls.size)
        }
    }

    /** 验证换轮后快捷栏和各操作面板的剩余冷却，及随后攻击产生的倒计时。
     * 无入参，返回 Unit。Callers: AndroidJUnitRunner。
     */
    @Test fun nextRoundDisplaysSkillSpellAndItemCooldowns() {
        val skill = BattleActionOption("skill-1", "Fixture skill", "magic", 1, true, enabled = false)
        val spell = BattleActionOption("spell-1", "Fixture spell", "magic", 2, false, enabled = false)
        val item = BattleActionOption("item-1", "Fixture item", "items", 3, false, enabled = false)
        val field = BattlePage("fixture", emptyList(), listOf(BattleEnemy(1, "Target", "1", 1f)),
            listOf(skill, spell), listOf(skill), listOf(spell), listOf(item), emptyList(), "", 0f,
            controls = listOf("attack", "skill", "items").map { BattleControl(it, true) },
            round = BattleRoundFacts(current = 2, total = 5))
        val end = field.copy(isComplete = true, completionControl = BattleContinuation("Next round"),
            round = BattleRoundFacts(current = 1, total = 5), encounterKey = Any(), turnKey = Any(),
            remainingCooldowns = mapOf(skill.name to 4, spell.name to 2, item.name to 39))
        val current = mutableStateOf(field.afterRoundContinuation(end))
        /** 返回 [n]（Int）回合的本地化冷却文字 String。Callers: nextRoundDisplaysSkillSpellAndItemCooldowns。 */
        fun left(n: Int) = context.resources.getQuantityString(R.plurals.game_ui_cd_left, n, n)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                Box(Modifier.safeDrawingPadding()) { BattleScreen(current.value, false, {}, false, true, false, true, {}, null, {}) }
            } } } }
            find(skill.name + " · " + left(4))
            find(spell.name + " · " + left(2))
            click(context.getString(R.string.game_ui_skills)); find(left(4))
            click(context.getString(R.string.game_ui_magic)); find(left(2))
            click(context.getString(R.string.game_ui_items)); find(left(39))
            val attack = org.json.JSONObject().put("textlog", org.json.JSONArray().put(
                org.json.JSONObject().put("t", "You hit Target for 10 damage.")))
            val next = requireNotNull(BattlePageParser.parseActionResponse(current.value, attack,
                HvWorld.Persistent, HvRoute.Battle.url(HvWorld.Persistent)))
            scenario.onActivity { current.value = next }
            find(skill.name + " · " + left(3))
            find(spell.name + " · " + left(1))
            click(context.getString(R.string.game_ui_skills)); find(left(3))
            click(context.getString(R.string.game_ui_magic)); find(left(1))
            click(context.getString(R.string.game_ui_items)); find(left(38))
        }
    }

    /** 检查流派未知时不误报流派，日志、战斗和自动操作仍可用。无参数，返回 Unit。Callers: AndroidJUnit4。 */
    @Test fun battleActionsRemainAccessibleBesideAutoControl() {
        val page = BattlePage(
            token = "fixture", playerVitals = emptyList(), enemies = emptyList(), quickActions = emptyList(),
            skills = listOf(BattleActionOption("skill-1", "Fixture skill", "skill", 1, false)),
            spells = listOf(BattleActionOption("spell-1", "Fixture spell", "magic", 2, false)),
            items = listOf(BattleActionOption("item-1", "Fixture item", "items", 3, false)),
            log = emptyList(), completion = "", experienceBarWidth = 0f,
            controls = listOf(BattleControl("attack", true), BattleControl("skill", true), BattleControl("items", true)),
        )
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                Box(Modifier.safeDrawingPadding()) { BattleScreen(page, false, {}, false, true, false, true, {}, null, {}) }
            } } } }
            listOf(R.string.game_ui_attack, R.string.game_ui_skills, R.string.game_ui_magic, R.string.game_ui_items)
                .forEach { find(context.getString(it)) }
            find(context.getString(R.string.block_auto_run))
            val builds = context.resources.getStringArray(R.array.battle_hud_builds)
            assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any { it.text?.toString()?.substringBefore(" · ") in builds })
            click(context.getString(R.string.game_ui_battle_log))
            find(context.getString(R.string.game_ui_battle_log_empty))
            click(context.getString(R.string.game_ui_close))
            click(context.getString(R.string.game_ui_skills)); find("Fixture skill")
            click(context.getString(R.string.game_ui_items)); find("Fixture item")
        }
    }

    /** Checks manual targeting and automatic play after refreshing with only slot ten available.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun tenthEnemyCanBeAttackedManuallyAndAutomaticallyAcrossRefresh() {
        val html = """
            <div id="battle_main">
              <div id="pane_action"><img id="ckey_attack" onclick="battle.lock_action(this,0,'attack')"></div>
              <div id="pane_monster">
                <div id="mkey_1"><div class="btm3">Inactive foe</div></div>
                <div id="mkey_0" onclick="battle.hover_target(this); battle.commit_target(10)">
                  <div class="btm3">Tenth foe</div><div class="chbd"><img alt="health" style="width:60px"></div>
                </div>
              </div>
            </div><script>var battle_token='fixture';</script>
        """.trimIndent()
        val state = mutableStateOf(RequestState.BattleReady(BattlePageParser.parseBattle(html)))
        val program = BattleProgram("attack", "Attack", listOf(RuleBlock()))
        val calls = java.util.concurrent.CopyOnWriteArrayList<Pair<BattlePage, BattleAction>>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                BattleSessionScreen({ BattleSessionState(state.value) }, "Persistent", program, {}, true, false, 0,
                    { byteArrayOf() }, { state.value = RequestState.BattleReady(BattlePageParser.parseBattle(html)) }, {},
                    { page, action, _ -> calls.add(page to action) }, {}, {})
            } } } }
            click("Tenth foe")
            await { calls.size == 1 }
            assertEquals(BattleAction("attack", 10), calls.single().second)
            click(context.getString(R.string.stats_menu))
            click(context.getString(R.string.app_refresh_page))
            await { state.value.page !== calls.first().first }
            click(context.getString(R.string.block_auto_run))
            await { calls.size == 2 }
            assertSame(state.value.page, calls.last().first)
            assertEquals(BattleAction("attack", 10), calls.last().second)
        }
    }

    /** Verifies spell targeting keeps the server outlines and resets on the next turn.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun manualSpellTargetsTheChosenEnemyAndResetsOnANewTurn() {
        val spell = BattleActionOption("111", "Fixture bolt", "magic", 111, true)
        val shortcut = spell.copy(id = "qb11", name = "Quick bolt")
        val heal = BattleActionOption("311", "Fixture heal", "magic", 311, false)
        val enemy = BattleEnemy(1, "First foe", "1", 1f, targetable = true, borderRgb = 0xA60091)
        val page = BattlePage(
            token = "fixture", playerVitals = emptyList(),
            enemies = listOf(enemy, enemy.copy(target = 7, name = "Second foe", borderRgb = 0xBD1F05)),
            quickActions = listOf(shortcut), skills = emptyList(), spells = listOf(spell, heal), items = emptyList(),
            log = emptyList(), completion = "", experienceBarWidth = 0f,
            controls = listOf(BattleControl("attack", true), BattleControl("skill", true)),
        )
        val current = mutableStateOf(page)
        val calls = java.util.concurrent.CopyOnWriteArrayList<BattleAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                Box(Modifier.safeDrawingPadding()) { BattleScreen(current.value, false, { calls.add(it) }, false, false, false, false, {}, null, {}) }
            } } } }
            val magic = context.getString(R.string.game_ui_magic)
            fun nextTurn() {
                val round = (current.value.round.current ?: 1) + 1
                scenario.onActivity {
                    current.value = current.value.copy(turnKey = Any(), round = BattleRoundFacts(current = round, total = 5))
                }
                find(context.getString(R.string.game_ui_battle_round, round.toString(), "5"))
            }

            /** Checks each visible card's top edge in the light test theme, away from the corner radius.
             * No parameters. @return Unit. Callers: manualSpellTargetsTheChosenEnemyAndResetsOnANewTurn.
             */
            fun checkOutlines() {
                find(page.enemies.last().name)
                instrument.uiAutomation.waitForIdle(450, 5000)
                val edges = page.enemies.associateWith { foe ->
                    val card = generateSequence(find(foe.name)) { it.parent }.first { it.isClickable }
                    android.graphics.Rect().also { card.getBoundsInScreen(it) }
                }
                val screen = requireNotNull(instrument.uiAutomation.takeScreenshot())
                try {
                    edges.forEach { (foe, bounds) ->
                        val color = battleEnemyAccent(requireNotNull(foe.borderRgb), dark = false).toArgb()
                        assertEquals("${foe.name} $bounds", color, screen.getPixel(bounds.centerX(), bounds.top + 1))
                    }
                } finally {
                    screen.recycle()
                }
            }
            checkOutlines()
            click(magic)
            click(spell.name)
            val prompt = find(context.getString(R.string.game_ui_choose_target, spell.name))
            checkOutlines()
            assertFalse("The target prompt must not cancel the spell when tapped",
                generateSequence(prompt) { it.parent }.any { it.isClickable })
            assertTrue(calls.isEmpty())
            click("Second foe")
            await { calls.size == 1 }
            assertEquals(BattleAction("magic", 7, 111), calls.last())

            nextTurn()
            click(shortcut.name)
            find(context.getString(R.string.game_ui_choose_target, shortcut.name))
            click(shortcut.name)
            click("First foe")
            await { calls.size == 2 }
            assertEquals(BattleAction("magic", 1, 111), calls.last())

            nextTurn()
            click("Second foe")
            await { calls.size == 3 }
            assertEquals(BattleAction("attack", 7), calls.last())
            nextTurn()
            click(magic)
            click(heal.name)
            await { calls.size == 4 }
            assertEquals(BattleAction("magic", skill = 311), calls.last())
            nextTurn()
            click(shortcut.name)
            click(context.getString(R.string.game_ui_cancel_selection))
            click("First foe")
            await { calls.size == 5 }
            assertEquals(BattleAction("attack", 1), calls.last())
        }
    }

    /** Entry checks without tapping Auto. Cancellation allows manual start; leaving ends the next check.
     * No parameters. Returns Unit. Callers: AndroidJUnitRunner with facePresenceEmulator=true.
     */
    @Test fun facePresencePromptIsCancelledWhenLeavingNextRound() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("facePresenceEmulator") == "true")
        org.junit.Assume.assumeTrue(android.os.Build.MODEL.contains("sdk_gphone"))
        val first = BattlePage("fixture", emptyList(), listOf(BattleEnemy(7, "Fixture", "1", 1f, targetable = true)),
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f,
            controls = listOf(BattleControl("attack", true)), round = BattleRoundFacts(current = 1, total = 3))
        val completed = first.copy(turnKey = Any(), isComplete = true, completionControl = BattleContinuation("Next round"))
        val next = first.copy(turnKey = Any(), encounterKey = Any(), round = BattleRoundFacts(current = 2, total = 3))
            .afterRoundContinuation(completed)
        val state = mutableStateOf<RequestState>(RequestState.BattleReady(first))
        val strategy = potionAndAttackFixture("Fixture")
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val waiting = context.getString(R.string.face_presence_waiting)
        val auto = context.getString(R.string.block_auto_run)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                BattleSessionScreen(
                    session = { BattleSessionState(state.value) }, world = "Isekai", program = strategy,
                    onSettings = {}, settingsEnabled = true, autoNextRound = true, faceAutoStart = true,
                    responseRevision = 0, loadImage = { byteArrayOf() }, onRetry = {}, onRiddleAction = {},
                    onSubmitBattleAction = { page, _, _ -> calls.incrementAndGet(); state.value = RequestState.BattleBusy(page) },
                    onContinue = { state.value = RequestState.BattleBusy(completed) }, onLeaveBattle = {},
                )
            } } } }
            find(waiting)
            val checking = battleBounds("Fixture", auto)
            assertEquals(0, calls.get())
            click(context.getString(R.string.app_cancel))
            await { flattened(instrument.uiAutomation.rootInActiveWindow).none { it.text == waiting } }
            assertEquals(checking, battleBounds("Fixture", auto))
            assertEquals(0, calls.get())
            click(auto)
            await { calls.get() == 1 }
            scenario.onActivity { state.value = RequestState.BattleReady(completed) }
            await { (state.value as? RequestState.BattleBusy)?.page === completed }
            scenario.onActivity { state.value = RequestState.BattleReady(next) }
            find(waiting)
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            find(auto)
            assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any { it.text == waiting })
            assertEquals(1, calls.get())
            click(auto)
            await { calls.get() == 2 }
        }
    }

    @Test fun consecutiveRoundsKeepTheFieldAndRequireAnExplicitStartForEachWave() {
        val enemy = BattleEnemy(7, "Fixture", "1", 1f, targetable = true)
        val initial = BattlePage("fixture", emptyList(), listOf(enemy), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f,
            controls = listOf(BattleControl("attack", true)))
        val strategy = potionAndAttackFixture("Fixture")
        val state = mutableStateOf<RequestState>(RequestState.BattleReady(initial))
        val calls = java.util.concurrent.CopyOnWriteArrayList<BattleAction>()
        val continuations = java.util.concurrent.atomic.AtomicInteger()
        val autoNext = mutableStateOf(true)
        val continuation = BattleContinuation("Next round")
        fun completed(page: BattlePage) = page.copy(isComplete = true, completionControl = continuation, turnKey = Any(),
            enemies = emptyList(), controls = emptyList(), completionLines = listOf("Intermediate result"))
        fun nextRound(number: Int) = initial.copy(enemies = listOf(enemy.copy(target = number, name = "Round $number foe")),
            turnKey = Any(), round = BattleRoundFacts(current = number, total = 5))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                BattleSessionScreen(
                    session = { BattleSessionState(state.value) }, world = "Isekai", program = strategy,
                    onSettings = {}, settingsEnabled = true, autoNextRound = autoNext.value,
                    responseRevision = 0, loadImage = { byteArrayOf() },
                    onRetry = {}, onRiddleAction = {},
                    onSubmitBattleAction = { page, action, _ -> calls.add(action); state.value = RequestState.BattleBusy(page) },
                    onContinue = {
                        val page = (state.value as RequestState.BattleReady).page
                        assertEquals(continuation, it)
                        continuations.incrementAndGet()
                        state.value = RequestState.BattleBusy(page)
                    },
                    onLeaveBattle = {},
                )
            } } } }
            val auto = context.getString(R.string.block_auto_run)
            val pause = context.getString(R.string.block_pause)
            fun acknowledge(page: BattlePage) = scenario.onActivity { state.value = RequestState.BattleReady(page) }
            fun bounds(label: String) = android.graphics.Rect().also { find(label).getBoundsInScreen(it) }
            // Manual combat advances the round without starting an attack.
            val initialBounds = bounds(enemy.name)
            acknowledge(completed(initial))
            await { continuations.get() == 1 }
            await { generateSequence(find(enemy.name)) { it.parent }.none { it.isClickable && it.isEnabled } }
            assertEquals(initialBounds, bounds(enemy.name))
            assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any { it.isVisibleToUser && it.text == "Intermediate result" })
            val second = nextRound(2)
            acknowledge(second)
            find("Round 2 foe"); find(auto); assertTrue(calls.isEmpty())

            // Completing a round stops even an explicitly started strategy.
            click(auto); await { calls.size == 1 }; find(pause)
            acknowledge(completed(second)); await { continuations.get() == 2 }
            find("Round 2 foe"); find(auto)
            val third = nextRound(3)
            acknowledge(third); find("Round 3 foe"); find(auto)
            assertEquals(listOf(BattleAction("attack", 2)), calls.toList())
            click(auto); await { calls.size == 2 }
            assertEquals(listOf(BattleAction("attack", 2), BattleAction("attack", 3)), calls.toList())

            // The strategy also stays idle after an in-flight action is paused.
            click(pause); find(auto)
            acknowledge(completed(third)); await { continuations.get() == 3 }
            val fourth = nextRound(4)
            acknowledge(fourth); find("Round 4 foe"); assertEquals(2, calls.size)

            scenario.onActivity { autoNext.value = false }
            click(auto); await { calls.size == 3 }
            acknowledge(completed(fourth)); find("Intermediate result")
            assertEquals(3, continuations.get())
            click(continuation.label); await { continuations.get() == 4 }
            val last = nextRound(5)
            acknowledge(last); find("Round 5 foe"); find(auto); assertEquals(3, calls.size)
            scenario.onActivity { autoNext.value = true }
            click(auto); await { calls.size == 4 }
            acknowledge(last.copy(isComplete = true, completionLines = listOf("Final result"), turnKey = Any()))
            find("Final result"); find(context.getString(R.string.app_back))
            assertEquals(4, continuations.get()); assertEquals(4, calls.size)
        }
    }

    /**
     * Checks the Chinese daily summary, disabled states and rule disclosure across Tower responses.
     * Parameters: None.
     * @return [Unit]. Fails on a missing figure, stale disclosure or a spurious challenge.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun towerShowsDailyLimitsAndResetsRulesOnRefresh() {
        val initial = BattleModesPage.Tower("1st", "36 (45 Rounds)", "IWBTH, Monster Level 360", "1 / 3", "1 / 1",
            listOf("每层的难度和怪物等级固定。"), null, emptyList())
        val page = mutableStateOf(initial)
        val revision = mutableStateOf(0)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val config = android.content.res.Configuration(activity.resources.configuration)
                    .apply { setLocale(java.util.Locale.SIMPLIFIED_CHINESE) }
                val localized = activity.createConfigurationContext(config)
                activity.setContent {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides localized,
                        androidx.compose.ui.platform.LocalConfiguration provides config) {
                        ProvideLocalizedText { ProvideGameTextScope(HvRoute.Tower.url(HvWorld.Isekai).toString()) {
                            MaterialTheme {
                                Box(Modifier.safeDrawingPadding()) {
                                    BattleModesScreen(page.value, PageInteraction(true, true), {},
                                        { fail("A disabled Tower must not submit") }, revision.value)
                                }
                            }
                        } }
                    }
                }
            }
            find("第 36 层")
            find("战斗场次 45")
            find("怪物等级 360")
            find("今日通关已达上限")
            val attempts = android.graphics.Rect().also { find(initial.attempts).getBoundsInScreen(it) }
            val clears = android.graphics.Rect().also { find(initial.clears).getBoundsInScreen(it) }
            assertTrue(attempts.right < clears.left && attempts.top == clears.top)
            find("排名 第 1 名")
            val rule = initial.rules.single()
            val root = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            assertFalse(flattened(root).any { it.text?.toString() in setOf(rule, "开始挑战") })
            click("规则")
            find(rule)
            scenario.onActivity { revision.value++ }
            await {
                instrument.uiAutomation.rootInActiveWindow?.let { current ->
                    flattened(current).none { it.text?.toString() == rule }
                } == true
            }
            scenario.onActivity { page.value = initial.copy(attempts = "3 / 3", clears = "0 / 1") }
            find("今日尝试已达上限")
            scenario.onActivity { page.value = initial.copy(clears = "0 / 1", rules = emptyList(), messages = listOf("体力不足")) }
            find("体力不足")
            find("暂不可挑战")
            assertFalse(flattened(requireNotNull(instrument.uiAutomation.rootInActiveWindow)).any { it.text?.toString() == "规则" })
        }
    }

    /**
     * Checks that a Tower challenge is gated by the page permissions and confirmation dialog.
     * Parameters: None.
     * @return [Unit]. Fails if cancellation submits or confirmation changes the server action.
     * Callers: AndroidJUnit4 instrumentation runner via [Test].
     */
    @Test fun towerConfirmsTheDisplayedFloorAndSubmitsOnce() {
        val action = NativeAction(HvRoute.Tower.url(HvWorld.Isekai), label = "开始挑战",
            fields = listOf("initid" to "73"), confirmation = "The Tower\n36 (45 Rounds)\nIWBTH, Monster Level 360")
        val page = BattleModesPage.Tower("Unranked", "36 (45 Rounds)", "IWBTH, Monster Level 360", "1 / 3", "0 / 1",
            listOf("Fixture rule"), action, emptyList())
        val ready = mutableStateOf(false)
        val submissions = java.util.concurrent.CopyOnWriteArrayList<NativeAction>()
        lateinit var localized: android.content.Context
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val config = android.content.res.Configuration(activity.resources.configuration)
                    .apply { setLocale(java.util.Locale.SIMPLIFIED_CHINESE) }
                localized = activity.createConfigurationContext(config)
                activity.setContent {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides localized,
                        androidx.compose.ui.platform.LocalConfiguration provides config) {
                        ProvideLocalizedText { ProvideGameTextScope(HvRoute.Tower.url(HvWorld.Isekai).toString()) {
                            MaterialTheme {
                                Box(Modifier.safeDrawingPadding()) {
                                    BattleModesScreen(page, PageInteraction(true, ready.value), {}, { submissions.add(it) })
                                }
                            }
                        } }
                    }
                }
            }
            val button = find("开始挑战")
            assertFalse(generateSequence(button) { it.parent }.any { it.isClickable && it.isEnabled })
            scenario.onActivity { ready.value = true }
            click("开始挑战")
            find(localized.getString(R.string.game_ui_battle_floor, 36))
            find(localized.getString(R.string.game_ui_rounds_label) + " 45")
            find(localized.getString(R.string.game_ui_difficulty) + " I Wanna")
            find(localized.getString(R.string.game_ui_monster_level) + " 360")
            click(localized.getString(R.string.app_cancel))
            find(page.attempts)
            assertTrue(submissions.isEmpty())
            click("开始挑战")
            click(localized.getString(R.string.app_confirm))
            await { submissions.toList() == listOf(action) }
        }
    }

    @Test fun grindFestRulesStayVisibleAcrossResponses() {
        val firstRule = "Fixture A1"
        val secondRule = "Fixture B1"
        val initial = BattleModesPage.GrindFest("1000", "5", listOf(firstRule, secondRule), null, emptyList())
        val page = mutableStateOf(initial)
        val revision = mutableStateOf(0)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                Box(Modifier.safeDrawingPadding()) { BattleModesScreen(page.value, PageInteraction(true, true), {}, {}, revision.value) }
            } } } }
            val rule = find(firstRule)
            assertFalse(generateSequence(rule) { it.parent }.any { it.isClickable })
            find(secondRule)
            val updatedRule = "Fixture B2"
            scenario.onActivity {
                page.value = initial.copy(rules = listOf(firstRule, updatedRule))
                revision.value++
            }
            find(updatedRule)
            find(firstRule)
        }
    }

    @Test fun arenaSubmitsTheDisplayedChallengeOnlyAfterConfirmation() {
        val challenge = ArenaChallenge(3, "Fixture challenge", "Hard", "30", "10", "2x",
            "300", "", "", true)
        val submissions = java.util.concurrent.CopyOnWriteArrayList<ArenaChallenge>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                Box(Modifier.safeDrawingPadding()) { ArenaScreen(ArenaPage("fixture", listOf(challenge)), false) { submissions.add(it) } }
            } } } }
            val start = context.getString(R.string.game_ui_start)
            find(challenge.name)
            click(start)
            find(context.getString(R.string.game_ui_entry_cost, challenge.entryCost))
            val cancel = context.getString(R.string.game_ui_cancel)
            click(cancel)
            await {
                instrument.uiAutomation.rootInActiveWindow?.let { root ->
                    flattened(root).none { it.isVisibleToUser && it.text?.toString() == cancel }
                } == true
            }
            assertTrue(submissions.isEmpty())
            click(start)
            find(context.getString(R.string.game_ui_entry_cost, challenge.entryCost))
            click(start)
            await { submissions.toList() == listOf(challenge) }
        }
    }

    @Test fun ringOfBloodConfirmsTheSelectedChallengeCost() {
        val action = NativeAction(HvRoute.RingOfBlood.url(HvWorld.Persistent), label = "Fixture entry",
            confirmation = "Confirm entry")
        val challenge = BattleModesChallenge("Fixture opponent", "Hard", "30", "1", "2x",
            "7", "", "", action)
        val page = BattleModesPage.RingOfBlood("Fixture balance", listOf(challenge), emptyList())
        val submissions = java.util.concurrent.CopyOnWriteArrayList<NativeAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                Box(Modifier.safeDrawingPadding()) { BattleModesScreen(page, PageInteraction(true, true), {}, { submissions.add(it) }) }
            } } } }
            find(page.tokenBalance)
            click(context.getString(R.string.game_ui_start))
            find(challenge.entryCost)
            assertTrue(submissions.isEmpty())
            click(context.getString(R.string.app_confirm))
            await { submissions.toList() == listOf(action) }
        }
    }

    /** 验证装备分组、材料不足时仍可查属性，以及只有确认后才提交对应的装备编号。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun switchingItemWorldEquipmentUsesTheSelectedEntry() {
        val action = NativeAction(HvRoute.ItemWorld.url(HvWorld.Persistent), label = "Fixture entry",
            fields = listOf("eqids[]" to "2"))
        val first = BattleModesEquipment("1", "Fixture A", "Fixture group", "0 / 6 / 25", "7", "11", "30", "Hard",
            listOf(BattleModesMaterial("World Seed", 3, 2)), true, "Fixture shortage", null, equipmentDetails = "Fixture stats")
        val second = first.copy(id = "2", name = "Fixture B", unavailableReason = null, start = action,
            materials = listOf(BattleModesMaterial("World Seed", 3, 74)))
        val filter = NativeAction(action.url, method = "GET", label = "Fixture filter")
        val page = BattleModesPage.ItemWorld(listOf(BattleModesFilter(filter.label, false, filter)), listOf(first, second), emptyList())
        val submissions = java.util.concurrent.CopyOnWriteArrayList<NativeAction>()
        val navigations = java.util.concurrent.CopyOnWriteArrayList<NativeAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                Box(Modifier.safeDrawingPadding()) {
                    BattleModesScreen(page, PageInteraction(true, true), { navigations.add(it) }, { submissions.add(it) })
                }
            } } } }
            find(first.group)
            find(requireNotNull(first.unavailableReason))
            click(first.name)
            find(first.equipmentDetails)
            click(context.getString(R.string.game_ui_close))
            click(filter.label)
            await { navigations.toList() == listOf(filter) }
            val enter = context.getString(R.string.game_ui_enter)
            click(enter)
            find(action.label)
            find(second.name)
            find("IW 6/25")
            click(context.getString(R.string.app_cancel))
            click(enter)
            find(action.label)
            assertTrue(submissions.isEmpty())
            click(context.getString(R.string.app_confirm))
            await { submissions.toList() == listOf(action) }
        }
    }

    /** 检查按目录区分的战斗图标缓存、并发合并与损坏图片处理。无参数，返回 Unit。Callers: AndroidJUnit4。 */
    @Test fun battleIconsShareLoadsAndSeparateEffects() = runBlocking {
        val data = context.resources.openRawResource(R.drawable.hv_a_0530).use { it.readBytes() }
        val calls = mutableListOf<String>()
        val icons = BattleIcons { path ->
            calls.add(path)
            delay(10)
            if (path == "/y/e/missing.png") byteArrayOf(0) else data
        }
        val images = List(5) { async { icons.load("a/sample") } }.awaitAll()
        val action = requireNotNull(images.first())
        assertEquals(30, action.width)
        assertEquals(32, action.height)
        images.forEach { assertSame(action, it) }
        assertSame(action, icons.cached("a/sample"))
        assertNotSame(action, requireNotNull(icons.load("e/sample")))
        repeat(2) { assertNull(icons.load("e/missing")) }
        assertEquals(listOf("/y/a/sample.png", "/y/e/sample.png", "/y/e/missing.png"), calls)
    }

    /** 用实际补给、场景和主题组件核对六语言的窄屏排版和条件语序。无参数，返回 Unit。Callers: AndroidJUnit4。 */
    @Test fun localizedPreparationAndSceneLabelsFit() {
        val supplies = listOf("Draught", "Potion", "Elixir").flatMap { kind ->
            listOf("Health", "Mana", "Spirit").map { stat -> Supply("$stat $kind", 282, 100) }
        }
        val appearance = AppAppearance()
        val icons = BattleIcons { error("Unexpected artwork: $it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (tag in listOf("ja", "ko", "en", "zh-CN", "zh-TW", "zh-HK")) for (scale in listOf(1f, 1.3f)) {
                val locale = java.util.Locale.forLanguageTag(tag)
                val config = android.content.res.Configuration(context.resources.configuration).apply {
                    setLocale(locale)
                    fontScale = scale
                }
                val localized = context.createConfigurationContext(config)
                val rendered = java.util.concurrent.CountDownLatch(1)
                val width = if (scale == 1f) 400 else 320
                val preset = "竞技场单手 · 低血手动接管"
                lateinit var root: RootForTest
                scenario.onActivity { activity -> activity.setContent {
                    val view = LocalView.current
                    root = view as RootForTest
                    CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides config,
                        LocalDensity provides Density(LocalDensity.current.density, scale)) {
                        ProvideLocalizedText { ObeliskTheme(appearance, rememberStylePalettes(appearance, dark = true), icons) {
                            androidx.compose.runtime.key(tag, scale) {
                                androidx.compose.material3.Surface(Modifier.safeDrawingPadding().width(width.dp)) {
                                    Column(Modifier.padding(horizontal = 16.dp).onSizeChanged {
                                        if (android.os.Build.VERSION.SDK_INT >= 29 && view.isHardwareAccelerated) {
                                            view.viewTreeObserver.registerFrameCommitCallback { rendered.countDown() }
                                        } else view.postOnAnimation { rendered.countDown() }
                                    }) {
                                        androidx.compose.material3.Text(Predicate().label())
                                        androidx.compose.material3.Text(Predicate(Reading.Enemies, Comparison.AtLeast, 3).label())
                                        BattleSupplyGrid(supplies, false) { error("Unexpected purchase") }
                                        SceneAssignment(overviewScenes[1].second, battleSceneLabel(BattleScene.Battle1000), null, width == 320, true) {}
                                        SceneAssignment(overviewScenes[0].second, battleSceneLabel(BattleScene.Arena), preset, width == 320, true) {}
                                        ThemeModePreviews(appearance) {}
                                    }
                                }
                            }
                        } }
                    }
                } }
                assertTrue("$tag $scale: frame", rendered.await(30, java.util.concurrent.TimeUnit.SECONDS))
                instrument.waitForIdleSync()
                battleFrame("labels-$tag-$scale")
                scenario.onActivity {
                    val lines = mutableMapOf<String, Int>()
                    for (node in root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false)) {
                        val read = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
                        val layouts = mutableListOf<TextLayoutResult>()
                        read(layouts)
                        for (layout in layouts) {
                            val text = layout.layoutInput.text.text
                            lines[text] = layout.lineCount
                            assertTrue("$tag $scale $text", (0 until layout.lineCount).none { layout.isLineEllipsized(it) })
                        }
                    }
                    val r = localized.resources
                    val labels = listOf(R.string.check_draught_short, R.string.check_potion_short, R.string.check_elixir_short).flatMap { kind ->
                        listOf(R.string.game_ui_hp, R.string.game_ui_mp, R.string.game_ui_sp).map { r.getString(kind, r.getString(it)) }
                    }
                    assertEquals(9, labels.distinct().size)
                    for (label in labels + r.getString(R.string.theme_system_short)) {
                        assertEquals("$tag $scale $label: $lines", 1, lines[label])
                    }
                    if (scale == 1f) assertEquals("$tag: $lines", 1, lines[preset])
                    when (tag) {
                        "ja" -> assertTrue(lines.toString(), lines.keys.containsAll(listOf("HP 40%未満", "残りの敵 3以上", "グラインドフェスト")) && lines["グラインドフェスト"] == 1)
                        "ko" -> assertTrue(lines.toString(), lines.keys.containsAll(listOf("HP 40% 미만", "남은 적 3 이상")))
                        "en" -> assertTrue(lines.toString(), "HP below 40%" in lines)
                    }
                }
            }
        }
    }

    /** 按需保存稳定后的战场截图。[name] 是 String 文件名后缀，返回 Unit。
     * Callers: localizedPreparationAndSceneLabelsFit、narrowBattleHudKeepsLocalizedTextVisible、battleFieldKeepsCommandsAndUsesLocalizedGameArt。
     */
    private fun battleFrame(name: String) {
        val capture = InstrumentationRegistry.getArguments().getString("capture") ?: return
        instrument.uiAutomation.waitForIdle(450, 5000)
        val bitmap = requireNotNull(instrument.uiAutomation.takeScreenshot())
        File(context.getExternalFilesDir(null), "$capture-$name.png").outputStream().use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
        bitmap.recycle()
    }

    /** 在 320 dp 战场检查六种语言的流派、属性、长轮次和间隔。默认字号排两行且流派与间隔右对齐，大字号换行不截断。
     * 无参数。返回 Unit。Callers: AndroidJUnit4。
     */
    @Test fun narrowBattleHudKeepsLocalizedTextVisible() {
        val enemies = (1..10).map { BattleEnemy(it, "Enemy $it", "20", .75f, targetable = true) }
        val equipment = BattleEquipment(EquippedHand("Club", "1", false), EquippedHand("Axe", "2", false),
            BattleEquipment.schools.associateWith { if (it == "Wind") 150.0 else 20.0 })
        val page = BattlePage("fixture", listOf(BattleVital("Health", "22412", .8f), BattleVital("Mana", "5005", .7f),
            BattleVital("Spirit", "2168", .9f), BattleVital("Overcharge", "125%", .5f)), enemies,
            emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), "", 0f,
            equipment = equipment, round = BattleRoundFacts(current = 1000, total = 1000))
        val previous = page.copy().apply { recordConfirmedTurn(page, 1000L, null) }
        page.recordConfirmedTurn(previous, 2234L, null)
        val appearance = AppAppearance()
        val icons = BattleIcons { error("Unexpected artwork: $it") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (tag in listOf("en", "ja", "ko", "zh-CN", "zh-TW", "zh-HK")) for (scale in listOf(1f, 1.3f)) {
                val config = android.content.res.Configuration(context.resources.configuration).apply {
                    setLocale(java.util.Locale.forLanguageTag(tag))
                    fontScale = scale
                }
                val localized = context.createConfigurationContext(config)
                val strings = localized.resources
                val builds = strings.getStringArray(R.array.battle_hud_builds)
                val elements = strings.getStringArray(R.array.battle_hud_elements)
                assertEquals(BattleEquipment.builds.size, builds.distinct().size)
                assertEquals(BattleEquipment.schools.size, elements.distinct().size)
                val build = builds[BattleEquipment.builds.indexOf("DualWieldMage")]
                val element = elements[BattleEquipment.schools.indexOf("Wind")]
                val expected = listOf(strings.getString(R.string.game_ui_battle_round, "1000", "1000"), "$build · $element",
                    strings.getString(R.string.game_ui_enemy_targets, 10, 10), strings.getString(R.string.battle_turn_interval, "1234"))
                val measured = java.util.concurrent.CountDownLatch(1)
                lateinit var root: RootForTest
                scenario.onActivity { activity -> activity.setContent {
                    root = LocalView.current as RootForTest
                    CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides config,
                        LocalDensity provides Density(LocalDensity.current.density, scale)) {
                        ProvideLocalizedText { ObeliskTheme(appearance, rememberStylePalettes(appearance, dark = true), icons) {
                            androidx.compose.runtime.key(tag, scale) {
                                Box(Modifier.safeDrawingPadding().width(320.dp).onSizeChanged { measured.countDown() }) {
                                    BattleScreen(page, false, {}, false, false, false, false, {}, null, {})
                                }
                            }
                        } }
                    }
                } }
                assertTrue("$tag $scale: layout", measured.await(30, java.util.concurrent.TimeUnit.SECONDS))
                instrument.waitForIdleSync()
                find(expected[1])
                battleFrame("$tag-$scale")
                scenario.onActivity {
                    val seen = mutableMapOf<String, androidx.compose.ui.geometry.Rect>()
                    for (node in root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = false)) {
                        val read = node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action ?: continue
                        val layouts = mutableListOf<TextLayoutResult>()
                        read(layouts)
                        for (layout in layouts) {
                            val label = layout.layoutInput.text.text
                            if (label !in expected) continue
                            val bounds = node.boundsInRoot
                            seen[label] = bounds
                            // 语义中的段落宽度是布局约束，实际文字宽度由每一行的左右边界决定。
                            assertEquals(scale, layout.layoutInput.density.fontScale)
                            assertTrue("$tag $scale: $label $bounds", layout.multiParagraph.height <= bounds.height + 1 &&
                                (0 until layout.lineCount).all { line ->
                                    !layout.isLineEllipsized(line) && layout.getLineRight(line) - layout.getLineLeft(line) <= bounds.width + 1
                                })
                        }
                    }
                    assertEquals("$tag $scale", expected.toSet(), seen.keys)
                    if (scale == 1f) assertEquals("$tag: build / interval", seen.getValue(expected[1]).right,
                        seen.getValue(expected[3]).right, 1f)
                    if (scale == 1f) for ((left, right) in expected.chunked(2)) {
                        val first = seen.getValue(left)
                        val second = seen.getValue(right)
                        assertTrue("$tag: $left / $right", first.right < second.left && second.center.y in first.top..first.bottom)
                    }
                }
            }
        }
    }

    /** 在中文界面检查流派与属性、十个目标的描边、快捷栏、法术与道具切换及取消选择。无参数，返回 Unit。Callers: AndroidJUnit4。 */
    @Test fun battleFieldKeepsCommandsAndUsesLocalizedGameArt() {
        val effects = listOf("regen", "protection", "haste", "shadowveil", "spiritshield", "sparklife", "arcanemeditation", "riddlemaster")
            .mapIndexed { i, key -> BattleEffect(key, "", if (i < 4) (3 + i * 7).toString() else "autocast", key) }
        val spells = listOf("Freeze" to "0730", "Blizzard" to "0732", "Fimbulvetr" to "m1231", "Imperil" to "m_imperil",
            "Weaken" to "0333", "Cure" to "0530", "Regen" to "1030").mapIndexed { i, (name, key) ->
            BattleActionOption("spell-$i", name, "magic", 100 + i, i < 5, enabled = i != 1, manaCost = 13 + i * 9,
                group = if (i < 3) "Damage" else if (i < 5) "Deprecating" else "Curative", iconKey = key)
        }
        val enemies = listOf("Mikuru Asahina" to 0xBD1F05, "Viserion" to null, "Flying Spaghetti Monster" to 0xA60091,
            "Yuki Nagato" to 0xBD1F05, "Manbearpig" to 0xBD7400, "Urd" to 0xA60091, "Drogon" to null,
            "Skuld" to 0xA60091, "Ryouko Asakura" to 0xBD1F05, "Verdandi" to 0xA60091).mapIndexed { i, (name, rgb) ->
            BattleEnemy(i + 1, name, "412", listOf(.94f,.67f,.31f,.84f,.12f,1f,.51f,.98f,.35f,0f)[i], targetable = i != 9,
                magicFraction = listOf(.62f, .35f, 1f, .54f, .82f, .49f, .21f, .76f, .92f, 0f)[i],
                spiritFraction = listOf(.47f, .83f, .08f, .16f, .77f, .58f, .96f, .42f, .31f, 0f)[i],
                borderRgb = rgb,
                effects = if (i % 3 == 0 && i < 9) listOf(BattleEffect("Imperiled", "", "4", "imperil"),
                    BattleEffect("Freezing Limbs", "", "2", "coldslow")) else emptyList())
        }
        val page = BattlePage("fixture", listOf(BattleVital("Health", "22412", .78f), BattleVital("Mana", "5005", .68f),
            BattleVital("Spirit", "2168", .96f), BattleVital("Overcharge", "125%", .5f)), enemies,
            listOf(spells[5], spells[6], spells[3]) + spells.take(3),
            listOf(BattleActionOption("skill-1", "FUS RO DAH", "magic", 1, true, iconKey = "sfus")), spells,
            listOf("Health Draught", "Mana Potion", "Spirit Elixir").mapIndexed { i, name -> BattleActionOption("item-$i", name, "items", i, false) },
            emptyList(), "", 643f, round = BattleRoundFacts(current = 8, total = 25), playerEffects = effects,
            equipment = BattleEquipment(EquippedHand("Willow Staff", "1", false), EquippedHand("", null, true),
                BattleEquipment.schools.associateWith { if (it == "Wind") 150.0 else 0.0 }),
            controls = listOf("attack", "skill", "items", "spirit", "defend", "focus").map { BattleControl(it, true, it == "spirit") },
            remainingCooldowns = mapOf("Blizzard" to 3))
        val previous = page.copy().apply { recordConfirmedTurn(page, 1_000L, null) }
        page.recordConfirmedTurn(previous, 1_362L, null)
        val currentField = mutableStateOf(page)
        val checkingFace = mutableStateOf(false)
        val measured = java.util.concurrent.CountDownLatch(1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val config = android.content.res.Configuration(activity.resources.configuration).apply { setLocale(java.util.Locale.SIMPLIFIED_CHINESE) }
                val localized = activity.createConfigurationContext(config)
                val appearance = AppPreferences(activity).appearance
                val icons = BattleIcons { error("Expected bundled battle artwork: $it") }
                activity.setContent {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalContext provides localized,
                        androidx.compose.ui.platform.LocalConfiguration provides config) {
                        ProvideLocalizedText { ProvideGameTextScope(HvRoute.Battle.url(HvWorld.Persistent).toString(), battle = true) {
                            val dark = when (appearance.mode) {
                                AppThemeMode.Light -> false
                                AppThemeMode.Dark -> true
                                AppThemeMode.System -> androidx.compose.foundation.isSystemInDarkTheme()
                            }
                            ObeliskTheme(appearance, rememberStylePalettes(appearance, dark), icons) {
                                // 与 BattleSessionScreen 一致：背景延伸到系统栏，只有内容避开安全区域。
                                androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                    Column(Modifier.windowInsetsPadding(pageFrameInsets).onSizeChanged { measured.countDown() }) {
                                        BattleTopBar({}, true, false, {}, {},
                                            onCancelFaceCheck = if (checkingFace.value) ({ checkingFace.value = false }) else null)
                                        BattleScreen(currentField.value, false, { fail("Unexpected action") }, false, true, false, true, {}, null, {},
                                            settingsButton = { androidx.compose.material3.IconButton(onClick = {}) {
                                                androidx.compose.material3.Icon(Icons.Default.Settings, "设置")
                                            } })
                                    }
                                }
                            }
                        } }
                    }
                }
            }
            assertTrue("Battle layout", measured.await(30, java.util.concurrent.TimeUnit.SECONDS))
            instrument.waitForIdleSync()
            find(enemies.first().name)
            find("自动")
            find("杖法 · 风")
            battleFrame("field")
            find("94%")
            find("62%")
            find("47%")
            val anchors = arrayOf(enemies.first().name, enemies[2].name, "自动")
            val baseline = battleBounds(*anchors)
            scenario.onActivity {
                currentField.value = page.copy(playerEffects = emptyList(), enemies = enemies.map { it.copy(effects = emptyList()) })
            }
            find("状态效果（0）")
            assertEquals(baseline, battleBounds(*anchors))
            battleFrame("plain")
            scenario.onActivity {
                currentField.value = page.copy(enemies = enemies.map { it.copy(effects = effects) })
                checkingFace.value = true
            }
            find("正在检测人脸")
            assertEquals(baseline, battleBounds(*anchors))
            battleFrame("check")
            click("取消")
            scenario.onActivity { currentField.value = page }
            assertEquals(baseline, battleBounds(*anchors))
            click("法术")
            find("攻击法术")
            battleFrame("magic")
            click("道具")
            find("生命饮剂")
            battleFrame("items")
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            find(enemies.first().name)
            click("陷危")
            find("陷危 · 选择目标")
            find("取消选择")
            battleFrame("target")
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            find("轮次 8 / 25")
            assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any {
                it.isVisibleToUser && (it.contentDescription?.toString() == "取消选择" || it.text?.toString() == "陷危 · 选择目标")
            })
            find(enemies.first().name)
            battleFrame("cancelled")
        }
    }

    /** 检查拥挤战场的轮次、只读流派、目标与状态详情。无参数，返回 Unit。Callers: AndroidJUnit4。 */
    @Test fun crowdedBattleShowsRoundAndTargetsBeforeExpandingPlayerEffects() {
        val slow = BattleEffect("Freezing Limbs", "Reduces attack speed", "3", "coldslow")
        val longName = "Enemy with a very long name that exceeds the available width"
        val enemies = (1..10).map { BattleEnemy(it, if (it == 3) longName else "Enemy $it", "20", .75f, targetable = it <= 7,
            effects = if (it == 1) listOf(slow) else emptyList()) }
        val effects = (1..18).map { BattleEffect("Effect $it", "Effect details $it", "5", "regen") }
        val page = BattlePage(
            token = "fixture", playerVitals = listOf(BattleVital("Health", "2400", .8f), BattleVital("Mana", "560", 1f)), enemies = enemies,
            quickActions = listOf(BattleActionOption("qb1", "Fixture heal", "magic", 311, false, enabled = false)),
            skills = emptyList(), spells = emptyList(), items = emptyList(), remainingCooldowns = mapOf("Fixture heal" to 2),
            log = emptyList(), completion = "", experienceBarWidth = 0f,
            round = BattleRoundFacts(current = 3, total = 12), playerEffects = effects,
            equipment = BattleEquipment(EquippedHand("Willow Staff", "1", false), EquippedHand("", null, true),
                BattleEquipment.schools.associateWith { 0.0 }),
            controls = listOf("attack", "skill", "items", "spirit", "defend", "focus").map { BattleControl(it, true) },
        )
        val measured = java.util.concurrent.CountDownLatch(1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent { ProvideLocalizedText { MaterialTheme {
                Box(Modifier.safeDrawingPadding().onSizeChanged { measured.countDown() }) {
                    BattleScreen(page, false, {}, false, false, false, false, {}, null, {})
                }
            } } } }
            assertTrue("Battle layout", measured.await(30, java.util.concurrent.TimeUnit.SECONDS))
            instrument.waitForIdleSync()
            find(context.getString(R.string.game_ui_battle_round, "3", "12"))
            find(context.getString(R.string.game_ui_enemy_targets, 10, 7))
            val staff = context.resources.getStringArray(R.array.battle_hud_builds)[BattleEquipment.builds.indexOf("Staff")]
            val visibleBuild = find(staff)
            assertEquals(staff, visibleBuild.text?.toString())
            assertFalse(generateSequence(visibleBuild) { it.parent }.any { it.isClickable })
            find("Enemy 1")
            find("Enemy 4")
            fun nameHeight(label: String): Int = android.graphics.Rect().let { bounds ->
                find(label).getBoundsInScreen(bounds)
                bounds.height()
            }
            assertEquals(nameHeight("Enemy 4"), nameHeight(longName))
            find("Fixture heal · " + context.resources.getQuantityString(R.plurals.game_ui_cd_left, 2, 2))
            assertFalse(flattened(instrument.uiAutomation.rootInActiveWindow).any { it.text == "Effect 1" && it.isVisibleToUser })
            click(context.getString(R.string.game_ui_player_effect_count, 18))
            find("Effect 1")
            find("Effect details 1")
            click(context.getString(R.string.game_ui_close))
            click(context.getString(R.string.game_ui_named_details, "Enemy 1"))
            find("Freezing Limbs")
            click(context.getString(R.string.game_ui_close))
            find("Enemy 1")
        }
    }

    /** 读取可点击目标的完整屏幕区域，检查状态切换前后是否发生位移。
     * @param labels String 可见的怪物名或操作名称。@return List<Rect> 依次对应的屏幕区域。
     * Callers: battleFieldKeepsCommandsAndUsesLocalizedGameArt、facePresencePromptIsCancelledWhenLeavingNextRound。
     */
    private fun battleBounds(vararg labels: String): List<android.graphics.Rect> {
        instrument.uiAutomation.waitForIdle(150, 5000)
        return labels.map { label ->
            val button = generateSequence(find(label)) { it.parent }.first { it.isClickable }
            android.graphics.Rect().also { button.getBoundsInScreen(it) }
        }
    }

    private fun namedAction(action: Int, name: String) =
        context.getString(R.string.block_named_action, context.getString(action), name)

    /** Returns true if the choice with [label] (String) is selected.
     * Callers: chooseTags, togglingProgramTagsExpandsAndRestoresRowWidth, autoMatchUsesDirectChoiceEvenForLongLists,
     * autoMatchEmptyAndFailedRostersStayDismissible, editMultipleSceneTablesAndClearOneAssignment and exportAndImportCreateAnIndependentProgram.
     */
    private fun checked(label: String): Boolean = generateSequence(find(label)) { it.parent }.any { it.isSelected || it.isChecked }

    private fun flattened(node: AccessibilityNodeInfo): Sequence<AccessibilityNodeInfo> = sequence {
        yield(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(flattened(it)) }
    }

    private fun find(label: String): AccessibilityNodeInfo {
        var node: AccessibilityNodeInfo? = null
        var visible = emptyList<String>()
        await({ "Missing '$label' among $visible" }) {
            if (android.os.Build.VERSION.SDK_INT >= 34) instrument.uiAutomation.clearCache()
            val nodes = instrument.uiAutomation.rootInActiveWindow?.let { flattened(it).toList() }.orEmpty()
            visible = nodes.mapNotNull { it.text?.toString() }
            node = nodes.firstOrNull { n -> n.isVisibleToUser && (n.contentDescription?.toString() == label ||
                n.text?.toString()?.lineSequence()?.any { line -> line == label || line.startsWith("$label · ") } == true) }
            node != null
        }
        return requireNotNull(node)
    }

    /** Activates the visible control with [label] after accessibility events from the previous window settle.
     * Returns Unit. Callers: instrumentation flows in BattleProgramScreenTest.
     */
    private fun click(label: String) {
        instrument.uiAutomation.waitForIdle(150, 5000)
        await({ "No clickable control for '$label'" }) {
            if (android.os.Build.VERSION.SDK_INT >= 34) instrument.uiAutomation.clearCache()
            val root = instrument.uiAutomation.rootInActiveWindow ?: return@await false
            val control = flattened(root).filter { n -> n.isVisibleToUser && (n.contentDescription?.toString() == label ||
                n.text?.toString()?.lineSequence()?.any { it == label || it.startsWith("$label · ") } == true) }
                .firstNotNullOfOrNull { generateSequence(it) { child -> child.parent }.firstOrNull { parent -> parent.isClickable && parent.isEnabled } }
            control?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
        }
    }

    private fun await(message: () -> String = { "Timed out waiting for the strategy screen" }, check: () -> Boolean) {
        val until = SystemClock.elapsedRealtime() + 6000
        do { if (check()) return; SystemClock.sleep(80) } while (SystemClock.elapsedRealtime() < until)
        fail(message())
    }
}
