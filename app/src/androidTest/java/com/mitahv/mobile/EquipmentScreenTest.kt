package com.mitahv.mobile

import android.content.res.Configuration
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mitahv.mobile.data.CharacterSectionsParser
import com.mitahv.mobile.data.ForgeSupply
import com.mitahv.mobile.i18n.ProvideGameTextScope
import com.mitahv.mobile.i18n.ProvideLocalizedText
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.model.AppAppearance
import java.io.File
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EquipmentScreenTest {
    /** Checks local upgrades, charm replacement, inline results and inventory without submitting on a compact screen.
     * No parameters. Returns Unit. Callers: AndroidJUnit4.
     */
    @Test fun assistantPreviewsWithoutSubmitting() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val config = Configuration(base.resources.configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
        val context = base.createConfigurationContext(config)
        val url = HvRoute.Equipment.url(HvWorld.Persistent)
        val html = """<div id="level_readout">Lv. 500</div><div id="eqch_outer"><div id="eqsb">
            <div class="eqb"><div>Main Hand</div><div data-eid="5">Test Rapier</div></div>
            <div class="eqb"><div>Off Hand</div><div class="eqempty">(empty)</div></div></div>
            <div id="stats_scrollable"><div class="spc">Mainhand Attack</div><table>
            <tr><td>3000</td><td>Piercing Damage</td></tr><tr><td>900</td><td>Accuracy</td></tr>
            <tr><td>1.6x</td><td>Crit Multiplier</td></tr></table>
            <div class="spc">Vitals</div><table><tr><td>20000</td><td>Base Health</td></tr></table></div></div>"""
        val stats = """<div class="eq"><div class="eqt">One-handed Weapon Tier 0 / 0 / 25</div>
            <div title="Base: 185">+<span>300 Piercing Damage</span></div></div>"""
        val data = org.json.JSONObject().put("5", org.json.JSONObject().put("d", stats).put("t", "Test Rapier").put("n", "Legendary Rapier"))
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, url,
            supplementalScripts = listOf("var dynjs_equip=$data;"))
        val read = requireNotNull(page.groups.first().rows.first().readout).copy(
            installedCharms = emptyList(), charmCapacity = 2, charmBonuses = emptyList())
        val requests = mutableListOf<Boolean>()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides config,
                        LocalEquipmentReader provides { id, _ -> check(id == "5"); read },
                        LocalAssistantReader provides AssistantReader({ market, history ->
                            check(history.isEmpty())
                            requests += market
                            ForgeSupply(stock = mapOf("World Seed" to 5))
                        }, { error("Unexpected ability request") })) {
                        ProvideLocalizedText { ProvideGameTextScope(url.toString()) { MaterialTheme {
                            Box(Modifier.safeDrawingPadding().width(320.dp)) {
                                EquipmentScreen(page, PageInteraction(true, true), onBack = {}, onAction = { error("Unexpected submit") },
                                    onDraftChanged = {}, responseRevision = 0)
                            }
                        } } }
                    }
                }
            }
            sheetNode(context.getString(R.string.assist_simulate), true)
            sheetNode(context.getString(R.string.assist_simulating))
            sheetNode(context.getString(R.string.assist_upgrade_slot, "主手"))
            sheetNode(context.getString(R.string.assist_forge), progress = 7f)
            sheetNode("300 → 384 (+84)")
            sheetNode("IW", progress = 3f)
            sheetNode("300 → 336 (+36)")
            sheetNode(context.getString(R.string.stats_reset), true)
            sheetNode(context.getString(R.string.assist_charms_edit), true)
            sheetNode(context.resources.getStringArray(R.array.assist_sizes).last(), true)
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode(context.getString(R.string.equipment_mode_forge), true)
            sheetNode("300 → 600 (+300)")
            sheetNode(context.getString(R.string.equipment_ui_stats), true)
            sheetNode("3000 → 3300")
            sheetNode("900")
            sheetNode(context.getString(R.string.assist_changes_only), true)
            sheetNode("3000 → 3300")
            val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
            automation.waitForIdle(250, 3000)
            if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val filtered = visibleText(requireNotNull(automation.rootInActiveWindow)).toList()
            assertTrue("Unexpected unchanged stat in $filtered", "900" !in filtered)
            sheetNode(context.getString(R.string.assist_changes_only), true)
            sheetNode("900")
            sheetNode(context.getString(R.string.assist_vitals), true)
            sheetNode("SP")
            sheetNode("1,250,000 C")
            sheetNode(context.getString(R.string.assist_expected), true)
            sheetNode(context.getString(R.string.assist_hp))
            sheetNode(context.getString(R.string.game_ui_spirit_stance), true)
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode(context.getString(R.string.assist_base), true)
            sheetNode("1,250,000 C")
            sheetNode(context.getString(R.string.assist_stock), true)
            sheetNode("75 / 5 / 70")
            sheetNode(context.getString(R.string.game_ui_market_ask), true)
            sheetNode(context.resources.getStringArray(R.array.assist_price_sources).last(), true)
            sheetNode(context.getString(R.string.assist_custom), true)
            sheetNode(context.getString(R.string.assist_no_target))
            sheetNode(context.getString(R.string.assist_from_set), true)
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode(context.getString(R.string.equipment_ui_loadout), true)
            sheetNode("300 → 600 (+300)")
            sheetNode(context.getString(R.string.ability_ui_reset_all), true)
            sheetNode(context.getString(R.string.equipment_ui_stats), true)
            sheetNode("3000")
            sheetNode("0 C", true)
            sheetNode(context.getString(R.string.assist_no_plan))
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode(context.getString(R.string.assist_simulating), true)
            sheetNode(context.getString(R.string.assist_simulate), true)
            sheetNode(context.getString(R.string.assist_upgrade_slot, "主手"))
            scenario.onActivity { org.junit.Assert.assertEquals(listOf(false), requests) }
        }
    }

    /** Verifies copying the original item, slot navigation, independent upgrades and a clean plan on a set change with identical equipment.
     * No parameters. Returns Unit. Callers: AndroidJUnit4. Pass capture to save the equipment views.
     */
    @Test fun slotControlsStayWithTheirSet() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        val context = instrument.targetContext.createConfigurationContext(Configuration(instrument.targetContext.resources.configuration)
            .apply { setLocale(Locale.SIMPLIFIED_CHINESE) })
        val url = HvRoute.Equipment.url(HvWorld.Persistent)
        val gear = listOf("Main Hand" to "Legendary Ethereal Rapier of Slaughter", "Off Hand" to "Peerless Cobalt Force Shield of Deflection",
            "Helmet" to "Magnificent Amber Power Helmet of Slaughter", "Body" to "Ultimate Radiant Phase Robe of Surtr",
            "Hands" to "Legendary Agile Shade Gauntlets of the Shadowdancer", "Legs" to "Exquisite Reactive Greaves of Warding",
            "Feet" to "Peerless Power Boots of Balance")
        val records = org.json.JSONObject()
        val slots = gear.mapIndexed { i, (slot, name) ->
            val kind = when (i) { 0 -> "One-handed Weapon"; 1 -> "Shield"; 3 -> "Cloth Armor"; 4 -> "Light Armor"; else -> "Heavy Armor" }
            val stat = if (i == 0) "300 Piercing Damage" else "12 Physical Mitigation"
            val info = """<div class="eq"><div class="eqt">$kind &nbsp; Tier $i / ${i * 2} / 25 &nbsp; Soulbound</div>
                <div title="Base: 185">+<span>$stat</span></div></div>"""
            records.put("${i + 1}", org.json.JSONObject().put("d", info).put("t", name).put("k", "aabbcc0011"))
            """<div class="eqb" onclick="document.location='?s=Character&amp;ss=eq&amp;equip_slot=${i + 1}'">
                <div>$slot</div><div data-eid="${i + 1}">$name</div></div>"""
        }.joinToString("")
        val html = """<div id="level_readout">Lv. 500</div><div id="eqch_outer"><form id="setform" method="post"></form>
            <div id="eqsl"><img src="set1_on.png"><img src="set2_off.png" onclick="change_set(2)"></div>
            <div id="eqsb">$slots</div><div id="stats_scrollable"><div class="spc">Mainhand Attack</div><table>
            <tr><td>3000</td><td>Piercing Damage</td></tr><tr><td>900</td><td>Accuracy</td></tr>
            <tr><td>1.6x</td><td>Crit Multiplier</td></tr></table><div class="spc">Damage Mitigation</div><table>
            <tr><td>58%</td><td>Physical</td></tr><tr><td>42%</td><td>Magical</td></tr></table></div></div>"""
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, url,
            supplementalScripts = listOf("var dynjs_equip=$records;"))
        val selected = androidx.compose.runtime.mutableStateOf(page)
        val visits = mutableListOf<String?>()
        val capture = args.getString("capture")
        /** Saves the current frame when capture is requested. @param name String suffix. @return Unit. Callers: slotControlsStayWithTheirSet. */
        fun frame(name: String) {
            if (capture == null) return
            instrument.uiAutomation.waitForIdle(500, 5000)
            val bitmap = requireNotNull(instrument.uiAutomation.takeScreenshot())
            File(context.getExternalFilesDir(null), "$capture-$name.png").outputStream().use {
                check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
            bitmap.recycle()
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val appearance = AppAppearance(textPercent = args.getString("textPercent")?.toInt() ?: 100)
                val icons = BattleIcons { error("Unexpected artwork request") }
                activity.setContent {
                    CompositionLocalProvider(LocalContext provides context, LocalConfiguration provides context.resources.configuration,
                        LocalAssistantReader provides AssistantReader({ _, _ -> error("Unexpected material request") },
                            { error("Unexpected ability request") })) {
                        ProvideLocalizedText { ProvideGameTextScope(url.toString()) {
                            ObeliskTheme(appearance, rememberStylePalettes(appearance, androidx.compose.foundation.isSystemInDarkTheme()), icons) {
                                androidx.compose.material3.Surface(Modifier.safeDrawingPadding()) {
                                    EquipmentScreen(selected.value, PageInteraction(true, true), onBack = {}, onAction = { action ->
                                        if (action.method == "GET") visits += action.url.queryParameter("equip_slot")
                                        else {
                                            check(action.fields.toMap()["equip_set"] == "2")
                                            selected.value = page.copy(navigation = page.navigation.map { it.copy(selected = it.equipmentSet == 2) })
                                        }
                                    }, onDraftChanged = {}, responseRevision = 0)
                                }
                            }
                        } }
                    }
                }
            }
            val main = context.getString(R.string.assist_upgrade_slot, "主手")
            val off = context.getString(R.string.assist_upgrade_slot, "副手")
            sheetNode(context.getString(R.string.assist_simulate))
            sheetNode("传奇 虚空 西洋剑 杀戮")
            sheetNode("无双 钴石的 力场盾 偏转")
            sheetNode("史诗 琥珀的 动力 头盔 杀戮")
            frame("slots")
            sheetNode(context.getString(R.string.assist_simulate), true)
            sheetNode(context.getString(R.string.assist_simulating))
            sheetNode(main)
            sheetNode(context.getString(R.string.game_ui_increase_attribute, context.getString(R.string.assist_forge)), true)
            sheetNode("锻造 0→1")
            sheetNode("IW 0→1")
            sheetNode(context.getString(R.string.game_ui_decrease_attribute, "IW"), true)
            sheetNode("锻造 0")
            sheetNode(context.getString(R.string.assist_forge), progress = 7f)
            sheetNode("300 → 384 (+84)")
            sheetNode("175,000 C")
            sheetNode("700 → 720")
            sheetNode(context.getString(R.string.assist_expected))
            frame("upgrade")
            sheetNode("175,000 C", true)
            sheetNode(context.getString(R.string.assist_stock))
            sheetNode("× 21")
            frame("materials")
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode(context.getString(R.string.assist_expected), true)
            sheetNode(context.getString(R.string.game_ui_monster_level))
            frame("damage")
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode("300 → 384 (+84)")
            sheetNode(context.getString(R.string.equipment_slot_details, "主手"), true)
            sheetNode(context.getString(R.string.equipment_copy_code))
            sheetNode("锻造 0/25")
            sheetNode("IW 0/25")
            frame("detail")
            val clipboard = requireNotNull(context.getSystemService(android.content.ClipboardManager::class.java))
            val link = "https://hentaiverse.org/equip/1/aabbcc0011"
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode(context.getString(R.string.equipment_ui_stats), true)
            sheetNode("3000 → 3084")
            frame("stats")
            sheetNode(context.getString(R.string.assist_simulating), true)
            sheetNode("3000")
            sheetNode(context.getString(R.string.assist_resume), true)
            sheetNode("3000 → 3084")
            sheetNode(context.getString(R.string.equipment_ui_loadout), true)
            sheetNode("300 → 384 (+84)")
            sheetNode(context.getString(R.string.equipment_slot_details, "主手"), true)
            sheetNode(context.getString(R.string.equipment_copy_link), true)
            instrument.waitForIdleSync()
            org.junit.Assert.assertEquals(link, clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            sheetNode(context.getString(R.string.equipment_copy_code), true)
            instrument.waitForIdleSync()
            org.junit.Assert.assertEquals("[1] [url=$link][b][color=#f90]Legendary[/color][/b] [color=#f00]Ethereal[/color] " +
                "[b]Rapier[/b] [b]of Slaughter[/b][/url] (Soulbound, AVG: 185)", clipboard.primaryClip?.getItemAt(0)?.text?.toString())
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode("300 → 384 (+84)")
            sheetNode(main, true)
            sheetNode(off, true)
            sheetNode(context.getString(R.string.equipment_mode_forge), true)
            sheetNode("锻造 1→25")
            sheetNode("IW 2→25")
            sheetNode("锻造 0→7")
            sheetNode("IW 0→7")
            sheetNode(context.getString(R.string.assist_max_set), true)
            sheetNode("锻造 0→25")
            sheetNode("IW 0→25")
            sheetNode(context.getString(R.string.ability_ui_reset_all), true)
            sheetNode("锻造 1")
            sheetNode("IW 2")
            sheetNode(context.getString(R.string.assist_max_set), true)
            sheetNode("锻造 0→25")
            sheetNode("主手", true)
            sheetNode("300 → 600 (+300)")
            scenario.onActivity { assertTrue(visits.isEmpty()) }
            instrument.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            sheetNode(context.getString(R.string.assist_resume))
            sheetNode("锻造 0")
            sheetNode("主手", true)
            scenario.onActivity { org.junit.Assert.assertEquals(listOf("1"), visits) }
            sheetNode(context.getString(R.string.character_ui_set, "1"), true)
            sheetNode(context.getString(R.string.character_ui_set, "2"), true)
            sheetNode(context.getString(R.string.assist_simulate))
            sheetNode("锻造 0")
            sheetNode("IW 0")
            sheetNode("锻造 1")
            sheetNode("IW 2")
            sheetNode(context.getString(R.string.equipment_ui_stats), true)
            sheetNode("3000")
            if (args.getString("checkLastSlot") == "true") {
                sheetNode(context.getString(R.string.equipment_ui_loadout), true)
                sheetNode(context.getString(R.string.assist_simulate), true)
                sheetNode(main, true)
                sheetNode(context.getString(R.string.assist_upgrade_slot, "足部"), true)
                sheetNode(context.getString(R.string.equipment_mode_forge), true)
                sheetNode("锻造 6→25")
                frame("feet")
            }
        }
    }

    /** 检查缺失角色等级、攻击读数及无效怪物等级的提示与修正后的状态。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun damageIdentifiesMissingInputs() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val context = instrument.targetContext
        val html = """<div id="eqch_outer"><div id="eqsb">
            <div class="eqb"><div>Main Hand</div><div data-eid="1">Rapier</div></div></div></div>"""
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent)
        val observed = androidx.compose.runtime.mutableStateOf(page)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent { ProvideLocalizedText { MaterialTheme { Box(Modifier.safeDrawingPadding()) {
                    EquipmentScreen(observed.value, PageInteraction(true, true), onBack = {}, onAction = { error("Unexpected submit") },
                        onDraftChanged = {}, responseRevision = 0)
                } } } }
            }
            sheetNode(context.getString(R.string.assist_damage), true)
            sheetNode(context.getString(R.string.assist_missing_player))
            sheetNode(context.getString(R.string.game_ui_close), true)
            scenario.onActivity { observed.value = page.copy(equipmentPlayerLevel = 500) }
            sheetNode(context.getString(R.string.assist_damage), true)
            sheetNode(context.getString(R.string.assist_missing_attack))
            val level = context.getString(R.string.game_ui_monster_level)
            sheetNode(level, input = "")
            sheetNode("1–9999")
            sheetNode(level, input = "495")
            sheetNode(context.getString(R.string.assist_missing_attack))
            sheetNode(context.getString(R.string.game_ui_close), true)
            sheetNode(context.getString(R.string.assist_damage), true)
            sheetNode("495")
            val text = visibleText(requireNotNull(instrument.uiAutomation.rootInActiveWindow)).toList()
            assertTrue(context.getString(R.string.game_ui_attributes_unavailable) !in text)
            assertTrue("1–9999" !in text)
        }
    }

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

    /** 检查空槽位、别名和换行的完整装备名在中英文下的读屏内容。
     * 无参数。@return Unit。Callers: AndroidJUnit4。
     */
    @Test fun unavailableOffhandAndEmptySlotFollowTheSelectedLanguage() {
        val blocked = "(unavailable with current mainhand)"
        val customName = "Fire Shield"
        val fullName = "Peerless Arctic Ebony Staff of Destruction"
        val html = """
            <div id="eqch_outer"><div id="eqsb">
              <div class="eqb eqdisabled"><div>Off Hand</div><div class="eqempty">$blocked</div></div>
              <div class="eqb"><div>Helmet</div><div class="eqempty">(empty)</div></div>
              <div class="eqb"><div>Body</div><div data-eid="1">$customName</div></div>
              <div class="eqb"><div>Main Hand</div><div data-eid="2">$fullName</div></div>
            </div></div>
            <script>var dynjs_equip = {"1":{"n":"Average Leather Breastplate","t":"$customName"},"2":{"t":"$fullName"}};</script>
        """.trimIndent()
        val url = HvRoute.Equipment.url(HvWorld.Persistent)
        val page = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, url)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for ((locale, expected) in listOf(
                Locale.SIMPLIFIED_CHINESE to listOf("副手", "当前主手无法搭配副手装备", "头部", "空", customName, "无双 极寒 乌木法杖 毁灭"),
                Locale.ENGLISH to listOf("Off Hand", blocked, "Helmet", "Empty", customName, fullName),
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
     * @param label String visible text or description. @param click Boolean requesting activation of the matching control.
     * @param progress Float? value to set for a slider, null to leave unchanged.
     * @param input String? replacement for a matching text field, null to leave unchanged.
     * @return Unit when the control is found. Callers: damageIdentifiesMissingInputs, setMenuDispatchesSelectedSet, slotReadoutChangesQualityAndMode,
     * assistantPreviewsWithoutSubmitting, slotControlsStayWithTheirSet and previewChangesBeforeEquippingSelectedCandidate.
     */
    private fun sheetNode(label: String, click: Boolean = false, progress: Float? = null, input: String? = null) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val deadline = SystemClock.elapsedRealtime() + 7000
        while (SystemClock.elapsedRealtime() < deadline) {
            if (android.os.Build.VERSION.SDK_INT >= 34) automation.clearCache()
            val nodes = ArrayDeque(listOfNotNull(automation.rootInActiveWindow))
            while (nodes.isNotEmpty()) {
                val node = nodes.removeFirst()
                val matches = if (progress == null) label in node.text?.toString().orEmpty().lines() || node.contentDescription == label
                else node.rangeInfo != null && (node.contentDescription?.toString() == label ||
                    (0 until node.childCount).any { node.getChild(it)?.contentDescription?.toString() == label })
                if (node.isVisibleToUser && matches) {
                    if (input != null) {
                        val editor = generateSequence(node) { it.parent }.first { it.isEditable }
                        assertTrue(editor.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, android.os.Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, input)
                        }))
                        return
                    }
                    if (progress != null) {
                        val args = android.os.Bundle().apply { putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, progress) }
                        assertTrue(node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, args))
                        return
                    }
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
