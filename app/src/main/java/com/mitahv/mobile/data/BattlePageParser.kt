package com.mitahv.mobile.data

import com.mitahv.mobile.model.ArenaChallenge
import com.mitahv.mobile.model.ArenaPage
import com.mitahv.mobile.model.BattleAction
import com.mitahv.mobile.model.BattleActionOption
import com.mitahv.mobile.model.BattleItemText
import com.mitahv.mobile.model.BattleEnemy
import com.mitahv.mobile.model.BattlePage
import com.mitahv.mobile.model.BattleRoundFacts
import com.mitahv.mobile.model.monsterEffectHistory
import com.mitahv.mobile.model.BattleScene
import com.mitahv.mobile.model.BattleVital
import com.mitahv.mobile.model.BattleEffect
import com.mitahv.mobile.model.BattleControl
import com.mitahv.mobile.model.BattleContinuation
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvWorld
import com.mitahv.mobile.model.NativeAction
import okhttp3.HttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.select.Selector
import org.json.JSONObject

internal object BattlePageParser {
    // 仅用于与服务器整页刷新对齐，不限制本场可查看、导出的日志条数。
    const val LOG_WINDOW = 100

    private val difficultyReadout = Regex("""\b(Normal|Hard|Nightmare|Hell|Nintendo|IWBTH|PFUDOR)\s+Lv\.""")
    fun isBattlePage(html: String): Boolean = isBattlePage(Jsoup.parse(html))

    fun isBattlePage(document: Document): Boolean = document.selectFirst("#battle_main") != null

    fun parseArena(html: String): ArenaPage = parseArena(Jsoup.parse(html))

    fun parseArena(document: Document): ArenaPage {
        val table = requireNotNull(document.selectFirst("#arena_list")) {
            "Arena challenge list was not found"
        }
        val postToken = requireNotNull(
            document.selectFirst("#initform input[name=postoken]")?.attr("value")?.takeIf(String::isNotBlank),
        ) { "Arena form token was not found" }

        val rows = table.select("tbody > tr").mapNotNull { row ->
            val cells = row.children().filter { it.tagName() == "td" }
            if (cells.size < 6 || cells.take(5).any { (it.attr("colspan").toIntOrNull() ?: 1) > 1 }) return@mapNotNull null
            val name = cells[0].hvText(title = true).takeIf(String::isNotBlank) ?: return@mapNotNull null
            val startControl = row.select("img[onclick]").firstOrNull {
                !it.hasAttr("disabled") && !it.attr("aria-disabled").equals("true", true) &&
                    !it.attr("src").substringBefore('?').endsWith("_d.png") &&
                    INIT_BATTLE_ID.matches(it.attr("onclick"))
            }
            val id = startControl?.attr("onclick")?.let(INIT_BATTLE_ID::matchEntire)?.groupValues?.get(1)?.toIntOrNull()
            val combinedStatus = cells.getOrNull(5)?.takeIf {
                (it.attr("colspan").toIntOrNull() ?: 1) > 1
            }
            ArenaChallenge(
                id = id,
                name = name,
                highestClear = cells[1].hvText(),
                minimumLevel = cells[2].hvText(),
                rounds = cells[3].hvText(),
                experienceMultiplier = cells[4].hvText(),
                entryCost = if (combinedStatus == null) cells.getOrNull(5).hvText() else "",
                clearBonus = if (combinedStatus == null) cells.getOrNull(6).hvText() else "",
                availabilityInfo = combinedStatus.hvText(),
                available = id != null,
            )
        }
        return ArenaPage(postToken, rows, if (rows.isEmpty()) arenaListEmptyMessage(table) else "")
    }

    fun parseBattle(
        html: String,
        supplementalScripts: List<String> = emptyList(),
        world: HvWorld = HvWorld.Persistent,
        currentUrl: HttpUrl = HvRoute.Battle.url(world),
    ): BattlePage = parseBattle(Jsoup.parse(html), supplementalScripts, world, currentUrl)

    /** Parses cooldowns for the current round and preserves the full grouped log for the journal.
     * @param document Document containing the battlefield. @param supplementalScripts List<String> with item descriptions.
     * @param world HvWorld being played. @param currentUrl HttpUrl used to resolve navigation.
     * @return BattlePage with chronological log groups. Callers: parseBattle(String), MainActivity.kt:parseLoadedPage.
     */
    fun parseBattle(document: Document,
        supplementalScripts: List<String> = emptyList(), world: HvWorld = HvWorld.Persistent,
        currentUrl: HttpUrl = HvRoute.Battle.url(world)): BattlePage {
        require(document.selectFirst("#battle_main") != null) { "Active battle page was not found" }
        val scripts = document.select("script").joinToString("\n") { it.data() }
        val itemCatalog = HvScriptObjectParser.parse(scripts + "\n" + supplementalScripts.joinToString("\n"), "dynjs_itemc")
        val itemText = itemCatalog?.let { catalog ->
            catalog.keys().asSequence().associateWith { id ->
                val info = catalog.optJSONObject(id)
                BattleItemText(info?.optString("n").orEmpty(), info?.optString("q").orEmpty())
            }
        }.orEmpty()
        val token = requireNotNull(BATTLE_TOKEN.find(scripts)?.groupValues?.get(1)) {
            "Active battle token was not found"
        }

        val completion = document.selectFirst("#pane_completion")

        val logCells = document.select("#textlog tr > td")
        val log = logCells.map { if (it.hasClass("tls")) "" else it.hvText() }
        var round = BattleRoundFacts()
        val fullLogGroups = mutableListOf<List<String>>()
        var group = mutableListOf<String>()
        for (index in log.indices.reversed()) {
            if (logCells[index].hasClass("tls")) {
                if (group.isNotEmpty()) fullLogGroups.add(group)
                group = mutableListOf()
            } else if (log[index].isNotBlank()) group.add(log[index])
        }
        if (group.isNotEmpty()) fullLogGroups.add(group)
        val messages = log.filter(String::isNotBlank)
        val skills = groupedActions(document.selectFirst("#table_skills")).ifEmpty { document.select("#pane_skill .btsd").mapNotNull(::actionOption) }
        val spells = groupedActions(document.selectFirst("#table_magic")).ifEmpty { document.select("#pane_magic .btsd").mapNotNull(::actionOption) }
        val shortcuts = document.select("#quickbar > div").mapNotNull(::actionOption)
        val items = items(document, itemText)
        for (turn in fullLogGroups) round = round.observe(turn.asReversed())
        val cooldowns = BattleCooldowns.observe(emptyMap(), fullLogGroups.currentRoundTurns(), skills, spells, shortcuts, items)
        val monsters = enemies(document.getElementById("pane_monster")).withSpawnNames(round)
        return BattlePage(
            token = token, world = world, playerLevel = document.hvPlayerLevel(),
            playerVitals = vitals(document.selectFirst("#pane_vitals")),
            enemies = monsters,
            monsterEffects = monsterEffectHistory(emptyMap(), monsters, fullLogGroups.lastOrNull().orEmpty().asReversed()),
            quickActions = shortcuts,
            skills = skills,
            spells = spells,
            remainingCooldowns = BattleCooldowns.withoutReady(cooldowns, skills, spells, shortcuts, items),
            items = items,
            log = messages,
            round = round,
            scene = BattleScene.fromLog(messages),
            difficulty = difficultyReadout.find(document.selectFirst("#level_readout").hvText())?.groupValues?.get(1),
            completion = completion.hvText(),
            experienceBarWidth = document.selectFirst("#expbar")?.let(::barWidth) ?: 0f,
            playerEffects = effects(document.selectFirst("#pane_effects")),
            controls = controls(document),
            isComplete = completion?.let { it.attr("data-obelisk-complete") == "true" || it.html().isNotBlank() } == true,
            completionControl = completion?.let { continuation(it, world, currentUrl) },
            completionLines = completion?.select("#btcp > div")?.map { it.hvText() }
                .orEmpty().filter(String::isNotBlank).ifEmpty { listOfNotNull(completion.hvText().takeIf(String::isNotBlank)) },
            itemText = itemText,
        ).also { it.logTurns = fullLogGroups }
    }

    /** Reads the current bar widths and readouts in either battle layout.
     * @param vitalPane Element? containing player bars and readouts.
     * @return List<BattleVital> in display order. Callers: parseBattle and parseActionResponse.
     */
    private fun vitals(vitalPane: Element?): List<BattleVital> {
        if (vitalPane == null) return emptyList()
        val utilitarianVitals = vitalPane.getElementById("dvbh") != null
        val vitalPrefix = if (utilitarianVitals) "d" else ""
        val health = vitalPane.selectFirst(if (utilitarianVitals) DENSE_HEALTH else STANDARD_HEALTH)
        val resourceWidth = if (utilitarianVitals) 414f else 207f

        /** Pairs a readout with its bar, retaining missing measurements.
         * @param name String stat name. @param readout Element? containing the numeric value.
         * @param bar String bar ID. @param fullWidth Float width of a full bar in pixels.
         * @return BattleVital? when a readout exists. Callers: vitals.
         */
        fun vital(name: String, readout: Element?, bar: String, fullWidth: Float): BattleVital? {
            if (readout == null) return null
            val width = vitalPane.getElementById(bar)?.selectFirst(BAR_IMAGE)?.let(::measuredWidth)
            return BattleVital(name, readout.hvText(), ((width ?: 0f) / fullWidth).coerceIn(0f, 1f), measured = width != null)
        }
        return listOfNotNull(
            vital("Health", health, "${vitalPrefix}vbh", if (utilitarianVitals) 414f else 496f),
            vital("Mana", vitalPane.getElementById("${vitalPrefix}vrm"), "${vitalPrefix}vbm", resourceWidth),
            vital("Spirit", vitalPane.getElementById("${vitalPrefix}vrs"), "${vitalPrefix}vbs", resourceWidth),
            vital("Overcharge", vitalPane.getElementById("dvrc"), "dvbc", 414f)
                ?: if (!utilitarianVitals) standardOvercharge(vitalPane) else null,
        )
    }

    /**
     * Reads target slots, their optional border colors and the visible spelling of sprite names.
     * @param pane Monster pane [Element], or null if absent.
     * @return List of [BattleEnemy] in server order.
     * Callers: BattlePageParser.kt:parseBattle, parseActionResponse.
     */
    private fun enemies(pane: Element?): List<BattleEnemy> {
        if (pane == null) return emptyList()
        return pane.children().mapNotNull { enemy ->
            // The tenth monster uses shortcut 0, but its action and spawn log both use target 10.
            val id = enemy.id()
            if (!id.startsWith("mkey_")) return@mapNotNull null
            val shortcut = id.substring(5).toIntOrNull() ?: return@mapNotNull null
            val target = if (shortcut == 0) 10 else shortcut
            // Collect the first occurrence of each field in a single walk of the slot.
            var level: Element? = null
            var label: Element? = null
            var status: Element? = null
            var healthBar: Element? = null
            var magicBar: Element? = null
            var spiritBar: Element? = null
            for (node in enemy) {
                if (level == null && node.hasClass("btm2")) level = node
                if (label == null && node.hasClass("btm3")) label = node
                if (status == null && node.hasClass("btm6")) status = node
                if (node.tagName() != "img" || !node.hasAttr("alt")) continue
                var parent = node.parent()
                while (parent != null && !parent.hasClass("chbd")) {
                    parent = if (parent === enemy) null else parent.parent()
                }
                if (parent == null) continue
                when (node.attr("alt").trim { it <= ' ' }.lowercase()) {
                    "health" -> if (healthBar == null) healthBar = node
                    "magic" -> if (magicBar == null) magicBar = node
                    "spirit" -> if (spiritBar == null) spiritBar = node
                }
            }
            val health = healthBar?.let(::monsterFraction)
            val name = label.hvText(title = true)
            BattleEnemy(
                target = target,
                name = name,
                bitmapName = name.takeIf { it.isNotEmpty() && label?.text().isNullOrBlank() },
                level = level.hvText(),
                healthFraction = health ?: 0f, healthMeasured = health != null,
                magicFraction = magicBar?.let(::monsterFraction), spiritFraction = spiritBar?.let(::monsterFraction),
                effects = effects(status),
                borderRgb = ENEMY_BORDER.find(enemy.attr("style"))?.groupValues?.get(1)?.toInt(16),
                targetable = enabled(enemy) && COMMIT_TARGET.find(enemy.attr("onclick"))?.groupValues?.get(1)?.toIntOrNull() == target,
            )
        }
    }

    /** Reads one monster resource bar without treating missing measurements as zero.
     * @param bar Image [Element] from the resource strip.
     * @return Float fraction or null if unmeasured. Callers: BattlePageParser.enemies.
     */
    private fun monsterFraction(bar: Element): Float? = measuredWidth(bar)?.let { (it / 120f).coerceIn(0f, 1f) }

    /**
     * Restores a sprite name from the matching spawn in the same target slot and round.
     * @receiver Parsed enemies in the current monster pane.
     * @param round [BattleRoundFacts] observed up to and including the current response.
     * @return List of [BattleEnemy] with the names used by the battle log.
     * Callers: BattlePageParser.kt:parseBattle, parseActionResponse.
     */
    private fun List<BattleEnemy>.withSpawnNames(round: BattleRoundFacts) = map { enemy ->
        val bitmap = enemy.bitmapName ?: return@map enemy
        val name = round.monsterNamesByTarget[enemy.target]?.takeIf { it.equals(bitmap, ignoreCase = true) } ?: bitmap
        if (name == enemy.name) enemy else enemy.copy(name = name)
    }

    private fun items(root: Element, itemText: Map<String, BattleItemText>) = root.select("#pane_item .bti3 > div, #pane_item [id^=ikey_]").mapNotNull { item ->
        val itemId = BattleTooltipParser.arguments(item.attr("onmouseover"), "set_infopane_item")?.firstOrNull()
        val metadata = itemId?.let(itemText::get)
        actionOption(item)?.let { option -> option.copy(
            itemId = itemId?.toIntOrNull(),
            name = metadata?.name?.takeIf(String::isNotBlank) ?: option.name,
            description = metadata?.descriptionHtml?.let(::fragmentText).orEmpty(),
            group = item.closest(".bti1")?.selectFirst(".bti2").hvText().let {
            when { it.startsWith("S") -> "Scrolls"; it.startsWith("N") -> "Infusions"; else -> "Items" }
        }) }
    }

    private fun controls(root: Element) = root.select("#pane_action [id^=ckey_]").mapNotNull { control ->
        val mode = control.id().substringAfter("ckey_")
        if (mode !in CONTROL_MODES) return@mapNotNull null
        BattleControl(mode, enabled(control) && CONTROL_ACTION.find(control.attr("onclick"))?.groupValues?.get(1) == mode,
            control.attr("src").substringBefore('?').let { it.endsWith("_s.png") || (mode == "spirit" && it.endsWith("spirit_a.png")) })
    }

    private fun continuation(container: Element, world: HvWorld, currentUrl: HttpUrl): BattleContinuation? {
        val control = container.select("#btcp[onclick]").singleOrNull()?.takeIf(::enabled) ?: return null
        val handler = control.attr("onclick")
        if (CONTINUE_BATTLE.matches(handler)) return BattleContinuation(label = "下一轮")
        val target = if (GRINDFEST_RETURN.matches(handler)) {
            // hvc.js: common.goto_grindfest() assigns MAIN_URL + "?s=Battle&ss=gr".
            "?s=Battle&ss=gr"
        } else {
            val location = FINISH_BATTLE.matchEntire(handler) ?: return null
            location.groupValues[2].also {
                if (location.groupValues[1].single() in it || '\\' in it || "\${" in it) return null
            }
        }
        val url = currentUrl.resolve(target)?.takeIf { world.containsUrl(it) } ?: return null
        if (url.queryParameterValues("s").size != 1 || url.queryParameterValues("ss").size != 1) return null
        val route = HvRoute.entries.firstOrNull {
            it.section == url.queryParameter("s") && it.subsection == url.queryParameter("ss") && it.isAvailableIn(world)
        } ?: return null
        return BattleContinuation(
            label = "结束战斗",
            action = NativeAction(url = url, method = "GET", label = "结束战斗"),
            destination = route,
        )
    }

    fun mergeActionResponse(currentHtml: String, response: JSONObject): String {
        val document = Jsoup.parse(currentHtml)
        applyActionResponse(document, response)
        return document.outerHtml()
    }

    /** Applies the supplied combat panes, advances cooldowns per action and retains only new lines for the journal.
     * @param current BattlePage before the action. @param response JSONObject returned by the server.
     * @param world HvWorld being played. @param currentUrl HttpUrl for navigation. @param submitted BattleAction? sent by the client.
     * @return BattlePage? updated battle, null if no update exists. Callers: MainActivity.kt:submitBattleAction, parser tests.
     */
    fun parseActionResponse(
        current: BattlePage, response: JSONObject, world: HvWorld, currentUrl: HttpUrl, submitted: BattleAction? = null,
    ): BattlePage? {
        if (!hasActionUpdate(response)) return null
        val paneHtml = current.parsedPaneHtml.toMutableMap()
        fun changedPane(id: String, tag: String = "div"): Element? {
            if (!response.has(id)) return null
            val html = response.getString(id)
            if (paneHtml[id] == html) return null
            paneHtml[id] = html
            return Element(tag).id(id).html(html)
        }

        // The presence of this pane ends a round even if its content is empty or unchanged.
        val completion = if (response.has("pane_completion"))
            Element("div").id("pane_completion").html(response.getString("pane_completion")) else null
        val completionText = completion.hvText()
        val logBatch = response.optJSONArray("textlog")
        val turns = mutableListOf<List<String>>()
        var group = mutableListOf<String>()
        if (logBatch != null) for (i in 0 until logBatch.length()) {
            val entry = logBatch.getJSONObject(i)
            if (entry.optString("c") == "s") {
                if (group.isNotEmpty()) turns.add(group)
                group = mutableListOf()
            } else {
                val text = fragmentText(entry.optString("t"), logCell = true)
                if (text.isNotBlank()) group.add(text)
            }
        }
        if (group.isNotEmpty()) turns.add(group)
        val additions = when (turns.size) {
            0 -> emptyList()
            1 -> turns.first().asReversed()
            else -> turns.flatten().asReversed()
        }
        val log = if (additions.isEmpty()) current.log else buildList(minOf(LOG_WINDOW, additions.size + current.log.size)) {
            for (i in 0 until minOf(LOG_WINDOW, additions.size)) add(additions[i])
            for (i in 0 until minOf(LOG_WINDOW - size, current.log.size)) add(current.log[i])
        }
        val round = current.round.observe(additions)
        val pane = changedPane("pane_monster")
        val monsters = when {
            pane != null -> enemies(pane).withSpawnNames(round)
            round.monsterNamesByTarget != current.round.monsterNamesByTarget -> current.enemies.withSpawnNames(round)
            else -> current.enemies
        }
        val initializing = additions.any { it.startsWith("Initializing ") }
        val incomingScene = if (initializing) BattleScene.fromLog(additions) else null
        val nextWave = initializing && current.world == world &&
            (incomingScene == null || current.scene == null || incomingScene == current.scene) &&
            current.round.current != null && round.current == current.round.current + 1 &&
            current.round.total != null && round.total == current.round.total && round.current <= current.round.total
        val newBattle = initializing && !nextWave
        val shortcuts = changedPane("pane_quickbar")?.select("#quickbar > div")?.mapNotNull(::actionOption)
        val skills = changedPane("table_skills", "table")?.let(::groupedActions)
        val spells = changedPane("table_magic", "table")?.let(::groupedActions)
        val items = changedPane("pane_item")?.let { items(it, current.itemText) }
        val cooldowns = BattleCooldowns.observe(if (newBattle) emptyMap() else current.remainingCooldowns,
            if (newBattle) turns.currentRoundTurns() else turns,
            current.skills, current.spells, current.quickActions, current.items)
        val aimed = submitted?.takeIf { action ->
            action.mode == "attack" || action.mode == "magic" &&
                listOf(current.skills, current.spells, current.quickActions).any { group ->
                    group.any { it.skill == action.skill && it.targetsEnemy }
                }
        }?.target
        return current.copy(
            encounterKey = if (newBattle) Any() else current.encounterKey,
            turnKey = Any(),
            lastTarget = aimed?.takeIf { !initializing && current.enemies.any { e -> e.target == it && e.targetable } },
            round = if (nextWave) round.after(current.round) else round,
            remainingCooldowns = BattleCooldowns.withoutReady(cooldowns, skills, spells, shortcuts, items),
            playerVitals = changedPane("pane_vitals")?.let(::vitals) ?: current.playerVitals,
            enemies = monsters,
            monsterEffects = monsterEffectHistory(if (initializing) emptyMap() else current.monsterEffects, monsters, additions),
            quickActions = shortcuts ?: current.quickActions,
            skills = skills ?: current.skills,
            spells = spells ?: current.spells,
            items = items ?: current.items,
            playerEffects = changedPane("pane_effects")?.let(::effects) ?: current.playerEffects,
            controls = changedPane("pane_action")?.let(::controls) ?: current.controls,
            experienceBarWidth = response.optDouble("exp", Double.NaN).takeIf { it.isFinite() && it >= 0 }?.toFloat() ?: current.experienceBarWidth,
            log = log,
            scene = incomingScene ?: current.scene,
            isComplete = completion != null,
            completion = completionText,
            completionLines = completion?.select("#btcp > div")?.map { it.hvText() }.orEmpty()
                .filter(String::isNotBlank).ifEmpty { listOfNotNull(completionText.takeIf(String::isNotBlank)) },
            completionControl = completion?.let { continuation(it, world, currentUrl) },
        ).also {
            it.parsedPaneHtml = paneHtml
            it.logTurns = turns
        }
    }

    fun hasCombatPane(response: JSONObject): Boolean = ACTION_UPDATE_IDS.any(response::has)

    fun hasActionUpdate(response: JSONObject): Boolean =
        hasCombatPane(response) || response.has("textlog") || response.has("exp")

    private fun applyActionResponse(document: Document, response: JSONObject) {
        val refreshIds = listOf(
            "pane_completion", "pane_effects", "pane_action", "pane_vitals", "pane_quickbar",
            "table_skills", "table_magic", "pane_item", "pane_monster",
        )
        refreshIds.forEach { id ->
            if (response.has(id)) document.selectFirst("#$id")?.html(response.getString(id))
        }
        document.selectFirst("#textlog tbody")?.let { logBody ->
            val newEntries = response.optJSONArray("textlog")
            if (newEntries != null) {
                if (newEntries.length() > 0 && !logBody.selectFirst("tr > td").let { it == null || it.hasClass("tls") } &&
                    (0 until newEntries.length()).none { newEntries.optJSONObject(it)?.optString("c") == "s" }) {
                    logBody.prependElement("tr").appendElement("td").addClass("tls").appendElement("hr")
                }
                for (index in 0 until newEntries.length()) {
                    val entry = newEntries.optJSONObject(index) ?: continue
                    val row = document.createElement("tr")
                    val cell = document.createElement("td")
                    cell.addClass("tl${entry.optString("c")}")
                    cell.html(entry.optString("t"))
                    row.appendChild(cell)
                    logBody.prependChild(row)
                }
                while (logBody.childrenSize() > LOG_WINDOW) logBody.children().last()?.remove()
            }
        }
        if (!response.has("pane_completion")) document.selectFirst("#pane_completion")?.empty()
        document.selectFirst("#pane_completion")?.attr("data-obelisk-complete", response.has("pane_completion").toString())
        if (response.has("exp")) {
            val expBar = document.selectFirst("#expbar")
            val width = response.optDouble("exp", Double.NaN)
            if (expBar != null && width.isFinite()) expBar.attr("style", "width:${width}px")
        }
    }

    /** 提取 [element]（Element）中图片的合法文件名，返回 String?，不保留外部地址。Callers: actionOption、effects。 */
    private fun iconFile(element: Element?): String? {
        val file = element?.attr("src")?.substringBefore('?')?.substringBefore('#')?.substringAfterLast('/') ?: return null
        return file.takeIf { it.endsWith(".png") }?.removeSuffix(".png")?.takeIf(ACTION_ICON_KEY::matches)
    }

    /** 从 [element]（Element）读取技能或道具及其可用性，返回 BattleActionOption?。Callers: parseBattle、items、groupedActions、parseActionResponse。 */
    private fun actionOption(element: Element): BattleActionOption? {
        val onclick = element.attr("onclick")
        val lock = LOCK_ACTION.find(onclick)
        val skillCall = SKILL_CALL.find(onclick)
        val skill = skillCall?.groupValues?.get(2)?.toIntOrNull()
        val tooltip = BattleTooltipParser.arguments(element.attr("onmouseover"), "set_infopane_spell")
        val name = tooltip?.firstOrNull()?.takeIf(String::isNotBlank) ?: element.hvText()
        if (name.isBlank()) return null
        val mode = lock?.groupValues?.get(1).orEmpty()
        return BattleActionOption(
            id = element.id().ifBlank { "disabled-$name" },
            name = name.trim(),
            mode = mode,
            skill = skill ?: 0,
            targetsEnemy = skillCall?.groupValues?.get(1) == "hostile",
            enabled = enabled(element) && skill != null && (mode == "magic" || mode == "items"),
            description = tooltip?.getOrNull(1)?.let(::fragmentText).orEmpty(),
            manaCost = tooltip?.getOrNull(3)?.toIntOrNull(),
            chargeCost = tooltip?.getOrNull(4)?.toIntOrNull(),
            cooldown = tooltip?.getOrNull(5)?.toIntOrNull(),
            iconKey = if (tooltip == null && mode != "magic") null else
                iconFile(element.selectFirst(QUICK_ICON)) ?: tooltip?.getOrNull(2)?.takeIf(ACTION_ICON_KEY::matches),
        )
    }

    /** Parses each action row with the last preceding group heading.
     * @param table Element? containing the skill or magic table.
     * @return List<BattleActionOption> in row order. Callers: parseBattle and parseActionResponse.
     */
    private fun groupedActions(table: Element?): List<BattleActionOption> {
        if (table == null) return emptyList()
        val groupHeader = Selector.evaluatorOf("td[colspan] > img[alt]")
        var group = ""
        return table.select("tr").flatMap { row ->
            row.selectFirst(groupHeader)?.attr("alt")?.let { header ->
                group = when (header) {
                    "skills_innate" -> "Innate"; "skills_weapon" -> "Weapon"
                    "magic_damage" -> "Damage"; "magic_debuff" -> "Deprecating"
                    "magic_curative" -> "Curative"; "magic_support" -> "Supportive"
                    else -> ""
                }
            }
            row.select(ACTION_CELL).mapNotNull { actionOption(it)?.copy(group = group) }
        }.ifEmpty { table.select(ACTION_CELL).mapNotNull(::actionOption) }
    }

    /** 从 [container]（Element?）提取状态列表，返回 List<BattleEffect>。Callers: parseBattle、enemies、parseActionResponse。 */
    private fun effects(container: Element?): List<BattleEffect> = container?.select(TOOLTIP)?.mapNotNull {
        val arguments = BattleTooltipParser.arguments(it.attr("onmouseover"), "set_infopane_effect") ?: return@mapNotNull null
        if (arguments.size != 3) return@mapNotNull null
        val image = if (it.tagName() == "img") it else it.selectFirst(EFFECT_ICON)
        BattleEffect(arguments[0], fragmentText(arguments[1]), arguments[2], iconKey = iconFile(image))
    }.orEmpty()

    private fun fragmentText(html: String, logCell: Boolean = false): String {
        if ('<' !in html && '&' !in html && '\u0000' !in html) {
            // Plain combat messages and tooltips need only Jsoup's normal text whitespace handling.
            return TextNode(html).text().trim { it <= ' ' }
        }
        return if (logCell) Element("td").html(html).hvText() else Jsoup.parseBodyFragment(html).text()
    }

    private fun enabled(element: Element) = !element.hasAttr("disabled") &&
        !element.attr("aria-disabled").equals("true", true) &&
        !element.attr("src").substringBefore('?').endsWith("_d.png")

    private fun barFraction(element: Element, maximumWidth: Float): Float =
        (barWidth(element) / maximumWidth).coerceIn(0f, 1f)

    private fun standardOvercharge(vitalPane: Element?): BattleVital? {
        val dots = vitalPane?.selectFirst("#vcp") ?: return null
        val charge = (dots.select("#vcp > div > div").size -
            if (dots.html().contains("vcr")) 0.5f else 0f).coerceIn(0f, 10f)
        val value = if (charge % 1f == 0f) charge.toInt().toString() else charge.toString()
        return BattleVital("Overcharge", value, charge / 10f)
    }

    /** Reads the displayed width for summary bars.
     * @param element Element providing the inline style.
     * @return Float width in pixels. Callers: parseBattle and barFraction.
     */
    private fun barWidth(element: Element): Float = measuredWidth(element) ?: 0f

    /** Reads a pixel width without conflating absent measurements with empty bars.
     * @param element Element containing the inline style.
     * @return Float? width in pixels. Callers: barWidth, vitals and enemies.
     */
    private fun measuredWidth(element: Element): Float? = WIDTH.find(element.attr("style"))
        ?.groupValues?.get(1)?.toFloatOrNull()

    // Keep simple predicates across turns. Ancestor selectors have traversal state and stay local to a pane.
    private val ENEMY_BORDER = Regex("""(?:^|;)\s*border-color\s*:\s*#([0-9a-f]{6})\s*(?:;|$)""", RegexOption.IGNORE_CASE)
    private val DENSE_HEALTH = Selector.evaluatorOf("#dvrhb, #dvrhd")
    private val STANDARD_HEALTH = Selector.evaluatorOf("#vrhb, #vrhd")
    private val BAR_IMAGE = Selector.evaluatorOf("img")
    private val QUICK_ICON = Selector.evaluatorOf("img.btqi[src]")
    private val ACTION_CELL = Selector.evaluatorOf(".btsd")
    private val TOOLTIP = Selector.evaluatorOf("[onmouseover]")
    private val EFFECT_ICON = Selector.evaluatorOf("img[src]")

    private val INIT_BATTLE_ID = Regex("""\s*init_battle\(\s*(\d+)\s*(?:,\s*\d+\s*)?\)\s*;?\s*""")
    private val ACTION_UPDATE_IDS = listOf(
        "pane_completion", "pane_effects", "pane_action", "pane_vitals", "pane_quickbar",
        "table_skills", "table_magic", "pane_item", "pane_monster",
    )
    private val BATTLE_TOKEN = Regex("battle_token\\s*=\\s*['\"]([^'\"]+)['\"]")
    private val LOCK_ACTION = Regex("lock_action\\(this,1,'([^']+)',")
    private val SKILL_CALL = Regex("set_(friendly|hostile)_skill\\(\\s*['\"]?([^)'\"]+)")
    private val WIDTH = Regex("width\\s*:\\s*([0-9.]+)px")
    private val CONTROL_ACTION = Regex("""battle\.lock_action\(\s*this\s*,\s*0\s*,\s*['"]([^'"]+)['"]\s*\)""")
    private val CONTROL_MODES = setOf("attack", "skill", "items", "spirit", "defend", "focus")
    private val ACTION_ICON_KEY = Regex("[a-zA-Z0-9_-]{1,64}")
    private val COMMIT_TARGET = Regex("""battle\.commit_target\(\s*(\d+)\s*\)""")
    private val CONTINUE_BATTLE = Regex("""\s*battle\.battle_continue\(\s*\)\s*;?\s*""")
    private val GRINDFEST_RETURN = Regex("""\s*common\.goto_grindfest\(\s*\)\s*;?\s*""")
    private val FINISH_BATTLE = Regex("""\s*document\.location\s*=\s*(['"`])([\s\S]*?)\1\s*;?\s*""")
}

internal fun arenaListEmptyMessage(table: Element): String = table.select("tbody > tr")
    .mapNotNull { row ->
        val cells = row.children().filter { it.tagName() == "td" }
        cells.singleOrNull()?.takeIf { (it.attr("colspan").toIntOrNull() ?: 1) > 1 }
            ?.hvText()?.takeIf(String::isNotBlank)
    }.distinct().joinToString("\n")

/** 从最后一条开局消息开始读取整页日志，避免已结算的回合重复扣除冷却。
 * 接收按时间正序排列的 List<List<String>>，无其他入参，返回本轮的 List<List<String>>。
 * Callers: BattlePageParser.parseBattle、BattlePageParser.parseActionResponse、BattlePage.afterRoundContinuation。
 */
private fun List<List<String>>.currentRoundTurns(): List<List<String>> {
    val start = indexOfLast { group -> group.any { it.startsWith("Initializing ") } }
    return if (start > 0) subList(start, size) else this
}

/** 将下一轮整页回复与已结算的 [previous]（BattlePage）关联，按新一轮日志更新冷却。
 * 返回 BattlePage；场次或轮次不匹配时保持独立。Callers: MainActivity.kt:displayPage、战斗解析和界面测试。
 */
internal fun BattlePage.afterRoundContinuation(previous: BattlePage): BattlePage {
    if (world != previous.world || isComplete || !previous.isComplete || previous.continuation?.isNextRound != true) return this
    if (scene != null && previous.scene != null && scene != previous.scene) return this
    if (round.total != null && previous.round.total != null && round.total != previous.round.total) return this
    val lastRound = previous.round.current
    val expectedRound = lastRound?.plus(1)
    val total = round.total ?: previous.round.total
    if (expectedRound != null && total != null && expectedRound > total) return this
    if (round.current != null && expectedRound != null && round.current != expectedRound) return this
    // The server's next-round control still identifies the encounter if its log was truncated.
    val cooldowns = BattleCooldowns.observe(previous.remainingCooldowns, logTurns.currentRoundTurns(),
        skills, spells, quickActions, items)
    return copy(encounterKey = previous.encounterKey, scene = scene ?: previous.scene,
        difficulty = difficulty ?: previous.difficulty, playerLevel = playerLevel ?: previous.playerLevel,
        equipment = equipment ?: previous.currentEquipment,
        remainingCooldowns = BattleCooldowns.withoutReady(cooldowns + remainingCooldowns, skills, spells, quickActions, items),
        round = round.copy(current = round.current ?: expectedRound, total = total).after(previous.round)).also { it.logTurns = logTurns }
}
