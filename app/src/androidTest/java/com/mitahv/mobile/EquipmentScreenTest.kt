package com.mitahv.mobile

import android.content.res.Configuration
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.CharacterSectionsParser
import com.mitahv.mobile.i18n.ProvideGameTextScope
import com.mitahv.mobile.i18n.ProvideLocalizedText
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EquipmentScreenTest {
    @Test fun setMenuDispatchesSelectedSet() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val url = HvRoute.Equipment.url(HvWorld.Persistent)
        val html = """<div id="eqch_outer"><form id="setform" method="post"></form><div id="eqsl">
            <img src="set1_on.png"><img src="set2_off.png" onclick="change_set(2)">
            </div></div>"""
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, url)
        var submitted: String? = null
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent { ProvideLocalizedText { MaterialTheme { Box(Modifier.safeDrawingPadding()) {
                    EquipmentScreen(page, PageInteraction(true, true), onBack = {}, onAction = { action ->
                        submitted = action.fields.toMap()["equip_set"]
                    }, onDraftChanged = {}, responseRevision = 0)
                } } } }
            }
            sheetNode(context.getString(R.string.character_ui_set, "1"), click = true)
            sheetNode(context.getString(R.string.character_ui_set, "2"), click = true)
            scenario.onActivity { org.junit.Assert.assertEquals("2", submitted) }
        }
    }

    @Test fun unavailableOffhandAndEmptySlotFollowTheSelectedLanguage() {
        val blocked = "(unavailable with current mainhand)"
        val customName = "Fire Shield"
        val html = """
            <div id="eqch_outer"><div id="eqsb">
              <div class="eqb eqdisabled"><div>Off Hand</div><div class="eqempty">$blocked</div></div>
              <div class="eqb"><div>Helmet</div><div class="eqempty">(empty)</div></div>
              <div class="eqb"><div>Body</div><div data-eid="1">$customName</div></div>
            </div></div>
            <script>var dynjs_equip = {"1":{"n":"Average Leather Breastplate","t":"$customName"}};</script>
        """.trimIndent()
        val url = HvRoute.Equipment.url(HvWorld.Persistent)
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, url)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for ((locale, expected) in listOf(
                Locale.SIMPLIFIED_CHINESE to listOf("副手", "当前主手无法搭配副手装备", "头部", "空", customName),
                Locale.ENGLISH to listOf("Off Hand", blocked, "Helmet", "Empty", customName),
            )) {
                scenario.onActivity { activity ->
                    val config = Configuration(activity.resources.configuration).apply { setLocale(locale) }
                    val localized = activity.createConfigurationContext(config)
                    activity.setContent {
                        CompositionLocalProvider(LocalContext provides localized, LocalConfiguration provides config) {
                            ProvideLocalizedText { ProvideGameTextScope(url.toString()) { MaterialTheme {
                                EquipmentScreen(page, PageInteraction(canNavigate = true, canSubmit = true), onBack = {},
                                    onAction = {}, onDraftChanged = {}, responseRevision = 0)
                            } } }
                        }
                    }
                }
                val deadline = SystemClock.elapsedRealtime() + 6000
                var shown: List<String>
                do {
                    shown = automation.rootInActiveWindow?.let { visibleText(it).toList() }.orEmpty()
                    if (shown.containsAll(expected)) break
                    SystemClock.sleep(60)
                } while (SystemClock.elapsedRealtime() < deadline)
                assertTrue("Expected $expected in $locale, saw $shown", shown.containsAll(expected))
            }
        }
    }

    /** Opens a real slot's sheet and changes its view and comparison tier with Android accessibility actions.
     * No parameters. Returns Unit after closing the sheet. Callers: AndroidJUnit4.
     */
    @Test fun slotReadoutChangesQualityAndMode() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val prefs = com.mitahv.mobile.data.AppPreferences(context)
        val prior = prefs.equipmentView
        val digits = prefs.rollPrecision
        val html = """<div id="eqch_outer"><div id="eqsb"><div class="eqb"><div>Main Hand</div>
            <div data-eid="5">Test Rapier</div></div></div></div>"""
        val stats = """<div class="eq"><div class="eqt">One-handed Weapon · Tradeable</div>
            <div title="Base: 185">+<span>300 Slashing Damage</span></div></div>"""
        val record = org.json.JSONObject().put("5", org.json.JSONObject().put("d", stats).put("t", "Test Rapier").put("n", "Legendary Rapier"))
        val url = HvRoute.Equipment.url(HvWorld.Persistent)
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, url,
            supplementalScripts = listOf("var dynjs_equip=$record;"))
        try {
            prefs.equipmentView = com.mitahv.mobile.model.EquipmentView.Percent
            prefs.rollPrecision = 1
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent { ProvideLocalizedText { ProvideGameTextScope(url.toString()) { MaterialTheme {
                        EquipmentScreen(page, PageInteraction(true, true), onBack = {}, onAction = {}, onDraftChanged = {}, responseRevision = 0)
                    } } } }
                }
                sheetNode("Test Rapier", click = true)
                sheetNode("50%")
                val chinese = context.resources.configuration.locales[0].language == "zh"
                sheetNode(context.getString(R.string.equipment_compare, if (chinese) "传奇" else "Legendary"), click = true)
                sheetNode(if (chinese) "至尊" else "Ultimate", click = true)
                sheetNode("-30%")
                sheetNode(context.getString(R.string.equipment_mode_base), click = true)
                sheetNode("185")
                sheetNode(context.getString(R.string.equipment_mode_forge), click = true)
                sheetNode("600 (+300)")
                sheetNode(context.getString(R.string.game_ui_close), click = true)
            }
        } finally {
            prefs.equipmentView = prior
            prefs.rollPrecision = digits
        }
    }

    /** Switches candidates in place and submits only the last previewed item via the equip button.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun previewChangesBeforeEquippingSelectedCandidate() {
        val url = HvRoute.Equipment.url(HvWorld.Persistent)
        val stats = """<div class="eq"><div class="ex"><div><div>Attack Accuracy</div>
            <div>+<span>VALUE</span></div></div></div></div>"""
        val record = org.json.JSONObject()
        for ((id, value) in listOf("11" to "10", "12" to "12.3", "13" to "8.8")) {
            record.put(id, org.json.JSONObject().put("d", stats.replace("VALUE", value)))
        }
        val html = """<form id=equipform method=post><input name=equip_slot type=hidden value=1>
            <div id=equipselect_outer><div id=equipselect_left><div class=eqb><div>Main Hand</div>
            <div data-eid=11>Current blade</div></div><div id=equiplist><table>
            <tr><td><label><input name='eqids[]' value=12 type=checkbox>First blade</label></td></tr>
            <tr><td><label><input name='eqids[]' value=13 type=checkbox>Second blade</label></td></tr></table></div>
            <button name=action value=equip>Equip</button></div></div></form>"""
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, url,
            supplementalScripts = listOf("var dynjs_equip=$record;"))
        val submitted = mutableListOf<String?>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent { ProvideLocalizedText { MaterialTheme { Box(Modifier.safeDrawingPadding()) {
                    EquipmentScreen(page, PageInteraction(true, true), onBack = {}, onAction = {
                        submitted += it.fields.toMap()["eqids[]"]
                    }, onDraftChanged = {}, responseRevision = 0)
                } } } }
            }
            sheetNode("First blade", click = true)
            val instrument = InstrumentationRegistry.getInstrumentation()
            val context = instrument.targetContext
            scenario.onActivity { assertTrue(submitted.isEmpty()) }
            assertTrue(visibleText(requireNotNull(instrument.uiAutomation.rootInActiveWindow)).none { it == "+2.3" })
            sheetNode(context.getString(R.string.equipment_ui_compare), click = true)
            sheetNode(context.getString(R.string.equipment_compare_current))
            sheetNode("10")
            sheetNode("12.3")
            sheetNode("+2.3")
            sheetNode(context.getString(R.string.equipment_comparison_title))
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            sheetNode("Second blade", click = true)
            sheetNode(context.getString(R.string.equipment_ui_compare), click = true)
            sheetNode("8.8")
            sheetNode("-1.2")
            sheetNode(context.getString(R.string.game_ui_close), click = true)
            sheetNode(context.getString(R.string.equipment_ui_compare))
            assertTrue(visibleText(requireNotNull(instrument.uiAutomation.rootInActiveWindow)).none { it == "-1.2" })
            scenario.onActivity { assertTrue(submitted.isEmpty()) }
            sheetNode(context.getString(R.string.equipment_ui_equip), click = true)
            scenario.onActivity { org.junit.Assert.assertEquals(listOf("13"), submitted) }
        }
    }

    /** Waits for a label in the active window and optionally activates its closest clickable parent.
     * @param label Visible text or description. @param click Whether to activate the matching control.
     * @return Unit when the control is found. Callers: setMenuDispatchesSelectedSet, slotReadoutChangesQualityAndMode
     * and previewChangesBeforeEquippingSelectedCandidate.
     */
    private fun sheetNode(label: String, click: Boolean = false) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = SystemClock.elapsedRealtime() + 7000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val nodes = ArrayDeque(listOfNotNull(automation.rootInActiveWindow))
            while (nodes.isNotEmpty()) {
                val node = nodes.removeFirst()
                if (node.isVisibleToUser && (label in node.text?.toString().orEmpty().lines() || node.contentDescription == label)) {
                    if (!click || generateSequence(node) { it.parent }.firstOrNull { it.isClickable }
                            ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) return
                }
                for (i in 0 until node.childCount) node.getChild(i)?.let(nodes::addLast)
            }
            SystemClock.sleep(60)
        }
        throw AssertionError("Missing control $label: " + automation.rootInActiveWindow?.let { visibleText(it).toList() })
    }

    /** Reads the text displayed in a test window.
     * @param node Root of the subtree.
     * @return Labels in tree order. Callers: equipment screen tests and sheetNode.
     */
    private fun visibleText(node: AccessibilityNodeInfo): Sequence<String> = sequence {
        if (node.isVisibleToUser) node.text?.let { yieldAll(it.toString().lineSequence()) }
        for (i in 0 until node.childCount) node.getChild(i)?.let { yieldAll(visibleText(it)) }
    }
}
