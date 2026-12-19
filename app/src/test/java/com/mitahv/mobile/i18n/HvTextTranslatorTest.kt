package com.mitahv.mobile.i18n

import java.io.File
import com.mitahv.mobile.battleLogItem
import com.mitahv.mobile.itemSprites
import com.mitahv.mobile.styledBattleLog
import com.mitahv.mobile.logEquipmentContext
import com.mitahv.mobile.equipmentNameText
import com.mitahv.mobile.data.BattleModesParser
import com.mitahv.mobile.data.BattlePageParser
import com.mitahv.mobile.model.BattleEffect
import com.mitahv.mobile.model.BattleModesPage
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import org.json.JSONObject
import org.jsoup.Jsoup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HvTextTranslatorTest {
    /** 验证共用词组在不同访问顺序下保留页面优先级、完整标签及短语边界。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun sharedTermsKeepPagePriorityInBothOrders() {
        val catalog = """{"groups":[
            {"rules":[{"text":"Fire","value":"火"},{"text":"Fire Shield","value":"通用"},{"text":"A","value":"属性"}]},
            {"priority":2,"routes":["Bazaar/am"],"rules":[{"text":"FIRE  SHIELD","value":"装备"}]},
            {"priority":2,"routes":["Bazaar/mm"],"rules":[{"text":"Fire Shield","value":"附件"}]}
        ]}"""
        val pages = listOf("am" to "装备", "mm" to "附件")
        for (order in listOf(pages, pages.reversed())) {
            val local = HvTextTranslator(catalog)
            for ((route, expected) in order) {
                val translate = local.translatorFor("https://hentaiverse.org/?s=Bazaar&ss=$route")
                assertEquals(expected, translate("fire\tshield"))
                assertEquals("$expected / 火", translate("Fire Shield / Fire"))
                assertEquals("属性", translate("A"))
                assertEquals("A Fire", translate("A Fire"))
            }
            assertEquals("通用", local.translate("Fire Shield"))
        }
    }

    /** 检查真实战斗样本中被通用攻击模板误当成姓名的招架、抵抗和追击。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun guardedAttacksKeepOnlyActorNames() {
        val log = translator.battleLogTranslatorFor()
        val entries = listOf("defeat", "victory", "next-round", "flee").flatMap { name ->
            val html = requireNotNull(javaClass.getResource("/battle-completion/item-world-$name.html")).readText()
            Jsoup.parse(html).select("#textlog td").map { it.text() }.filter { it.isNotBlank() }
        }
        assertTrue(entries.any { "which partially parries" in it })
        val residual = Regex("which |resists, and was|partially parries|Arcane Blow|Wind Strike|points of |insufficient Spirit|equipment has grown")
        val failures = entries.map(log).filter { residual.containsMatchIn(it) }.distinct()
        assertEquals(emptyList<String>(), failures)
        assertEquals("奥术冲击击中了 Blizzaja，但对方部分招架，造成 5,090 点打击伤害。",
            log("Arcane Blow hits Blizzaja, which partially parries, causing 5,090 points of Crushing damage."))
        assertEquals("你2 倍暴击了 Fire and Power，但对方招架，造成 120 点打击伤害。",
            log("You 2x-crit Fire and Power, which parries, causing 120 Crushing damage."))
        assertTrue(log("Your offhand attack hits Arcane Blow, which partially parries, causing 100 Crushing damage.")
            .contains("Arcane Blow，但对方部分招架"))
    }

    /** 用所有本地图标名称走真实的带数量掉落句式，避免只检查独立词条而漏掉整句回退。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun countedBattleItems() {
        val game = GameTranslator(translator, battle = true)
        assertEquals(13, itemSprites.keys.count { it.startsWith("Crystal of ") })
        for (name in itemSprites.keys) {
            val line = "Fire and Power dropped [2x $name]"
            val item = requireNotNull(battleLogItem(line)) { name }
            assertEquals(name, item.name)
            val styled = styledBattleLog(line, item, game, false)
            assertEquals(name, "Fire and Power掉落了 ${game.battleTerm(name)} ×2。", styled.text)
            assertTrue(name, styled.spanStyles.isNotEmpty())
        }
        val log = translator.battleLogTranslatorFor()
        assertEquals("Fire掉落了 力量水晶 ×2。", log("Fire dropped [2x Crystal of Vigor]"))
        assertEquals("你获得了 [灵魂碎片 ×5]", log("You received five [Soul Fragment]"))
        assertEquals("竞技场额外奖励！你获得 [闪电水晶 ×1,000]", log("Arena Extra Bonus! You obtained 1,000x [Crystal of Lightning]!"))
        assertEquals("旅行商人莫古力将其分解为 [${game.battleTerm("Cloth")} ×3]。", log("A traveling salesmoogle salvages it into 3x [Cloth]"))
        assertEquals("战斗通关奖励！[力量水晶 ×12]", log("Battle Clear Bonus! [12x Crystal of Vigor]"))
        assertEquals("你获得了 [Unknown Name ×4]", log("You received 4 [Unknown Name]."))
    }

    /** 检查行内装备色段、英文原句以及技能和角色名不误配图标。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun logItemStyles() {
        val game = GameTranslator(translator, battle = true)
        val name = "Legendary Phase Robe of Destruction"
        val equipment = "Fire dropped [$name]"
        val item = requireNotNull(battleLogItem(equipment))
        val context = requireNotNull(logEquipmentContext(equipment, item.name, game))
        assertEquals("Fire掉落了 ", context.before)
        assertEquals("。", context.after)
        val label = equipmentNameText(item.name, translate = game::equipmentTerm)
        assertTrue(label.text, "相位长袍" in label.text)
        val received = requireNotNull(logEquipmentContext("You received a [$name]", name, game))
        assertEquals("你获得了 [", received.before)
        assertEquals("]", received.after)
        val warning = requireNotNull(logEquipmentContext("Your $name is critically damaged, and is unusable until repaired!", name, game))
        assertEquals("你的「", warning.before)
        assertTrue(warning.after, warning.after.startsWith("」已严重损坏"))
        assertEquals(null, battleLogItem("You use Shield Bash."))
        assertEquals(null, battleLogItem("[Mana Potion] casts Fire."))
        assertEquals("Health Gem", battleLogItem("Fire drops a Health Gem power up!")?.name)
        val english = GameTranslator(null)
        val original = requireNotNull(logEquipmentContext("$name dropped [$name]", name, english))
        assertEquals("$name dropped [", original.before)
        assertEquals("]", original.after)
        for (line in listOf("You use Mana Potion.", "Fire dropped [2x Crystal of Vigor]")) {
            val item = requireNotNull(battleLogItem(line))
            assertEquals(line, styledBattleLog(line, item, english, false).text)
            assertTrue(line, styledBattleLog(line, item, game, false).spanStyles.isNotEmpty())
        }
    }

    /** Checks report labels independently of the page opening the summary.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun reportVocabulary() {
        val game = GameTranslator(translator, "https://hentaiverse.org/?s=Character&ss=ch")
        val terms = com.mitahv.mobile.itemSprites.keys + listOf("Soul Fragments", "One-handed", "Two-handed",
            "Dual Wielding", "Staff", "Cloth Armor", "Light Armor", "Heavy Armor", "Elemental", "Divine", "Forbidden",
            "Deprecating", "Supportive", "Attack", "Defend", "Focus", "Spirit Stance", "Flee")
        assertEquals("灵魂碎片", game.battleTerm("Soul Fragment"))
        assertEquals(emptyList<String>(), terms.filter { game.battleTerm(it).any { c -> c in 'a'..'z' } })
    }

    /** Verifies armory labels, composite options, conflict messages and untouched player names.
     * Parameters: none. @return Unit. Callers: JUnit test runner.
     */
    @Test fun armoryTranslations() {
        for (url in listOf("https://hentaiverse.org/?s=Bazaar&ss=am&screen=modify",
            "https://alt.hentaiverse.org/isekai/?screen=modify&ss=am&s=Bazaar&charmslot=2")) {
            val messages = AppMessageTranslator(true, translator.translatorFor(url))
            mapOf("Rename Equipment" to "重命名装备", "Rename My alias" to "重命名 My alias",
                "装备名称：Legendary Cotton Robe of the Elementalist" to "装备名称：Legendary Cotton Robe of the Elementalist",
                "装备名称：Silk Pouch" to "装备名称：Silk Pouch", "Charm Slot 2" to "护符栏 2",
                "Featherweight (Greater) · 100%" to "轻羽 (大型) · 100%",
                "Charm Points: 17 / 56" to "护符点数：17 / 56", "Fire-proof (Lesser) · 10 CP" to "火焰抗性 (小型) · 10 点",
                "No Charm · 0 CP" to "无护符 · 0 点", "Mithril Pouch" to "秘银护符袋(T3)",
                "This charm cannot be attached due to the charm in Slot 1." to "与护符栏 1 的护符冲突",
                "This charm is already attached in Slot 1." to "护符栏 1 已装备该护符",
                "Missing 1x Mithril Charm Pouch" to "还缺 1 个秘银护符袋(T3)",
                "Replace Pouch" to "替换护符袋", "Repair Pouch" to "修理护符袋",
                "Lesser Fire-proof Charm：1x" to "小型火抗护符：1x", "Infusion of Flames：11x" to "火焰魔药：11x",
                "Kevlar Charm Pouch：1x" to "凯夫拉护符袋(T2)：1x",
                "Attach Charm · Charm Slot 2" to "安装护符 · 护符栏 2").forEach { (source, expected) ->
                assertEquals(source, expected, messages.translate(source))
            }
        }
    }

    /** Verifies the armory-specific dictionaries and regional Chinese overrides.
     * Parameters: none. @return Unit. Callers: JUnit test runner.
     */
    @Test fun localizedArmoryActionsAndCharmChoices() {
        val dir = listOf(File("src/main/assets"), File("app/src/main/assets")).first(File::isDirectory)
        val url = "https://hentaiverse.org/?s=Bazaar&ss=am&screen=modify"
        for (locale in listOf("tw", "hk")) {
            val data = JSONObject(File(dir, "terms_$locale.json").readText())
            val region = data.keys().asSequence().associateWith(data::getString)
            val messages = AppMessageTranslator(true, HvTextTranslator(asset, region = region).translatorFor(url), region)
            assertEquals("重新命名裝備", messages.translate("Rename Equipment"))
            assertEquals("護符欄 2", messages.translate("Charm Slot 2"))
            assertEquals("修理護符袋", messages.translate("Repair Pouch"))
        }
        for ((language, label, fire) in listOf(Triple("ja", "装備名を変更", "火耐性 (小)"), Triple("ko", "장비 이름 변경", "화염 저항 (소형)"))) {
            val game = HvTextTranslator(File(dir, "hv_$language.json").readText()).translatorFor(url)
            val messages = AppMessageTranslator(false, game, useLocalizedLabels = true)
            assertEquals(label, messages.translate("Rename Equipment"))
            assertEquals(fire, messages.translate("Fire-proof (Lesser)"))
            assertFalse(messages.translate("Missing 1x Mithril Charm Pouch").contains("Mithril"))
        }
    }

    /** 验证实战中玩家和敌方的状态名称、描述及动态数值随战斗页面语言显示。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun battleEffectDetailsFollowLocaleAndPreserveNumbers() {
        val effects = listOf("encounter", "ring-of-blood").flatMap { name ->
            val page = BattlePageParser.parseBattle(requireNotNull(javaClass.getResource("/battle-active/$name.html")).readText())
            page.playerEffects + page.enemies.flatMap { it.effects }
        }.distinctBy { it.name } + listOf(
            BattleEffect("Shadow Veil",
                "(Scroll) A veil of shadows surround the target, causing monsters to occasionally whiff, and boosting Evade by 25%.", "200"),
            BattleEffect("Spark of Life",
                "(Scroll) Any attack that would normally kill the target leaves it alive with 50% HP. The buff is removed when triggered.", "200"),
            BattleEffect("Absorbing Ward",
                "(Scroll) The next magical attack against the target will be absorbed and partially converted to MP.", "-"),
            BattleEffect("Absorbing Ward",
                "The next magical attack against the target has a chance to be absorbed and partially converted to MP.", "-"),
            BattleEffect("Blessing of the RiddleMaster",
                "You have been blessed by the RiddleMaster. Your attack and magic damage are temporarily increased by 10%.", "1"),
            BattleEffect("Fleeing",
                "You are running away.", "1"),
            BattleEffect("Heartseeker",
                "You are able to see the flow of life in all living beings, increasing your attack damage and crit multiplier by 25%.", "1"),
            BattleEffect("Penetrated Armor (x3)",
                "The armor of this target has been breached, reducing its physical defenses.", "1"),
            BattleEffect("Refreshment",
                "The Spirit Restorative is refreshing your spirit.", "1"),
            BattleEffect("Regeneration",
                "The Health Restorative is regenerating your body.", "1"),
            BattleEffect("Replenishment",
                "The Mana Restorative is replenishing your magic reserves.", "1"),
            BattleEffect("Searing Skin",
                "The skin of the target has been scorched, inhibiting its attack damage. Cold resistance is lowered.", "1"),
        )
        val dir = listOf(File("src/main/assets"), File("app/src/main/assets")).first(File::isDirectory)
        val url = HvRoute.Battle.url(HvWorld.Persistent).toString()
        val haste = "The target has been hastened, increasing its action speed by 12.5%."
        val expected = mapOf(
            "zh" to "目标的行动速度提高 12.5%。",
            "tw" to "目標的行動速度提高 12.5%。",
            "hk" to "目標的行動速度提高 12.5%。",
            "ja" to "対象の行動速度が12.5%上昇します。",
            "ko" to "대상의 행동 속도가 12.5% 증가합니다.",
        )
        val prose = Regex("[A-Za-z]{3,}")
        val numbers = Regex("""\d+(?:\.\d+)?%""")
        for ((locale, translatedHaste) in expected) {
            val region = if (locale == "tw" || locale == "hk") {
                val data = JSONObject(File(dir, "terms_$locale.json").readText())
                data.keys().asSequence().associateWith(data::getString)
            } else emptyMap()
            val language = if (region.isEmpty()) locale else "zh"
            val catalog = HvTextTranslator(File(dir, "hv_$language.json").readText(), region = region)
            val game = GameTranslator(catalog, chinese = language == "zh", region = region).forPage(url, true)
            val scroll = when (locale) {
                "zh" -> "（卷轴）"
                "ja" -> "（巻物）"
                "ko" -> "(스크롤) "
                else -> "（卷軸）"
            }
            assertEquals(translatedHaste, game.translate(haste))
            assertEquals(scroll + translatedHaste, game.translate("(Scroll) $haste"))
            assertEquals("(Scroll) Unknown effect", game.translate("(Scroll) Unknown effect"))
            assertTrue(game.translate("Penetrated Armor (x7)").endsWith("(x7)"))
            for (effect in effects) {
                val name = game.translate(effect.name)
                val description = game.translate(effect.description)
                if (effect.description.startsWith("(Scroll) ")) {
                    assertEquals(scroll + game.translate(effect.description.removePrefix("(Scroll) ")), description)
                }
                assertFalse("$locale: $name", name.isBlank() || prose.containsMatchIn(name))
                assertFalse("$locale: $name: $description", description.isBlank() || prose.containsMatchIn(description))
                assertEquals(numbers.findAll(effect.description).map { it.value }.toList(),
                    numbers.findAll(description).map { it.value }.toList())
            }
        }
        assertEquals(haste, GameTranslator(null).forPage(url, true).translate(haste))
    }

    private val asset by lazy {
        sequenceOf(File("src/main/assets/hv_zh.json"), File("app/src/main/assets/hv_zh.json"))
            .first { it.isFile }.readText()
    }
    private val translator by lazy { HvTextTranslator(asset) }
    private fun page(section: String, subsection: String) =
        translator.translatorFor("https://hentaiverse.org/?s=$section&ss=$subsection")

    /**
     * Exercises battle entry messages through the same parser and message translator as the screen.
     * Parameters: none.
     * @return Unit. Checks both fonts, token counts, cooldowns, tower values and rewards.
     * Callers: JUnit test runner.
     */
    @Test fun battleEntryMessagesTranslateAsCompleteFields() {
        val rb = AppMessageTranslator(true, page("Battle", "rb"))
        for ((fixture, count) in listOf("rb" to "188", "rb-low-level" to "0")) {
            val html = requireNotNull(javaClass.getResource("/battle-modes/$fixture.html")).readText()
            val data = BattleModesParser.parse(html, HvRoute.RingOfBlood, HvWorld.Persistent) as BattleModesPage.RingOfBlood
            assertEquals("你有 $count 枚鲜血令牌。", rb.translate(data.tokenBalance))
            if (data.challenges.isNotEmpty()) {
                assertEquals("1 枚鲜血令牌", rb.translate(data.challenges.first().entryCost))
                assertEquals("冷却剩余 4 小时 25 分钟", rb.translate(data.challenges.single { it.status.startsWith("Cooldown") }.status))
            }
        }
        assertEquals("你有 5 枚鲜血令牌。", rb.translate("YOU HAVE 5 TOKENS OF BLOOD."))
        assertEquals("你有 1 枚鲜血令牌。", rb.translate("You have 1 token of blood."))
        assertEquals("你有 1,234 枚鲜血令牌。", rb.translate("You have 1,234 tokens of blood."))
        val tower = page("Battle", "tw")
        assertEquals("第 21 名", tower("21st"))
        assertEquals("第 36 层（45 回合）", tower("36 (45 Rounds)"))
        val grindfest = page("Battle", "gr")
        val rules = requireNotNull(javaClass.getResource("/battle-modes/gr.html")).readText()
        val data = BattleModesParser.parse(rules, HvRoute.GrindFest, HvWorld.Persistent) as BattleModesPage.GrindFest
        assertEquals("通关可获得少量 Credits。", grindfest(data.rules.last()))
        assertEquals("最多 1000 场", grindfest("1000 rounds"))
        assertEquals("体力消耗 1", grindfest("1 Stamina"))
        val itemWorld = page("Battle", "iw")
        assertEquals("道具界等级 7", itemWorld("World Level 7"))
        assertEquals("11 场 · 彩虹小马", itemWorld("11 rounds · PFUDOR"))
    }

    @Test fun selectedUserscriptIsTheOnlyImportedGameCatalog() {
        val metadata = JSONObject(asset)
        assertEquals("HentaiVerse-Chinese.user.js", metadata.getString("source"))
        assertEquals("2026.12.09.4", metadata.getString("version"))
        assertEquals("MIT", metadata.getString("license"))
        assertEquals(0, metadata.getJSONObject("extraction").getJSONArray("skippedDynamicExpressions").length())
        assertEquals("永久区", translator.translate("Persistent"))
        assertEquals("生命饮剂", translator.translate("Health Draught"))
        assertEquals("已完全升级", translator.translate("Fully Upgraded"))
        assertEquals("Credits", translator.translate("credits"))
        assertEquals("Credits", translator.translate("Credit"))
        assertEquals("你获得 1,234 Credits！", translator.battleLogTranslatorFor()("You gain 1,234 Credits!"))
    }

    /** 验证图库服务端原文的翻译、适用页面及游戏道具词条。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun galleryCatalogTranslatesPerksExchangeAndLedgerFields() {
        val json = sequenceOf(File("src/main/assets/gallery_zh.json"), File("app/src/main/assets/gallery_zh.json"))
            .first { it.isFile }.readText()
        val gallery = HvTextTranslator(json, translator::translate)
        val perks = gallery.translatorFor("https://e-hentai.org/hathperks.php")
        assertEquals("双重守护精灵 IX", perks("Dæmon Duality IX"))
        assertEquals("让广告消失。 捐赠 $20 免费解锁", perks("Makes ads be gone. Free with a $20 donation."))
        assertTrue(perks("Unlocks the Multi-Page Viewer function on E-Hentai Galleries. This allows you to view all images from a gallery on one page. (demo)").endsWith("（演示）"))
        val exchange = gallery.translatorFor("https://e-hentai.org/exchange.php?t=hath")
        assertEquals("可用：4,500 Credits", exchange("Available: 4,500 Credits"))
        assertEquals("Credits 不足", exchange("Insufficient credits"))
        val ledger = gallery.translatorFor("https://e-hentai.org/logs.php?t=credits&page=1")
        assertEquals("取消训练「囤积者」退款", ledger("Training Refund: Cancelled Pack Rat"))
        assertEquals("购买了 3 份「废布料」", ledger("""Purchased 3 "Scrap Cloth"""".trim()))
        assertEquals("支付邮件 #42 的货到付款金额", ledger("CoD paid for message #42"))
        assertEquals("从邮件 #43 取出 Credits", ledger("Removed credits from message 43"))
        assertEquals("Ads-Be-Gone", ledger("Ads-Be-Gone"))
    }

    @Test fun phrasesAndCompoundAffixesUseSourceTermsWithoutRewritingLongerWords() {
        val character = page("Character", "ch")
        assertEquals("Fire fireball fireproof", character("Fire fireball fireproof"))
        assertEquals("攻击暴击伤害", character("Attack Crit Damage"))
        val equipment = page("Character", "eq")
        assertTrue(equipment("Legendary Ethereal Rapier of Slaughter").contains("西洋剑"))
        assertFalse(equipment("Legendary Leather Boots of the Wind-waker").contains("-waker"))
        assertFalse(equipment("Legendary Ethereal Rapier of Slaughter").contains("<span"))
    }

    /**
     * Checks the skill destination label before and after entering a tree in either world.
     * Parameters: none.
     * @return Unit. Asserts the observed Chinese labels and skill point terminology.
     * Callers: JUnit test runner.
     */
    @Test fun abilitiesKeepTheirNameAcrossPagesAndWorlds() {
        for (base in listOf("https://hentaiverse.org/", "https://alt.hentaiverse.org/isekai/")) {
            val fromCharacter = translator.translatorFor("${base}?s=Character&ss=ch")
            val inTree = translator.translatorFor("${base}?s=Character&ss=ab&tree=general")
            assertEquals("技能", fromCharacter("Abilities"))
            assertEquals("技能", inTree("Abilities"))
            assertEquals("技能点", inTree("Ability Points"))
        }
    }

    @Test fun sameTermRespectsPageScopeAndCompiledDictionariesAreReused() {
        assertEquals("迅捷", page("Bazaar", "ml")("Swiftness"))
        assertEquals("攻击速度", page("Bazaar", "am")("Swiftness"))
        assertEquals("已存在此名字怪物", page("Bazaar", "ml")("A monster with that name already exists."))
        assertSame(page("Bazaar", "am"), page("Bazaar", "am"))
    }

    @Test fun fragmentMatchingKeepsLongestPhrasesBoundariesAndWhitespace() {
        val local = HvTextTranslator("""{"groups":[{"rules":[
            {"text":"Fire","value":"F"},{"text":"Fire Shield","value":"FS"},
            {"text":" of Ice","value":"+I"},{"text":"[Ice]","value":"IC"},
            {"text":"❌ the ","value":"X"},{"text":"Level ","value":"L"},
            {"text":"Anti-","value":"A"},{"text":"Anti-Block","value":"AB"}
        ]}]}""")
        assertEquals("FS+I / IC", local.translate("FIRE\tShield   of Ice / [Ice]"))
        assertEquals("fire-proof _fire fire2 Fire", local.translate("fire-proof _fire fire2 Fire"))
        assertEquals("XL7", local.translate("❌ the Level   7"))
        assertEquals("Anti-Block Anti-Block-ext", local.translate("Anti-Block Anti-Block-ext"))
    }

    @Test fun unknownProseRollsBackPartialPhrasesAndPartialPatternsAcrossPages() {
        for ((section, tab) in listOf("Bazaar" to "ml", "Bazaar" to "am", "Character" to "ab", "Battle" to "ar")) {
            val translate = page(section, tab)
            assertEquals("已满级", translate("At max level"))
            assertEquals("已满级", translate("At Maximum Level."))
            for (source in listOf("Uncatalogued max threshold", "An uncatalogued Power 80 modifier")) {
                assertEquals(source, translate(source))
            }
        }
    }

    @Test fun everyCapturedMonsterUpgradeTooltipHasACompleteChineseTranslation() {
        val messages = AppMessageTranslator(true, page("Bazaar", "ml"))
        val tooltips = listOf("slot", "unnamed-slot", "unnamed-nameable").flatMap { fixture ->
            val html = requireNotNull(javaClass.getResource("/monster-lab/$fixture.html")).readText()
            Jsoup.parse(html).select("img[onmouseover]").mapNotNull { image ->
                val handler = image.attr("onmouseover")
                if (!handler.startsWith("show_upgrade_text('")) null
                else Jsoup.parseBodyFragment(handler.substringAfter("show_upgrade_text('").substringBeforeLast("')")).text()
            }
        }.distinct()
        assertTrue("Missing max-level fixture", "At max level" in tooltips)
        assertTrue(tooltips.any { it.startsWith("Next upgrade") })
        tooltips.forEach { source ->
            val display = messages.translate(source)
            assertFalse("$source -> $display", Regex("[A-Za-z]").containsMatchIn(display))
            val numbers = Regex("[0-9,]+")
            assertEquals(source, numbers.findAll(source).map { it.value }.toList(), numbers.findAll(display).map { it.value }.toList())
        }
    }

    @Test fun equipmentUsesPlainSourceTermsWhileOriginalNamesKeepTheirSymbols() {
        val equipment = page("Character", "eq")
        val cases = mapOf(
            "Main Hand" to "主手", "Off Hand" to "副手", "Body" to "身体",
            "Hands" to "手部", "Legs" to "腿部", "Feet" to "足部",
            "Legendary" to "传奇", "Peerless" to "无双",
            "Shortsword" to "短剑", "Staff" to "法杖",
            "Helmet" to "头盔", "Gloves" to "手套", "Boots" to "靴子",
        )
        cases.forEach { (source, expected) -> assertEquals(source, expected, equipment(source)) }
        assertEquals("🌟 自定义之刃 🗡️", equipment("🌟 自定义之刃 🗡️"))
        val battle = translator.battleLogTranslatorFor("https://hentaiverse.org/")
        assertEquals("击败了 Fire 🛡️ and Power。", battle("Fire 🛡️ and Power has been defeated."))
        val messages = AppMessageTranslator(chinese = true, gameTranslate = equipment)
        assertEquals("装备名称：🌟 Custom Staff 🗡️", messages.translate("装备名称：🌟 Custom Staff 🗡️"))
    }

    @Test fun originalEquipmentEnergyFieldsKeepUnavailableValuesIntact() {
        val fixtures = listOf("armory/upgrade-unbound.html", "lottery/past-weapon.html", "lottery/past-armor.html", "battle-modes/iw.html")
        fixtures.forEach { path ->
            val html = requireNotNull(javaClass.getResource("/$path")).readText()
            val energy = Jsoup.parse(html).select(".eqr span").map { it.text() }.first { it == "Energy: N/A" }
            listOf("Character" to "eq", "Bazaar" to "am", "Bazaar" to "lt", "Bazaar" to "la", "Battle" to "iw").forEach { (section, subsection) ->
                assertEquals("$path on $section/$subsection", "能量: 不适用", page(section, subsection)(energy))
            }
        }
        val equipment = page("Character", "eq")
        assertEquals("不适用", equipment("N/A"))
        assertEquals("能量: 104%", equipment("Energy: 104%"))
        assertEquals("N/ABC 0xA 0xD 1.0E-3 20 s", equipment("N/ABC 0xA 0xD 1.0E-3 20 s"))
    }

    @Test fun equipmentUsesOneTranslationAcrossPagesAndLootMessages() {
        val name = "Peerless Arctic Willow Staff of Destruction"
        val expected = "无双 极寒 柳木法杖 毁灭"
        for ((section, tab) in listOf("Character" to "eq", "Bazaar" to "am", "Battle" to "iw", "Bazaar" to "lt")) {
            assertEquals("$section/$tab", expected, page(section, tab)(name))
            assertEquals("传奇 皮革靴子 驭风者", page(section, tab)("Legendary Leather Boots of the Wind-waker"))
        }
        assertTrue(translator.battleLogTranslatorFor()("You received a [$name]").contains("[$expected]"))
        val confirmation = AppMessageTranslator(true, page("Bazaar", "am"))
        assertEquals("牺牲装备：$expected\n正文：$name", confirmation.translate("牺牲装备：$name\n正文：$name"))
    }

    @Test fun attributeInitialsOnlyTranslateWholeEquipmentLabels() {
        val equipment = page("Character", "eq")
        val initials = mapOf("S" to "力", "D" to "灵", "A" to "敏", "E" to "体", "I" to "智", "W" to "慧")
        initials.forEach { (source, expected) ->
            assertEquals(expected, equipment(source))
            assertEquals(source.lowercase(), equipment(source.lowercase()))
            assertEquals(source, page("Character", "ab")(source))
            assertEquals(source, page("Bazaar", "mm")(source))
        }
        assertEquals("I need a socket.", equipment("I need a socket."))
        assertEquals("3 技能点", page("Character", "ab")("3 AP"))
        val battle = translator.battleLogTranslatorFor("https://hentaiverse.org/")
        assertEquals("击败了 A N/A I。", battle("A N/A I has been defeated."))
        val messages = AppMessageTranslator(chinese = true, gameTranslate = equipment)
        assertEquals("装备名称：A N/A I", messages.translate("装备名称：A N/A I"))
    }

    @Test fun settingsAutoSellAndSalvageOptionsTranslateTheirQualityCapture() {
        val html = requireNotNull(javaClass.getResource("/character-sections/settings.html")).readText()
        val options = Jsoup.parse(html).select("#settings_autosalvage option").map { it.text() }.distinct()
        val qualities = mapOf("Crude" to "粗糙", "Fair" to "普通", "Average" to "中等", "Superior" to "上等",
            "Exquisite" to "精良", "Magnificent" to "史诗", "Legendary" to "传奇")
        val settings = page("Character", "se")
        for ((action, translatedAction) in mapOf("Sell" to "自动出售", "Salvage" to "自动分解")) {
            qualities.forEach { (quality, translatedQuality) ->
                val label = "$action $quality"
                assertTrue("Missing source option: $label", label in options)
                assertEquals("$translatedAction $translatedQuality 或更低品质", settings(label))
            }
        }
        assertEquals("不自动出售", settings("No Auto-Sell"))
        assertEquals("不自动分解", settings("No Auto-Salvage"))
    }

    @Test fun lotteryHistoryLabelsAndOrdinalDatesUseSelectedUserscriptTerms() {
        for (host in listOf("hentaiverse.org", "alt.hentaiverse.org")) {
            for (subsection in listOf("lt", "la")) {
                val lottery = translator.translatorFor("https://$host/?s=Bazaar&ss=$subsection&lottery=4817")
                assertEquals("装备中奖者", lottery("Equip Winner"))
                assertEquals("核心中奖者", lottery("Core Winner"))
                assertEquals("获奖者", lottery("Winner"))
                assertEquals("二等奖", lottery("2nd Prize"))
                assertEquals("三等奖", lottery("3rd Prize"))
                assertEquals("四等奖", lottery("4th Prize"))
                assertEquals("五等奖", lottery("5th Prize"))
                assertEquals("本期彩票", lottery("Current Drawing"))
                assertEquals("本期彩票售卖已结束", lottery("Today's ticket sale is closed."))
                assertEquals("一等奖 · 11 月 21 日", lottery("Grand Prize for November 21st:"))
                assertEquals("一等奖 · 12 月 31 日", lottery("Grand Prize for December 31st:"))
            }
        }
    }

    @Test fun battleCapturesKeepPlayerNamesWhileTranslatingTypedGameTerms() {
        val battle = translator.battleLogTranslatorFor("https://alt.hentaiverse.org/isekai/")
        val hit = battle("You hit Fire and Power, causing 123 points of Fire damage.")
        assertTrue(hit, hit.contains("Fire and Power"))
        assertTrue(hit, hit.contains("火焰"))
        assertFalse(hit, hit.contains("points of"))
        assertEquals("击败了 Fire and Power。", battle("Fire and Power has been defeated."))
        assertEquals("你施放了 治疗术。", battle("You cast Cure."))
        assertEquals("Fire and Power 送来了礼物！", page("Bazaar", "ml")("Fire and Power brought you a gift!"))
    }

    /** Checks both repair warnings on both worlds, including a custom name that must stay intact.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun equipmentConditionWarningsInBattleLog() {
        for (url in listOf("https://hentaiverse.org/", "https://alt.hentaiverse.org/isekai/")) {
            val log = translator.battleLogTranslatorFor(url)
            assertEquals("你的「上等 动力盔甲 杀戮」已严重损坏，修复前无法使用！",
                log("Your Superior Power Armor of Slaughter is critically damaged, and is unusable until repaired!"))
            assertEquals("你的「My Custom Shield」已受损，请尽快修理。",
                log("Your My Custom Shield is damaged, and should be repaired soon."))
        }
    }

    @Test fun nativeBattleEventsPreserveNamesAndTranslateTheirSourceRendererTemplates() {
        val battle = translator.battleLogTranslatorFor("https://hentaiverse.org/")
        assertEquals("你施放了 治疗术，为 Fire and Power 恢复了 100 点生命。",
            battle("You cast Cure, healing Fire and Power for 100 points of health."))
        assertEquals("已扫描 Fire and Power", battle("Scanning Fire and Power"))
        assertEquals("Fire and Power从混乱中脱离。", battle("Fire and Power got knocked out of confuse."))
        assertEquals("你恢复了 80 点魔力。", battle("You recover 80 MP."))
        val unknown = "Fire and Power invents a new move with Cure."
        assertEquals(unknown, battle(unknown))
        assertEquals("Fire and Power施放了 Fire Power。", battle("Fire and Power casts Fire Power."))
        val powerup = battle("Fire and Power drops a Health Gem powerup!")
        assertTrue(powerup, powerup.contains("Fire and Power"))
        assertTrue(powerup, powerup.contains("生命宝石"))
        val resisted = battle("Fire and Power was blasted for 200 Fire damage. (25% resisted)")
        assertTrue(resisted, resisted.contains("Fire and Power"))
        assertTrue(resisted, resisted.contains("抵抗 25%"))
    }

    @Test fun battleItemLabelsAndGroupsUseTheBattleScopedDictionary() {
        val battle = translator.translatorFor("https://hentaiverse.org/?s=Battle&ss=ar", battle = true)
        assertEquals("生命药水", battle("Health Potion"))
        assertEquals("风暴魔药", battle("Infusion of Storms"))
        assertEquals("神之卷轴", battle("Scroll of the Gods"))
        assertEquals("道具", battle("Items"))
        assertEquals("卷轴", battle("Scrolls"))
        assertEquals("魔药", battle("Infusions"))
    }

    @Test fun battleSpiritResourceDoesNotInheritTheStanceLabel() {
        val battle = translator.translatorFor("https://hentaiverse.org/?s=Battle&ss=ar", battle = true)
        assertEquals("灵力", battle("Spirit"))
        assertEquals("灵力", battle("spirit"))
        assertEquals("灵动架势", battle("Spirit Stance"))
    }

    @Test fun staticTemplateCallbacksTranslateItemsAndKeepPersonaNamesLiteral() {
        val bazaar = page("Bazaar", "is")
        val purchase = bazaar("Are you sure you wish to purchase 2 Health Potion for 300 credits ?")
        assertTrue(purchase, purchase.contains("生命药水"))
        assertTrue(purchase, purchase.contains("300 Credits"))
        assertFalse(purchase, purchase.contains("Health Potion"))
        val persona = "Fire and Power"
        val original = "Are you sure you wish to create a new persona with the same attribute, slot, equipment and ability assignments as \"$persona\"? This action is irreversible, and created personas cannot be deleted."
        val translated = page("Character", "ch")(original)
        assertTrue(translated, translated.contains(persona))
        assertTrue(translated, translated.startsWith("是否确认创建"))
    }
}
