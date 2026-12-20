package com.mitahv.mobile

import android.content.Context
import com.mitahv.mobile.data.HentaiVerseClient
import com.mitahv.mobile.data.TrainingStop
import com.mitahv.mobile.model.HvSite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.AppPreferences
import com.mitahv.mobile.data.TrainingGoal
import com.mitahv.mobile.data.TrainingPlan
import com.mitahv.mobile.data.ENCOUNTER_COOLDOWN
import com.mitahv.mobile.data.EncounterEvent
import com.mitahv.mobile.data.EncounterHistory
import com.mitahv.mobile.data.EncounterStore
import com.mitahv.mobile.model.AppAppearance
import com.mitahv.mobile.model.AppThemeMode
import com.mitahv.mobile.model.AppFont
import com.mitahv.mobile.model.ColorStyle
import com.mitahv.mobile.data.BattleProgramFile
import com.mitahv.mobile.data.BattleProgramStore
import com.mitahv.mobile.data.BattleProgramLibrary
import com.mitahv.mobile.data.BattleSlot
import com.mitahv.mobile.data.BattleLoadoutStore
import com.mitahv.mobile.data.BindingScope
import com.mitahv.mobile.i18n.ProvideLocalizedText
import com.mitahv.mobile.i18n.ProvideGameTextScope
import com.mitahv.mobile.i18n.gameText
import com.mitahv.mobile.model.NativeAction
import com.mitahv.mobile.model.RiddleChoice
import com.mitahv.mobile.model.RiddleImage
import com.mitahv.mobile.model.RiddlePage
import com.mitahv.mobile.model.BattleEquipment
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.data.BazaarSectionsParser
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.data.HvAuthCookies
import com.mitahv.mobile.data.PersistentCookieJar
import com.mitahv.mobile.model.HvRoute
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageNavigationTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val requests = CopyOnWriteArrayList<String>()
    private val sourceReads = CopyOnWriteArrayList<String>()
    private val equipmentStats = """<div class='eq'><div class='eqt'>Cloth Armor</div><div class='ex'><div><div>HP Bonus</div><div>+<span>10.00</span></div><div> %</div></div></div></div>"""

    /**
     * Mounts an offline form with a landscape test pattern and a separate reference image URL.
     * @param grid Boolean showing the six standard portraits in the battle shell.
     * @param verify ActivityScenario callback receiving localized resources, form, response revision and manual actions.
     * @return Unit. Callers: riddlePortraitGrid, riddleScrollableChoices, riddleImageControls and riddleImageGestures.
     */
    private fun checkRiddle(grid: Boolean = false, verify: ActivityScenario<MainActivity>.(Resources, RiddlePage, MutableState<Int>, List<NativeAction>) -> Unit) {
        val source = Bitmap.createBitmap(1000, 550, Bitmap.Config.ARGB_8888)
        source.eraseColor(0xff87a4cb.toInt())
        android.graphics.Canvas(source).drawRect(100f, 200f, 400f, 350f,
            android.graphics.Paint().apply { color = 0xffca8060.toInt() })
        val bytes = java.io.ByteArrayOutputStream().also { check(source.compress(Bitmap.CompressFormat.PNG, 100, it)) }.toByteArray()
        val url = HvRoute.Battle.url(HvWorld.Persistent)
        val choices = if (grid) listOf(
            RiddleChoice("ts", "Twilight Sparkle"), RiddleChoice("ra", "Rarity"), RiddleChoice("fs", "Fluttershy"),
            RiddleChoice("rd", "Rainbow Dash"), RiddleChoice("pp", "Pinkie Pie"), RiddleChoice("aj", "Applejack"),
        ) else listOf(RiddleChoice("a", "Choice A"))
        val page = RiddlePage(RiddleImage("fixture", url), choices, NativeAction(url, label = "Submit"),
            1, if (grid) 3 else 1, instruction = "Manual verification", referenceImageUrl = url.resolve("/reference"), timeLimitSeconds = 30)
        val labels = CopyOnWriteArrayList<RiddleChoice>()
        val revision = mutableStateOf(0)
        val actions = CopyOnWriteArrayList<NativeAction>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var strings: Resources
            scenario.onActivity { activity ->
                strings = activity.resources
                activity.setContent {
                    ProvideLocalizedText {
                        ProvideGameTextScope(url.toString()) {
                            val translated = choices.map { it.copy(label = gameText(it.label)) }
                            SideEffect { if (labels.isEmpty()) labels.addAll(translated) }
                            MaterialTheme(colorScheme = rememberAppColors(AppAppearance(), dark = isSystemInDarkTheme())) {
                                BattleSessionScreen({ BattleSessionState(RequestState.RiddleReady(page)) }, "Persistent", null,
                                    {}, true, false, revision.value, { requests += it.encodedPath; bytes },
                                    onRetry = { error("Unexpected page refresh") }, onRiddleAction = { actions += it },
                                    onSubmitBattleAction = { _, _, _ -> error("Unexpected battle action") },
                                    onContinue = {}, onLeaveBattle = {})
                            }
                        }
                    }
                }
            }
            find(strings.getString(R.string.game_ui_riddle_title))
            find(strings.getString(R.string.game_ui_riddle_image))
            scenario.verify(strings, page.copy(choices = labels.toList()), revision, actions)
        }
    }

    /** Checks the portrait grid, access to instructions, selection limit and explicit submission in server order.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun riddlePortraitGrid() = checkRiddle(grid = true) { strings, page, _, actions ->
        val submit = strings.getString(R.string.game_ui_submit_answer)
        val choices = page.choices.map { it.label }
        assertFalse(control(submit).isEnabled)
        find(strings.getString(R.string.app_settings))
        activate(strings.getString(R.string.game_ui_rules))
        find(page.instruction)
        activate(strings.getString(R.string.game_ui_close))
        overviewFrame("grid")
        val button = Rect().also { control(submit).getBoundsInScreen(it) }
        choices.forEach { name ->
            val box = Rect().also { control(name).getBoundsInScreen(it) }
            assertTrue("$name: $box, submit: $button", box.bottom <= button.top && !box.isEmpty)
        }
        activate(choices[4]); activate(choices[0])
        find(strings.getString(R.string.game_ui_riddle_selection_count, 2, 3))
        overviewFrame("choices")
        val adjust = strings.getString(R.string.game_ui_image_adjust)
        activate(adjust)
        val contrast = strings.getString(R.string.game_ui_image_contrast)
        activate(contrast)
        find("1.2×")
        setSlider(contrast, 1.5f)
        find("1.5×")
        overviewFrame("adjusted")
        activate(adjust)
        activate(choices[3])
        find(strings.getString(R.string.game_ui_riddle_selection_count, 3, 3))
        assertFalse(control(choices[1]).isEnabled)
        activate(choices[4])
        activate(choices[1])
        assertTrue(actions.isEmpty())
        activate(submit)
        onActivity { assertEquals(listOf(page.submit(setOf("ts", "ra", "rd"))), actions.toList()) }
    }

    /** Checks that the last portrait is reachable with enlarged text and the action row stays anchored.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun riddleScrollableChoices() = checkRiddle(grid = true) { strings, page, _, actions ->
        val submit = strings.getString(R.string.game_ui_submit_answer)
        val before = Rect().also { control(submit).getBoundsInScreen(it) }
        val last = page.choices.last()
        revealSetting(last.label, before.top)
        activate(last.label)
        find(strings.getString(R.string.game_ui_riddle_image))
        find(submit, requireEnabled = true)
        val after = Rect().also { control(submit).getBoundsInScreen(it) }
        assertEquals(before, after)
        overviewFrame("scrolled")
        activate(submit)
        onActivity { assertEquals(listOf(page.submit(setOf(last.value))), actions.toList()) }
    }

    /** Verifies that display edits stay local to one challenge and never submit or reload it.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun riddleImageControls() = checkRiddle { strings, page, revision, actions ->
        val adjust = strings.getString(R.string.game_ui_image_adjust)
        val image = strings.getString(R.string.game_ui_riddle_image)
        val close = strings.getString(R.string.game_ui_close)
        val submit = strings.getString(R.string.game_ui_submit_answer)
        find(image)
        assertFalse(control(submit).isEnabled)
        activate("Choice A")
        activate(adjust)
        find("0°")
        activate(strings.getString(R.string.game_ui_rotate_left))
        find("-90°")
        overviewFrame("inline")
        activate(image)
        find(strings.getString(R.string.game_ui_verification_image))
        find("-90°")
        activate(strings.getString(R.string.game_ui_zoom_in))
        setSlider(strings.getString(R.string.game_ui_image_rotation), 37f)
        setSlider(strings.getString(R.string.game_ui_image_contrast), 1.6f)
        setSlider(strings.getString(R.string.game_ui_image_sharpen), 23.4f)
        find("37°"); find("1.6×"); find("23.4")
        assertTrue(control(strings.getString(R.string.game_ui_zoom_out)).isEnabled)
        overviewFrame("viewer")
        activate(close)
        find(image); find("37°")
        activate(strings.getString(R.string.game_ui_image_contrast))
        find("1.6×")
        activate(strings.getString(R.string.game_ui_image_sharpen))
        find("23.4")
        activate(strings.getString(R.string.game_ui_enlarge_image))
        activate(strings.getString(R.string.game_ui_rotate_right))
        find("127°")
        activate(strings.getString(R.string.game_ui_image_reset))
        find("0°"); find("1.2×"); find("10.0")
        assertFalse(control(strings.getString(R.string.game_ui_zoom_out)).isEnabled)
        activate(close)
        find(image)
        activate(adjust)
        activate(strings.getString(R.string.game_ui_pony_reference))
        find(strings.getString(R.string.game_ui_reset_zoom))
        assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(strings.getString(R.string.game_ui_image_contrast)).isEmpty())
        activate(close)
        find(image)
        assertEquals(listOf("/", "/reference"), requests.toList())
        assertTrue(actions.isEmpty())
        activate(strings.getString(R.string.game_ui_rotate_right))
        activate(submit)
        onActivity { revision.value++ }
        assertEquals(listOf(page.submit(setOf("a"))), actions.toList())
        find(adjust); activate(adjust)
        find("0°")
        assertFalse(control(submit).isEnabled)
    }

    /** Checks a physical two-pointer twist and pinch on the enlarged image in either orientation.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun riddleImageGestures() = checkRiddle { strings, _, _, actions ->
        activate(strings.getString(R.string.game_ui_riddle_image))
        val title = strings.getString(R.string.game_ui_verification_image)
        val image = find(title) { it.contentDescription?.toString() == title }
        val bounds = Rect().also(image::getBoundsInScreen)
        val radius = minOf(bounds.width(), bounds.height()) / 5f
        val pointers = Array(2) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val start = SystemClock.uptimeMillis()
        /** Sends symmetric finger positions around the image centre.
         * @param action Int Android touch action. @param count Int active fingers. @param dy Float vertical radius multiplier.
         * @return Unit. Callers: riddleImageGestures.
         */
        fun touch(action: Int, count: Int, dy: Float) {
            val points = Array(count) { index -> MotionEvent.PointerCoords().apply {
                val dx = if (index == 0) -radius else radius
                x = bounds.exactCenterX() + dx
                y = bounds.exactCenterY() + dx * dy
                pressure = 1f
            } }
            val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, count, pointers, points,
                0, 0, 1f, 1f, 0, 0, android.view.InputDevice.SOURCE_TOUCHSCREEN, 0)
            instrument.sendPointerSync(event)
            event.recycle()
        }
        val second = 1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT
        touch(MotionEvent.ACTION_DOWN, 1, 0f)
        touch(MotionEvent.ACTION_POINTER_DOWN or second, 2, 0f)
        for (i in 1..4) touch(MotionEvent.ACTION_MOVE, 2, i / 4f)
        touch(MotionEvent.ACTION_POINTER_UP or second, 2, 1f)
        touch(MotionEvent.ACTION_UP, 1, 1f)
        find("45°")
        assertTrue(control(strings.getString(R.string.game_ui_zoom_out)).isEnabled)
        overviewFrame("twist")
        assertTrue(actions.isEmpty())
    }

    /** Checks singular and plural text in English and the corresponding Chinese labels.
     * No parameters.
     * @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun localizedTurnAndPointCounts() {
        val context = instrument.targetContext
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.ENGLISH)
        val english = context.createConfigurationContext(config).resources
        assertEquals("1 turn left", english.getQuantityString(R.plurals.game_ui_cd_left, 1, 1))
        assertEquals("2 turns left", english.getQuantityString(R.plurals.game_ui_cd_left, 2, 2))
        assertEquals("Expires in 1 turn", english.getQuantityString(R.plurals.game_ui_effect_duration, 1, 1))
        assertEquals("Base cooldown: 1 turn", english.getQuantityString(R.plurals.game_ui_cooldown_turns, 1, 1))
        assertEquals("Adjust by 1 point at a time", english.getQuantityString(R.plurals.game_ui_adjust_step, 1, 1))
        assertEquals("Adjust by 10 points at a time", english.getQuantityString(R.plurals.game_ui_adjust_step, 10, 10))
        config.setLocale(Locale.SIMPLIFIED_CHINESE)
        val chinese = context.createConfigurationContext(config).resources
        assertEquals("剩 1 回合", chinese.getQuantityString(R.plurals.game_ui_cd_left, 1, 1))
        assertEquals("每次调整 10 点", chinese.getQuantityString(R.plurals.game_ui_adjust_step, 10, 10))
    }

    /** Exercises real overview navigation against isolated character and equipment responses.
     * @param withWeapons Boolean，是否提供用于验证套装切换的武器和法伤。
     * @param run (BattleProgramStore, String) -> Unit checking the rendered game and saved data.
     * @return Unit. Callers: settingsTabProtectsDraft, themeChoices, themeLayout, overviewMotionReversal, overviewSources, overviewAllocation, overviewBindings, overviewCombatGrid, overviewProficiency, overviewRejectedSet, overviewExperience and overviewLayout.
     */
    private fun overviewSession(withWeapons: Boolean = false, run: (BattleProgramStore, String) -> Unit) {
        val member = "81${SystemClock.elapsedRealtime()}"
        val store = BattleProgramLibrary(instrument.targetContext.getSharedPreferences("test-programs-$member", 0))[member, HvWorld.Persistent]
        val slot = BattleSlot(1, 2)
        val profiles = listOf("速刷", "稳健", "常规").map { potionAndAttackFixture(it).also(store::save) }
        store.saveBindings(mapOf(BindingScope(slot, BattleScene.Arena) to profiles[0].id,
            BindingScope(slot, BattleScene.Battle1000) to profiles[1].id, BindingScope(slot, BattleScene.Item) to profiles[2].id,
            BindingScope(slot, BattleScene.Colosseum) to profiles[1].id, BindingScope(slot, BattleScene.Encounter) to profiles[2].id,
            BindingScope(BattleSlot(2, 1), BattleScene.Item) to profiles[1].id))
        val menu = """<div id=navbar><div id=child_Character>
            <div onclick="document.location='?s=Character&amp;ss=ch'"></div><div onclick="document.location='?s=Character&amp;ss=eq'"></div></div>
            <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
            <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>
            <div id=level_readout>PFUDOR Lv.495</div><div id=stamina_readout>94</div>
            <div id=level_details><div><p>8,362,010,814,530 / 8,492,448,401,928</p><p>Next: 130,437,587,398</p></div></div>"""
        var persona = 1
        var set = 2
        var strength = 405
        val attributes = listOf("str", "dex", "agi", "end", "int", "wis")
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val form = request.body?.let { body -> okio.Buffer().also { body.writeTo(it) }.readUtf8() }
            if (form != null) {
                requests += form
                when {
                    "persona_set=2" in form -> { persona = 2; set = 1 }
                    "equip_set=3" in form -> set = 3
                    "str_delta=1&" in form -> strength++
                }
            }
            val html = if (request.url.encodedPath.endsWith("equip-73.js")) {
                """var dynjs_equip={"73":{"n":"Legendary Willow Staff of Destruction","t":"Custom staff"},"147":{"t":"Legendary Mystic Phase Cap of Freyr","d":"$equipmentStats"}};"""
            } else if (request.url.queryParameter("ss") == "ab") {
                sourceReads += "skills"
                """<div id=ability_outer><div id=ability_top><div ondrop="drop(event)" style="background-image:url(/y/ab/ru.png)">
                    <div id=slot_101 onmouseover="overability(0, 'HP Tank','HP bonus','&lt;div&gt;Direct Player Stat Modification&lt;/div&gt;&lt;div&gt;+${if (set == 2) 100 else 80}% Maximum Health&lt;/div&gt;','At Maximum')"></div>
                    </div></div></div>"""
            } else if (request.url.queryParameter("ss") == "am") {
                sourceReads += "armory"
                """<form id=equipform><input type=hidden name='eqids[]' value='147'></form><div id=eqstats>$equipmentStats</div>
                    <div id=charmslots><div class=eqcharm><table><tr><th>Juggernaut (Greater)</th></tr></table></div></div>"""
            } else if (request.url.queryParameter("ss") == "eq") {
                val links = (1..3).joinToString("") { number -> if (set == number) "<img src='set${number}_on.png'>"
                    else "<img onclick='change_set($number)' src='set${number}_off.png'>" }
                val weapon = if (set == 3) "Custom staff" else "Rapier"
                val hands = if (!withWeapons) "" else """<div class=eqb><div>Main Hand</div><div data-eid=7$set>$weapon</div></div>
                    <div class=eqb><div>Off Hand</div><div class=eqempty>Empty</div></div>"""
                val dictionary = if (withWeapons && set == 3) "<script src='/dynjs/user/equip-73.js'></script>" else
                    """<script>var dynjs_equip={"147":{"t":"Legendary Mystic Phase Cap of Freyr","d":"$equipmentStats"}};</script>"""
                """$dictionary<div id=eqch_outer><div id=eqsb>$hands
                    <div class=eqb><div>Helmet</div><div data-eid=147>Legendary Mystic Phase Cap of Freyr</div></div></div><div id=eqsl>$links</div>
                    <div id=stats_scrollable><div class=spc>Spell Damage Bonus</div><table><tr><td>${set}0.0%</td><td>Wind</td></tr></table></div>
                    <form id=setform method=post><input name=equip_set value=0></form></div>"""
            } else {
                val names = listOf("Strength", "Dexterity", "Agility", "Endurance", "Intelligence", "Wisdom")
                val values = listOf(strength, 455, 568, 567, 568, 568)
                val artifacts = listOf(45, 46, 42, 42, 38, 43)
                val equipment = listOf(0, 0, 501 + set, 0, 737, 754)
                val rows = attributes.mapIndexed { i, key -> """<tr><td>${names[i]}</td><td id=${key}_display>${values[i]}</td>
                    <td>+${artifacts[i]}</td><td>+${equipment[i]}</td><td id=${key}_left>256912513</td></tr>""" }.joinToString("")
                val inputs = attributes.joinToString("") { "<input name=${it}_delta value=0>" }
                """<div id=mainpane><div id=persona_select><img onclick='do_persona_rename()'>
                    <form method=post id=persona_form><select name=persona_set><option value=1>冰法</option>
                    <option value=2 ${if (persona == 2) "selected" else ""}>剑士</option></select><input name=persona_rename></form></div>
                    <div id=persona_used>2/3</div><table id=attr_table>$rows</table><div id=remaining_exp>61496539988</div>
                    <div id=pabonus><div>Isekai bonus: +6</div></div>
                    <form id=attr_form method=post><input name=attr_apply value=1>$inputs</form>
                    <div id=prof_outer><div><div>Equipment proficiency</div><table>
                    <tr><td>One-handed</td><td>517.244</td></tr><tr><td>Two-handed</td><td>458.237</td></tr>
                    <tr><td>Dual-wielding</td><td>460.172</td></tr><tr><td>Cloth armor</td><td>525.948</td></tr>
                    <tr><td>Light armor</td><td>468.036</td></tr><tr><td>Heavy armor</td><td>516.242</td></tr></table></div>
                    <div><div>Magic proficiency</div><table>
                    <tr><td>Staff</td><td>525.871</td></tr><tr><td>Elemental</td><td>525.949</td></tr>
                    <tr><td>Divine</td><td>459.306</td></tr><tr><td>Forbidden</td><td>459.349</td></tr>
                    <tr><td>Deprecating</td><td>537.165</td></tr><tr><td>Supportive</td><td>537.587</td></tr></table></div></div>
                    <div id=stats_scrollable><div class=spc>Damage Mitigation</div><table><tr><td>67.1%</td><td>Physical</td></tr>
                    <tr><td>70.6%</td><td>Magical</td></tr><tr><td>14.5%</td><td>Crushing</td></tr></table><div class=spc>Vitals</div><table>
                    <tr><td>${25078 + set}</td><td>Base Health</td></tr><tr><td>5576</td><td>Base Mana</td></tr>
                    <tr><td>2168</td><td>Base Spirit</td></tr><tr><td>87</td><td>Mana Regen</td></tr></table>
                    <div class=spc>Effective Primary Stats</div><table><tr><td>${strength + 51}.0</td><td>Strength</td></tr>
                    <tr><td>${1117 + set}</td><td>Agility</td></tr></table>
                    <div class=spc>Mainhand Attack</div><table><tr><td>35.0%</td><td>Coalesced Mana on spell hit</td></tr>
                    <tr><td>1.50x</td><td>Crit Multiplier</td></tr></table></div></div>"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((menu + html).toResponseBody()).build()
        }.build()
        try {
            withGameSession(http, Locale.SIMPLIFIED_CHINESE, member) { run(store, member) }
        } finally {
            instrument.targetContext.deleteSharedPreferences("test-programs-$member")
            instrument.targetContext.deleteSharedPreferences("battle-loadout-${AppPreferences(instrument.targetContext).site.name}-$member-Persistent")
        }
    }

    /** Captures the emulator when requested. @param name String identifying this state.
     * @return Unit. Callers: chineseTrainingPlan, mailAttachmentArtwork, battleCheckRequiresConfirmation, riddlePortraitGrid, riddleScrollableChoices, riddleImageControls, riddleImageGestures, captureGuidePages, characterPreferencesInFullMenu, localizedPreferencesAndAbout, checkLocalizedRelease, localizedSignIn, nativeBattleReportAndHistory, labGiftResetConfirmation, armoryFusionShortages, armoryFusionSafetyChecks, chineseArmoryEditors, checkBazaarActions, gamePreferencesSaveInSelectedWorld, settingsTabNavigation, checkBarBounds, iconsOnlyRail, settingsTabProtectsDraft, checkWallet, themeChoices, themeLayout, overviewSources, overviewAllocation, overviewBindings, overviewExperience, overviewLayout, overviewCombatGrid and overviewProficiency.
     */
    private fun overviewFrame(name: String) {
        val prefix = InstrumentationRegistry.getArguments().getString("capture") ?: return
        // Accessibility can become idle before the page slide has finished rendering.
        SystemClock.sleep(350)
        instrument.uiAutomation.waitForIdle(520, 5000)
        val image = requireNotNull(instrument.uiAutomation.takeScreenshot())
        java.io.File(instrument.targetContext.getExternalFilesDir(null), "$prefix-$name.png").outputStream().use {
            check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
        image.recycle()
    }

    /** Moves the active list to a visible label across narrow, large-text and landscape windows.
     * @param label String visible text or accessible description below the current scroll position.
     * @param bottomLimit Int lowest screen edge for the label to clear when a bar covers the list.
     * @param backward Boolean seeking earlier rows after returning from a subpage.
     * @return Unit. Callers: riddleScrollableChoices, captureGuidePages, armoryFusionShortages, armoryFusionSafetyChecks, chineseArmoryEditors, checkBazaarActions, settingsTabNavigation, checkBarBounds, themeChoices, themeLayout,
     * gamePreferencesSaveInSelectedWorld, checkLocalizedRelease and localizedPreferencesAndAbout.
     */
    private fun revealSetting(label: String, bottomLimit: Int = Int.MAX_VALUE, backward: Boolean = false) {
        val ui = instrument.uiAutomation
        ui.waitForIdle(450, 5000)
        val action = if (backward) AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP
            else AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN
        /** Searches a screen subtree for a vertical scroll container or the named node.
         * @param node AccessibilityNodeInfo search root. @param list Boolean requesting a list.
         * @return AccessibilityNodeInfo? visible match. Callers: revealSetting and recursive traversal.
         */
        fun search(node: AccessibilityNodeInfo, list: Boolean): AccessibilityNodeInfo? {
            if (node.isVisibleToUser && if (list) node.isScrollable && action in node.actionList
                else node.contentDescription?.toString() == label || label in node.text?.toString()?.lines().orEmpty()) return node
            return (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let { child -> search(child, list) } }
        }
        repeat(16) {
            if (Build.VERSION.SDK_INT >= 34) ui.clearCache()
            val root = requireNotNull(ui.rootInActiveWindow)
            val target = search(root, false)
            if (target != null && Rect().also(target::getBoundsInScreen).bottom <= bottomLimit) return
            // 部分系统在 Compose 列表尚未发布滚动动作时仍可接收触摸滑动。
            val container = search(root, true) ?: root
            val bounds = Rect().also(container::getBoundsInScreen)
            bounds.bottom = minOf(bounds.bottom, bottomLimit)
            val delta = bounds.height() / (if (backward) -4 else 4)
            val x = bounds.centerX()
            val y = bounds.centerY()
            val command = "input swipe $x ${y + delta} $x ${y - delta} 380"
            ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).use { it.readBytes() }
            ui.waitForIdle(420, 5000)
        }
        throw AssertionError("Could not reveal $label")
    }

    /** Changes a slider by its spoken name, independent of a separate visible label.
     * @param label String accessibility label. @param amount Float target in the slider range.
     * @return Unit. Callers: themeChoices, riddlePortraitGrid and riddleImageControls.
     */
    private fun setSlider(label: String, amount: Float) {
        val ui = instrument.uiAutomation
        ui.waitForIdle(500, 5000)
        if (Build.VERSION.SDK_INT >= 34) ui.clearCache()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(requireNotNull(ui.rootInActiveWindow))
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            val named = node.contentDescription?.toString() == label || (0 until node.childCount).any {
                node.getChild(it)?.contentDescription?.toString() == label
            }
            if (named && node.rangeInfo != null) {
                val args = android.os.Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, amount) }
                assertTrue(node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, args))
                ui.waitForIdle(450, 5000)
                return
            }
            repeat(node.childCount) { node.getChild(it)?.let(queue::add) }
        }
        throw AssertionError("Missing slider $label")
    }

    /** Verifies the first composition for each style uses the selected palette and keeps the live screen.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun themeStyleUsesSharedPaletteWithoutReplacingContent() {
        val choice = mutableStateOf(AppAppearance(dynamic = true, mode = AppThemeMode.Light))
        val icons = BattleIcons { error("Theme preview should not load battle images") }
        val updates = java.util.concurrent.LinkedBlockingQueue<Triple<Any, StylePalettes, Boolean>>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity -> activity.setContent {
                val current = choice.value
                val palettes = rememberStylePalettes(current, dark = false)
                ObeliskTheme(current, palettes, icons) {
                    val screen = remember { Any() }
                    val preview = rememberAppColors(current, dark = false, prepareStyles = true)
                    val matches = preview === palettes[current.style] && MaterialTheme.colorScheme.primary == preview.primary
                    SideEffect { updates.add(Triple(screen, palettes, matches)) }
                }
            } }
            val initial = requireNotNull(updates.poll(5, TimeUnit.SECONDS))
            assertTrue(initial.third)
            for (style in listOf(ColorStyle.Vivid, ColorStyle.Muted, ColorStyle.Standard)) {
                scenario.onActivity {
                    updates.clear()
                    choice.value = choice.value.copy(style = style)
                }
                val update = requireNotNull(updates.poll(5, TimeUnit.SECONDS))
                assertSame(initial.first, update.first)
                assertSame(initial.second, update.second)
                assertTrue("Style $style was not applied on the first composition", update.third)
            }
        }
    }

    /** Checks grouped row spacing, navigation, theme persistence, custom color drafts and the overview return.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun themeChoices() {
        val ctx = instrument.targetContext
        val prefs = AppPreferences(ctx)
        val original = prefs.appearance
        try {
            prefs.appearance = AppAppearance(dynamic = true)
            overviewSession { _, _ ->
                find("已绑定 4 / 5")
                activate("设置")
                find("Forum Fixture")
                overviewFrame("settings-light")
                revealSetting("主题")
                activate("主题")
                find("主题模式")
                SystemClock.sleep(400)
                instrument.uiAutomation.waitForIdle(600, 5000)
                overviewFrame("light")
                activate("深色")
                find("深色") { label -> generateSequence(label) { it.parent }.any { it.isChecked } }
                activate("深色模式使用纯黑背景")
                revealSetting("青绿")
                activate("青绿")
                revealSetting("鲜艳")
                activate("鲜艳")
                instrument.uiAutomation.waitForIdle(600, 5000)
                overviewFrame("black")
                val chosen = AppPreferences(ctx).appearance
                assertEquals(AppThemeMode.Dark, chosen.mode)
                assertTrue(chosen.pureBlack && !chosen.dynamic)
                assertEquals(0xFF008A76.toInt(), chosen.seed)
                assertEquals(ColorStyle.Vivid, chosen.style)
                activate("自定义颜色")
                find("色相")
                overviewFrame("picker")
                back()
                find("主题模式")
                assertEquals(chosen, prefs.appearance)
                activate("自定义颜色")
                find("色相")
                setSlider("色相", 260f)
                activate("确认")
                find("移除选中色")
                val custom = prefs.appearance
                assertEquals(listOf(custom.seed), custom.customColors)
                activate("移除选中色")
                assertTrue(prefs.appearance.customColors.isEmpty())
                activate("青绿")
                revealSetting("悬浮")
                activate("悬浮")
                revealSetting("仅显示图标")
                activate("预览集市")
                val labelled = Rect().also(selectedTab("预览集市")::getBoundsInScreen)
                overviewFrame("preview-labels")
                activate("仅显示图标")
                instrument.uiAutomation.waitForIdle(450, 5000)
                val compact = Rect().also(selectedTab("预览集市")::getBoundsInScreen)
                assertTrue("$compact should be shorter than $labelled", compact.height() < labelled.height())
                overviewFrame("preview-icons")
                revealSetting("文字大小")
                activate("淡入淡出")
                find("淡入淡出") { label -> generateSequence(label) { it.parent }.any { it.isChecked } }
                activate("等宽")
                setSlider("文字大小", 110f)
                find("110%")
                overviewFrame("options")
                val saved = prefs.appearance
                assertTrue(saved.fadeTabs && saved.floatingBar && saved.iconsOnly)
                assertEquals(110, saved.textPercent)
                assertEquals(AppFont.Mono, saved.font)
                back()
                selectedTab("设置")
                val themeBounds = settledBounds("主题")
                assertTrue(themeBounds.bottom <= Rect().also(selectedTab("设置")::getBoundsInScreen).top)
                val languageRow = Rect().also(control("语言")::getBoundsInScreen)
                val themeRow = Rect().also(control("主题")::getBoundsInScreen)
                assertEquals(4f, (themeRow.top - languageRow.bottom) / ctx.resources.displayMetrics.density, 0.5f)
                overviewFrame("floating-settings")
                back()
                find("已绑定 4 / 5")
                overviewFrame("game")
                assertEquals(saved, AppPreferences(ctx).appearance)
                assertTrue(requests.isEmpty())
                activate("设置")
                selectedTab("设置")
                revealSetting("主题")
                activate("主题")
                activate("重置主题")
                activate("确认")
                find("主题模式")
                assertEquals(AppAppearance(dynamic = Build.VERSION.SDK_INT >= 31), prefs.appearance)
            }
        } finally {
            prefs.appearance = original
        }
    }

    /** Ensures theme mode thumbnails, palette and navigation controls remain reachable.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun themeLayout() = overviewSession { _, _ ->
        find("已绑定 4 / 5")
        activate("设置")
        find("Forum Fixture")
        revealSetting("主题")
        activate("主题")
        find("主题模式")
        overviewFrame("modes")
        revealSetting("自定义颜色")
        overviewFrame("palette")
        revealSetting("文字大小")
        overviewFrame("bottom")
        activate("返回")
        find("主题")
    }


    /** Verifies the current slot and compact view. No parameters. Returns Unit. Callers: AndroidJUnit4. */
    @Test fun overviewLayout() = overviewSession { _, _ ->
        find("已绑定 4 / 5")
        overviewFrame("main")
        val root = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
        assertTrue(root.findAccessibilityNodeInfosByText("基础生命").isEmpty())
        assertTrue(root.findAccessibilityNodeInfosByText("25,080").isEmpty())
        assertTrue(sourceReads.isEmpty())
    }

    /** Verifies source details, navigation and cache reuse until the selected set changes.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun overviewSources() = overviewSession { _, _ ->
        openOverviewEntries()
        activate("战斗数值")
        find("25,080")
        assertTrue(sourceReads.isEmpty())
        activate("基础生命")
        find("+100%")
        find("护符加成")
        find("+10%")
        overviewFrame("health")
        val dialog = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
        assertTrue(dialog.findAccessibilityNodeInfosByText("固定到概况").isEmpty())
        assertTrue(dialog.findAccessibilityNodeInfosByText("取消固定").isEmpty())
        back()
        find("生命与资源")
        activate("基础生命")
        find("护符加成")
        activate("返回")
        activate("关闭")
        assertEquals(listOf("armory", "skills"), sourceReads.sorted())
        assertTrue(requests.isEmpty())
        find("游戏菜单")
        val section = find("战斗数值")
        generateSequence(section) { it.parent }.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
        activate("装备套装")
        activate("套装 3")
        val newSet = find("已绑定 0 / 5")
        generateSequence(newSet) { it.parent }.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        activate("战斗数值")
        activate("25,081")
        find("+80%")
        find("护符加成")
        assertEquals(4, sourceReads.size)
        assertEquals(listOf("equip_set=3"), requests.toList())
    }

    /** Verifies exact assignment, unbinding, server-confirmed switching and persona isolation.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun overviewBindings() = overviewSession(withWeapons = true) { store, storeAccount ->
        val ctx = instrument.targetContext
        val prefs = ctx.getSharedPreferences("battle-loadout-${AppPreferences(ctx).site.name}-$storeAccount-Persistent", Context.MODE_PRIVATE)
        val before = store.bindings
        activate("已绑定 4 / 5")
        assertEquals(BattleSlot(1, 2), BattleLoadoutStore(prefs).current.slot)
        find("速刷")
        overviewFrame("scenes")
        activate("速刷")
        find("竞技场配置")
        instrument.uiAutomation.waitForIdle(400, 5000)
        activate("未设置")
        find("已绑定 3 / 5")
        activate("竞技场")
        find("竞技场配置")
        instrument.uiAutomation.waitForIdle(380, 5000)
        activate("常规")
        find("已绑定 4 / 5")
        val after = BattleProgramLibrary(instrument.targetContext.getSharedPreferences("test-programs-$storeAccount", 0))[storeAccount, HvWorld.Persistent]
        assertEquals(before + (BindingScope(BattleSlot(1, 2), BattleScene.Arena) to store.programs.last().id), after.bindings)
        activate("已绑定 4 / 5")
        instrument.uiAutomation.waitForIdle(380, 5000)
        activate("装备套装")
        activate("套装 3")
        find("已绑定 0 / 5")
        val third = BattleLoadoutStore(prefs).current
        assertEquals(BattleSlot(1, 3), third.slot)
        assertEquals("Willow Staff", third.equipment?.main?.base)
        assertEquals(30.0, third.equipment?.bonuses?.get("Wind"))
        activate("战斗数值")
        find("25,081")
        activate("关闭")
        activate("切换人格")
        find("人格 2/3")
        activate("剑士")
        find("已绑定 1 / 5")
        val switched = BattleLoadoutStore(prefs).current
        assertEquals(BattleSlot(2, 1), switched.slot)
        assertEquals("Rapier", switched.equipment?.main?.name)
        assertEquals(10.0, switched.equipment?.bonuses?.get("Wind"))
        find("套装 1")
        activate("战斗数值")
        find("25,079")
        activate("关闭")
        assertEquals(2, requests.size)
    }

    /** Checks a rejected set change and confirms refresh does not submit a second time.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun overviewRejectedSet() = overviewSession { _, _ ->
        find("已绑定 4 / 5")
        activate("装备套装")
        activate("套装 1")
        find("服务器未确认所选人格和套装，请刷新确认。")
        find("套装待确认")
        activate("刷新状态")
        find("已绑定 4 / 5")
        find("套装 2")
        assertEquals(listOf("equip_set=1"), requests.toList())
    }

    /** Scrolls to the overview entries on compact displays and verifies the initial headers.
     * No parameters. Returns Unit. Callers: overviewSources, overviewCombatGrid and overviewProficiency.
     */
    private fun openOverviewEntries() {
        val section = find("已绑定 4 / 5")
        generateSequence(section) { it.parent }.firstOrNull { it.isScrollable }
            ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        checkOverviewTitles()
    }

    /** Verifies that the battle and proficiency rows contain only their titles.
     * No parameters. Returns Unit. Callers: openOverviewEntries, overviewCombatGrid and overviewProficiency.
     */
    private fun checkOverviewTitles() {
        find("游戏菜单")
        instrument.uiAutomation.waitForIdle(400, 5000)
        for (label in listOf("战斗数值", "熟练度")) {
            val row = control(label)
            val texts = (0 until row.childCount).mapNotNull { row.getChild(it)?.text?.toString() }
            assertEquals(listOf(label), texts)
        }
    }

    /** Checks uniform combat columns, an unpaired last cell, a stationary close button and title-only rows on return.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun overviewCombatGrid() = overviewSession { _, _ ->
        openOverviewEntries()
        val position = Rect().also(control("熟练度")::getBoundsInScreen)
        activate("战斗数值")
        find("70.6%")
        instrument.uiAutomation.waitForIdle(400, 5000)
        val first = Rect().also(control("67.1%")::getBoundsInScreen)
        val second = Rect().also(control("70.6%")::getBoundsInScreen)
        val last = Rect().also(control("14.5%")::getBoundsInScreen)
        assertTrue(first.right <= second.left && first.top == second.top)
        assertTrue(last.left == first.left && last.top >= first.bottom)
        val health = Rect().also(control("25,080")::getBoundsInScreen)
        val mana = Rect().also(control("5,576")::getBoundsInScreen)
        val spirit = Rect().also(control("2,168")::getBoundsInScreen)
        assertTrue(health.top >= last.bottom && health.top == mana.top && spirit.top >= health.bottom)
        for ((cell, column) in listOf(health to first, mana to second, spirit to first)) {
            assertEquals(column.left, cell.left)
            assertEquals(column.right, cell.right)
        }
        for (label in listOf("67.1%", "70.6%", "25,080", "5,576", "2,168")) assertFalse(control(label).isLongClickable)
        overviewFrame("combat")
        val close = Rect().also(control("关闭")::getBoundsInScreen)
        generateSequence(find("70.6%")) { it.parent }.firstOrNull { it.isScrollable }
            ?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        instrument.uiAutomation.waitForIdle(400, 5000)
        find("35.0%")
        find("1.50x")
        assertEquals(close, Rect().also(control("关闭")::getBoundsInScreen))
        overviewFrame("combat-end")
        activate("关闭")
        checkOverviewTitles()
        assertEquals(position, Rect().also(control("熟练度")::getBoundsInScreen))
        assertTrue(sourceReads.isEmpty())
        assertTrue(requests.isEmpty())
    }

    /** Verifies that proficiency values are read-only and Back restores the title-only overview.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun overviewProficiency() = overviewSession { _, _ ->
        openOverviewEntries()
        activate("熟练度")
        for (value in listOf("517.244", "525.949", "537.587")) {
            assertFalse(generateSequence(find(value)) { it.parent }.any { it.isClickable || it.isLongClickable })
        }
        overviewFrame("proficiency")
        back()
        checkOverviewTitles()
        assertTrue(sourceReads.isEmpty())
        assertTrue(requests.isEmpty())
    }

    /** Verifies the level control opens only the read-only experience breakdown.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun overviewExperience() = overviewSession { _, _ ->
        find("已绑定 4 / 5")
        find("可用经验 61,496,539,988")
        find("61.55%")
        activate("Lv. 495")
        find("本级进度")
        find("130,437,587,398")
        find("208,819,325,623")
        find("339,256,913,021")
        find("8,362,010,814,530")
        find("8,492,448,401,928")
        overviewFrame("exp")
        activate("关闭")
        find("切换人格")
        assertTrue(requests.isEmpty())
    }

    /** Reverses the indicator and the disclosure in flight and immediately edits the selected step.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun overviewMotionReversal() = overviewSession { _, _ ->
        find("已绑定 4 / 5")
        instrument.uiAutomation.waitForIdle(480, 5000)
        val start = settledBounds("每次调整 1 点")
        tap("每次调整 100 点")
        tap("每次调整 1 点")
        tap("每次调整 10 点")
        activate("减少 力量")
        find("395")
        find("-10")
        activate("取消")
        find("405")
        activate("已绑定 4 / 5")
        find("速刷")
        activate("已绑定 4 / 5")
        activate("已绑定 4 / 5")
        find("速刷")
        activate("已绑定 4 / 5")
        instrument.uiAutomation.waitForIdle(480, 5000)
        assertEquals(start, settledBounds("每次调整 1 点"))
        val root = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
        assertTrue(visibleNode(root) { it.text?.toString() in listOf("速刷", "应用") } == null)
        assertTrue(requests.isEmpty())
    }

    /** Verifies inline edits, source details, guarded navigation, cancellation and one explicit submission.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun overviewAllocation() = overviewSession { _, _ ->
        find("已绑定 4 / 5")
        find("异世界全属性 +6")
        find("+551")
        activate("敏捷")
        find("古遗物献祭")
        find("+42")
        find("装备加成")
        find("+503")
        find("异世界全属性")
        find("+6")
        find("有效属性")
        find("1119")
        overviewFrame("bonus")
        activate("关闭")
        find("已绑定 4 / 5")
        val initial = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
        assertTrue(initial.findAccessibilityNodeInfosByText("应用").isEmpty())
        activate("每次调整 10 点")
        activate("减少 力量")
        find("返还经验")
        find("剩余经验 63,656,997,235")
        find("395")
        find("已绑定 4 / 5")
        val bonus = Rect().also(find("+51")::getBoundsInScreen)
        val delta = Rect().also(find("-10")::getBoundsInScreen)
        assertTrue(bonus.right < delta.left)
        overviewFrame("allocate")
        activate("力量 详情")
        find("预估有效属性")
        find("446.0")
        find("186,094,032 经验")
        activate("关闭")
        find("返还经验")
        back()
        activate("继续编辑")
        activate("刷新页面")
        activate("继续编辑")
        activate("装备套装")
        activate("套装 3")
        activate("继续编辑")
        find("395")
        activate("每次调整 100 点")
        activate("减少 力量")
        find("295")
        find("-110")
        activate("取消")
        find("405")
        find("可用经验 61,496,539,988")
        instrument.uiAutomation.waitForIdle(400, 5000)
        assertTrue(requests.isEmpty())
        tap("每次调整 1 点")
        tap("增加 力量")
        find("406")
        find("消耗经验")
        activate("减少 力量")
        find("可用经验 61,496,539,988")
        assertTrue(requests.isEmpty())
        activate("增加 力量")
        activate("应用")
        find("已绑定 4 / 5")
        find("可用经验 61,496,539,988")
        find("406")
        assertEquals(1, requests.size)
        assertTrue("str_delta=1&" in requests.single())
    }

    /** 核对论坛正常时的设置栏和退出确认框。无参数。返回 Unit。Callers: AndroidJUnit4。 */
    @Test fun forumNameAppearsInSettings() = checkAccountLabel(200, "Moon & Sea")

    /** 核对论坛不可用时只显示会员 ID。无参数。返回 Unit。Callers: AndroidJUnit4。 */
    @Test fun unavailableForumShowsOnlyId() = checkAccountLabel(503, "12345")

    /** 通过模拟论坛响应检查账号标签和请求次数。
     * @param status Int，论坛状态码。
     * @param expected String，预期账号标签。
     * @return Unit。Callers: forumNameAppearsInSettings、unavailableForumShowsOnlyId。
     */
    private fun checkAccountLabel(status: Int, expected: String) {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val forum = request.url.host == "forums.e-hentai.org"
            if (forum) requests += request.url.toString()
            val html = if (forum) """<div id=userlinks><a href="/index.php?showuser=12345">Moon &amp; Sea</a></div>"""
                else """<div id=navbar><div id=child_Character><div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
                    <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
                    <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>
                    <div id=mainpane><table id=attr_table></table></div>"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(if (forum) status else 200).message("fixture").body(html.toResponseBody()).build()
        }.build()
        withGameSession(http, cachedName = null) { strings ->
            activate(strings.getString(R.string.app_settings))
            find(expected)
            assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(strings.getString(R.string.app_retry)).isEmpty())
            activate(strings.getString(R.string.app_logout))
            find(strings.getString(R.string.app_sign_out_question))
            find(expected)
            assertEquals(listOf("https://forums.e-hentai.org/"), requests)
        }
    }

    /** Create a game form with independent slot, equipment and toggle controls.
     * @param fullCharacterMenu Boolean including every persistent-world character tab in menu order.
     * @param release Optional (okhttp3.Request) -> Pair<Int, String> providing a synthetic release response.
     * @return OkHttpClient serving only test data.
     * Callers: characterPreferencesInFullMenu, gamePreferencesSaveInSelectedWorld, characterPreferencesProtectDraft, localizedPreferencesAndAbout, checkLocalizedRelease, localizedSignIn, fontOffsetClearsBottomControls.
     */
    private fun preferenceClient(fullCharacterMenu: Boolean = false,
        release: ((okhttp3.Request) -> Pair<Int, String>)? = null): OkHttpClient {
        val tabs = if (fullCharacterMenu) listOf("ch", "eq", "ab", "tr", "it", "se") else listOf("ch", "se")
        val menu = """<div id="navbar"><div id="child_Character">
            ${tabs.joinToString("") { """<div onclick="document.location='?s=Character&amp;ss=$it'"></div>""" }}</div>
            <div id="child_Bazaar"><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
            <div id="child_Battle"><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""
        return OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.url.host == "api.github.com" || request.url.host == "raw.githubusercontent.com") {
                val (code, content) = requireNotNull(release)(request)
                return@addInterceptor Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                    .code(code).message("Fixture").body(content.toResponseBody()).build()
            }
            val html = if (request.url.queryParameter("ss") == "se") {
                if (request.method == "POST") {
                    val body = okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                    requests += "${request.url} $body"
                }
                val checked = if (requests.isEmpty()) "" else "checked"
                """<div id=settings_outer><form method=post><input type=hidden name=token value=fixture>
                    <div class=settings_block><div>${if (fullCharacterMenu) "Vital Bar Style" else "Fixture options"}</div><label>
                    <input type=checkbox name=display_status value=on $checked>Show status</label></div>
                    <div class=settings_block><div>Challenge Level</div><table>
                    <tr><td>Normal</td><td>X1.0</td><td><input name=difflevel type=radio value=1 checked></td></tr>
                    <tr><td>Hard</td><td>X2.0</td><td><input name=difflevel type=radio value=2></td></tr></table></div>
                    <div class=settings_block><div>Display Title</div><select name=title_override><option value=0>Default</option><option value=1>Godslayer</option></select></div>
                    <div class=settings_block><div>Equipment Sets</div><input type=checkbox name=eqs_item><input type=checkbox name=eqs_ability checked></div>
                    <div class=settings_block><div>Quickbar Slots</div><table>
                    ${(1..8).joinToString("") { "<tr><td>$it</td><td><select name='$it'><option value='0'>(Not Assigned)</option><option value='311'>Cure</option><option value='123'>Fimbulvetr</option><option value='143'>Storms of Njord</option></select></td></tr>" }}
                    </table></div>
                    <div class=settings_block><div>Auto-Cast Slots</div><table>
                    ${(1..4).joinToString("") { "<tr><td>Autocast $it</td><td><select name='ac_${it-1}'><option value='0'>(Not Assigned)</option><option value='411' selected>Protection</option><option value='412'>Haste</option><option value='422'>Spark of Life</option></select></td></tr>" }}
                    </table><p id=settings_upkeep>Upkeep: 2.56 MP/round</p></div>
                    <div class=settings_block><div>Auto-Sell / Auto-Salvage</div><table>
                    ${listOf(1 to "Cotton", 2 to "Phase", 3 to "Leather", 100 to "Staff", 230 to "Shield").joinToString("") { (id, label) ->
                        "<tr><td>$label</td><td><select name='as_c_$id'><option value='0'>Off</option><option value='1'>Fine</option></select></td><td><select name='as_s_$id'><option value='0'>Off</option><option value='2' selected>Superior</option></select></td></tr>"
                    }}
                    </table></div><div class=settings_block><div>Font Engine</div>
                    <label><input type=checkbox name=fontlocal checked>Use Custom Font</label>
                    <table><tr><td>Font family</td><td><input type=text name=fontface value=Arial></td></tr>
                    <tr><td>Font size</td><td><input type=text name=fontsize value=10></td><td>Allowed: 5 to 20 (points)</td></tr>
                    <tr><td>Font weight</td><td><input type=text name=fontwght value=bold></td><td>Allowed: normal, bold, bolder, lighter</td></tr>
                    <tr><td>Font style</td><td><input type=text name=fontstyle value=""></td><td>Allowed: normal, italic, oblique</td></tr>
                    <tr><td>Vertical adjust</td><td><input type=text name=fontoff value=""></td><td>Allowed: -8 to 8 pixels (tweak until text appears centered)</td></tr></table></div>
                    <input type=submit name=save value=Save></form></div>"""
            } else """<div id=mainpane><table id=attr_table></table></div>"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((menu + html).toResponseBody()).build()
        }.build()
    }

    /** Verify regional UI strings, game labels and update flows using synthetic release responses.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun localizedPreferencesAndAbout() {
        val prefs = AppPreferences(instrument.targetContext)
        val automatic = prefs.autoCheckUpdates
        val last = prefs.lastUpdateCheck
        val releases = CopyOnWriteArrayList<String>()
        val http = preferenceClient { request ->
            assertEquals(null, request.header("Cookie"))
            if (request.url.host == "raw.githubusercontent.com") {
                assertEquals("/MeiYongAI/Obelisk/v99.10.0/docs/ko/CHANGELOG.md", request.url.encodedPath)
                return@preferenceClient 200 to "## 99.10.0 · 테스트\n### 개선 사항\n- 업데이트 확인"
            }
            releases += request.url.encodedPath
            when (releases.size) {
                1 -> 404 to "{}"
                2 -> 200 to "[]"
                3 -> 200 to """{"tag_name":"v99.10.0"}"""
                4 -> 200 to """{"tag_name":"v0.0.1"}"""
                else -> 429 to "{}"
            }
        }
        try {
            prefs.autoCheckUpdates = false
            val results = listOf(R.string.update_unpublished, R.string.update_no_apk, R.string.update_current, R.string.update_limited)
            listOf("ja", "ko", "zh-TW", "zh-HK").forEachIndexed { index, tag ->
                withGameSession(http, Locale.forLanguageTag(tag)) { strings ->
                    val preferences = strings.getString(R.string.hv_preferences)
                    selectedTab(strings.getString(R.string.game_ui_character_overview))
                    instrument.uiAutomation.waitForIdle(450, 5000)
                    tap(preferences)
                    selectedTab(preferences)
                    find(strings.getString(R.string.hv_settings_general))
                    find(strings.getString(R.string.hv_settings_level_default))
                    overviewFrame("preferences-$tag")
                    back()
                    selectedTab(strings.getString(R.string.game_ui_character_overview))
                    activate(strings.getString(R.string.app_settings))
                    find("Forum Fixture")
                    assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(preferences).isEmpty())
                    revealSetting(strings.getString(R.string.about_title))
                    find(strings.getString(R.string.app_language))
                    overviewFrame("settings-$tag")
                    activate(strings.getString(R.string.about_title))
                    find(strings.getString(R.string.update_auto))
                    activate(strings.getString(R.string.update_check))
                    find(strings.getString(results[index]))
                    if (tag == "ko") find("업데이트 확인")
                    overviewFrame("about-$tag")
                    activate(strings.getString(R.string.app_close))
                    if (index == 3) {
                        activate(strings.getString(R.string.update_auto))
                        instrument.uiAutomation.waitForIdle(450, 5000)
                        assertTrue(prefs.autoCheckUpdates)
                        activate(strings.getString(R.string.update_auto))
                    }
                }
            }
            assertEquals(5, releases.size)
            assertTrue(releases[1].endsWith("/releases"))
        } finally {
            prefs.autoCheckUpdates = automatic
            prefs.lastUpdateCheck = last
        }
    }

    /** Select a single requested locale for diagnostics, or all explicit language choices.
     * No parameters. @return List of BCP 47 strings. Callers: disclaimerAndReleaseNotes, localizedSignIn.
     */
    private fun testLanguageTags(): List<String> {
        val requested = InstrumentationRegistry.getArguments().getString("localeTag")
        val tags = com.mitahv.mobile.model.AppLanguage.entries.map { it.tag }.filter { it.isNotEmpty() }
        return if (requested == null) tags else listOf(tags.single { it == requested })
    }

    /** Verify each supported locale with independent release responses and a separate app session.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun disclaimerAndReleaseNotes() = testLanguageTags().forEach(::checkLocalizedRelease)

    /** Check the disclaimer round trip and a downloadable release with localized notes, entirely offline.
     * @param tag String language tag. @return Unit. Callers: disclaimerAndReleaseNotes.
     */
    private fun checkLocalizedRelease(tag: String) {
        val prefs = AppPreferences(instrument.targetContext)
        val automatic = prefs.autoCheckUpdates
        val last = prefs.lastUpdateCheck
        val version = requireNotNull(instrument.targetContext.packageManager.getPackageInfo(instrument.targetContext.packageName, 0).versionName)
        val next = version.substringBeforeLast('.') + "." + (version.substringAfterLast('.').toInt() + 1)
        val name = "Obelisk-$next.apk"
        val url = "$PROJECT/releases/download/v$next/$name"
        val path = when (tag) {
            "zh-CN" -> "CHANGELOG.md"
            else -> "docs/$tag/CHANGELOG.md"
        }
        val heading = when (tag) {
            "en" -> "Improvements"
            "ja" -> "改善点"
            "ko" -> "개선 사항"
            "zh-TW", "zh-HK" -> "新增與改進"
            "zh-CN" -> "新增与改进"
            else -> error("Missing release fixture for $tag")
        }
        val notes = "## $next\n### $heading\n- Obelisk $next"
        val paths = CopyOnWriteArrayList<String>()
        var requested = false
        val http = preferenceClient { request ->
            when (request.url.host) {
                "raw.githubusercontent.com" -> {
                    paths += request.url.encodedPath
                    200 to notes
                }
                else -> if (requested) 200 to """{"tag_name":"v$version"}""" else {
                    requested = true
                    200 to """{"tag_name":"v$next","assets":[{"name":"$name","browser_download_url":"$url","digest":"sha256:${"a".repeat(64)}","size":28400000}]}"""
                }
            }
        }
        try {
            prefs.autoCheckUpdates = false
            withGameSession(http, Locale.forLanguageTag(tag)) { strings ->
                val overview = strings.getString(R.string.game_ui_character_overview)
                val preferences = strings.getString(R.string.hv_preferences)
                selectedTab(overview)
                instrument.uiAutomation.waitForIdle(450, 5000)
                tap(preferences)
                selectedTab(preferences)
                find(strings.getString(R.string.hv_settings_general))
                find(strings.getString(R.string.hv_settings_level_default))
                overviewFrame("preferences-$tag")
                back()
                selectedTab(overview)
                activate(strings.getString(R.string.app_settings))
                val about = strings.getString(R.string.about_title)
                val disclaimer = strings.getString(R.string.disclaimer_title)
                revealSetting(about)
                val upper = Rect().also(control(disclaimer)::getBoundsInScreen)
                val lower = Rect().also(control(about)::getBoundsInScreen)
                assertTrue("$tag: disclaimer must precede About", upper.bottom <= lower.top)
                overviewFrame("settings-$tag")
                activate(disclaimer)
                find(strings.getStringArray(R.array.disclaimer_sections).first())
                overviewFrame("disclaimer-$tag")
                back()
                revealSetting(about)
                activate(about)
                activate(strings.getString(R.string.update_check))
                find(heading)
                assertEquals(listOf("/MeiYongAI/Obelisk/v$next/$path"), paths)
                find(strings.getString(R.string.update_download))
                overviewFrame("notes-$tag")
                activate(strings.getString(R.string.app_close))
                activate(strings.getString(R.string.update_check))
                find(strings.getString(R.string.update_current))
                val dialog = instrument.uiAutomation.rootInActiveWindow
                assertTrue("$tag: redundant version", dialog.findAccessibilityNodeInfosByText("v$version").isEmpty())
                assertTrue("$tag: redundant name", dialog.findAccessibilityNodeInfosByText("Obelisk").isEmpty())
                overviewFrame("current-$tag")
                activate(strings.getString(R.string.app_close))
                find(strings.getString(R.string.update_auto))
            }
        } finally {
            prefs.autoCheckUpdates = automatic
            prefs.lastUpdateCheck = last
        }
    }

    /** Verify a signed-out session can select a language before entering credentials.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun localizedSignIn() {
        for (tag in testLanguageTags()) {
            withGameSession(preferenceClient(), Locale.forLanguageTag(tag), signedIn = false) { strings ->
                find(strings.getString(R.string.app_username))
                find(strings.getString(R.string.app_password))
                find(strings.getString(R.string.disclaimer_read, strings.getString(R.string.disclaimer_title)))
                find(strings.getString(R.string.app_login))
                find(strings.getString(R.string.app_cookie_login))
                find(strings.getString(R.string.app_web_login))
                overviewFrame("login-$tag")
                activate(strings.getString(R.string.app_language))
                find("繁體中文（台灣）")
                find("繁體中文（香港）")
                find("日本語")
                find("한국어")
                overviewFrame("languages-$tag")
                back()
                find(strings.getString(R.string.app_password))
            }
        }
    }

    /** Opens the last character tab with a physical tap and checks that Back reveals the first tab.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun characterPreferencesInFullMenu() {
        withGameSession(preferenceClient(fullCharacterMenu = true), Locale.SIMPLIFIED_CHINESE) { strings ->
            val overview = strings.getString(R.string.game_ui_character_overview)
            val preferences = strings.getString(R.string.hv_preferences)
            val ui = instrument.uiAutomation
            val first = selectedTab(overview)
            generateSequence(first) { it.parent }.firstOrNull { it.isScrollable }?.let { row ->
                val bounds = Rect().also(row::getBoundsInScreen)
                val inset = bounds.width() / 6
                val y = bounds.centerY()
                val command = "input swipe ${bounds.right - inset} $y ${bounds.left + inset} $y 350"
                ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(command)).use { it.readBytes() }
                ui.waitForIdle(420, 5000)
            }
            tap(preferences)
            selectedTab(preferences)
            selectedTab("角色")
            find("快捷栏")
            find("自动施法")
            overviewFrame("character-preferences")
            back()
            selectedTab(overview)
        }
    }

    /** Checks draft protection when leaving a preferences category for an app or character tab.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun characterPreferencesProtectDraft() {
        withGameSession(preferenceClient(), Locale.SIMPLIFIED_CHINESE) { strings ->
            val preferences = strings.getString(R.string.hv_preferences)
            val settings = strings.getString(R.string.app_settings)
            activate(preferences)
            selectedTab(preferences)
            activate("Fixture options")
            activate("Show status")
            find(strings.getString(R.string.hv_settings_save))
            activate(settings)
            find(strings.getString(R.string.app_discard_changes))
            activate(strings.getString(R.string.app_keep_editing))
            find(strings.getString(R.string.hv_settings_undo))
            back()
            selectedTab(preferences)
            activate(strings.getString(R.string.game_ui_character_overview))
            activate(strings.getString(R.string.app_discard))
            selectedTab(strings.getString(R.string.game_ui_character_overview))
            activate(preferences)
            find("Fixture options")
            assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(strings.getString(R.string.hv_settings_save)).isEmpty())
            assertTrue(requests.isEmpty())
        }
    }

    /** Checks the character preferences tab, Isekai form submission and return to the overview.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun gamePreferencesSaveInSelectedWorld() {
        val http = preferenceClient()
        withGameSession(http) { strings ->
            tap(strings.getString(R.string.game_ui_switch_world))
            tap("Isekai")
            val preferences = strings.getString(R.string.hv_preferences)
            activate(preferences)
            find("Fixture options")
            selectedTab(preferences)
            selectedTab("Character")
            assertFalse(control(strings.getString(R.string.app_settings)).isSelected)
            overviewFrame("preferences")
            activate("Challenge Level")
            find("Hard")
            find("EXP ×2.0")
            find("Challenge Level")
            overviewFrame("choice")
            back()
            find("Fixture options")
            revealSetting("Quickbar Slots")
            activate("Quickbar Slots")
            find("Slot 1")
            overviewFrame("slots")
            activate("Slot 1")
            find("Storms of Njord")
            overviewFrame("spell-choices")
            activate("Cure")
            control("Slot 1")
            find("Cure")
            overviewFrame("slot-filled")
            back()
            control("Quickbar Slots")
            revealSetting("Auto-Cast Slots")
            activate("Auto-Cast Slots")
            find("Upkeep: 2.56 MP/round")
            find("Slot 1")
            activate("Slot 1")
            find("Spark of Life")
            overviewFrame("autocast-choices")
            activate("Haste")
            control("Slot 1")
            find("Haste")
            overviewFrame("autocast")
            back()
            control("Auto-Cast Slots")
            revealSetting("Auto-Sell / Auto-Salvage")
            activate("Auto-Sell / Auto-Salvage")
            find("Cotton")
            overviewFrame("loot")
            activate(strings.getString(R.string.hv_settings_weapons))
            find("Staff")
            back()
            control("Auto-Sell / Auto-Salvage")
            val font = strings.getString(R.string.hv_settings_font)
            revealSetting(font)
            activate(font)
            activate(strings.getString(R.string.hv_settings_font_style))
            activate(strings.getString(R.string.hv_font_italic))
            find("Arial")
            find(strings.getString(R.string.hv_font_italic))
            overviewFrame("font")
            activate(strings.getString(R.string.app_back))
            find(strings.getString(R.string.hv_preferences))
            control(font)
            revealSetting("Fixture options", backward = true)
            activate("Fixture options")
            tap("Show status")
            tap(strings.getString(R.string.hv_settings_save))
            find("Show status")
            back()
            find("Fixture options")
            back()
            selectedTab(strings.getString(R.string.game_ui_character_overview))
            selectedTab("Character")
            find(strings.getString(R.string.game_ui_switch_world))
            val save = requests.single()
            assertTrue(save, save.startsWith("https://alt.hentaiverse.org/isekai/?s=Character&ss=se "))
            assertTrue(save, "display_status=on" in save && "token=fixture" in save && "fontstyle=italic" in save)
            assertTrue(save, save.substringAfter(' ').split('&').containsAll(listOf("1=311", "ac_0=412")))
        }
    }

    /** Opens an Isekai link from the app menu and from a clipboard prompt on foreground return.
     * No parameters. Returns Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun externalEquipmentReturnsToLoadout() {
        val url = "https://alt.hentaiverse.org/isekai/equip/961148/5022ceefee"
        val menu = """<div id="navbar"><div id="child_Character">
            <div onclick="document.location='?s=Character&amp;ss=ch'"></div>
            <div onclick="document.location='?s=Character&amp;ss=eq'"></div></div>
            <div id="child_Bazaar"><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
            <div id="child_Battle"><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.url.toString()
            val html = when {
                request.url.toString() == url -> """<div class=showequip><div>Legendary Rapier</div>
                    <div class=eq><div class=eqt>One-handed Weapon</div>
                    <div title="Base: 185">+<span>300 Slashing Damage</span></div></div></div>"""
                request.url.queryParameter("ss") == "eq" -> menu + """<div id=eqch_outer><div id=eqsb>
                    <div class=eqb><div>Main Hand</div><div data-eid=5>My Rapier</div></div></div></div>"""
                else -> menu + """<div id=mainpane><table id=attr_table></table></div>"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(html.toResponseBody()).build()
        }.build()
        withGameSession(http) { strings ->
            activate(strings.getString(R.string.stats_menu))
            activate(strings.getString(R.string.equipment_link_open))
            val field = generateSequence(find(strings.getString(R.string.equipment_link_url))) { it.parent }
                .first { it.isEditable }
            val input = android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, url)
            }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
            activate(strings.getString(R.string.equipment_link_go))
            find("Legendary Rapier")
            assertTrue(instrument.uiAutomation.rootInActiveWindow
                .findAccessibilityNodeInfosByText(strings.getString(R.string.block_scene_encounter)).isEmpty())
            assertTrue(control(strings.getString(R.string.game_ui_close)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            tap(HvRoute.Equipment.label)
            find("My Rapier")
            val clipboard = requireNotNull(instrument.targetContext.getSystemService(ClipboardManager::class.java))
            val previousClip = clipboard.primaryClip
            val detected = strings.getString(R.string.equipment_clipboard_detected)
            try {
                moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                clipboard.setPrimaryClip(ClipData.newPlainText("fixture", "这件装备：$url，看看属性"))
                moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                find(detected)
                assertTrue(requests.count { it == url } == 1)
                activate(strings.getString(R.string.equipment_link_go))
                find("Legendary Rapier")
                assertTrue(control(strings.getString(R.string.game_ui_close)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                find("My Rapier")
                moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                find("My Rapier")
                assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(detected).isEmpty())
                clipboard.setPrimaryClip(ClipData.newPlainText("fixture", url))
                find(detected)
                val deadline = SystemClock.elapsedRealtime() + 15_000
                while (instrument.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(detected)?.isNotEmpty() == true &&
                    SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100)
                assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(detected).isEmpty())
            } finally {
                if (previousClip != null) clipboard.setPrimaryClip(previousClip)
                else if (Build.VERSION.SDK_INT >= 28) clipboard.clearPrimaryClip()
                else clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
            }
            assertTrue(requests.filter { "/isekai/" in it } == listOf(url, url))
        }
    }

    /**
     * Verifies toolbar alignment, wallet retry and the independent Credits-only Isekai wallet.
     * Parameters: none. Returns: Unit.
     * Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun walletFollowsCurrentWorld() = checkWallet(Locale.ENGLISH)

    /**
     * Verifies the world selector and wallet labels in Simplified Chinese.
     * Parameters: none. Returns: Unit.
     * Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun chineseWalletFollowsCurrentWorld() = checkWallet(Locale.SIMPLIFIED_CHINESE)

    private val encounterNews = """<div id=eventpane><button onclick="popUp('/?s=Battle&amp;ss=ba&amp;encounter=sample')">Fight</button></div>"""

    /** Verify that opting in reads a data attribute immediately and resuming does not recheck or enter battle.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun enablingEncounterAlertsChecksNow() = checkEncounterPanel(news = {
        """<div id=newsinner><div id=eventpane>You have encountered a monster!<br>
            <a data-url="https://hentaiverse.org/?s=Battle&amp;ss=ba&amp;encounter=sample"
               onclick="popUp(this.dataset.url)">Fight</a></div></div>"""
    }) { strings, store ->
        enableEncounterAlerts(strings)
        find(strings.getString(R.string.encounter_enter))
        moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        find(strings.getString(R.string.encounter_enter))
        assertEquals(listOf("/news.php"), requests.toList())
        onActivity { assertEquals("sample", store.history.pending) }
    }

    /** Exercise the foreground timer with the last seconds of a Dawn cooldown.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun encounterChecksAtDawnCooldownEnd() = checkEncounterPanel { strings, store ->
        var due = 0L
        enableEncounterAlerts(strings) {
            onActivity {
                val now = System.currentTimeMillis()
                due = now + 3000
                store.save(EncounterHistory().observe(EncounterEvent.Dawn, now).copy(lastEvent = due - ENCOUNTER_COOLDOWN,
                    checkedAt = due - ENCOUNTER_COOLDOWN))
            }
        }
        find(strings.getString(R.string.encounter_enter))
        assertTrue("Encounter checked before cooldown expired", firstEncounterCheck in due..System.currentTimeMillis())
        assertEquals(listOf("/news.php"), requests.toList())
        onActivity { assertEquals(setOf("sample"), store.history.keys) }
    }

    /** Verify that an empty response after a previous cooldown is visible and allows a manual recheck.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun encounterCheckAfterCooldownShowsResult() = checkEncounterPanel(news = { index ->
        if (index == 1) "<div id=newsinner></div>" else encounterNews
    }) { strings, store ->
        onActivity {
            val now = System.currentTimeMillis()
            val previous = now - ENCOUNTER_COOLDOWN - 1000
            store.save(EncounterHistory().observe(EncounterEvent.Found("used"), now)
                .copy(lastEvent = previous, checkedAt = previous, pending = null))
        }
        activate(strings.getString(R.string.encounter_check))
        find(strings.getString(R.string.encounter_none))
        activate(strings.getString(R.string.encounter_check))
        find(strings.getString(R.string.encounter_enter))
        assertEquals(listOf("/news.php", "/news.php"), requests.toList())
    }

    /** Verify that network failure delays automatic retries but permits immediate manual recovery.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun encounterFailureAllowsManualRetry() = checkEncounterPanel(news = { index ->
        if (index == 1) throw java.net.UnknownHostException()
        encounterNews
    }) { strings, store ->
        enableEncounterAlerts(strings)
        find(strings.getString(R.string.app_dns_error))
        moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        find(strings.getString(R.string.app_dns_error))
        onActivity { assertTrue(store.nextAutomaticCheckAt > System.currentTimeMillis()) }
        assertEquals(listOf("/news.php"), requests.toList())
        activate(strings.getString(R.string.encounter_check))
        find(strings.getString(R.string.encounter_enter))
        assertEquals(listOf("/news.php", "/news.php"), requests.toList())
    }

    @Volatile private var firstEncounterCheck = Long.MAX_VALUE

    /** 从遭遇面板转到通知设置，开启后重新查看面板。
     * @param strings 当前语言资源。@param beforeEnable 开启前设置冷却时钟。@return Unit。Callers: 遭遇提醒、冷却、重试与通知入场测试。
     */
    private fun enableEncounterAlerts(strings: Resources, beforeEnable: () -> Unit = {}) {
        val label = strings.getString(R.string.encounter_alert)
        assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(label).isEmpty())
        back()
        activate(strings.getString(R.string.app_settings))
        find(strings.getString(R.string.app_account))
        revealSetting(label)
        beforeEnable()
        activate(label)
        instrument.uiAutomation.waitForIdle(350, 5000)
        back()
        find(strings.getString(R.string.game_ui_switch_world))
        instrument.uiAutomation.waitForIdle(350, 5000)
        activate(strings.getString(R.string.stats_menu))
        activate(strings.getString(R.string.block_scene_encounter))
    }

    /** Open the encounter dialog with an isolated account and a local news responder.
     * @param news Callback returning HTML for a one-based request index or throwing a transport error.
     * @param run Scenario using localized strings and the isolated encounter history.
     * @return Unit. Callers: enablingEncounterAlertsChecksNow, encounterCheckAfterCooldownShowsResult,
     * encounterChecksAtDawnCooldownEnd, encounterFailureAllowsManualRetry.
     */
    private fun checkEncounterPanel(news: (Int) -> String = { encounterNews },
        run: ActivityScenario<MainActivity>.(Resources, EncounterStore) -> Unit) {
        val context = instrument.targetContext
        val member = "93${SystemClock.elapsedRealtime()}"
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val html = if (request.url.host == "e-hentai.org") {
                if (requests.isEmpty()) firstEncounterCheck = System.currentTimeMillis()
                requests += request.url.encodedPath
                news(requests.size)
            } else {
                if (request.url.queryParameter("encounter") != null) requests += "enter"
                """<div id=navbar><div id=child_Character><div onclick="document.location='?s=Character&amp;ss=ch'"></div></div></div>
                    <div id=mainpane><table id=attr_table></table></div>"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(html.toResponseBody()).build()
        }.build()
        try {
            if (Build.VERSION.SDK_INT >= 33) instrument.uiAutomation.grantRuntimePermission(
                context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
            withGameSession(http, memberId = member) { strings ->
                activate(strings.getString(R.string.stats_menu))
                activate(strings.getString(R.string.block_scene_encounter))
                find(strings.getString(R.string.encounter_check))
                assertTrue(requests.isEmpty())
                lateinit var store: EncounterStore
                onActivity { store = EncounterAlerts.store(context, member) }
                run(strings, store)
            }
        } finally {
            instrument.runOnMainSync { EncounterAlerts.configure(context, EncounterAlerts.store(context, member), false) }
            context.deleteSharedPreferences("encounters_$member")
        }
    }

    /** 验证非战斗页共享检测记录，从异世界设置手动进入永久区，战斗及验证页隐藏入口。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun manualEncounterOpensOnlyAfterEntry() = encounterEntry(false)

    /** Use an actual Android notification tap against the isolated battle fixture.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun notificationEncounterOpensOnlyAfterTap() = encounterEntry(true)

    /** Check entry, confirmed build and equipment, single-round settlement and world-specific history with an isolated encounter.
     * @param notify Boolean choosing the system notification route. @return Unit.
     * Callers: manualEncounterOpensOnlyAfterEntry, notificationEncounterOpensOnlyAfterTap.
     */
    private fun encounterEntry(notify: Boolean) {
        val menu = """<div id=navbar><div id=child_Character>
            <div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
            <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
            <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""
        val member = "99${SystemClock.elapsedRealtime()}"
        val equipmentReads = java.util.concurrent.atomic.AtomicInteger()
        val occupied = java.util.concurrent.atomic.AtomicBoolean(true)
        val battle = """<script>var battle_token='test'</script><div id=battle_main>
            <div id=pane_action><img id=ckey_attack onclick="battle.lock_action(this,0,'attack')"></div>
            <div id=pane_monster><div id=mkey_7 onclick="battle.commit_target(7)"><div class=btm3>Fixture foe</div>
            <div class=chbd><img alt=health style="width:120px"></div></div></div>
            <table id=textlog><tr><td>Initializing random encounter ...</td></tr></table></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when {
                request.url.host == "e-hentai.org" -> {
                    assertTrue(request.header("Cookie").orEmpty().contains("ipb_member_id=$member"))
                    requests += "check"
                    """<div id=eventpane><a href="#" onclick="popUp('https://hentaiverse.org/?s=Battle&amp;ss=ba&amp;encounter=UI42=',1250,720)">Fight</a></div>"""
                }
                request.url.queryParameter("ss") == "it" -> {
                    assertEquals("/", request.url.encodedPath)
                    """<div id=item_outer><div id=inv_item><table><tr><td><div id=item_11191>Health Draught</div></td>
                        <td>9876</td></tr></table></div></div>"""
                }
                request.url.queryParameter("ss") == "am" -> {
                    assertEquals("/", request.url.encodedPath)
                    "<div id=armory_outer><form id=equipform><div id=equiplist></div></form></div>"
                }
                request.url.queryParameter("ss") == "eq" && request.url.encodedPath == "/" -> {
                    val weapon = if (equipmentReads.incrementAndGet() == 1) "Willow Staff" else "Fixture repair preview"
                    """<div id=eqch_outer><div id=eqsl><img src='set2_on.png'></div>
                        <div id=eqsb><div class=eqb><div>Main Hand</div><div data-eid=42>$weapon</div></div>
                        <div class=eqb><div>Off Hand</div><div class=eqempty>Empty</div></div></div>
                        <div id=stats_scrollable><div class=spc>Spell Damage Bonus</div>
                        <table><tr><td>150.0%</td><td>Wind</td></tr></table></div></div>"""
                }
                request.url.encodedPath == "/json" -> {
                    requests += "attack"
                    """{"textlog":[{"t":"You crit Fixture foe, causing 25760 points of Crushing damage."},
                        {"t":"Fixture foe has been defeated."},{"t":"Fixture foe dropped [32 Credits]"},
                        {"t":"You gain 12345 EXP!"}],"pane_completion":"<div id=btcp onclick='battle.battle_continue()'><div>You are victorious!</div></div>"}"""
                }
                request.method == "POST" -> {
                    assertTrue(request.url.encodedPath == "/" && request.url.queryParameter("ss") == "ba")
                    requests += "answer"
                    battle
                }
                request.url.queryParameter("encounter") == "UI42=" -> {
                    assertTrue(request.url.encodedPath == "/")
                    requests += "enter"
                    """<div id=riddlemaster><div id=riddleimage><img src="fixture_files/image.png"></div>
                        <form id=riddleform method=post action=""><div id=riddler1><label>
                        <input type=checkbox name="riddleanswer[]" value="ra">Rarity</label></div>
                        <input type=submit id=riddlesubmit name=riddlesubmit value="Submit"></form></div>
                        <script>function check_submit_button(){return selected_count > 0 && selected_count < 2}</script>"""
                }
                request.url.queryParameter("ss") == "ar" && request.url.encodedPath == "/" &&
                    requests.contains("check") && requests.contains("isekai") && occupied.get() -> battle
                request.url.queryParameter("ss") == "ar" -> {
                    if (request.url.encodedPath == "/isekai/") requests += "isekai"
                    menu +
                    "<form id=initform><input name=postoken value=fixture></form><table id=arena_list></table>"
                }
                request.url.encodedPath == "/isekai/" && request.url.queryParameter("ss") == "ch" -> {
                    requests += "character"
                    menu + "<div id=mainpane><table id=attr_table></table></div>"
                }
                else -> menu + """<div id=mainpane><form method=post id=persona_form><select name=persona_set>
                    <option value=1>Fixture persona</option></select></form><table id=attr_table></table></div>"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val context = instrument.targetContext
        val prefs = "encounters_$member"
        val preferences = AppPreferences(context)
        val previousAutoNextRound = preferences.autoNextRound
        val stats = "battle-stats-${preferences.site.name}-$member-"
        context.deleteSharedPreferences(prefs)
        try {
            preferences.autoNextRound = !notify
            withGameSession(http, memberId = member) { strings ->
                find(strings.getString(R.string.rule_set_number, 2))
                val encounter = strings.getString(R.string.block_scene_encounter)
                activate(strings.getString(R.string.stats_menu))
                activate(encounter)
                find(strings.getString(R.string.encounter_count, 0, 24))
                assertTrue(requests.isEmpty())
                activate(strings.getString(R.string.encounter_check))
                find(strings.getString(R.string.encounter_count, 1, 24))
                val persisted = com.mitahv.mobile.data.EncounterStore(context, member).history
                assertTrue(persisted.pending == "UI42=")
                assertTrue(persisted.lastEvent + com.mitahv.mobile.data.ENCOUNTER_COOLDOWN > System.currentTimeMillis())
                activate(strings.getString(R.string.app_close))
                activate("Battle")
                activate(strings.getString(R.string.stats_menu))
                activate(encounter)
                find(strings.getString(R.string.encounter_enter))
                activate(strings.getString(R.string.app_close))
                activate(strings.getString(R.string.game_ui_switch_world))
                activate("Isekai")
                if (!notify) {
                    activate("Character")
                    selectedTab(HvRoute.Character.label)
                }
                val beforeEntry = if (notify) listOf("check", "isekai") else listOf("check", "isekai", "character")
                activate(strings.getString(R.string.app_settings))
                find(strings.getString(R.string.app_account))
                assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(encounter).isEmpty())
                activate(strings.getString(R.string.proxy_title))
                find(strings.getString(R.string.game_ui_save))
                assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(encounter).isEmpty())
                back()
                find(strings.getString(R.string.app_account))
                back()
                find(strings.getString(R.string.game_ui_switch_world))
                activate(strings.getString(R.string.stats_menu))
                activate(encounter)
                assertEquals(beforeEntry, requests.toList())
                if (!notify) {
                    find("9876")
                    find(strings.getString(R.string.encounter_enter_persistent))
                    assertTrue(requests.none { it == "enter" })
                }
                activate(strings.getString(R.string.encounter_enter_persistent))
                find(strings.getString(R.string.encounter_world_busy))
                assertTrue(requests.none { it == "enter" })
                val readsBeforeEntry = equipmentReads.get()
                occupied.set(false)
                if (notify) {
                    val manager = context.getSystemService(android.app.NotificationManager::class.java)
                    if (Build.VERSION.SDK_INT >= 33) instrument.uiAutomation.grantRuntimePermission(
                        context.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
                    enableEncounterAlerts(strings)
                    find(strings.getString(R.string.encounter_enter_persistent))
                    overviewFrame("encounter")
                    back()
                    instrument.waitForIdleSync()
                    val notification = manager.activeNotifications.single { it.notification.channelId == "encounters" }
                    assertTrue(requests.none { it == "enter" })
                    notification.notification.contentIntent.send()
                } else activate(strings.getString(R.string.encounter_enter_persistent))
                find("Rarity")
                assertEquals(readsBeforeEntry, equipmentReads.get())
                assertEquals(beforeEntry + "enter", requests.toList())
                assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(encounter).isEmpty())
                activate(strings.getString(R.string.app_settings))
                find(strings.getString(R.string.app_account))
                assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(encounter).isEmpty())
                back()
                activate("Rarity")
                activate(strings.getString(R.string.game_ui_submit_answer))
                find(strings.getStringArray(R.array.battle_hud_builds)[BattleEquipment.builds.indexOf("Staff")])
                val loadout = BattleLoadoutStore(context.getSharedPreferences(
                    "battle-loadout-${preferences.site.name}-$member-Persistent", Context.MODE_PRIVATE)).current
                assertEquals("Willow Staff", loadout.equipment?.main?.name)
                assertEquals(150.0, loadout.equipment?.bonuses?.get("Wind"))
                activate("Fixture foe")
                find(strings.getString(R.string.stats_victory))
                find("12,345")
                find("25,760")
                find(strings.getString(R.string.stats_actions))
                assertEquals("attack", requests.last())
                val history = com.mitahv.mobile.data.BattleJournal(context.getSharedPreferences(
                    stats + HvWorld.Persistent.name, Context.MODE_PRIVATE)).history()
                val report = history.single()
                assertEquals(BattleScene.Encounter, report.scene)
                assertEquals(1L, report.totals.turns)
                assertEquals(1L, report.totals.kills)
                assertEquals(32L, report.totals.credits)
                assertEquals(0, report.staminaHundredths)
                assertTrue(context.getSharedPreferences(stats + HvWorld.Isekai.name, Context.MODE_PRIVATE).all.isEmpty())
                if (notify) back() else activate(strings.getString(R.string.app_back))
                find(strings.getString(R.string.game_ui_switch_world))
                if (!notify) selectedTab(HvRoute.Character.label)
                activate(strings.getString(R.string.stats_menu))
                activate(encounter)
                find(strings.getString(R.string.encounter_count, 1, 24))
                assertEquals(beforeEntry + listOf("enter", "answer", "attack", beforeEntry.last()), requests.toList())
            }
        } finally {
            if (notify) instrument.runOnMainSync {
                EncounterAlerts.configure(context, EncounterAlerts.store(context, member), false)
            }
            context.deleteSharedPreferences("battle-loadout-${preferences.site.name}-$member-Persistent")
            preferences.autoNextRound = previousAutoNextRound
            context.deleteSharedPreferences(stats + HvWorld.Persistent.name)
            context.deleteSharedPreferences(stats + HvWorld.Isekai.name)
            context.deleteSharedPreferences(prefs)
        }
    }

    /** Measures consecutive automatic turns against local replies with a rotating first legal target.
     * No parameters. @return Unit. Callers: AndroidJUnitRunner.
     */
    @Test fun consecutiveBattleTurnsFollowConfirmedTargets() {
        val ctx = instrument.targetContext
        val member = SystemClock.elapsedRealtimeNanos().toString()
        val library = BattleProgramLibrary(ctx.getSharedPreferences("test-programs-$member", 0))[member, HvWorld.Persistent]
        val program = potionAndAttackFixture("Turn timing")
        val count = 36
        val targets = java.util.concurrent.CopyOnWriteArrayList<Int>()
        val gaps = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val replied = java.util.concurrent.atomic.AtomicLong()
        val initial = """<script>var battle_token='fixture'</script><div id=battle_main>
            <div id=pane_action><img id=ckey_attack onclick="battle.lock_action(this,0,'attack')"></div>
            <div id=pane_monster><div id=mkey_1 onclick="battle.commit_target(1)"><div class=btm3>Fixture 1</div>
            <div class=chbd><img alt=health style="width:120px"></div></div></div>
            <table id=textlog><tr><td>Initializing Item World (Round 1 / 1) ...</td></tr></table></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val action = request.url.encodedPath == "/json"
            val body = if (!action) initial else {
                val entered = System.nanoTime()
                val previous = replied.get()
                if (previous != 0L) gaps.add((entered - previous) / 1000)
                val buffer = okio.Buffer()
                requireNotNull(request.body).writeTo(buffer)
                val sent = org.json.JSONObject(buffer.readUtf8())
                targets.add(if (sent.getString("mode") == "attack") sent.getInt("target") else -1)
                val n = targets.size
                val reply = org.json.JSONObject().put("textlog", org.json.JSONArray().put(
                    org.json.JSONObject().put("t", "You hit Fixture 1 for $n points of Crushing damage.")))
                if (n >= count) reply.put("pane_completion", "<div id=btcp><div>You are victorious!</div></div>")
                else reply.put("pane_monster", (1..8).joinToString("") { slot ->
                    val click = if (slot == n % 8 + 1) "onclick='battle.commit_target($slot)'" else ""
                    """<div id=mkey_$slot $click><div class=btm3>Fixture $slot</div>
                        <div class=chbd><img alt=health style="width:${120 - n}px"></div></div>"""
                })
                reply.toString()
            }
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body(body.toResponseBody()).build()
            if (action) {
                SystemClock.sleep(120)
                replied.set(System.nanoTime())
            }
            response
        }.build()
        try {
            library.save(program)
            library.applyManually(program.id)
            withGameSession(http, memberId = member) { strings ->
                activate(strings.getString(R.string.block_auto_run))
                val deadline = SystemClock.elapsedRealtime() + 20000
                while (targets.size < count && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
                assertEquals(List(count) { it % 8 + 1 }, targets.toList())
                find(strings.getString(R.string.stats_victory))
                assertEquals(count - 1, gaps.size)
                android.util.Log.i("BattleTiming", "replyToRequestUs=${gaps.joinToString(",")}")
            }
        } finally {
            ctx.deleteSharedPreferences("test-programs-$member")
            ctx.deleteSharedPreferences("battle-stats-${AppPreferences(ctx).site.name}-$member-Persistent")
        }
    }

    /** Opens a completed battle through the app, checks its tabs, then reopens it from the game menu.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun nativeBattleReportAndHistory() {
        val member = "872690019"
        val ctx = instrument.targetContext
        val name = "battle-stats-${AppPreferences(ctx).site.name}-$member-Persistent"
        val settled = java.util.concurrent.atomic.AtomicBoolean(false)
        val initial = """<script>var battle_token='fixture'</script><div id=battle_main>
            <div id=pane_action><img id=ckey_attack onclick="battle.lock_action(this,0,'attack')"></div>
            <div id=pane_monster><div id=mkey_7 onclick="battle.commit_target(7)"><div class=btm3>Fixture foe</div>
            <div class=chbd><img alt=health style="width:120px"></div></div></div>
            <table id=textlog>${(1..96).joinToString("") { "<tr><td>Event $it</td></tr>" }}
            <tr><td>Initializing Item World (Round 1 / 1) ...</td></tr></table></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when {
                request.url.encodedPath == "/json" -> {
                    assertTrue(settled.compareAndSet(false, true))
                    """{"textlog":[{"t":"You use Health Potion."},{"c":"s","t":"<hr>"},
                      {"t":"You crit Fixture foe, causing 25760 points of Crushing damage."},
                      {"t":"Fixture foe has been defeated."},{"t":"Fixture foe dropped [32 Credits]"},
                      {"t":"You received five [Soul Fragment]"},{"t":"You gain 0.012 points of Light Armor proficiency."},
                      {"t":"You gain 12345 EXP!"}],"pane_completion":"<div id=btcp><div>You are victorious!</div><div>You gain 12345 exp</div></div>"}"""
                }
                !settled.get() -> initial
                else -> {
                    val rows = listOf("Strength", "Dexterity", "Agility", "Endurance", "Intelligence", "Wisdom")
                        .zip(listOf("str", "dex", "agi", "end", "int", "wis")).joinToString("") { (name, key) ->
                            "<tr><td>$name</td><td id=${key}_display>405</td><td>+12</td><td>+34</td><td id=${key}_left>100</td></tr>"
                        }
                    val deltas = listOf("str", "dex", "agi", "end", "int", "wis").joinToString("") { "<input name=${it}_delta value=0>" }
                    navigationMenu + """<div id=level_readout>PFUDOR Lv.495</div><div id=stamina_readout>94</div>
                        <div id=mainpane><table id=attr_table>$rows</table><div id=remaining_exp>61496539988</div>
                        <form id=attr_form method=post><input name=attr_apply value=1>$deltas</form></div>"""
                }
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val settings = AppPreferences(ctx)
        val previousSaveLog = settings.saveBattleLog
        try {
            settings.saveBattleLog = true
            withGameSession(http, Locale.SIMPLIFIED_CHINESE, member) { strings ->
                activate("Fixture foe")
                find(strings.getString(R.string.stats_victory))
                find("12,345")
                find("25,760")
                overviewFrame("battle-report")
                activate(strings.getString(R.string.stats_rewards))
                find(strings.getString(R.string.stats_consumable))
                find("-1")
                find("灵魂碎片")
                find("+0.012")
                overviewFrame("battle-loot")
                activate(strings.getString(R.string.stats_actions))
                find("2")
                activate(strings.getString(R.string.game_ui_battle_log))
                find(strings.getString(R.string.game_ui_close))
                find(strings.getString(R.string.battle_log_export_recent, 104))
                back()
                activate(strings.getString(R.string.app_back))
                settledBounds(strings.getString(R.string.stats_menu))
                activate(strings.getString(R.string.stats_menu))
                find(strings.getString(R.string.game_ui_wallet))
                overviewFrame("game-menu")
                activate(strings.getString(R.string.stats_title))
                find(strings.getString(R.string.stats_history))
                activate(strings.getString(R.string.stats_today))
                find(strings.getString(R.string.stats_victory))
                overviewFrame("battle-history")
                activate(strings.getString(R.string.stats_scope))
                activate("道具界")
                find(strings.getString(R.string.stats_victory))
                activate(strings.getString(R.string.stats_rewards))
                find("灵魂碎片")
                find("+0.012")
                activate(strings.getString(R.string.stats_rewards))
                activate(strings.getString(R.string.stats_victory))
                find("12,345")
                val rewards = strings.getString(R.string.stats_rewards)
                val before = settledBounds(rewards)
                activate(strings.getString(R.string.game_ui_battle_log))
                find(strings.getString(R.string.block_export))
                activate(strings.getString(R.string.app_back))
                assertEquals(before, settledBounds(rewards))
                activate(strings.getString(R.string.app_back))
                find(strings.getString(R.string.stats_history))
                assertEquals(1, ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.size)
                activate(strings.getString(R.string.stats_delete_filter, 1))
                find(strings.getString(R.string.stats_delete_prompt, 1))
                activate(strings.getString(R.string.app_cancel))
                assertEquals(1, ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.size)
                activate(strings.getString(R.string.stats_delete_filter, 1))
                activate(strings.getString(R.string.app_confirm))
                find(strings.getString(R.string.stats_empty))
                assertTrue(ctx.getSharedPreferences(name, Context.MODE_PRIVATE).all.isEmpty())
            }
        } finally {
            settings.saveBattleLog = previousSaveLog
            ctx.deleteSharedPreferences(name)
        }
    }

    /** Verifies cancellation and confirmation of the lab reset on a synthetic account.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun labGiftResetConfirmation() {
        val member = "872690020"
        val ctx = instrument.targetContext
        val name = "monster-gifts-${AppPreferences(ctx).site.name}-$member"
        val menu = navigationMenu.replace("ss=is'", "ss=ml'")
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = if (request.url.queryParameter("ss") == "ml") """
                <div id=messagebox_inner><p>Rex brought you a gift!</p><p>Received 3x Hide</p></div>
                <div id=monster_outer><div id=slot_pane><div onclick="document.location='?s=Bazaar&amp;ss=ml&amp;slot=1'">
                <div>1</div><div>Rex</div></div></div><div id=monster_actions></div></div>"""
            else "<div id=mainpane><table id=attr_table></table></div>"
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            response.networkResponse(response.build()).body((menu + body).toResponseBody()).build()
        }.build()
        try {
            withGameSession(http, Locale.SIMPLIFIED_CHINESE, member) { strings ->
                activate("集市")
                find(strings.getString(R.string.lab_received_gifts))
                activate(strings.getString(R.string.app_close))
                activate(strings.getString(R.string.lab_actions))
                activate(strings.getString(R.string.lab_gifts))
                find("×3")
                activate(strings.getString(R.string.stats_reset))
                activate(strings.getString(R.string.app_cancel))
                find("×3")
                activate(strings.getString(R.string.stats_reset))
                find(strings.getString(R.string.stats_reset_gifts))
                overviewFrame("gift-reset")
                activate(strings.getString(R.string.stats_reset))
                find(strings.getString(R.string.lab_no_gifts))
            }
        } finally {
            ctx.deleteSharedPreferences(name)
        }
    }

    /** 验证按需报价、取消后重新报价、购买后库存刷新以及修理确认和耐久刷新。
     * 无入参。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun battleCheckRequiresConfirmation() {
        val loadInventory = CountDownLatch(1)
        val buying = CountDownLatch(1)
        val completePurchase = CountDownLatch(1)
        val offers = java.util.concurrent.atomic.AtomicInteger()
        val purchases = java.util.concurrent.atomic.AtomicInteger()
        val repairs = java.util.concurrent.atomic.AtomicInteger()
        val name = "Legendary Tempestuous Willow Staff of Destruction"
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val content = when {
                request.url.encodedPath.endsWith("equip-42.js") -> {
                    val condition = if (repairs.get() == 0) 15 else 105
                    """const dynjs_equip={"42":{"n":"$name","d":"<div class='eq'><div class='eqr'>Condition: $condition% Energy: 97%</div></div>"}};"""
                }
                request.url.queryParameter("ss") == "eq" -> """<div id=eqch_outer><div id=eqsb>
                    <div class=eqb><div>Main Hand</div><div data-eid=42>$name</div></div>
                    <div class=eqb><div>Off Hand</div><div class=eqempty>Empty</div></div></div></div>
                    <script src="/dynjs/user/equip-42.js"></script>"""
                request.url.queryParameter("ss") == "is" -> {
                    if (request.method == "POST") {
                        val body = okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                        assertEquals("storetoken=quote2&select_mode=shop_pane&select_item=11191&select_count=10", body)
                        buying.countDown()
                        check(completePurchase.await(15, TimeUnit.SECONDS))
                        assertEquals(1, purchases.incrementAndGet())
                    } else offers.incrementAndGet()
                    val price = if (offers.get() == 1) 20 else 25
                    """<div id=itshop_outer><div id=networth>Credits: 500</div>
                        <form id=shopform method=post><input type=hidden name=storetoken value=quote${offers.get()}></form>
                        <div id=item_pane><div onclick="itemshop.set_item('item_pane',11191,282,1)">Health Draught</div></div>
                        <div id=shop_pane><div onclick="itemshop.set_item('shop_pane',11191,99999,$price)">Health Draught</div></div></div>"""
                }
                request.url.queryParameter("ss") == "it" -> {
                    check(loadInventory.await(15, TimeUnit.SECONDS))
                    requests += "inventory"
                    """<div id=item_outer><div id=inv_item><table><tr><td><div id=item_11191>Health Draught</div></td><td>${282 + purchases.get() * 10}</td></tr>
                        <tr><td><div id=item_11295>Mana Potion</div></td><td>555</td></tr></table></div></div>"""
                }
                request.url.queryParameter("ss") == "am" -> {
                    assertEquals("repair", request.url.queryParameter("screen"))
                    assertEquals("equipped", request.url.queryParameter("filter"))
                    if (request.method == "POST") assertEquals(1, repairs.incrementAndGet())
                    val input = if (repairs.get() == 0) "<input type=checkbox name='eqids[]' value=42>" else ""
                    """<div id=armory_outer><form method=post id=equipform><input type=hidden name=postoken value=fixture>
                        <div id=equiplist>$input</div><input type=submit id=equipsubmit value=Repair></form></div>
                        <script>const eqitems={"42":{"m":{"60051":9}}};const itemdata={"60051":{"n":"Scrap Cloth","c":12}};</script>"""
                }
                request.url.queryParameter("ss") == "ar" -> {
                    assertEquals("GET", request.method)
                    """<form id=initform><input name=postoken value=fixture></form><table id=arena_list>
                        <tr><td>First Blood</td><td>Hard</td><td>Lv. 50</td><td>10</td><td>X1.0</td>
                        <td>300 C</td><td>1,000 C</td><td><img onclick="init_battle(205,1)"></td></tr></table>"""
                }
                else -> "<div id=mainpane><table id=attr_table></table></div>"
            }
            val body = if (request.url.encodedPath.endsWith(".js")) content else navigationMenu + content
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        withGameSession(http, Locale.SIMPLIFIED_CHINESE, "8734577") { strings ->
            tap("战斗")
            val start = strings.getString(R.string.game_ui_start)
            find(start)
            assertTrue(requests.isEmpty())
            activate(start)
            find(strings.getString(R.string.game_ui_entry_cost, "300 C"))
            find(start, requireEnabled = true)
            loadInventory.countDown()
            find("282")
            find("555")
            find("15%")
            find("97%")
            find("9 / 12")
            find(start, requireEnabled = true)
            overviewFrame("battle-start")
            assertEquals(0, offers.get())
            val buy = strings.getString(R.string.game_ui_shop_buy)
            activate("282")
            find("$buy · 20 C")
            activate(strings.getString(R.string.game_ui_close))
            find("555")
            assertEquals(0, purchases.get())
            activate("282")
            find("$buy · 25 C")
            find(strings.getString(R.string.shop_balance, "500"))
            find(strings.getString(R.string.shop_maximum, "20"))
            activate("10")
            find("$buy · 250 C")
            overviewFrame("battle-buy")
            activate("$buy · 250 C")
            assertTrue(buying.await(5, TimeUnit.SECONDS))
            try {
                find(start) { node -> generateSequence(node) { it.parent }.any { it.isClickable && !it.isEnabled } }
            } finally {
                completePurchase.countDown()
            }
            find("292")
            assertEquals(1, purchases.get())
            assertEquals(2, offers.get())
            activate(strings.getString(R.string.check_all))
            activate(strings.getString(R.string.app_cancel))
            find("9 / 12")
            assertEquals(0, repairs.get())
            activate("15%")
            activate(strings.getString(R.string.check_one))
            activate(strings.getString(R.string.app_confirm))
            find("105%")
            find(strings.getString(R.string.check_healthy))
            assertEquals(1, repairs.get())
            assertEquals(3, requests.size)
            find(strings.getString(R.string.game_ui_entry_cost, "300 C"))
            find(start, requireEnabled = true)
            activate(strings.getString(R.string.game_ui_cancel))
            find(strings.getString(R.string.game_ui_entry_cost_label) + " 300 C")
        }
    }

    private val navigationMenu = """<div id=navbar><div id=child_Character>
            <div onclick="document.location='?s=Character&amp;ss=ch'"></div>
            <div onclick="document.location='?s=Character&amp;ss=eq'"></div></div>
            <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
            <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""

    /** 检查可用奖杯和普通祭品的数量及奖励面板，保留两处图标的截图供核对。
     * 无参数。@return Unit，无返回值。Callers: AndroidJUnit4。
     */
    @Test fun shrineOfferingArtwork() {
        val shrine = """<div id=shrine_outer><div id=inv_item>
            <div onclick="snowflake.set_shrine_item(30016,9,32,'ManBearPig Tail')">ManBearPig Tail</div>
            <div onclick="snowflake.set_shrine_item(30032,2,1,'Noodly Appendage')">Noodly Appendage</div>
            <div onclick="snowflake.set_shrine_item(20001,4,1,'Precursor Artifact')">Precursor Artifact</div>
            <div onclick="snowflake.set_shrine_item(40001,1,1,'Twilight Sparkle Figurine')">Twilight Sparkle Figurine</div></div>
            <form id=shopform method=post></form><input id=accept_reward value='Random Reward'>
            <div id=accept_equip><input value=Helmet onclick="snowflake.submit_shrine_reward('armor_cloth','13')">
            <input value=Body onclick="snowflake.submit_shrine_reward('armor_cloth','11')"></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            check(request.method == "GET")
            val body = when (request.url.queryParameter("ss")) {
                "ss" -> shrine
                "is" -> "<div id=itshop_outer></div>"
                "ch" -> "<div id=mainpane><table id=attr_table></table></div>"
                else -> error("Unexpected destination")
            }
            val menu = bazaarMenu.replace("ss=ml'", "ss=ss'")
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((menu + body).toResponseBody()).build()
        }.build()
        withGameSession(http) { strings ->
            activate(HvRoute.Bazaar.section)
            activate(HvRoute.Shrine.label)
            find("9 / 32")
            find("Twilight Sparkle Figurine")
            overviewFrame("shrine-list")
            activate("Noodly Appendage")
            find("Helmet")
            find(strings.getString(R.string.shrine_times))
            overviewFrame("shrine-reward")
            back()
            activate("Precursor Artifact")
            find("Random Reward")
            back()
        }
    }

    /** 验证返回商店时能查看缓存商品，新价格到达后才允许按新价格购买。
     * 参数：无。返回：Unit。Callers: AndroidJUnit4。
     */
    @Test fun shopPreviewWaitsForFreshPriceBeforePurchase() {
        val refreshing = CountDownLatch(1)
        val release = CountDownLatch(1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val section = request.url.queryParameter("ss")
            requests += "${request.method} $section"
            val body = if (section == "is") {
                val first = requests.count { it == "GET is" } == 1
                if (!first) {
                    refreshing.countDown()
                    check(release.await(20, TimeUnit.SECONDS))
                }
                val price = if (first) 17 else 23
                """<div id=itshop_outer><div id=networth>Credits: 100</div>
                    <form id=shopform method=post><input type=hidden name=storetoken value=fixture></form>
                    <div id=shop_pane><div onclick="itemshop.set_item('shop_pane',11100,20,$price)">Fixture Item</div></div></div>"""
            } else "<div id=mainpane><table id=attr_table></table></div>"
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((navigationMenu + body).toResponseBody()).build()
        }.build()
        try {
            withGameSession(http) { strings ->
                val buy = strings.getString(R.string.game_ui_shop_buy)
                activate("Bazaar")
                find("17 C")
                activate("Character")
                selectedTab("Character")
                activate("Bazaar")
                assertTrue(refreshing.await(5, TimeUnit.SECONDS))
                activate("Fixture Item")
                assertFalse(control("$buy · 17 C").isEnabled)
                release.countDown()
                find("$buy · 23 C", requireEnabled = true)
                assertEquals(2, requests.count { it == "GET is" })
                assertTrue(requests.all { it.startsWith("GET ") })
            }
        } finally {
            release.countDown()
        }
    }

    /** Verifies a read-only first equipment preview and concurrent reads on return, including a persona change.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun overviewWarmsEquipmentAndRefreshesInParallel() {
        val releaseEquipment = CountDownLatch(1)
        val releaseCharacter = CountDownLatch(1)
        val parallelEquipment = CountDownLatch(1)
        val oldPersonaRead = CountDownLatch(1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val key = request.url.queryParameter("ss")
            requests += "${request.method} $key"
            val read = requests.count { it == "GET $key" }
            val body = if (key == "eq") {
                if (read == 2) check(releaseEquipment.await(20, TimeUnit.SECONDS))
                if (read == 3) parallelEquipment.countDown()
                if (read == 4) oldPersonaRead.countDown()
                val name = if (read == 1) "Fixture cap" else "Fresh cap"
                val active = if (read in 3..4) 3 else 2
                val next = if (active == 3) 2 else 3
                """<div id=eqch_outer><div id=eqsb><div class=eqb><div>Helmet</div><div>$name</div></div></div>
                    <div id=eqsl><img src='set${active}_on.png'><img onclick='change_set($next)' src='set${next}_off.png'></div>
                    <form id=setform method=post><input name=equip_set value=0></form></div>"""
            } else {
                if (read == 2) check(releaseCharacter.await(20, TimeUnit.SECONDS))
                if (read == 3) check(oldPersonaRead.await(20, TimeUnit.SECONDS))
                val persona = if (read == 3) 2 else 1
                """<div id=mainpane><div id=persona_select><form method=post id=persona_form><select name=persona_set>
                    <option value=$persona>Persona $persona</option></select></form></div><table id=attr_table></table></div>"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((navigationMenu + body).toResponseBody()).build()
        }.build()
        try {
            withGameSession(http) { strings ->
                val set = strings.getString(R.string.equipment_ui_set)
                val refresh = strings.getString(R.string.app_refresh_page)
                find(set, requireEnabled = true)
                activate("Equipment")
                find("Fixture cap")
                activate(strings.getString(R.string.stats_menu))
                assertFalse(control(refresh).isEnabled)
                back()
                releaseEquipment.countDown()
                find("Fresh cap")
                activate(strings.getString(R.string.stats_menu))
                find(refresh, requireEnabled = true)
                back()
                find("Fresh cap")
                back()
                assertTrue("Equipment must start during character refresh", parallelEquipment.await(5, TimeUnit.SECONDS))
                assertFalse(control(set).isEnabled)
                releaseCharacter.countDown()
                find(set, requireEnabled = true)
                find(strings.getString(R.string.rule_set_number, 3))
                assertEquals(5, requests.size)
                assertEquals(2, requests.count { it == "GET ch" })
                assertEquals(3, requests.count { it == "GET eq" })
                activate(strings.getString(R.string.stats_menu))
                activate(refresh)
                find("Persona 2")
                find(set, requireEnabled = true)
                find(strings.getString(R.string.rule_set_number, 2))
                assertEquals(5, requests.count { it == "GET eq" })
                assertTrue(requests.all { it.startsWith("GET ") })
            }
        } finally {
            releaseEquipment.countDown()
            releaseCharacter.countDown()
            oldPersonaRead.countDown()
        }
    }

    /** Provides three game sections and a long equipment list with a record of all requests.
     * @param run (Resources) -> Unit exercising the primary navigation in English.
     * @return Unit. Callers: settingsTabNavigation, iconsOnlyRail and checkBarBounds.
     */
    private fun withNavigationSession(run: (Resources) -> Unit) {
        val slots = (1..32).joinToString("") { "<div class=eqb><div>Slot $it</div><div>Item $it</div></div>" }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val subsection = request.url.queryParameter("ss")
            requests += "${request.method} $subsection"
            val body = when (subsection) {
                "eq" -> "<div id=eqch_outer><div id=eqsb>$slots</div></div>"
                "is" -> "<div id=itshop_outer></div>"
                "ar" -> "<form id=initform><input name=postoken value=fixture></form><table id=arena_list></table>"
                else -> "<div id=mainpane><table id=attr_table></table></div>"
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((navigationMenu + body).toResponseBody()).build()
        }.build()
        withGameSession(http) { run(it) }
    }

    /** Locates a selected tab even when its title is repeated in the page header.
     * @param label String identifying the current tab.
     * @return AccessibilityNodeInfo representing the selected control.
     * Callers: trainingContinuesOffPage, shopPreviewWaitsForFreshPriceBeforePurchase, characterPreferencesInFullMenu, gamePreferencesSaveInSelectedWorld, localizedPreferencesAndAbout, characterPreferencesProtectDraft, checkLocalizedRelease, settingsTabNavigation, settingsTabProtectsDraft, checkBarBounds, iconsOnlyRail and themeChoices.
     */
    private fun selectedTab(label: String): AccessibilityNodeInfo {
        val text = find(label) { node -> generateSequence(node) { it.parent }.any { it.isSelected } }
        return generateSequence(text) { it.parent }.first { it.isSelected }
    }

    /** Checks that the inline action retries a failed probe without triggering game navigation.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun siteLatencyRetry() {
        val probes = CopyOnWriteArrayList<okhttp3.Request>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val probe = request.method == "HEAD"
            if (probe) probes.add(request)
            val status = if (probe && probes.size == 1) 503 else 200
            val body = if (probe) "" else navigationMenu + "<div id=mainpane><table id=attr_table></table></div>"
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(body.toResponseBody()).build()
        }.build()
        withGameSession(http) { strings ->
            activate(strings.getString(R.string.app_settings))
            find(strings.getString(R.string.app_account))
            instrument.uiAutomation.waitForIdle(450, 5000)
            val test = strings.getString(R.string.site_test)
            revealSetting(test)
            assertTrue(probes.isEmpty())
            activate(test)
            activate(strings.getString(R.string.site_failed))
            val deadline = SystemClock.elapsedRealtime() + 7000
            var result: AccessibilityNodeInfo? = null
            while (result == null && SystemClock.elapsedRealtime() < deadline) {
                if (Build.VERSION.SDK_INT >= 34) instrument.uiAutomation.clearCache()
                result = visibleNode(instrument.uiAutomation.rootInActiveWindow) { node ->
                    node.text?.toString()?.matches(Regex("[0-9]+ ms")) == true
                }
                if (result == null) SystemClock.sleep(50)
            }
            org.junit.Assert.assertNotNull("Expected inline latency after ${probes.size} probes", result)
            assertEquals(2, probes.size)
            for (request in probes) {
                assertEquals("https://hentaiverse.org/", request.url.toString())
                org.junit.Assert.assertNull(request.header("Cookie"))
            }
            find(strings.getString(R.string.app_site))
        }
    }

    /** Checks switching backup destinations and returning to the same settings list without game requests.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun backupSettingsNavigation() = withNavigationSession { strings ->
        activate(strings.getString(R.string.app_settings))
        find(strings.getString(R.string.app_account))
        instrument.uiAutomation.waitForIdle(450, 5000)
        val title = strings.getString(R.string.backup_title)
        revealSetting(title)
        val reads = requests.toList()
        activate(title)
        find(strings.getString(R.string.backup_export))
        find(strings.getString(R.string.backup_import))
        val both = strings.getString(R.string.backup_both)
        find("Obelisk-Main-12345-All.json")
        activate("Isekai")
        find("Obelisk-Main-12345-Isekai.json")
        activate("WebDAV")
        find("Obelisk-Main-12345-Isekai.json")
        activate("Persistent")
        find("Obelisk-Main-12345-Persistent.json")
        activate(both)
        find("Obelisk-Main-12345-All.json")
        find(strings.getString(R.string.backup_server))
        find(strings.getString(R.string.backup_password))
        activate(strings.getString(R.string.backup_local))
        find(strings.getString(R.string.backup_export))
        back()
        find(strings.getString(R.string.app_account))
        assertEquals(reads, requests.toList())
    }

    /** Verifies same-section return, reselect, direct section switches and nested settings navigation.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun settingsTabNavigation() = withNavigationSession { strings ->
        val settings = strings.getString(R.string.app_settings)
        val programs = strings.getString(R.string.block_title)
        activate(HvRoute.Equipment.label)
        find("Item 1")
        val reads = requests.toList()
        activate(settings)
        find(strings.getString(R.string.app_account))
        val tab = selectedTab(settings)
        for (label in listOf("Character", "Bazaar", "Battle")) {
            assertFalse(label, control(label).isSelected)
        }
        val tree = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
        assertTrue(visibleNode(tree) { it.contentDescription?.toString() == strings.getString(R.string.app_back) } == null)
        assertTrue("Only the navigation tab should say Settings", visibleNode(tree) { node ->
            node.text?.toString() == settings && generateSequence(node) { it.parent }.none { it.isSelected }
        } == null)
        settledBounds("Forum Fixture")
        overviewFrame("settings")
        val point = Rect().also(tab::getBoundsInScreen)
        ParcelFileDescriptor.AutoCloseInputStream(instrument.uiAutomation.executeShellCommand(
            "input tap ${point.centerX()} ${point.centerY()}")).use { it.readBytes() }
        selectedTab(settings)
        activate("Character")
        find("Item 1")
        selectedTab(HvRoute.Equipment.label)
        assertEquals(reads, requests.toList())
        activate(settings)
        selectedTab(settings)
        revealSetting(programs)
        activate(programs)
        find(strings.getString(R.string.block_new))
        instrument.uiAutomation.waitForIdle(450, 5000)
        assertTrue(visibleNode(instrument.uiAutomation.rootInActiveWindow) { it.text?.toString() == "Bazaar" } == null)
        back()
        selectedTab(settings)
        find(programs)
        activate("Bazaar")
        find(HvRoute.Bazaar.label)
        selectedTab("Bazaar")
        activate(settings)
        selectedTab(settings)
        assertTrue(control("Battle").performAction(AccessibilityNodeInfo.ACTION_CLICK))
        find(HvRoute.Battle.label)
        selectedTab("Battle")
        activate(settings)
        selectedTab(settings)
        back()
        selectedTab("Battle")
        assertEquals(listOf("GET is", "GET ar"), requests.drop(reads.size))
    }

    /** Waits for fling and arrival motion to finish before comparing scroll anchors.
     * @param label String identifying the visible list row.
     * @return Rect stable screen bounds. Callers: nativeBattleReportAndHistory, captureGuidePages, checkBazaarActions, checkBarBounds, settingsTabNavigation, settingsTabProtectsDraft, overviewMotionReversal and themeChoices.
     */
    private fun settledBounds(label: String): Rect {
        val deadline = SystemClock.elapsedRealtime() + 5000
        var stableSince = SystemClock.elapsedRealtime()
        var previous = Rect().also(find(label)::getBoundsInScreen)
        while (SystemClock.elapsedRealtime() < deadline) {
            SystemClock.sleep(80)
            val current = Rect().also(find(label)::getBoundsInScreen)
            if (previous != current) stableSince = SystemClock.elapsedRealtime()
            if (SystemClock.elapsedRealtime() - stableSince >= 320) return current
            previous = current
        }
        throw AssertionError("$label is still moving at $previous")
    }

    /** Applies the requested navigation layout only during the supplied activity scenario.
     * @param floating Boolean selecting an overlay. @param iconsOnly Boolean hiding destination text.
     * @param run () -> Unit executing the UI test.
     * @return Unit. Callers: checkBazaarActions, checkBarBounds, iconsOnlyRail, settingsTabProtectsDraft and fontOffsetClearsBottomControls.
     */
    private fun withBarStyle(floating: Boolean, iconsOnly: Boolean = false, run: () -> Unit) {
        val prefs = AppPreferences(instrument.targetContext)
        val original = prefs.appearance
        try {
            prefs.appearance = original.copy(floatingBar = floating, iconsOnly = iconsOnly)
            run()
        } finally {
            prefs.appearance = original
        }
    }

    /** 验证键盘和保存栏出现时，字体偏移输入框完整位于底栏上方。
     * 无参数。@return Unit，无返回值。Callers: AndroidJUnit4。
     */
    @Test fun fontOffsetClearsBottomControls() {
        assumeTrue(Build.VERSION.SDK_INT >= 30 && instrument.targetContext.resources.configuration.screenWidthDp < 600)
        for (floating in listOf(true, false)) withBarStyle(floating) {
            withGameSession(preferenceClient(), Locale.SIMPLIFIED_CHINESE) { strings ->
                activate(strings.getString(R.string.hv_preferences))
                val settings = strings.getString(R.string.app_settings)
                val font = strings.getString(R.string.hv_settings_font)
                revealSetting(font, settledBounds(settings).top)
                activate(font)
                val label = strings.getString(R.string.hv_settings_font_offset)
                revealSetting(label, settledBounds(settings).top)
                val editor = generateSequence(find(label)) { it.parent }.first { it.isEditable }
                val original = Rect().also(editor::getBoundsInScreen)
                tap(label)
                val deadline = SystemClock.elapsedRealtime() + 5000
                var shown = false
                while (!shown && SystemClock.elapsedRealtime() < deadline) {
                    onActivity { shown = it.window.decorView.rootWindowInsets.isVisible(android.view.WindowInsets.Type.ime()) }
                    if (!shown) SystemClock.sleep(50)
                }
                assertTrue("Soft keyboard must be visible", shown)
                for (edited in listOf(false, true)) {
                    if (edited) instrument.sendKeyDownUpSync(KeyEvent.KEYCODE_2)
                    val edge = settledBounds(if (edited) strings.getString(R.string.hv_settings_save) else settings)
                    settledBounds(label)
                    val field = generateSequence(find(label)) { it.parent }.first { it.isEditable }
                    val bounds = Rect().also(field::getBoundsInScreen)
                    overviewFrame("font-offset-$floating-$edited")
                    assertTrue(field.isFocused)
                    assertTrue("Field $bounds overlaps $edge (floating=$floating, edited=$edited)", bounds.bottom <= edge.top)
                    assertTrue("Field $bounds clipped from $original", bounds.height() >= original.height() - 1)
                }
                back()
            }
        }
    }

    /** Verifies that the docked bar reserves the same space on game and settings tabs.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun scrollBoundsFollowTheBottomBar() = checkBarBounds(floating = false)

    /** Verifies that floating navigation covers the scrolling viewport but never its last item.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun floatingNavigationOverlaysLists() = checkBarBounds(floating = true)

    /** Checks compact navigation in both layouts. No parameters. @return Unit. Callers: AndroidJUnit4. */
    @Test fun iconsOnlyNavigation() {
        checkBarBounds(floating = false, iconsOnly = true)
        checkBarBounds(floating = true, iconsOnly = true)
    }

    /** Verifies compact, evenly spaced side tabs and the selected destination after a physical tap.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun iconsOnlyRail() = withBarStyle(floating = true, iconsOnly = true) {
        val resources = instrument.targetContext.resources
        val config = resources.configuration
        assumeTrue(config.screenWidthDp >= 840 || config.screenWidthDp >= 600 && config.screenWidthDp > config.screenHeightDp)
        withNavigationSession { strings ->
            val settings = strings.getString(R.string.app_settings)
            val first = Rect().also(selectedTab("Character")::getBoundsInScreen)
            val last = Rect().also(control(settings)::getBoundsInScreen)
            assertEquals(first.left, last.left)
            assertEquals(56f, last.height() / resources.displayMetrics.density, 1f)
            assertEquals(3 * first.height(), last.top - first.top)
            tap(settings)
            assertEquals(last, Rect().also(selectedTab(settings)::getBoundsInScreen))
            instrument.uiAutomation.waitForIdle(1200, 5000)
            overviewFrame("icons-rail")
        }
    }

    /** Checks viewport edges, last rows and saved positions on two tabs.
     * @param floating Boolean selecting a floating or docked bar. @param iconsOnly Boolean hiding tab labels.
     * @return Unit. Callers: scrollBoundsFollowTheBottomBar, floatingNavigationOverlaysLists and iconsOnlyNavigation.
     */
    private fun checkBarBounds(floating: Boolean, iconsOnly: Boolean = false) = withBarStyle(floating, iconsOnly) {
        assumeTrue(instrument.targetContext.resources.configuration.screenWidthDp < 600)
        withNavigationSession { strings ->
            val settings = strings.getString(R.string.app_settings)
            activate(HvRoute.Equipment.label)
            val list = generateSequence(find("Item 1")) { it.parent }.first { it.isScrollable }
            val viewport = Rect().also(list::getBoundsInScreen)
            val bar = Rect().also(control(settings)::getBoundsInScreen)
            if (iconsOnly) {
                val label = find(settings)
                assertEquals(settings, label.contentDescription?.toString())
                assertTrue(label.text.isNullOrEmpty())
                overviewFrame(if (floating) "icons-floating" else "icons-docked")
                val density = instrument.targetContext.resources.displayMetrics.density
                assertEquals(56f, bar.height() / density, 1f)
            }
            if (floating) {
                assertTrue("List $viewport must extend below $bar", viewport.bottom > bar.bottom)
                overviewFrame("overlay-equipment")
            } else assertTrue("List $viewport overlaps bottom navigation $bar", viewport.bottom <= bar.top)
            val visible = if (floating) "Item 32" else "Item 15"
            revealSetting(visible, bar.top)
            val before = settledBounds(visible)
            assertTrue("Row $before overlaps $bar", before.bottom <= bar.top)
            assertTrue("Bottom navigation moved", bar == Rect().also(control(settings)::getBoundsInScreen))
            tap(settings)
            val settingsList = generateSequence(find(strings.getString(R.string.app_account))) { it.parent }.first { it.isScrollable }
            val bounds = Rect().also(settingsList::getBoundsInScreen)
            assertEquals(bar, Rect().also(selectedTab(settings)::getBoundsInScreen))
            assertEquals("Settings must stop at the same edge as equipment", viewport.bottom, bounds.bottom)
            if (floating) overviewFrame("overlay-settings")
            val about = strings.getString(R.string.about_title)
            revealSetting(about, bar.top)
            // The last row can be visible before the list reaches its scroll limit.
            val x = bounds.centerX()
            val swipe = "input swipe $x ${bar.top - 32} $x ${bounds.top + 32} 300"
            ParcelFileDescriptor.AutoCloseInputStream(instrument.uiAutomation.executeShellCommand(swipe)).use { it.readBytes() }
            val last = settledBounds(about)
            assertTrue("About $last overlaps navigation $bar", last.bottom <= bar.top)
            if (floating) overviewFrame("overlay-end")
            tap(about)
            find(strings.getString(R.string.update_auto))
            back()
            selectedTab(settings)
            val returning = Rect().also(find(about)::getBoundsInScreen)
            assertEquals("About moved vertically during return", last.top, returning.top)
            assertEquals("Returning from About shifted the settings list", last, settledBounds(about))
            tap("Character")
            selectedTab("Character")
            assertEquals(before, settledBounds(visible))
            if (floating) overviewFrame("overlay-return")
            tap(settings)
            selectedTab(settings)
            assertEquals(last, settledBounds(about))
        }
    }

    /** Checks draft cancellation and explicit discard when changing to the settings tab.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun settingsTabProtectsDraft() = withBarStyle(floating = true) {
        overviewSession { _, _ ->
            find("已绑定 4 / 5")
            activate("增加 力量")
            find("406")
            if (instrument.targetContext.resources.configuration.screenWidthDp < 600) {
                val apply = settledBounds("应用")
                assertTrue(apply.bottom <= Rect().also(control("设置")::getBoundsInScreen).top)
                overviewFrame("overlay-actions")
            }
            activate("设置")
            activate("继续编辑")
            find("406")
            activate("设置")
            activate("放弃")
            selectedTab("设置")
            back()
            find("405")
            assertTrue(requests.isEmpty())
        }
    }

    /**
     * Verifies the Chinese battle page shows the token count and entry details.
     * Parameters: none.
     * @return Unit. Verifies the labels exposed by the running application.
     * Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun chineseBattleEntryShowsTheCompleteTokenBalance() {
        val menu = """<div id=navbar><div id=child_Character>
            <div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
            <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
            <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=rb'"></div></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = if (request.url.queryParameter("ss") == "rb")
                """<div id=mainpane><div id=arena_tokens>YOU HAVE 5 TOKENS OF BLOOD.</div>
                    <table id=arena_list><tr><td>Konata</td><td>Hard</td><td>Lv. 50</td><td>1</td>
                    <td>X1.0</td><td>1 Token</td><td>1,000 C</td></tr></table></div>"""
            else "<div id=mainpane><table id=attr_table></table></div>"
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body((menu + body).toResponseBody()).build()
        }.build()
        withGameSession(http, Locale.SIMPLIFIED_CHINESE) {
            tap("战斗")
            find("你有 5 枚鲜血令牌。")
            find("入场等级 50")
            find("战斗场次 1")
            find("入场消耗 1 枚鲜血令牌")
        }
    }
    /**
     * Opens the skill tab from the Chinese character page and checks its label across both views.
     * Parameters: none. Returns: Unit.
     * Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun chineseAbilitiesTabKeepsItsNameWhenSelected() {
        val menu = """<div id="navbar"><div id="child_Character">
            <div onclick="document.location='?s=Character&amp;ss=ch'"></div>
            <div onclick="document.location='?s=Character&amp;ss=ab'"></div></div>
            <div id="child_Bazaar"><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div></div>
            <div id="child_Battle"><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val content = when (val subsection = request.url.queryParameter("ss")) {
                "ch" -> """<div id="mainpane"><table id="attr_table"></table></div>"""
                "ab" -> """<div id="ability_outer"></div>"""
                else -> error("Unexpected destination $subsection")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200)
                .message("OK").body((menu + content).toResponseBody()).build()
        }.build()
        withGameSession(http, Locale.SIMPLIFIED_CHINESE) { strings ->
            tap("技能")
            find(strings.getString(R.string.ability_sim_title))
            assertTrue(generateSequence(find("技能")) { it.parent }.any { it.isSelected })
            assertFalse(control(strings.getString(R.string.ability_ui_slots)).isEnabled)
            activate(strings.getString(R.string.ability_sim_title))
            find(strings.getString(R.string.ability_sim_pick))
            assertTrue(generateSequence(find("技能")) { it.parent }.any { it.isSelected })
            activate(strings.getString(R.string.ability_sim_table))
            find(strings.getString(R.string.ability_sim_empty))
            back()
            find(strings.getString(R.string.ability_ui_slots))
            assertTrue(generateSequence(find("技能")) { it.parent }.any { it.isSelected })
        }
    }

    /**
     * Exercises localized stamina details, both worlds and a partial balance failure.
     * @param locale Locale controlling toolbar, menu and wallet labels.
     * @return Unit. Checks the visible balances, layout and read-only requests.
     * Callers: PageNavigationTest.walletFollowsCurrentWorld and chineseWalletFollowsCurrentWorld.
     */
    private fun checkWallet(locale: Locale) {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val isekai = request.url.encodedPath == "/isekai/"
            val route = request.url.queryParameter("ss")
            val menu = """<div id="navbar"><div id="child_Character"><div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
                <div id="child_Bazaar"><div onclick="document.location='?s=Bazaar&amp;ss=mm'"></div>
                ${if (isekai) "" else """<div onclick="document.location='?s=Bazaar&amp;ss=lt'"></div>"""}</div>
                <div id="child_Battle"><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>
                <div id="stamina_readout">Stamina: ${if (isekai) "43" else "71"}
                    <img title="Stamina: Normal. You are not receiving any bonuses or penalties."></div>"""
            requests += "${request.method} ${request.url.encodedPath} $route"
            val code = if (route == "lt" && requests.count { it.endsWith(" lt") } == 1) 503 else 200
            val content = when (route) {
                "ch" -> """<div id="mainpane"><table id="attr_table"></table></div>"""
                "mm" -> """<div id="mmail_attachcredits"><div>Current Funds: ${if (isekai) 98 else 12345} Credits</div></div>
                    <div id="mmail_attachhath"><div>Current Funds: ${if (isekai) 0 else 17} Hath</div></div>"""
                "lt" -> """<div id="rightpane"><div>You currently have 6,700 GP.</div></div>"""
                else -> error("Unexpected page $route")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code)
                .message(if (code == 200) "OK" else "Service Unavailable").body((menu + content).toResponseBody()).build()
        }.build()
        withGameSession(http, locale) { strings ->
            val switch = strings.getString(R.string.game_ui_switch_world)
            val wallet = strings.getString(R.string.game_ui_wallet)
            val close = strings.getString(R.string.app_close)
            val menu = strings.getString(R.string.stats_menu)
            val controls = listOf(switch, strings.getString(R.string.game_ui_stamina_value, "71"), menu)
                .map { Rect().also(control(it)::getBoundsInScreen) }
            assertTrue("Toolbar controls should share one row: $controls",
                controls.zipWithNext().all { (a, b) -> a.right <= b.left && a.top < b.bottom && b.top < a.bottom })
            tap(strings.getString(R.string.game_ui_stamina_value, "71"))
            find(if (locale == Locale.ENGLISH) "Normal. You are not receiving any bonuses or penalties."
                else "正常，你既不会受到额外的奖励也不会受到惩罚（每场战斗消耗0.02体力,异世界加倍）")
            overviewFrame(if (locale == Locale.ENGLISH) "stamina-en" else "stamina-zh")
            activate(close)
            activate(menu)
            find(strings.getString(R.string.stats_title))
            find(strings.getString(R.string.equipment_link_open))
            find(strings.getString(R.string.app_refresh_page))
            activate(wallet)
            find("12,345")
            find("17")
            activate(strings.getString(R.string.app_retry))
            find("6,700")
            tap(close)
            assertTrue(control(switch).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            tap(if (locale == Locale.ENGLISH) "Isekai" else "异世界")
            find(strings.getString(R.string.game_ui_stamina_value, "43"))
            activate(menu)
            activate(wallet)
            find("98")
            val dialog = requireNotNull(instrument.uiAutomation.rootInActiveWindow)
            assertTrue(dialog.findAccessibilityNodeInfosByText("Hath").isEmpty())
            assertTrue(dialog.findAccessibilityNodeInfosByText("GP").isEmpty())
            tap(close)
            assertTrue(control(switch).performAction(AccessibilityNodeInfo.ACTION_CLICK))
            tap(if (locale == Locale.ENGLISH) "Persistent" else "永久区")
            find(strings.getString(R.string.game_ui_stamina_value, "71"))
            activate(menu)
            activate(wallet)
            find("12,345")
            find("17")
            find("6,700")
            assertTrue("Unexpected balance request: $requests", requests.none { it == "GET /isekai/ lt" || !it.startsWith("GET ") })
            tap(close)
        }
    }

    /** 从钱包检查记录翻页、交易确认、特权购买和实时凭据。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun galleryAccountPagesFromWallet() = checkGalleryPages(Locale.ENGLISH)

    /** 检查钱包内图库页的中文显示。无参数。@return Unit。Callers: AndroidJUnit4。 */
    @Test fun chineseGalleryAccountPagesFromWallet() = checkGalleryPages(Locale.SIMPLIFIED_CHINESE)

    /** 从钱包打开每个图库页，核对真实格式的服务端原文、译文和请求。
     * @param locale 界面语言。@return Unit。
     * Callers: galleryAccountPagesFromWallet、chineseGalleryAccountPagesFromWallet。
     */
    private fun checkGalleryPages(locale: Locale) {
        val chinese = locale.language == "zh"
        val perkName = if (chinese) "广告不见了" else "Ads-Be-Gone"
        val stats8h = "<strong>High</strong>: 207 Credits &nbsp; <strong>Low</strong>: 203 Credits &nbsp; " +
            "<strong>Avg</strong>: 205 Credits &nbsp; <strong>Vol</strong>: 123 Hath"
        val stats24h = "<strong>High</strong>: 210 Credits &nbsp; <strong>Low</strong>: 202 Credits &nbsp; " +
            "<strong>Avg</strong>: 206 Credits &nbsp; <strong>Vol</strong>: 191 Hath"
        val menu = """<div id=navbar><div id=child_Character><div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
            <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=mm'"></div></div>
            <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""
        val posts = CopyOnWriteArrayList<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val req = chain.request()
            val url = req.url
            if (url.host == "e-hentai.org") assertTrue(req.header("Cookie").orEmpty().contains("ipb_member_id=12345"))
            if (req.method == "POST") posts += okio.Buffer().also { req.body!!.writeTo(it) }.readUtf8()
            val html = when (url.encodedPath) {
                "/logs.php" -> if (url.queryParameter("t") == "karma")
                    """<div>Total Karma: <span>42</span></div><div class=logbox><table><tr><th>Date<th>Karma<th>From<th>Subject<th>Note</tr>
                        <tr><td>Today<td>42<td>Fire<td>Equipment Upgrade<td>Personal note</table></div>"""
                else {
                    val second = url.queryParameter("page") == "1"
                    """<div class=logbox><table><tr><th>Date<th>Amount<th>Info</tr>
                        <tr><td>Today<td>+10<td>${if (second) "Training: Ability Boost" else "Salvaged 2x equipment"}</table></div>""" +
                        if (second) "" else """<a href="?t=credits&amp;page=1">Next</a>"""
                }
                "/hathperks.php" -> {
                    val button = if (posts.any { "purchase_id=23" in it }) "<p>Obtained</p>"
                        else """<form method=post action=""><input type=hidden name=purchase_id value=23>
                            <button type=submit name=purchase value=Purchase>Purchase</button></form>"""
                    """<div class=stuffbox><div><p>Balance <span>240</span> Hath.</p></div><table><tr>
                        <td>Ads-Be-Gone<td>Makes ads be gone.<br>Free with a $20 donation.<td>100 Hath<br>$button</table></div>"""
                }
                "/exchange.php" -> {
                    val forms = listOf("buy" to "bid", "sell" to "ask").joinToString("") { (side, prefix) ->
                        """<div><h2>$side</h2><div><form id="${side}form" action="" method=post>
                            <input type=hidden name=actionkey value=current-key>
                            <input name="${prefix}_count" value=2 maxlength=8><input name="${prefix}_price" value=201 maxlength=8>
                            </form></div><div>Available: 1,200 Credits</div></div>"""
                    }
                    """<div class=stuffbox><div class=outer><div><h2>8h</h2><div>$stats8h</div></div>
                        <div><h2>24h</h2><div>$stats24h</div></div></div>$forms
                        <h3>Bids</h3><table><tr><td>20<td>@<td>201 Credits</table>
                        <h3>Asks</h3><table><tr><td>30<td>@<td>220 Credits</table>
                        <table id=historytable><tr><td>Trade time<td>Seller<td>Buyer<td>5<td>202 Credits</table></div>"""
                }
                else -> if (url.queryParameter("ss") == "mm") menu +
                    "<div id=mmail_attachcredits>Current Funds: 500 Credits</div><div id=mmail_attachhath>Current Funds: 240 Hath</div>"
                    else menu + "<div id=mainpane><table id=attr_table></table></div>"
            }
            Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(html.toResponseBody()).build()
        }.build()
        withGameSession(http, locale) { strings ->
            activate(strings.getString(R.string.stats_menu))
            activate(strings.getString(R.string.game_ui_wallet))
            activate(strings.getString(R.string.gallery_credit_log))
            val latest = if (chinese) "分解了 2 件装备" else "Salvaged 2x equipment"
            find(latest)
            activate(strings.getString(R.string.gallery_next))
            find(if (chinese) "训练：能力提升" else "Training: Ability Boost")
            activate(strings.getString(R.string.gallery_previous))
            find(latest)
            back()
            activate(strings.getString(R.string.gallery_karma_log))
            find(strings.getString(R.string.gallery_karma_total))
            find("42")
            find("Equipment Upgrade")
            find(strings.getString(R.string.gallery_author, "Fire"))
            find("Personal note")
            back()
            activate(strings.getString(R.string.gallery_gp_exchange))
            activate(strings.getString(R.string.gallery_buy))
            find(strings.getString(R.string.gallery_quantity, "kGP"))
            find(if (chinese) "可用：1,200 Credits" else "Available: 1,200 Credits")
            activate(strings.getString(R.string.gallery_review))
            assertTrue(posts.isEmpty())
            activate(strings.getString(R.string.app_confirm))
            activate(strings.getString(R.string.gallery_trades))
            find("Trade time")
            assertTrue(posts.single() == "actionkey=current-key&bid_count=2&bid_price=201")
            back()
            activate(strings.getString(R.string.gallery_hath_exchange))
            activate(strings.getString(R.string.gallery_sell))
            activate(strings.getString(R.string.gallery_cancel_ask))
            activate(strings.getString(R.string.app_confirm))
            find(if (chinese) "最高价" else "High")
            find("207 Credits")
            find("210 Credits")
            find("123 Hath")
            find("191 Hath")
            back()
            activate(strings.getString(R.string.gallery_perks))
            activate(strings.getString(R.string.gallery_available))
            find(strings.getString(R.string.gallery_hath_balance))
            find("240")
            find(if (chinese) "让广告消失。 捐赠 $20 免费解锁" else "Makes ads be gone. Free with a $20 donation.")
            activate(strings.getString(R.string.gallery_purchase_price,
                strings.getString(R.string.gallery_hath, "100")))
            find(strings.getString(R.string.gallery_purchase_confirm, perkName, "100 Hath"))
            find(strings.getString(R.string.gallery_remaining_hath, "140"))
            activate(strings.getString(R.string.app_confirm))
            activate(strings.getString(R.string.gallery_owned))
            find(perkName)
            assertTrue(posts == listOf("actionkey=current-key&bid_count=2&bid_price=201",
                "actionkey=current-key&ask_count=0&ask_price=0", "purchase_id=23&purchase=Purchase"))
        }
    }

    @Test fun reopenEquipmentSlots() = reopen(HvRoute.Equipment, "equip_slot", "Back to equipment") { id, detail ->
        val url = "?s=Character&amp;ss=eq"
        if (id == null) {
            val slots = listOf("Main Hand", "Body").mapIndexed { index, name ->
                val n = index + 1
                """<div class="eqb" onclick="document.location='$url&amp;equip_slot=$n'"><div>$name</div><div>Entry $n</div></div>"""
            }.joinToString("")
            """<div id="eqch_outer"><div id="eqsb">$slots</div></div>"""
        } else """<form id="equipform" method="post"><div id="equipselect_outer"><div id="equipselect_left">
            <div class="eqb" onclick="document.location='$url'"><div>Slot $id</div><div>Current item</div></div>
            <div id="equiplist"><table><tr><td><label><input name="eqids[]" type="checkbox" value="100">$detail</label></td></tr></table></div>
            <button name="action" value="equip">Equip</button><button name="action" value="unequip">Unequip</button></div></div></form>"""
    }

    @Test fun lotteryKeepsGoldAndOptOutActionsInTheirOwnDialogs() {
        val base = "?s=Bazaar&amp;ss=lt"
        val menu = """<div id=navbar><div id=child_Character><div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
            <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div><div onclick="document.location='$base'"></div></div>
            <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.method
            val body = when (request.url.queryParameter("ss")) {
                "lt" -> """<div id=mainpane><form id=lotteryform method=post><input type=hidden name=ticket_count value=0>
                    <input type=hidden name=golden_tickets value=0><input type=hidden name=prize_optout value=0></form>
                    <div id=leftpane><div>Grand Prize for November 20th:</div><div id=lottery_eqname>Fixture Prize</div>
                    <img onclick='submit_dnw()'><div>2nd Prize: 2 Golden Lottery Tickets</div></div>
                    <div id=rightpane><div>You currently have 5,000 GP.</div><div>Each ticket costs 1,000 GP.</div>
                    <div>You hold 1 of 60,000 sold tickets.</div><img onclick='submit_buy()'>
                    <img onclick='submit_glt()'><div>Stock: 2</div><p>Today's drawing is in 4 hours.</p></div></div>"""
                "is" -> "<div id=itshop_outer></div>"
                else -> "<div id=mainpane><table id=attr_table></table></div>"
            }
            val metadata = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            metadata.networkResponse(metadata.build()).body((menu + body).toResponseBody()).build()
        }.build()
        withGameSession(http) { strings ->
            activate(HvRoute.Bazaar.section)
            activate(HvRoute.WeaponLottery.label)
            activate(strings.getString(R.string.lottery_buy_price, "1,000"))
            find(strings.getString(R.string.lottery_golden_stock, "2"))
            activate("Use Golden Lottery Ticket")
            find("Use 1 Golden Lottery Ticket?")
            activate("Cancel")
            activate("Fixture Prize")
            activate("Opt out of grand prize")
            find("Give up the equipment prize for this drawing? You can’t undo this.")
            activate("Cancel")
            find("Fixture Prize")
            assertFalse("Opening or cancelling lottery controls must not submit", "POST" in requests)
        }
    }

    /** 无界面时验证账号变更、并发检查和提交中断后的持久化状态，所有请求仅经过测试拦截器。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun trainingBackgroundGuards() = runBlocking {
        val ctx = instrument.targetContext
        val account = "9876543213"
        val other = "9876543214"
        val original = TrainingPlanner(ctx, account).plan
        val previous = TrainingPlanner(ctx, other).plan
        val goal = TrainingPlan(TrainingGoal("Ability Boost", 302), 2_000_000)
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.method
            if (request.method == "POST") {
                assertEquals(TrainingStop.Unconfirmed, TrainingPlanner(ctx, account).plan.stop)
                throw java.io.IOException("fixture: receipt lost")
            }
            reading.countDown()
            check(release.await(8, TimeUnit.SECONDS))
            val html = """<div id=networth>Credits: 5,000,000</div>
                <form method=post id=trainform><input type=hidden name=start_train value=0>
                <input type=hidden name=cancel_train value=0></form>
                <table id=train_table><tr><td>Ability Boost</td><td>+1 Ability Point</td><td>169,132</td>
                <td>2 H</td><td>300</td><td>/</td><td>493</td><td><img onclick='training.start_training(80)'></td></tr></table>"""
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(html.toResponseBody()).build()
        }.build()
        val client = HentaiVerseClient(okhttp3.CookieJar.NO_COOKIES, HvSite.Main, http)
        try {
            val first = async(Dispatchers.Main) {
                val trainer = TrainingBackground.store(ctx, account)
                trainer.save(goal)
                trainer.checkLevel(client, HvSite.Main) { TrainingBackground.current === trainer }
            }
            assertTrue(reading.await(5, TimeUnit.SECONDS))
            withContext(Dispatchers.Main) {
                val trainer = TrainingBackground.store(ctx, account)
                assertEquals(null, trainer.checkLevel(client, HvSite.Main) { true })
                TrainingBackground.store(ctx, other)
            }
            release.countDown()
            assertEquals(null, first.await())
            assertEquals(listOf("GET"), requests.toList())
            assertEquals(TrainingPlan(), TrainingPlanner(ctx, account).plan)
            withContext(Dispatchers.Main) {
                val trainer = TrainingBackground.store(ctx, account)
                trainer.save(goal)
                try {
                    trainer.checkLevel(client, HvSite.Main) { true }
                    error("Expected receipt failure")
                } catch (failure: java.io.IOException) {
                    assertEquals("fixture: receipt lost", failure.message)
                }
                val restored = TrainingPlanner(ctx, account)
                assertEquals(TrainingStop.Unconfirmed, restored.plan.stop)
                assertEquals(null, restored.checkLevel(client, HvSite.Main) { true })
                assertEquals(listOf("GET", "GET", "POST"), requests.toList())
            }
        } finally {
            release.countDown()
            instrument.runOnMainSync { TrainingBackground.logout(ctx) }
            TrainingPlanner(ctx, account).save(original)
            TrainingPlanner(ctx, other).save(previous)
        }
    }

    /** 恢复单项续练，在概况页等待当前训练结束；后台续练同一课程，返回前台不重复扣费。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun trainingContinuesOffPage() {
        val menu = navigationMenu.replace("ss=eq'", "ss=tr'")
        val account = "9876543212"
        val ctx = instrument.targetContext
        val trainer = TrainingPlanner(ctx, account)
        val previous = trainer.plan
        val started = CountDownLatch(1)
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when (request.url.queryParameter("ss")) {
                "ch" -> "<div id=mainpane><table id=attr_table></table></div>"
                "tr" -> {
                    val form = request.body?.let { okio.Buffer().also { buffer -> it.writeTo(buffer) }.readUtf8() }
                    requests += form ?: "GET"
                    val first = requests.size == 1
                    val progress = if (!first) "" else """<script>var total_time=10;var start_time=8;var end_time=10;</script>
                        <div id=train_progress><strong>Ability Boost</strong></div>"""
                    val level = when (requests.size) { 1 -> 300; 2 -> 301; else -> 302 }
                    started.countDown()
                    """<div id=networth>Credits: 5,000,000</div>$progress
                        <form method=post id=trainform><input type=hidden name=start_train value=0>
                        <input type=hidden name=cancel_train value=0></form>
                        <table id=train_table><tr><td>Ability Boost</td><td>+1 Ability Point</td><td>169,132</td>
                        <td>2 H</td><td>$level</td><td>/</td><td>493</td><td><img onclick='training.start_training(80)'></td></tr>
                        <tr><td>Assimilator</td><td>+10% Proficiency Experience</td><td>1,183,393</td><td>24 H</td>
                        <td>10</td><td>/</td><td>25</td><td><img onclick='training.start_training(51)'></td></tr></table>"""
                }
                else -> error("Unexpected training destination: $request")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((menu + body).toResponseBody()).build()
        }.build()
        try {
            trainer.save(TrainingPlan(TrainingGoal("Ability Boost", 302), 2_000_000))
            withGameSession(http, memberId = account) {
                assertTrue(started.await(7, TimeUnit.SECONDS))
                selectedTab(HvRoute.Character.label)
                moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                SystemClock.sleep(1000)
                assertEquals(listOf("GET"), requests.toList())
                val jobs = ctx.getSystemService(android.app.job.JobScheduler::class.java)
                assertTrue(jobs.getPendingJob(TrainingBackground.ID)?.isPersisted == true)
                SystemClock.sleep(4700)
                if (requests.size == 1) {
                    ParcelFileDescriptor.AutoCloseInputStream(instrument.uiAutomation.executeShellCommand(
                        "cmd jobscheduler run -f ${ctx.packageName} ${TrainingBackground.ID}")).use { it.readBytes() }
                }
                val deadline = SystemClock.elapsedRealtime() + 8000
                while (TrainingPlanner(ctx, account).plan.goal != null && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
                assertEquals(requests.toString(), TrainingPlan(), TrainingPlanner(ctx, account).plan)
                moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                selectedTab(HvRoute.Character.label)
                assertEquals(listOf("GET", "GET", "cancel_train=0&start_train=80"),
                    requests.map { it.split('&').sorted().joinToString("&") })
                assertTrue(jobs.getPendingJob(TrainingBackground.ID) == null)
            }
        } finally {
            instrument.runOnMainSync { TrainingBackground.logout(ctx) }
            trainer.save(previous)
        }
    }

    /** 用拦截器验证整行共用目标窗口、满级课程、余额提示、单项续练、已付费等级限制和停止续练，不连接游戏。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun chineseTrainingPlan() {
        fun target(value: String) {
            find("目标等级")
            val field = requireNotNull(visibleNode(instrument.uiAutomation.rootInActiveWindow) { it.isEditable })
            val input = android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
            }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
        }
        val menu = navigationMenu.replace("ss=eq'", "ss=tr'")
        val posts = CopyOnWriteArrayList<String>()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val body = when (request.url.queryParameter("ss")) {
                "ch" -> "<div id=mainpane><table id=attr_table></table></div>"
                "tr" -> {
                    if (request.method == "POST") posts += okio.Buffer().also { request.body!!.writeTo(it) }.readUtf8()
                    val progress = if (posts.isEmpty()) "" else """<script>var total_time=7200; var start_time=1; var end_time=5401;</script>
                        <div id=train_progress><strong>Ability Boost</strong><span id=train_progcnt>25</span></div>"""
                    """<div id=networth>Credits: 2,500,000</div>$progress
                        <form method=post id=trainform><input type=hidden name=start_train value=0>
                        <input type=hidden name=cancel_train value=0></form>
                        <table id=train_table><tr><td>Assimilator</td><td>+10% Proficiency Experience</td><td>1,183,393</td>
                        <td>24 H</td><td>10</td><td>/</td><td>25</td><td><img onclick='training.start_training(51)'></td></tr>
                        <tr><td>Ability Boost</td><td>+1 Ability Point</td><td>167,518</td><td>2 H</td><td>300</td>
                        <td>/</td><td>493</td><td><img onclick='training.start_training(80)'></td></tr>
                        <tr><td>Scavenger</td><td>+1% Base Loot Drop Chance</td><td>199,750</td><td>4 H</td><td>30</td>
                        <td>/</td><td>50</td><td><img onclick='training.start_training(70)'></td></tr>
                        <tr><td>Manifest Destiny</td><td>+1 Ability Point</td><td>3,000,000</td><td>24 H</td>
                        <td>2</td><td>/</td><td>5</td><td></td></tr>
                        <tr><td>Adept Learner</td><td>+1% EXP Bonus</td><td>-</td><td>-</td>
                        <td>300</td><td>/</td><td>300</td><td></td></tr></table>"""
                }
                else -> error("Unexpected training destination: $request")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((menu + body).toResponseBody()).build()
        }.build()
        val account = "9876543211"
        val ctx = instrument.targetContext
        val storage = TrainingPlanner(ctx, account)
        val previous = storage.plan
        try {
            storage.save(TrainingPlan())
            withGameSession(http, Locale.SIMPLIFIED_CHINESE, memberId = account) { strings ->
                activate("训练")
                find("能力提升")
                overviewFrame("courses")
                find("善学者")
                find("已达上限")
                val course = control("能力提升")
                assertEquals(course, control("167,518 C"))
                assertEquals(course, control("2小时"))
                for (label in listOf("167,518 C", "2小时")) {
                    tap(label)
                    target("300")
                    find("可选等级：301–493")
                    find("开始训练")
                    activate("取消")
                    find("167,518 C")
                    assertTrue(posts.isEmpty())
                }
                activate("天命昭彰")
                target("3")
                find(strings.getString(R.string.plan_shortfall, "500,000"))
                activate("取消")
                activate("能力提升")
                target("305")
                find("305")
                activate("取消")
                find("能力提升")
                assertEquals(TrainingPlan(), TrainingPlanner(ctx, account).plan)
                activate("能力提升")
                target("302")
                find("302")
                find("余额 2,500,000 C")
                overviewFrame("editor")
                assertTrue(posts.isEmpty())
                activate("开始训练")
                find("25%")
                find("能力提升 → 302")
                overviewFrame("running")
                val jobs = ctx.getSystemService(android.app.job.JobScheduler::class.java)
                assertTrue(jobs.getPendingJob(TrainingBackground.ID)?.isPersisted == true)
                val manager = ctx.getSystemService(android.app.NotificationManager::class.java)
                val limit = SystemClock.elapsedRealtime() + 5000
                while (manager.activeNotifications.none { it.id == TrainingBackground.ID } && SystemClock.elapsedRealtime() < limit) {
                    SystemClock.sleep(50)
                }
                val note = manager.activeNotifications.single { it.id == TrainingBackground.ID }.notification
                assertTrue(note.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.contains("301") == true)
                assertTrue(note.extras.getCharSequence(android.app.Notification.EXTRA_TITLE)?.contains("能力提升") == true)
                assertEquals(25, note.extras.getInt(android.app.Notification.EXTRA_PROGRESS))
                assertTrue(note.extras.getBoolean(android.app.Notification.EXTRA_SHOW_CHRONOMETER))
                assertTrue(note.extras.getBoolean(android.app.Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
                assertTrue(note.`when` - System.currentTimeMillis() in 5_370_000L..5_401_000L)
                val saved = TrainingPlanner(ctx, account).plan
                assertTrue(saved.running)
                assertEquals(TrainingGoal("Ability Boost", 302), saved.goal)
                assertEquals(301, saved.expected)
                activate("同化者")
                find("关闭")
                activate("关闭")
                assertEquals(saved, TrainingPlanner(ctx, account).plan)
                activate("能力提升 → 302")
                find("302")
                target("301")
                find("可选等级：302–493")
                target("306")
                find("306")
                activate("设置续练")
                find("能力提升 → 306")
                assertEquals(TrainingGoal("Ability Boost", 306), TrainingPlanner(ctx, account).plan.goal)
                activate("停止续练")
                find("25%")
                assertEquals(TrainingPlan(), TrainingPlanner(ctx, account).plan)
                assertTrue(jobs.getPendingJob(TrainingBackground.ID) == null)
                assertTrue(manager.activeNotifications.any { it.id == TrainingBackground.ID })
                assertTrue(posts.single().contains("start_train=80"))
                assertTrue(posts.single().contains("cancel_train=0"))
            }
        } finally {
            instrument.runOnMainSync { TrainingBackground.logout(ctx) }
            storage.save(previous)
        }
    }

    /** 检查读信图标、收件人历史、分类筛选、小数单价和发信前复核，全程拒绝提交。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun mailAttachmentArtwork() = checkMailEditor(Locale.ENGLISH)

    /** 在异世界验证中文写信和主世界收款复核，不提交任何表单。无参数。@return Unit。Callers: AndroidJUnit4。 */
    @Test fun chineseMailDelivery() = checkMailEditor(Locale.SIMPLIFIED_CHINESE)

    /** 通过模拟邮件检查读信、批量附件、单价和确认页。
     * @param locale Locale 界面语言。@return Unit。Callers: mailAttachmentArtwork、chineseMailDelivery。
     */
    private fun checkMailEditor(locale: Locale) {
        val chinese = locale == Locale.SIMPLIFIED_CHINESE
        val potion = if (chinese) "生命饮剂" else "Health Draught"
        val trophy = if (chinese) "人熊猪的尾巴(等级2)" else "ManBearPig Tail"
        val base = "?s=Bazaar&amp;ss=mm"
        val menu = bazaarMenu.replace("ss=ml'", "ss=mm'")
        val received = """<script>var dynjs_itemc = {"11191":{"q":"<p>Restores health.</p>"}};</script>
            <form id=mailform method=post><textarea>Item delivery</textarea></form>
            <div id=mmail_showbuttons><img onclick="document.location='$base&amp;reply=1&amp;filter=new'" src='reply.png'></div>"""
        val attached = """<div id=mmail_attachlist><div><div id=item_11191>12x Health Draught</div></div></div>"""
        val compose = """<script>var send_cost=10;var attach_count=1;var attach_cod=0;</script>
            <form id=mailform method=post><input type=hidden name=mmtoken value=test-mail-token>
            <input type=hidden name=action value=0><input name=message_to_name value=Recipient>
            <input name=message_subject value="Supplies"><textarea name=message_body></textarea>
            <img onclick='mooglemail.mmail_send()'></form>$attached
            <div id=mmail_attachitem><div id=item><table><tr><td>
            <div onclick='mooglemail.set_mooglemail_item(11191)'>Health Draught</div></td><td>25</td></tr>
            <tr><td><div onclick='mooglemail.set_mooglemail_item(30016)'>ManBearPig Tail</div></td><td>10</td></tr>
            </table></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            check(request.method == "GET")
            val body = when (request.url.queryParameter("ss")) {
                "mm" -> {
                    val view = if (request.url.queryParameter("filter") == "new") compose else received + attached
                    "<div id=mmail_outer>$view</div>"
                }
                "is" -> "<div id=itshop_outer></div>"
                "ch" -> "<div id=mainpane><table id=attr_table></table></div>"
                else -> error("Unexpected destination")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body((menu + body).toResponseBody()).build()
        }.build()
        val account = "9876543210"
        val history = MailRecipients(instrument.targetContext, account)
        val previous = history.names()
        try {
            history.save(emptyList())
            history.record("Supplier")
            history.record("supplier")
            assertEquals(listOf("supplier"), history.names())
            withGameSession(http, locale, memberId = account) { strings ->
                if (chinese) {
                    tap(strings.getString(R.string.game_ui_switch_world))
                    tap("异世界")
                    find("集市", requireEnabled = true)
                    instrument.uiAutomation.waitForIdle(400, 5000)
                }
                openMailbox(strings)
                find("Item delivery")
                find("12x $potion")
                overviewFrame("mail-received")
                activate("12x $potion")
                find("Restores health.")
                overviewFrame("mail-detail")
                activate(strings.getString(R.string.game_ui_close))
                activate(strings.getString(R.string.mail_reply))
                find(strings.getString(R.string.mail_add_attachment))
                find("12x $potion")
                overviewFrame("mail-attached")
                activate(strings.getString(R.string.mail_recent))
                activate("supplier")
                find("supplier")
                activate(strings.getString(R.string.mail_add_attachment))
                overviewFrame("mail-picker")
                find(potion)
                activate(strings.getString(R.string.stats_trophy))
                find(trophy)
                activate(strings.getString(R.string.stats_consumable))
                activate(potion)
                find(strings.getString(R.string.mail_attach_maximum, "25"))
                activate(strings.getString(R.string.mail_attach_all))
                val field = generateSequence(find(strings.getString(R.string.mail_unit))) { it.parent }.first { it.isEditable }
                val input = android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "2.5") }
                assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
                find(strings.getString(R.string.mail_subtotal, "63"))
                overviewFrame("mail-quantity")
                assertTrue(control(strings.getString(R.string.mail_attach_add)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                find(strings.getString(R.string.mail_finish, 1))
                activate(strings.getString(R.string.stats_trophy))
                activate(trophy)
                find(strings.getString(R.string.mail_attach_maximum, "10"))
                activate(strings.getString(R.string.mail_attach_all))
                val price = generateSequence(find(strings.getString(R.string.mail_unit))) { it.parent }.first { it.isEditable }
                assertTrue(price.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
                find(strings.getString(R.string.mail_subtotal, "25"))
                assertTrue(control(strings.getString(R.string.mail_attach_add)).performAction(AccessibilityNodeInfo.ACTION_CLICK))
                activate(strings.getString(R.string.mail_finish, 2))
                find(strings.getString(R.string.mail_send))
                find(strings.getString(R.string.mail_cod_amount, "88"))
                if (chinese) {
                    activate(strings.getString(R.string.mail_collect))
                }
                overviewFrame("mail-plan")
                activate(strings.getString(R.string.mail_send))
                find(strings.getString(R.string.mail_review))
                if (chinese) {
                    find(strings.getString(R.string.mail_two))
                    find(strings.getString(R.string.mail_collect) + " · 88 C")
                }
                overviewFrame("mail-review")
                activate(strings.getString(R.string.game_ui_cancel))
            }
        } finally {
            history.save(previous)
        }
    }

    @Test fun mailArchivesSearchAcrossPagesAndJumpByDisplayedNumber() {
        val base = "?s=Bazaar&amp;ss=mm"
        val menu = """<div id=navbar><div id=child_Character><div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
            <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div><div onclick="document.location='$base'"></div></div>
            <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val number = request.url.queryParameter("page")?.toInt() ?: 0
            val folder = request.url.queryParameter("filter") ?: "inbox"
            if (request.url.queryParameter("ss") == "mm") requests += "$folder/$number"
            val folders = listOf("inbox", "read", "sent").joinToString("") { "<a href='$base&amp;filter=$it'>$it</a>" }
            val path = "$base&amp;filter=$folder"
            val previous = if (number > 0) "<a href='$path&amp;page=${number - 1}'>Prev</a>" else ""
            val next = if (number < 2) "<a href='$path&amp;page=${number + 1}'>Next</a>" else ""
            val row = if (number in 0..2) """<tr onclick="document.location='$path&amp;mid=${12 + number}'">
                <td>Player $number</td><td>$folder letter $number</td><td>Today</td><td>Yesterday</td></tr>""" else ""
            val body = when (request.url.queryParameter("ss")) {
                "mm" -> """<div id=mmail_outer><div id=filterbar>$folders</div><table id=mmail_list>$row</table>
                    <div id=mmail_pager><div>$previous</div><div>$next</div></div></div>"""
                "is" -> "<div id=itshop_outer></div>"
                else -> "<div id=mainpane><table id=attr_table></table></div>"
            }
            val metadata = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            metadata.networkResponse(metadata.build()).body((menu + body).toResponseBody()).build()
        }.build()
        fun enter(label: String, value: String) {
            val field = generateSequence(find(label)) { it.parent }.first { it.isEditable }
            val input = android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, input))
        }
        fun bounds(label: String) = Rect().also(find(label)::getBoundsInScreen)
        withGameSession(http) {
            openMailbox(it)
            activate("Read")
            find("read letter 0")
            assertTrue(bounds("read letter 0").bottom <= bounds("Search").top)
            assertEquals(bounds("Search").centerY(), bounds("Page 1").centerY())
            activate("Next")
            find("read letter 1")
            activate("Previous")
            activate("Page 1")
            enter("Page number", "8")
            activate("Go")
            find(it.getString(R.string.mail_missing_page))
            enter("Page number", "3")
            activate("Go")
            find("read letter 2")
            activate("Search")
            enter("Subject or sender", "PLAYER 0")
            find("read letter 0")
            assertTrue(bounds("read letter 0").bottom <= bounds("Subject or sender").top)
            activate("Back")
            find("Page 3")
            activate("Sent")
            find("sent letter 0")
            activate("Search")
            enter("Subject or recipient", "LETTER 2")
            find("sent letter 2")
        }
    }

    /** 打开独立邮局并检查集市导航没有随之出现。
     * @param strings 当前语言资源。@return Unit。Callers: checkMailEditor、mailArchivesSearchAcrossPagesAndJumpByDisplayedNumber、reopen。
     */
    private fun openMailbox(strings: Resources) {
        find(strings.getString(R.string.app_settings), requireEnabled = true)
        instrument.uiAutomation.waitForIdle(350, 5000)
        activate(strings.getString(R.string.stats_menu))
        activate(strings.getString(R.string.notice_inbox))
        find(strings.getString(R.string.app_back))
        assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(
            strings.getString(R.string.app_settings)).isEmpty())
    }

    @Test fun reopenMailMessages() = reopen(HvRoute.MoogleMail, "mid", "Back") { id, detail ->
        val rows = (1..2).joinToString("") { n -> """<tr onclick="document.location='?s=Bazaar&amp;ss=mm&amp;mid=$n'">
            <td>Sender</td><td>Entry $n</td><td>Today</td><td>Never</td></tr>""" }
        val content = if (id == null) """<table id="mmail_list">$rows</table>"""
            else """<form id="mailform" method="post"><textarea>$detail</textarea></form>"""
        """<div id="mmail_outer">$content</div>"""
    }

    @Test fun reopenMarketItems() = reopen(HvRoute.Market, "itemid", "Items") { id, detail ->
        val rows = (1..2).joinToString("") { n -> """<tr onclick="document.location='?s=Bazaar&amp;ss=mk&amp;screen=browseitems&amp;itemid=$n'"><td>Entry $n</td></tr>""" }
        val content = if (id == null) """<div id="market_itemlist"><table>$rows</table></div>"""
            else """<div id="market_itemheader"><a>$detail</a></div>"""
        """<div id="market_outer">$content</div>"""
    }

    /** Checks independent equipment previews in the modify list and its operation page.
     * No parameters. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun reopenArmoryEquipment() = reopen(HvRoute.Armory, "eqids[]", "Back") { id, detail ->
        val rows = (1..2).joinToString("") { n -> """<tr><td><label><input name="eqids[]" type="checkbox" value="$n">Entry $n</label></td></tr>""" }
        val content = if (id == null) """<script>var multiselect = false; var dynjs_equip = {"1":{"t":"Entry 1","d":"$equipmentStats"}};</script>
            <form id="equipform" method="get"><input type="hidden" name="s" value="Bazaar"><input type="hidden" name="ss" value="am">
            <div id="equiplist"><table>$rows</table></div><input id="equipsubmit" type="submit" value="Modify"></form>"""
            else """<div id="equipmodify_outer"><form id="equipform" method="post"><div id="equipinfo"><div class="showequip"><div>$detail</div></div></div>
                <div id="eqstats">$equipmentStats</div></form></div>"""
        """<div id="armory_outer">$content</div>"""
    }

    /** Runs the armory against offline form data and never contacts a game server.
     * @param funded Boolean providing enough inventory to exercise the two safety checks.
     * @param run () -> Unit user interaction scenario after reaching the armory.
     * @return Unit. Callers: chineseArmoryEditors, armoryFusionShortages and armoryFusionSafetyChecks.
     */
    private fun armorySession(funded: Boolean = false, run: () -> Unit) {
        val menu = navigationMenu.replace("""<div onclick="document.location='?s=Bazaar&amp;ss=is'"></div>""",
            """<div onclick="document.location='?s=Bazaar&amp;ss=is'"></div><div onclick="document.location='?s=Bazaar&amp;ss=am'"></div>""")
        val pages = listOf("organize-armor_cloth", "upgrade-available", "charm-slot-empty", "stat-fusion-confirm").associateWith { name ->
            instrument.context.assets.open("$name.html").bufferedReader().use { it.readText() }
        }
        val fusion = pages.getValue("stat-fusion-confirm").replace("alt.hentaiverse.org", "hentaiverse.org")
            .replace("303429104", "309083529")
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.method
            val url = request.url
            val body = when (url.queryParameter("ss")) {
                "is" -> "<div id=itshop_outer></div>"
                "am" -> when {
                    url.queryParameter("screen") == "statfuse" -> if (!funded) fusion else fusion
                        .replace("credit_balance = 3835484", "credit_balance = 4780000")
                        .replace("\"Binding of Negation\",\"c\":5", "\"Binding of Negation\",\"c\":10")
                    url.queryParameter("charmslot") == "2" -> pages.getValue("charm-slot-empty")
                    url.queryParameter("eqids[]") != null -> pages.getValue("upgrade-available")
                    url.queryParameter("screen") == "modify" -> """<div id=armory_outer><script>var multiselect = false;</script>
                        <form id=equipform method=get><input type=hidden name=s value=Bazaar><input type=hidden name=ss value=am>
                        <input type=hidden name=screen value=modify><div id=equiplist><table><tr><td><label>
                        <input name="eqids[]" type=checkbox value=309083529>Test Helmet</label></td></tr></table></div>
                        <input id=equipsubmit type=submit value=Modify></form></div>"""
                    else -> pages.getValue("organize-armor_cloth")
                }
                else -> "<div id=mainpane><table id=attr_table></table></div>"
            }
            val metadata = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            metadata.networkResponse(metadata.build()).body((menu + body).toResponseBody()).build()
        }.build()
        withGameSession(http, Locale.SIMPLIFIED_CHINESE) {
            activate("集市")
            activate("军械库")
            find("管理")
            run()
            assertTrue(requests.all { it == "GET" })
        }
    }

    /** Follows the equipment link to fusion without selecting a donor.
     * Parameters: none. @return Unit. Callers: armoryFusionShortages and armoryFusionSafetyChecks.
     */
    private fun openFusion() {
        activate("管理")
        activate("改装")
        activate("Test Helmet")
        activate("基础属性")
        activate("属性融合")
        find("融合至")
    }

    /** Compares a donor against both missing resources, then checks that a protected selection can be cancelled.
     * Parameters: none. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun armoryFusionShortages() = armorySession {
        openFusion()
        overviewFrame("fusion-list")
        activate("基础属性 +26  ·  4,600,000 C  ·  已保护")
        find("选择受保护装备")
        activate("取消")
        revealSetting("基础属性 +17  ·  4,780,000 C")
        activate("基础属性 +17  ·  4,780,000 C")
        find("融合预览")
        revealSetting("还缺 944,516 C")
        find("还缺 粘合剂 抵抗率 × 5")
        assertFalse(control("融合装备").isEnabled)
        overviewFrame("fusion-shortages")
        revealSetting("需要 10 · 持有 5")
        find("反抵抗")
        overviewFrame("fusion-rolls")
        activate("关闭")
        find("融合至")
        activate("返回")
        find("重命名装备")
    }

    /** Keeps confirmation disabled until both acknowledgements are checked and retains the preview on cancel.
     * Parameters: none. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun armoryFusionSafetyChecks() = armorySession(funded = true) {
        openFusion()
        revealSetting("基础属性 +17  ·  4,780,000 C")
        activate("基础属性 +17  ·  4,780,000 C")
        find("融合预览")
        activate("融合装备")
        find("取消")
        revealSetting("确认销毁所选装备")
        assertFalse(control("确认").isEnabled)
        activate("确认销毁所选装备")
        revealSetting("确认此操作无法撤销")
        assertFalse(control("确认").isEnabled)
        activate("确认此操作无法撤销")
        find("确认", requireEnabled = true)
        overviewFrame("fusion-confirm")
        activate("取消")
        find("融合预览")
        activate("关闭")
        find("融合至")
    }

    /** Verifies localized armory operations, previews, cancellation and reopening without an extra request.
     * Parameters: none. @return Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun chineseArmoryEditors() = armorySession {
        overviewFrame("zh-list")
        activate("全选")
        find("存放位置")
        overviewFrame("zh-manage")
        activate("清除选择")
        activate("管理")
        find("改装")
        overviewFrame("zh-menu")
        activate("改装")
        activate("Test Helmet")
        find("重命名装备")
        overviewFrame("zh-upgrade")
        activate("重命名装备")
        val editor = generateSequence(find("装备名称")) { it.parent }.first { it.isEditable }
        assertTrue(editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, android.os.Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Silk Pouch")
        }))
        find("Silk Pouch")
        overviewFrame("zh-rename")
        assertTrue(control("重命名装备").performAction(AccessibilityNodeInfo.ACTION_CLICK))
        find("装备名称：Silk Pouch")
        activate("取消")
        find("Silk Pouch")
        activate("关闭")
        activate("基础属性")
        settledBounds("基础属性")
        overviewFrame("zh-rolls")
        activate("护符")
        find("护符栏 2")
        overviewFrame("zh-slots")
        activate("护符栏 2")
        find("可用 39 点")
        val opened = requests.toList()
        revealSetting("火焰抗性 (小型)")
        overviewFrame("zh-choices")
        activate("火焰抗性 (小型)")
        find("安装护符", requireEnabled = true)
        revealSetting("27 / 56")
        revealSetting("还缺 1 个秘银护符袋(T3)", backward = true)
        revealSetting("凯夫拉护符袋(T2)", backward = true)
        activate("凯夫拉护符袋(T2)")
        find("安装护符", requireEnabled = true)
        revealSetting("28 / 56")
        overviewFrame("zh-charm")
        activate("查看属性")
        find("返回")
        overviewFrame("zh-preview")
        activate("返回")
        activate("安装护符")
        find("安装护符 · 护符栏 2")
        find("小型火抗护符：1x")
        overviewFrame("zh-confirm")
        activate("取消")
        find("查看属性")
        revealSetting("28 / 56")
        activate("关闭")
        find("重命名装备")
        activate("基础属性")
        find("属性融合")
        activate("护符")
        activate("护符栏 2")
        find("可用 39 点")
        revealSetting("与护符栏 1 的护符冲突")
        assertEquals(opened, requests.toList())
    }

    /** Checks the action panels above edge-aligned navigation.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun dockedBazaarActions() = checkBazaarActions(floating = false)

    /** Checks the action panels above floating navigation.
     * No parameters. @return Unit. Callers: AndroidJUnit4.
     */
    @Test fun floatingBazaarActions() = checkBazaarActions(floating = true)

    private val bazaarMenu = run {
        val tabs = listOf(HvRoute.Bazaar, HvRoute.MonsterLab, HvRoute.Market, HvRoute.Armory).joinToString("") {
            """<div onclick="document.location='?s=Bazaar&amp;ss=${it.subsection}'"></div>"""
        }
        navigationMenu.replace("""<div onclick="document.location='?s=Bazaar&amp;ss=is'"></div>""", tabs)
    }
    private val marketForms = listOf("sell", "buy").joinToString("") { side ->
        """<div id="market_item$side"><form method=post><input name="${side}order_batchcount" type=number value=1>
            <input name="${side}order_batchprice" type=text value=100><input type=submit name="${side}order_update" value="Place"></form></div>"""
    }

    /** 用教程下载文件和模拟行情在独立账号中采集简体中文页面。
     * 参数：无。仅在 site/capture.py 提供本次采集的前缀时运行。
     * @return Unit。Callers: AndroidJUnit4，由 site/capture.py 指定此测试。
     */
    @Test fun captureGuidePages() {
        val prefix = InstrumentationRegistry.getArguments().getString("capture").orEmpty()
        assumeTrue(prefix.matches(Regex("docs[0-9a-f]{12}")))
        val ctx = instrument.targetContext
        val directory = requireNotNull(ctx.getExternalFilesDir(null))
        val member = "87${SystemClock.elapsedRealtime()}"
        val library = BattleProgramLibrary(ctx.getSharedPreferences("test-programs-$member", 0))[member, HvWorld.Persistent]
        val (basic, advanced, starter, arena) = listOf("basic", "advanced", "starter", "arena").map { file ->
            java.io.File(directory, "$prefix-$file.json").inputStream().use(BattleProgramFile::decode)
        }
        val orders = listOf("Sell" to listOf(120 to 9, 350 to 10, 500 to 11),
            "Buy" to listOf(200 to 8, 640 to 7, 900 to 6)).joinToString("") { (side, prices) ->
            val rows = prices.joinToString("") { (n, price) -> "<tr><td>$n</td><td>$price</td><td>${n * price}</td></tr>" }
            """<div class=market_itemorders><div>Listed $side Orders</div><table><tr><th>Count</th><th>Price</th><th>Total</th></tr>$rows</table></div>"""
        }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            check(request.method == "GET")
            val page = when (request.url.queryParameter("ss")) {
                "is" -> "<div id=itshop_outer></div>"
                "mk" -> """<div id=market_outer><div id=market_itemheader><a>Crystal of Vigor</a></div>$marketForms$orders</div>"""
                else -> "<div id=mainpane><table id=attr_table></table></div>"
            }
            val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            response.networkResponse(response.build()).body((bazaarMenu + page).toResponseBody()).build()
        }.build()
        try {
            listOf(basic, advanced, starter, arena).forEach(library::save)
            val slot = BattleSlot(1, 2)
            library.saveBindings(mapOf(BindingScope(slot, BattleScene.Arena) to arena.id,
                BindingScope(slot, BattleScene.Item) to starter.id, BindingScope(slot, BattleScene.Encounter) to starter.id))
            withGameSession(http, Locale.SIMPLIFIED_CHINESE, member) { strings ->
                activate("集市")
                activate("交易市场")
                settledBounds("买单")
                find("卖出挂单")
                find("买入挂单")
                overviewFrame("market")
                activate("设置")
                settledBounds("Forum Fixture")
                val backup = strings.getString(R.string.backup_title)
                revealSetting(backup)
                activate(backup)
                settledBounds(strings.getString(R.string.backup_export))
                find(strings.getString(R.string.backup_import))
                overviewFrame("backup")
                back()
                settledBounds("Forum Fixture")
                revealSetting("战斗配置")
                activate("战斗配置")
                find(basic.name)
                find(advanced.name)
                settledBounds(starter.name)
                overviewFrame("library")
                activate("自动匹配")
                settledBounds("遭遇战")
                find(arena.name)
                overviewFrame("binding")
                back()
                settledBounds("新建配置")
                activate(starter.name)
                find(strings.getString(R.string.block_rule, 1))
                overviewFrame("canvas")
            }
        } finally {
            ctx.deleteSharedPreferences("test-programs-$member")
        }
    }

    /** Exercises the lab disclosure, order form and equipment previews while retaining the selection and scroll anchor.
     * @param floating Boolean selecting the navigation layout under test.
     * @return Unit. Callers: dockedBazaarActions, floatingBazaarActions.
     */
    private fun checkBazaarActions(floating: Boolean) = withBarStyle(floating) {
        val style = if (floating) "floating" else "docked"
        val slots = (1..24).joinToString("") { n ->
            """<div onclick="document.location='?s=Bazaar&amp;ss=ml&amp;slot=$n'"><div>$n</div><div>Specimen $n</div></div>"""
        }
        val orders = (1..30).joinToString("") { n -> "<tr><td>$n</td><td>100</td><td>${100 * n}</td></tr>" }
        val equipment = (1..24).joinToString("") { n ->
            """<tr><td><label><input name="eqids[]" type="checkbox" value="$n">Cotton Robe $n</label></td></tr>"""
        }
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.method
            val body = when (request.url.queryParameter("ss")) {
                "ml" -> """<div id=monster_outer><div id=slot_pane>$slots</div><div id=monster_actions>
                    <div><div><img onclick="do_feed_all('food')"></div></div><div><div><img onclick="do_feed_all('drugs')"></div></div>
                    <div><div><img onclick="do_unlock_slot()"></div></div></div><form id=feed_form method=post></form><form id=unlock_form method=post></form></div>"""
                "mk" -> """<div id=market_outer><div id=market_itemheader><a>Crystal of Vigor</a></div>$marketForms
                    <div class=market_itemorders><div>Listed Sell Orders</div><table><tr><th>Count</th><th>Price</th><th>Total</th></tr>$orders</table></div></div>"""
                "am" -> """<div id=armory_outer><script>var title = "sell"; var eqitems = {"1":{"c":1200}};
                    var dynjs_equip = {"1":{"t":"Cotton Robe 1","d":"$equipmentStats"},"24":{"t":"Cotton Robe 24","d":"$equipmentStats"}};</script>
                    <div id=armory_left><a href="?s=Bazaar&amp;ss=am&amp;screen=sell"><div class=armory_cur>Sell</div></a></div>
                    <form id=equipform method=post><div id=equiplist><table>$equipment</table></div><input id=equipsubmit type=submit value="Sell"></form></div>"""
                "is" -> "<div id=itshop_outer></div>"
                else -> "<div id=mainpane><table id=attr_table></table></div>"
            }
            val metadata = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            metadata.networkResponse(metadata.build()).body((bazaarMenu + body).toResponseBody()).build()
        }.build()
        withGameSession(http) {
            activate(HvRoute.Bazaar.section)
            activate(HvRoute.MonsterLab.label)
            val density = instrument.targetContext.resources.displayMetrics.density
            val collapsed = settledBounds("Lab management")
            val handle = Rect().also(control("Lab management")::getBoundsInScreen)
            val navigation = Rect().also(control("Settings")::getBoundsInScreen)
            val bottomBar = navigation.right > handle.left
            assertTrue("Small touch area: $handle", handle.height() / density >= 47.5f)
            if (bottomBar) assertEquals(8f, (navigation.top - handle.bottom) / density, 1f)
            overviewFrame("$style-lab")
            activate("Lab management")
            val expanded = settledBounds("Lab management")
            val firstTool = Rect().also(control("Feed All")::getBoundsInScreen)
            val header = Rect().also(control("Lab management")::getBoundsInScreen)
            assertTrue(expanded.top < collapsed.top)
            assertTrue("Disconnected tools: $header, $firstTool", (firstTool.top - header.bottom) / density in 0f..8f)
            assertEquals(navigation, Rect().also(control("Settings")::getBoundsInScreen))
            overviewFrame("$style-tools")
            back()
            assertEquals(collapsed, settledBounds("Lab management"))
            if (bottomBar) {
                revealSetting("Specimen 24", handle.top)
                assertTrue(settledBounds("Specimen 24").bottom <= handle.top)
                assertEquals(handle, Rect().also(control("Lab management")::getBoundsInScreen))
            }
            activate(HvRoute.Market.label)
            settledBounds("Buy order")
            val buy = Rect().also(control("Buy order")::getBoundsInScreen)
            val sell = Rect().also(control("Sell order")::getBoundsInScreen)
            assertTrue(sell.right < buy.left)
            assertEquals(sell.bottom, buy.bottom)
            assertEquals(8f, (handle.bottom - buy.bottom) / density, 1f)
            overviewFrame("$style-market")
            activate("Buy order")
            find("Close")
            overviewFrame("$style-form")
            back()
            activate(HvRoute.Armory.label)
            activate("Cotton Robe 1")
            val count = settledBounds("1 selected")
            assertEquals(20f, (count.left - handle.left) / density, 1f)
            val selectionInset = (handle.bottom - count.bottom) / density
            assertTrue("Selection outside panel: $count, $handle", selectionInset in 7f..(12f + 1.5f * count.height() / density))
            overviewFrame("$style-armory")
            val beforePreview = requests.toList()
            activate("Show stats")
            find("Stats")
            val close = settledBounds("Close")
            if (bottomBar) assertTrue("Expected a bottom sheet: $close", close.top > navigation.top / 2)
            overviewFrame("$style-stats")
            back()
            assertEquals(count, settledBounds("1 selected"))
            if (bottomBar) {
                revealSetting("Cotton Robe 24", count.top)
                val last = settledBounds("Cotton Robe 24")
                assertTrue(last.bottom < count.top)
                activate("Show stats")
                find("Stats")
                find("Cotton Robe 24")
                activate("Close")
                assertEquals(last, settledBounds("Cotton Robe 24"))
                assertEquals(count, Rect().also(find("1 selected")::getBoundsInScreen))
            }
            assertEquals(beforePreview, requests.toList())
            assertFalse("Preview must not submit", "POST" in requests)
        }
    }

    /** Checks that the management handle stays centered and reachable after returning from the gifts page.
     * No parameters. Returns Unit. Callers: AndroidJUnit4 instrumentation runner.
     */
    @Test fun monsterLabKeepsActionsVisibleAndPresentsGiftReceipt() {
        val context = instrument.targetContext
        val world = HvWorld.Persistent
        val entries = (1..300).joinToString("") { n ->
            """<div onclick="document.location='?s=Bazaar&amp;ss=ml&amp;slot=$n'"><div>$n</div><div>Specimen $n</div></div>"""
        }
        val html = """<div id=monster_outer><div id=slot_pane>$entries
            <div onclick="document.location='?s=Bazaar&amp;ss=ml&amp;create=new'"><div>301</div><div>Empty slot</div></div>
            </div><div id=monster_actions><div><div><img onclick="do_feed_all('food')"></div></div>
            <div><div><img onclick="do_feed_all('drugs')"></div><div>Requires: 1x Happy Pills</div></div>
            <div><div><img onclick="do_unlock_slot()"></div></div></div>
            <form id=feed_form method=post></form><form id=unlock_form method=post></form></div>
            <div id=messagebox_inner><p>Lab notice</p><p>Dusk Talon brought you some gifts!</p>
            <p>Received 2x Fixture Crystal</p><p>Received 3x Fixture Crystal</p></div>"""
        val page = BazaarSectionsParser.parse(html, HvRoute.MonsterLab, world)
        assertTrue(page.messages == listOf("Lab notice"))
        val menu = """<div id=navbar><div id=child_Character><div onclick="document.location='?s=Character&amp;ss=ch'"></div></div>
            <div id=child_Bazaar><div onclick="document.location='?s=Bazaar&amp;ss=is'"></div><div onclick="document.location='?s=Bazaar&amp;ss=ml'"></div></div>
            <div id=child_Battle><div onclick="document.location='?s=Battle&amp;ss=ar'"></div></div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request.method
            val body = when (request.url.queryParameter("ss")) {
                "ml" -> if (request.url.queryParameter("create") == "new")
                    """<div id=monster_outer><div id=monstercreate_left></div><div id=monstercreate_stats>
                        <div><div>Creation preview</div><table><tr><td>Level</td><td>1</td></tr></table></div></div></div>"""
                    else html
                "is" -> "<div id=itshop_outer></div>"
                else -> "<div id=mainpane><table id=attr_table></table></div>"
            }
            val metadata = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            metadata.networkResponse(metadata.build()).body((menu + body).toResponseBody()).build()
        }.build()
        val member = "87003155"
        try {
            withGameSession(http, memberId = member) {
                activate(HvRoute.Bazaar.section)
                activate(HvRoute.MonsterLab.label)
                find("Gifts received")
                find("Dusk Talon")
                find("Fixture Crystal")
                find("×5")
                activate("Close")
                activate("Lab management")
                activate("Gift totals")
                find("Fixture Crystal")
                activate("Monster")
                activate("Dusk Talon")
                find("Fixture Crystal")
                back()
                val settleDeadline = SystemClock.elapsedRealtime() + 4000
                var handleBounds = Rect().also(control("Lab management")::getBoundsInScreen)
                do {
                    val previous = handleBounds
                    SystemClock.sleep(100)
                    handleBounds = Rect().also(control("Lab management")::getBoundsInScreen)
                } while (previous != handleBounds && SystemClock.elapsedRealtime() < settleDeadline)

                val scroll = generateSequence(find("Specimen 1")) { it.parent }.first { it.isScrollable }
                val viewport = Rect().also(scroll::getBoundsInScreen)
                assertTrue(viewport.contains(handleBounds))
                assertTrue("Handle $handleBounds is not centered in $viewport",
                    kotlin.math.abs(viewport.centerX() - handleBounds.centerX()) <= 1)
                val navigation = Rect().also(control("Settings")::getBoundsInScreen)
                if (navigation.right > handleBounds.left) {
                    assertEquals(8f, (navigation.top - handleBounds.bottom) / context.resources.displayMetrics.density, 1f)
                }
                assertTrue(scroll.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD))
                instrument.waitForIdleSync()
                val deadline = SystemClock.elapsedRealtime() + 4000
                var firstVisible = true
                while (firstVisible && SystemClock.elapsedRealtime() < deadline) {
                    if (Build.VERSION.SDK_INT >= 34) instrument.uiAutomation.clearCache()
                    firstVisible = instrument.uiAutomation.rootInActiveWindow
                        ?.findAccessibilityNodeInfosByText("Specimen 1").orEmpty()
                        .any { it.isVisibleToUser && it.text?.toString() == "Specimen 1" }
                    if (firstVisible) SystemClock.sleep(80)
                }
                assertFalse(firstVisible)
                assertEquals(handleBounds, Rect().also(control("Lab management")::getBoundsInScreen))
                activate("Lab management")
                assertTrue(generateSequence(find("Batch upgrade")) { it.parent }.any { !it.isEnabled })
                find("Power calculator")
                back()
                val collapsedBy = SystemClock.elapsedRealtime() + 4000
                var collapsedBounds = Rect().also(control("Lab management")::getBoundsInScreen)
                while (collapsedBounds != handleBounds && SystemClock.elapsedRealtime() < collapsedBy) {
                    SystemClock.sleep(50)
                    collapsedBounds = Rect().also(control("Lab management")::getBoundsInScreen)
                }
                assertEquals(handleBounds, collapsedBounds)
                activate("Lab management")
                activate("Feed All")
                activate("Cancel")
                activate("Lab management")
                activate("Unlock Slot")
                activate("Cancel")
                activate("Lab management")
                activate("Give Happy Pills")
                find("Requires: 1x Happy Pills")
                activate("Cancel")
                activate("Lab management")
                activate("Create Monster")
                find("Creation preview")
                assertFalse("Confirmation must not submit", "POST" in requests)
            }
        } finally {
            com.mitahv.mobile.model.HvSite.entries.forEach { site -> context.deleteSharedPreferences("monster-gifts-${site.name}-$member") }
        }
    }

    @Test fun reopenMonsters() = reopen(HvRoute.MonsterLab, "slot", "Monster list") { id, detail ->
        val url = "?s=Bazaar&amp;ss=ml"
        val rows = (1..2).joinToString("") { n -> """<div onclick="document.location='$url&amp;slot=$n'"><div>$n</div><div>Entry $n</div></div>""" }
        val content = if (id == null) """<div id="slot_pane">$rows</div>"""
            else """<div id="monster_head"><div onclick="document.location='$url'"></div>
                <div class="msl"><div>$id</div><div>$detail</div></div></div><div id="monsterstats_left"></div>"""
        """<div id="monster_outer">$content</div>"""
    }

    /**
     * Exercises tab navigation, cached details, interrupted reads, and the return to a section root.
     *
     * @param route [HvRoute] serving the overview and its two detail pages.
     * @param idParameter String identifying the detail key in the query.
     * @param up String exposed by the detail page's back control.
     * @param body Callback generating response HTML from a nullable detail ID and a display label.
     * @return Unit. Verifies visible page state, requests, and navigation history.
     * Callers: PageNavigationTest.reopenEquipmentSlots, reopenMailMessages, reopenMarketItems,
     * reopenArmoryEquipment, and reopenMonsters.
     */
    private fun reopen(route: HvRoute, idParameter: String, up: String, body: (String?, String) -> String) {
        val refreshing = CountDownLatch(1)
        val releaseOverview = CountDownLatch(1)
        val releaseDetail = CountDownLatch(1)
        /**
         * Produces the navigation entry accepted by the game menu parser.
         * @param page [HvRoute] advertised by the fixture.
         * @return String containing one HTML menu entry.
         * Callers: PageNavigationTest.reopen.
         */
        fun menuItem(page: HvRoute) = """<div onclick="document.location='?s=${page.section}&amp;ss=${page.subsection}'"></div>"""
        val bazaarPages = listOfNotNull(HvRoute.Bazaar, route.takeIf { it.category == HvRoute.Bazaar.category })
        val menu = """<div id="navbar"><div id="child_Character">${menuItem(HvRoute.Character)}${menuItem(HvRoute.Equipment)}</div>
            <div id="child_Bazaar">${bazaarPages.joinToString("", transform = ::menuItem)}</div>
            <div id="child_Battle">${menuItem(HvRoute.Battle)}</div></div>"""
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val subsection = request.url.queryParameter("ss")
            val id = request.url.queryParameter(idParameter)
            val page = if (subsection == route.subsection) id ?: "overview" else subsection
            val key = "${request.method} $page"
            requests += key
            val visit = requests.count { it == key }
            if (key == "GET overview" && visit == 2) {
                refreshing.countDown()
                releaseOverview.await(20, TimeUnit.SECONDS)
            }
            val revisiting = key == "GET 1" && visit == 2
            if (revisiting) releaseDetail.await(20, TimeUnit.SECONDS)
            val code = if (key == "GET overview" && visit == 3) 503 else 200
            val html = when (subsection) {
                route.subsection -> body(id, if (revisiting) "Updated detail" else "Detail $id")
                "ch" -> """<div id="mainpane"><table id="attr_table"></table></div>"""
                "is" -> """<div id="itshop_outer"></div>"""
                else -> error("Unexpected destination $subsection")
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code)
                .message(if (code == 200) "OK" else "Service Unavailable").body((menu + html).toResponseBody()).build()
        }.build()
        try {
            withGameSession(http) {
                if (route == HvRoute.MoogleMail) openMailbox(it) else {
                    if (route.category == HvRoute.Bazaar.category) activate(route.section)
                    activate(route.label)
                }
                if (route == HvRoute.Armory) {
                    activate("Show stats")
                    find("Stats")
                    back()
                    find("Entry 2")
                    assertFalse("Preview opened the operation", "GET 1" in requests)
                }
                tap("Entry 1")
                find("Detail 1")
                if (route == HvRoute.Armory) {
                    activate("Equipment stats")
                    find("Stats")
                    activate("Close")
                    find("Detail 1")
                }
                tap(up)
                assertTrue("Overview did not refresh: $requests", refreshing.await(5, TimeUnit.SECONDS))
                tap("Entry 2")
                find("Detail 2")
                releaseOverview.countDown()
                back()
                find(it.getString(R.string.app_http_error, 503))
                tap("Entry 1")
                find("Detail 1")
                if (route == HvRoute.Equipment) {
                    assertFalse("Cannot submit cached equipment", control("Unequip").isEnabled)
                    tap("Unequip", requireEnabled = false)
                }
                releaseDetail.countDown()
                find("Updated detail")
                if (route == HvRoute.Equipment) assertTrue(control("Unequip").isEnabled)
                back()
                find("Entry 2")
                if (route == HvRoute.Equipment) {
                    tap(HvRoute.Bazaar.section)
                    find(HvRoute.Bazaar.label)
                    tap(HvRoute.Character.section)
                    find("Entry 2")
                    assertTrue(generateSequence(find(route.label)) { it.parent }.any { it.isSelected })
                }
                back()
                val root = if (route == HvRoute.MoogleMail) "GET ch" else "GET ${route.category.defaultRoute.subsection}"
                val deadline = SystemClock.elapsedRealtime() + 5000
                while (requests.lastOrNull() != root && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(50)
                assertTrue("Unexpected history: $requests", requests.lastOrNull() == root)
                if (route == HvRoute.MoogleMail) {
                    assertFalse("Mailbox opened Bazaar: $requests", "GET is" in requests)
                    activate(HvRoute.Bazaar.section)
                    find(HvRoute.Bazaar.label)
                    assertTrue(instrument.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText(route.label).isEmpty())
                }
                assertTrue("Unexpected write: $requests", requests.none { it.startsWith("POST") })
            }
        } finally {
            releaseOverview.countDown()
            releaseDetail.countDown()
        }
    }

    /**
     * Runs a navigation scenario with its own session preferences and HTTP fixtures.
     * @param http [OkHttpClient] that supplies the synthetic game responses.
     * @param locale Locale of the game interface and resource strings used by the assertions.
     * @param memberId Synthetic account used by the fixture.
     * @param cachedName Optional String preloaded for tests that only simulate game requests.
     * @param signedIn Boolean populating the isolated session before launching the app.
     * @param run Callback receiving localized Resources after the game content is installed.
     * @return Unit. Closes the activity and deletes the fixture preferences after the assertions.
     * Callers: battleCheckRequiresConfirmation, consecutiveBattleTurnsFollowConfirmedTargets, checkEncounterPanel, encounterEntry, captureGuidePages, shopPreviewWaitsForFreshPriceBeforePurchase, characterPreferencesInFullMenu, characterPreferencesProtectDraft, localizedPreferencesAndAbout, checkLocalizedRelease, localizedSignIn, nativeBattleReportAndHistory, labGiftResetConfirmation, armorySession, checkBazaarActions, overviewSession, PageNavigationTest.reopen, checkWallet, checkAccountLabel, gamePreferencesSaveInSelectedWorld, externalEquipmentReturnsToLoadout,
     * chineseBattleEntryShowsTheCompleteTokenBalance, chineseAbilitiesTabKeepsItsNameWhenSelected, chineseTrainingPlan, trainingContinuesOffPage and withNavigationSession.
     */
    private fun withGameSession(http: OkHttpClient, locale: Locale = Locale.ENGLISH, memberId: String = "12345",
        cachedName: String? = "Forum Fixture", signedIn: Boolean = true, run: ActivityScenario<MainActivity>.(Resources) -> Unit) {
        val ctx = instrument.targetContext
        val prefs = "page-navigation-test"
        val isolated = object : ContextWrapper(ctx) {
            /**
             * Keeps the cookie jar inside this fixture's context.
             * @return [Context] pointing to the isolated wrapper. No parameters.
             * Callers: Application-context lookups made by the session store.
             */
            override fun getApplicationContext(): Context = this

            /**
             * Routes preferences opened by the fixture to its isolated file.
             * @param name String supplied by the session store.
             * @param mode Int containing Android's requested file-access mode.
             * @return [android.content.SharedPreferences] for the fixture.
             * Callers: Preference lookups made by the session store.
             */
            override fun getSharedPreferences(name: String, mode: Int) = ctx.getSharedPreferences(prefs, mode)
        }
        val jar = PersistentCookieJar(isolated)
        val localeManager = if (Build.VERSION.SDK_INT >= 33) ctx.getSystemService(android.app.LocaleManager::class.java) else null
        val platformLocales = if (Build.VERSION.SDK_INT >= 33) localeManager?.applicationLocales else null
        val previousLocales = AppCompatDelegate.getApplicationLocales()
        try {
            if (signedIn) {
                jar.replaceHvSession(requireNotNull(HvAuthCookies.fromHeader("ipb_member_id=$memberId; ipb_pass_hash=test-only")), emptyList())
                if (cachedName != null) check(jar.saveDisplayName(memberId, cachedName))
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { AppCompatDelegate.setApplicationLocales(LocaleListCompat.create(locale)) }
                instrument.waitForIdleSync()
                scenario.onActivity { activity ->
                    activity.setContent {
                        ObeliskApp(jar, activity.window, http, encounterTap = activity.encounterTap,
                            programs = { owner, key -> BattleProgramLibrary(owner.getSharedPreferences("test-programs-$key", 0)) })
                    }
                }
                val config = Configuration(ctx.resources.configuration).apply { setLocale(locale) }
                run(scenario, ctx.createConfigurationContext(config).resources)
            }
        } finally {
            instrument.runOnMainSync {
                if (Build.VERSION.SDK_INT >= 33 && platformLocales != null) localeManager?.applicationLocales = platformLocales
                else AppCompatDelegate.setApplicationLocales(previousLocales)
            }
            ctx.deleteSharedPreferences(prefs)
        }
    }

    /** Sends system Back to the active page or sheet. No parameters. Returns Unit.
     * Callers: themeChoices, overviewSources, overviewProficiency, overviewAllocation and page navigation scenarios.
     */
    private fun back() = instrument.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

    /** Searches the visible virtual view hierarchy including Compose descendants.
     * @param node AccessibilityNodeInfo? root of the current subtree.
     * @param requireEnabled Boolean excluding disabled controls and their descendants.
     * @param accept (AccessibilityNodeInfo) -> Boolean identifying the requested node.
     * @return AccessibilityNodeInfo? first visible match. Callers: find, settingsTabNavigation, overviewMotionReversal and recursive traversal.
     */
    private fun visibleNode(node: AccessibilityNodeInfo?, requireEnabled: Boolean = false,
        accept: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (node == null || requireEnabled && !node.isEnabled) return null
        if (node.isVisibleToUser && accept(node)) return node
        return (0 until node.childCount).firstNotNullOfOrNull { visibleNode(node.getChild(it), requireEnabled, accept) }
    }

    /**
     * Waits for the text or content description of a visible accessibility node.
     * @param label String to locate in the active activity or dialog.
     * @param requireEnabled Whether disabled nodes and their descendants should be skipped.
     * @param accept (AccessibilityNodeInfo) -> Boolean filtering repeated labels by control semantics.
     * @return [AccessibilityNodeInfo] carrying the requested label.
     * Callers: PageNavigationTest navigation scenarios, selectedTab, control, activate and tap.
     */
    private fun find(label: String, requireEnabled: Boolean = false,
        accept: (AccessibilityNodeInfo) -> Boolean = { true }): AccessibilityNodeInfo {
        val deadline = SystemClock.elapsedRealtime() + 7000
        while (SystemClock.elapsedRealtime() < deadline) {
            // Bounds and virtual nodes can change together after a cached page is restored.
            if (Build.VERSION.SDK_INT >= 34) instrument.uiAutomation.clearCache()
            visibleNode(instrument.uiAutomation.rootInActiveWindow, requireEnabled) { node ->
                (node.contentDescription?.toString() == label || label in node.text?.toString()?.lines().orEmpty()) && accept(node)
            }?.let { return it }
            SystemClock.sleep(50)
        }
        throw AssertionError("Missing $label after $requests")
    }

    /**
     * Resolves a labelled node to its nearest clickable ancestor, including itself.
     * @param label String shown by the control.
     * @return [AccessibilityNodeInfo] exposing the control's click action and bounds.
     * Callers: chineseTrainingPlan, riddlePortraitGrid, riddleScrollableChoices, riddleImageControls, riddleImageGestures, shopPreviewWaitsForFreshPriceBeforePurchase, PageNavigationTest.reopen, overviewWarmsEquipmentAndRefreshesInParallel, checkWallet, checkOverviewTitles, overviewCombatGrid, checkLocalizedRelease and navigation bounds checks.
     */
    private fun control(label: String): AccessibilityNodeInfo {
        val text = find(label) { node -> generateSequence(node) { it.parent }.any { it.isClickable } }
        return generateSequence(text) { it.parent }.first { it.isClickable }
    }

    /**
     * Activates the named destination while its tab or settings row is being laid out.
     * @param label String identifying the navigation control.
     * @return Unit. Checks that Android accepted the click.
     * Callers: chineseTrainingPlan, battleCheckRequiresConfirmation, riddlePortraitGrid, riddleScrollableChoices, riddleImageControls, riddleImageGestures, captureGuidePages, shopPreviewWaitsForFreshPriceBeforePurchase, characterPreferencesProtectDraft, localizedPreferencesAndAbout, checkLocalizedRelease, checkBazaarActions, settingsTabNavigation, settingsTabProtectsDraft, overviewWarmsEquipmentAndRefreshesInParallel, themeChoices, themeLayout, overviewMotionReversal, reopen, checkWallet, checkBarBounds and gamePreferencesSaveInSelectedWorld.
     */
    private fun activate(label: String) {
        val target = generateSequence(find(label, requireEnabled = true)) { it.parent }.first { it.isClickable }
        assertTrue(label, target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    /**
     * Taps the centre of a visible label through Android's input system.
     * @param label String identifying the target in the visible accessibility tree.
     * @param requireEnabled Whether to wait for the control to accept input before tapping.
     * @return Unit. Waits for the shell input command to complete.
     * Callers: characterPreferencesInFullMenu, localizedPreferencesAndAbout, checkLocalizedRelease, gamePreferencesSaveInSelectedWorld, PageNavigationTest.reopen, checkWallet, checkBarBounds, iconsOnlyRail, overviewMotionReversal, overviewAllocation and chineseAbilitiesTabKeepsItsNameWhenSelected.
     */
    private fun tap(label: String, requireEnabled: Boolean = true) {
        val rect = Rect().also(find(label, requireEnabled)::getBoundsInScreen)
        val result = instrument.uiAutomation.executeShellCommand("input tap ${rect.centerX()} ${rect.centerY()}")
        ParcelFileDescriptor.AutoCloseInputStream(result).use { it.readBytes() }
    }
}
