package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import okhttp3.HttpUrl
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

internal object CharacterSectionsParser {
    fun parse(html: String, route: HvRoute, world: HvWorld, currentUrl: HttpUrl = route.url(world),
              supplementalScripts: List<String> = emptyList()): CharacterSectionsPage =
        parse(Jsoup.parse(html, currentUrl.toString()), route, world, currentUrl, supplementalScripts)

    /** 解析角色子页，仅在需要物品或装备字典时合并字典脚本。
     * @param doc Document，当前响应文档。
     * @param route HvRoute，角色子页。
     * @param world HvWorld，当前世界。
     * @param currentUrl HttpUrl，页面地址。
     * @param supplementalScripts List<String>，外部字典脚本。
     * @return CharacterSectionsPage，包含通知和操作的角色子页。
     * Callers: CharacterSectionsParser.parse(String, …)、MainActivity.kt:parseLoadedPage。
     */
    fun parse(doc: Document, route: HvRoute, world: HvWorld, currentUrl: HttpUrl = route.url(world),
        supplementalScripts: List<String> = emptyList()): CharacterSectionsPage {
        require(route.isAvailableIn(world))
        require(world.containsUrl(currentUrl))
        val scripts by lazy(LazyThreadSafetyMode.NONE) {
            (doc.select("script").map { it.data() } + supplementalScripts).joinToString("\n")
        }
        val page = when (route) {
            HvRoute.Equipment -> equipment(doc, currentUrl, HvScriptObjectParser.parse(scripts, "dynjs_equip"))
            HvRoute.Training -> training(doc, currentUrl)
            HvRoute.ItemInventory -> inventory(doc, currentUrl, HvScriptObjectParser.parse(scripts, "dynjs_itemc"))
            HvRoute.Settings -> settings(doc, currentUrl)
            HvRoute.Abilities -> abilities(doc, currentUrl)
            else -> throw IllegalArgumentException("Not a character subsection")
        }
        val notices = doc.select("#messagebox, #message, .messagebox, .hv_notice, #mainpane .error")
            .map { it.hvText() }.filter { it.isNotBlank() }.distinct()
        return page.copy(notices = notices + page.notices)
    }

    /** 读取实际穿戴的装备编号，空槽位没有编号。
     * @param slot Element，装备页槽位。
     * @return String?，服务器给出的装备编号。Callers: equipment、equippedProfileLink、battleSlotOverview。
     */
    fun equippedId(slot: Element): String? = slot.children().getOrNull(1)?.attr("data-eid")?.takeIf { it.toLongOrNull() != null }
        ?: slot.select("[onmouseover]").firstNotNullOfOrNull {
            EQUIPMENT_HOVER.find(it.attr("onmouseover"))?.groupValues?.get(1)
        }

    /** 读取装备和套装，共用本页各表单的初始控件。
     * @param doc Document，当前响应文档。
     * @param url HttpUrl，用于解析表单地址的当前页面地址。
     * @param equipment JSONObject?，装备说明字典。
     * @return CharacterSectionsPage，当前角色子页。Callers: CharacterSectionsParser.parse。
     */
    private fun equipment(doc: Document, url: HttpUrl, equipment: JSONObject?): CharacterSectionsPage {
        require(doc.selectFirst("#eqch_outer, #equipselect_outer") != null)
        val groups = mutableListOf<CharacterSectionGroup>()
        val forms = mutableListOf<CharacterSectionForm>()
        val links = mutableListOf<CharacterSectionLink>()
        val currentEquipmentId = doc.select("script").firstNotNullOfOrNull {
            EQUIPPED_ID.find(it.data())?.groupValues?.get(1)
        }
        val setForm = doc.selectFirst("#setform")?.let { formTemplate(it, url) }
        doc.select("#eqsl img").forEach { image ->
            val set = SET_IMAGE.find(image.attr("src"))?.groupValues?.get(1) ?: return@forEach
            val active = image.attr("src").contains("_on.")
            val action = if (image.attr("onclick").contains("change_set(") && setForm != null)
                setForm.action("Set $set", listOf("equip_set" to set)) else null
            links += CharacterSectionLink("Set $set", action, active, equipmentSet = set.toIntOrNull())
        }
        val slotRows = doc.select("#eqsb .eqb, #equipselect_left > .eqb").map { slot ->
            val title = slot.children().firstOrNull().hvText(title = true)
            val item = slot.children().getOrNull(1)
            val emptySlot = item?.hasClass("eqempty") == true
            val detail = item.hvText()
            val equipmentId = equippedId(slot) ?: currentEquipmentId.takeIf { slot.parent()?.id() == "equipselect_left" }
            val data = if (emptySlot) null else equipmentId?.let { equipment?.optJSONObject(it) }
            val originalName = data?.optString("n")?.takeIf(String::isNotBlank)
            val target = location(slot.attr("onclick"), url)
            val comparison = if (slot.parent()?.id() == "equipselect_left") doc.selectFirst("#equipcompare")?.html().orEmpty() else ""
            val readout = EquipmentReadoutParser.parseRecord(url, equipmentId, data, detail, comparison)
            CharacterSectionRow(title, if (originalName != null) data?.optString("t")?.takeIf(String::isNotBlank) ?: detail else detail,
                actions = listOfNotNull(target?.let {
                NativeAction(it, "GET", label = if (doc.selectFirst("#equipselect_outer") != null) "返回装备" else "选择装备")
            }), expandedDetail = readout?.text.orEmpty(), readout = readout, originalEquipmentName = originalName,
                emptyEquipmentSlot = emptySlot, equipmentId = equipmentId)
        }
        if (slotRows.isNotEmpty()) groups += CharacterSectionGroup("Equipment Slots", slotRows)
        doc.select("#stats_scrollable > table").forEach { table ->
            val heading = generateSequence(table.previousElementSibling()) { it.previousElementSibling() }
                .takeWhile { it.tagName() != "table" }.firstOrNull { it.hasClass("spc") }
            groups += CharacterSectionGroup((heading ?: table.previousElementSibling()).hvText(title = true), table.select("tr").mapNotNull { row ->
                val cells = row.select("td")
                if (cells.size < 2) null else CharacterSectionRow(cells[1].hvStatLabel(), value = cells[0].hvText(title = true))
            })
        }
        doc.selectFirst("#equipform")?.let { form ->
            val template = formTemplate(form, url)
            val inputs = form.select("#equiplist input[name='eqids[]']")
            val options = inputs.map { input ->
                val row = input.closest("tr")
                val group = generateSequence(row?.previousElementSibling()) { it.previousElementSibling() }
                    .firstOrNull { it.hasClass("eqtplabel") }.hvText()
                val data = equipment?.optJSONObject(input.attr("value"))
                val readout = EquipmentReadoutParser.parseRecord(url, input.attr("value"), data, row.hvText())
                CharacterFieldOption(input.attr("value"), row.hvText().ifBlank { "Equipment ${input.attr("value")}" }, !input.hasAttr("disabled"),
                    detail = readout?.text.orEmpty(), readout = readout, group = group,
                    originalEquipmentName = data?.optString("n")?.takeIf(String::isNotBlank))
            }
            if (options.any { it.enabled } && form.selectFirst("button[name=action][value=equip]") != null) {
                val selected = inputs.singleOrNull { it.hasAttr("checked") && !it.hasAttr("disabled") }?.attr("value").orEmpty()
                val choices = if (selected.isBlank()) listOf(CharacterFieldOption("", "选择装备", enabled = false)) + options else options
                forms += CharacterSectionForm("Equip Selected", template.action("装备").copy(fields = template.fields + ("action" to "equip")),
                    listOf(CharacterSectionField("eqids[]", "Equipment", selected, CharacterFieldKind.Choice, choices)))
            }
            form.selectFirst("button[name=action][value=unequip]:not([disabled])")?.let {
                groups += CharacterSectionGroup("", listOf(CharacterSectionRow("Unequip Current", actions = listOf(
                    template.action("卸下装备", listOf("action" to "unequip"))))))
            }
        }
        val empty = doc.select("#equiplist p").map { it.hvText() }.filter { it.isNotBlank() }
        return CharacterSectionsPage(HvRoute.Equipment, navigation = links, groups = groups, forms = forms, notices = empty,
            equipmentSelection = doc.selectFirst("#equipselect_outer") != null, equipmentPlayerLevel = doc.hvPlayerLevel())
    }

    /** 读取训练项目、余额和进度，共用训练表单。
     * @param doc Document，当前响应文档。
     * @param url HttpUrl，用于解析表单地址的当前页面地址。
     * @return CharacterSectionsPage，当前角色子页。Callers: CharacterSectionsParser.parse。
     */
    private fun training(doc: Document, url: HttpUrl): CharacterSectionsPage {
        val form = formTemplate(requireNotNull(doc.selectFirst("#trainform")), url)
        val progressPane = doc.selectFirst("#train_progress")
        val rows = doc.select("#train_table tr").mapNotNull { row ->
            val cells = row.select("td")
            if (cells.size < 7) return@mapNotNull null
            val name = trainingCourseName(cells[0].hvText())
            val cost = cells[2].hvText()
            val duration = cells[3].hvText()
            val id = row.select("[onclick]:not([disabled])").filterNot { it.attr("src").substringBefore('?').endsWith("_d.png") }
                .firstNotNullOfOrNull { callNumber(it.attr("onclick"), START_TRAINING) }
            val detail = listOf(cells[1].hvText()) + if (cost == "-" && duration == "-") emptyList() else listOf("$cost C · $duration")
            CharacterSectionRow(name, detail.joinToString("\n"),
                "${cells[4].hvText()}/${cells[6].hvText()}",
                listOfNotNull(id?.let { form.action("训练", listOf("start_train" to it),
                    confirmation = "$name\n$cost C · $duration") }),
                training = CharacterTrainingInfo(
                    effect = cells[1].hvText(),
                    cost = cost.takeUnless { it.isBlank() || it == "-" },
                    duration = duration.takeUnless { it.isBlank() || it == "-" },
                    currentLevel = cells[4].hvText().toIntOrNull(),
                    levelCap = cells[6].hvText().toIntOrNull(),
                ))
        }
        val progress = progressPane?.let { pane ->
            val scripts = doc.select("script").joinToString("\n") { it.data() }
            fun seconds(name: String) = Regex("\\b${Regex.escape(name)}\\s*=\\s*(\\d+)\\s*;")
                .find(scripts)?.groupValues?.get(1)?.toLongOrNull()
            val total = seconds("total_time")?.takeIf { it > 0 }
            val start = seconds("start_time")
            val end = seconds("end_time")
            val fromServer = if (total != null && start != null && end != null)
                100.0 - 100.0 * (end - start).toDouble() / total else 0.0
            val fromMarkup = pane.selectFirst("#train_progcnt").hvText().removeSuffix("%").toDoubleOrNull() ?: 0.0
            val name = trainingCourseName(pane.selectFirst("strong").hvText()).ifBlank { "当前训练" }
            val cancel = pane.select("[onclick]:not([disabled])")
                .firstOrNull { it.attr("onclick").contains("training.cancel_training(") && !it.attr("src").substringBefore('?').endsWith("_d.png") }
                ?.let { form.action("取消训练", listOf("cancel_train" to "1"), "取消 $name？") }
            val reload = Regex("\\breload_to\\s*=\\s*['\"]([^'\"]+)['\"]").find(scripts)?.groupValues?.get(1)
                ?.let(url::resolve)?.takeIf { it.scheme == url.scheme && it.host == url.host && it.encodedPath == url.encodedPath }
            CharacterTrainingProgress(name, maxOf(fromServer, fromMarkup).coerceIn(0.0, 100.0), total, end,
                reload?.let { NativeAction(it, "GET", label = "刷新训练") }, cancel)
        }
        return CharacterSectionsPage(HvRoute.Training, summary = listOf(doc.selectFirst("#networth").hvText()).filter { it.isNotBlank() },
            groups = listOf(CharacterSectionGroup("", rows)), trainingProgress = progress,
            trainingCredits = HvWalletParser.parse(doc, HvRoute.Training, HvWorld.Persistent).credits)
    }

    /** 读取物品与物品栏，为物品和槽位生成独立操作。
     * @param doc Document，当前响应文档。
     * @param url HttpUrl，用于解析表单地址的当前页面地址。
     * @param itemData JSONObject?，物品说明字典。
     * @return CharacterSectionsPage，当前角色子页。Callers: CharacterSectionsParser.parse。
     */
    private fun inventory(doc: Document, url: HttpUrl, itemData: JSONObject?): CharacterSectionsPage {
        require(doc.selectFirst("#item_outer") != null)
        val form = doc.selectFirst("#selectionform")?.let { formTemplate(it, url) }
        val itemOptions = mutableListOf<CharacterFieldOption>()
        val rows = doc.select("#inv_item tr").mapNotNull { row ->
            val cells = row.select("td")
            val item = cells.firstOrNull()?.selectFirst("[id^=item_]") ?: return@mapNotNull null
            val id = item.id().removePrefix("item_")
            val name = item.hvText()
            val count = cells.getOrNull(1).hvText()
            val equipable = callNumber(item.attr("onclick"), SET_ITEM) == id
            val hover = item.attr("onmouseover")
            val rareTooltip = tooltipStrings(hover, "common.show_itemr_box")
            val tooltip = itemData?.optJSONObject(id)?.optString("q").orEmpty().ifBlank {
                rareTooltip.getOrNull(3).orEmpty()
            }.let(::fragmentText)
            if (equipable) itemOptions += CharacterFieldOption(id, "$name · $count", detail = tooltip)
            CharacterSectionRow(name, value = count, expandedDetail = tooltip,
                actions = if (equipable && form != null) listOf(form.action("装入", listOf("slot" to "0", "item" to id))) else emptyList(),
                inventory = CharacterInventoryItemInfo(id,
                    if (hover.contains("common.show_itemc_box(")) "Consumable"
                    else fragmentText(rareTooltip.getOrNull(4).orEmpty()), inventoryItemKind(id)))
        }
        val forms = if (form == null) emptyList() else doc.select("#item_slots [onclick]").mapNotNull { target ->
            val id = callNumber(target.attr("onclick"), COMMIT_SLOT) ?: return@mapNotNull null
            val row = target.parent() ?: return@mapNotNull null
            val label = row.children().firstOrNull().hvText()
            val equipped = target.selectFirst("[id^=item_]")?.id()?.removePrefix("item_") ?: "0"
            val kind = when (id.toIntOrNull()) {
                in 101..199 -> CharacterInventoryKind.Scroll
                in 201..299 -> CharacterInventoryKind.Infusion
                else -> CharacterInventoryKind.General
            }
            val compatibleItems = itemOptions.filter {
                kind == CharacterInventoryKind.General || inventoryItemKind(it.value) == kind
            }
            val missingCurrent = if (equipped != "0" && itemOptions.none { it.value == equipped })
                listOf(CharacterFieldOption(equipped, "${target.hvText()} · 0",
                    detail = fragmentText(itemData?.optJSONObject(equipped)?.optString("q").orEmpty()))) else emptyList()
            val options = listOf(CharacterFieldOption("0", "(Empty)")) + compatibleItems + missingCurrent
            CharacterSectionForm("Slot $label", form.action("保存", listOf("slot" to id)),
                listOf(CharacterSectionField("item", "Battle Item", equipped, CharacterFieldKind.Choice, options)),
                inventorySlot = CharacterInventorySlotInfo(id, label, kind))
        }
        return CharacterSectionsPage(HvRoute.ItemInventory,
            groups = listOf(CharacterSectionGroup("Item Inventory", rows)), forms = forms)
    }

    private fun inventoryItemKind(id: String): CharacterInventoryKind = when (id.toIntOrNull()) {
        // Saved itemc.js uses 12xxx for infusions and 13xxx for scrolls. EHWiki's Character Menu
        // specifies that dedicated N/S slots accept only those types; regular slots accept either.
        in 12000..12999 -> CharacterInventoryKind.Infusion
        in 13000..13999 -> CharacterInventoryKind.Scroll
        else -> CharacterInventoryKind.General
    }

    /** 读取游戏偏好和服务器指定的提交字段。
     * @param doc Document，当前响应文档。
     * @param url HttpUrl，用于解析表单地址的当前页面地址。
     * @return CharacterSectionsPage，当前角色子页。Callers: CharacterSectionsParser.parse。
     */
    private fun settings(doc: Document, url: HttpUrl): CharacterSectionsPage {
        val form = requireNotNull(doc.selectFirst("#settings_outer form"))
        val submit = form.selectFirst("input[type=submit][name]")
        val template = formTemplate(form, url)
        val action = template.action("保存设置").copy(fields = template.fields + listOfNotNull(submit?.let { it.attr("name") to it.attr("value") }))
        val forms = form.select(".settings_block").mapNotNull { block ->
            val rawTitle = block.children().firstOrNull().hvText()
            val title = listOf("Challenge Level", "Display Title", "Font Engine", "Equipment Sets",
                "Vital Bar Style", "Shrine Trophy Upgrades", "Quickbar Slots", "Auto-Cast Slots",
                "Auto-Sell / Auto-Salvage").firstOrNull { it.equals(rawTitle, ignoreCase = true) } ?: rawTitle
            val description = block.children().filter {
                it.tagName() == "p" && it.id() != "settings_upkeep" && it.select("input, select, textarea").isEmpty()
            }.map { it.hvText() }.filter(String::isNotBlank).joinToString("\n\n")
            val controls = mutableListOf<CharacterSectionField>()
            val radioGroups = block.select("input[type=radio][name]").groupBy { it.attr("name") }
            for ((name, radios) in radioGroups) {
                val options = radios.map { input ->
                    val row = input.closest("tr")
                    val label = if (row != null) row.select("td").take(2).joinToString(" · ") { it.hvText() } else input.closest("label").hvText()
                    CharacterFieldOption(input.attr("value"), label, !input.hasAttr("disabled"))
                }
                val selected = radios.firstOrNull { it.hasAttr("checked") }?.attr("value") ?: options.firstOrNull()?.value.orEmpty()
                controls += CharacterSectionField(name, title, selected, CharacterFieldKind.Choice, options,
                    enabled = options.any { it.enabled })
            }
            block.select("input[type=checkbox][name], input[type=text][name], select[name]").forEach { input ->
                val name = input.attr("name")
                val rowLabel = input.closest("tr")?.children()?.firstOrNull()?.hvText().orEmpty()
                val label = input.closest("label").hvText().ifBlank { rowLabel }.ifBlank { name }
                val enabled = !input.hasAttr("disabled")
                when {
                    input.tagName() == "select" -> {
                        val options = input.select("option").map { CharacterFieldOption(it.attr("value"), it.hvText(), !it.hasAttr("disabled")) }
                        val selected = input.selectFirst("option[selected]") ?: input.selectFirst("option")
                        val distinctLabel = if (name.startsWith("as_c_")) "$label · Auto-Sell" else if (name.startsWith("as_s_")) "$label · Auto-Salvage" else label
                        controls += CharacterSectionField(name, distinctLabel, selected?.attr("value").orEmpty(), CharacterFieldKind.Choice, options, enabled)
                    }
                    input.attr("type") == "checkbox" -> controls += CharacterSectionField(name, label,
                        input.attr("value").ifBlank { "on" }, CharacterFieldKind.Toggle, enabled = enabled, checked = input.hasAttr("checked"))
                    else -> {
                        val hint = input.closest("tr")?.children()?.drop(1)?.lastOrNull()?.takeIf {
                            it.select("input, select, textarea").isEmpty()
                        }.hvText()
                        val value = input.attr("value")
                        val options = if (name in setOf("fontwght", "fontstyle") && hint.startsWith("Allowed: ")) {
                            val allowed = hint.removePrefix("Allowed: ").split(',').map(String::trim)
                            (listOf("") + allowed + value).distinct().map { CharacterFieldOption(it, it) }
                        } else emptyList()
                        controls += CharacterSectionField(name, label, value,
                            if (options.isEmpty()) CharacterFieldKind.Text else CharacterFieldKind.Choice, options,
                            enabled = enabled, maxLength = input.attr("maxlength").toIntOrNull(), hint = hint)
                    }
                }
            }
            if (controls.isEmpty()) null else CharacterSectionForm(title, action, controls, description = description)
        }
        return CharacterSectionsPage(HvRoute.Settings, forms = forms,
            summary = listOf(doc.selectFirst("#settings_upkeep").hvText()).filter { it.isNotBlank() })
    }

    /** Parses the current tier separately from the upcoming tier and ignores spell effects.
     * @param tooltip List<String> of arguments from the slot hover handler.
     * @return List<AbilityModifier> of direct bonuses and rates per ten proficiency points. Callers: abilities.
     */
    private fun slotModifiers(tooltip: List<String>): List<AbilityModifier> {
        val current = tooltip.getOrNull(2) ?: return emptyList()
        val lines = Jsoup.parseBodyFragment(current).body().children().filter { it.tagName() == "div" }.map { it.text() }
        val proficiency = when (lines.firstOrNull()) {
            "Direct Player Stat Modification" -> null
            "Proficiency-based Stat Modification" -> rate.matchEntire(lines.getOrNull(1).orEmpty())
                ?.groupValues?.get(1)?.removeSuffix(" Weapon") ?: return emptyList()
            else -> return emptyList()
        }
        return lines.drop(if (proficiency == null) 1 else 2).mapNotNull { line ->
            val (value, target) = modifier.matchEntire(line)?.destructured ?: return@mapNotNull null
            AbilityModifier(target, value, proficiency, tooltip[1].contains("or Niten"))
        }
    }

    private val rate = Regex("""For every ten points of (.+) Proficiency, adds:""")
    private val modifier = Regex("""([+−-]\d+(?:\.\d+)?%?) (.+)""")

    /** Reads skill trees, equipped slots and their current player modifiers.
     * @param doc Document from the skills page. @param url HttpUrl for resolving forms.
     * @return CharacterSectionsPage with slot and tree groups. Callers: parse.
     */
    private fun abilities(doc: Document, url: HttpUrl): CharacterSectionsPage {
        require(doc.selectFirst("#ability_outer") != null)
        val groups = mutableListOf<CharacterSectionGroup>()
        val summary = doc.select("#ability_top > div").filter { !it.hasClass("ability_slotbar") && it.selectFirst("img") == null }
            .map { it.hvText() }.filter { it.isNotBlank() }
        val currentLevel = doc.hvPlayerLevel()
        val availableAbilityPoints = abilityPointsIn(summary)
        val links = doc.select("#ability_treelist img").mapNotNull { image ->
            val sprite = ABILITY_TREE_IMAGE.find(image.attr("src")) ?: return@mapNotNull null
            val (state, tree) = sprite.destructured
            val target = location(image.attr("onclick"), url)
            val title = abilityTreeName(tree)
            CharacterSectionLink(title, target?.let { NativeAction(it, "GET", label = title) }, selected = state == "a",
                abilityTreeId = tree, abilityFamilies = TREE_FAMILIES[tree].orEmpty())
        }
        val templates = mutableMapOf<String, HvFormTemplate>()
        /** 从本页对应技能表单生成操作。
         * @param formId String，技能表单编号。
         * @param label String，操作名称。
         * @param fields Pair<String, String> 可变参数，本次操作的字段。
         * @return NativeAction?，页面缺少该表单时为空。Callers: CharacterSectionsParser.abilities。
         */
        fun action(formId: String, label: String, vararg fields: Pair<String, String>): NativeAction? {
            val template = templates.getOrPut(formId) { formTemplate(doc.getElementById(formId) ?: return null, url) }
            return template.action(label, fields.asList())
        }
        val abilitySlots = doc.select("#ability_top [id^=slot_]").map { slot ->
            val tooltip = tooltipStrings(slot.attr("onmouseover"), "overability")
            val next = tooltip.getOrNull(3).orEmpty()
            val requirements = abilityUpgradeRequirements(next, currentLevel, availableAbilityPoints)
            slot to CharacterAbilitySlotInfo(
                id = slot.id().removePrefix("slot_"),
                family = abilityFamily(slot),
                unlocked = slot.parent()?.hasAttr("ondrop") == true,
                equippedName = tooltip.firstOrNull().orEmpty(),
                modifiers = slotModifiers(tooltip),
                mayUpgrade = next.isNotBlank() && next != "At Maximum" && requirements?.levelMet != false &&
                    (requirements?.missingAbilityPoints ?: 0) == 0,
            )
        }
        val abilityOptions = mutableMapOf<String, MutableList<CharacterFieldOption>>()
        val rows = doc.select("#ability_treepane > div").mapNotNull { row ->
            val slot = row.selectFirst("[id^=slot_]") ?: return@mapNotNull null
            val id = slot.id().removePrefix("slot_")
            val hover = tooltipStrings(slot.attr("onmouseover"), "overability")
            val name = hover.getOrNull(0) ?: row.children().firstOrNull().hvText()
            val family = abilityFamily(slot)
            val acquired = slot.attr("draggable") == "true" || slot.hasAttr("ondragstart") ||
                slot.attr("onclick").contains("do_equip_ability(")
            val actions = mutableListOf<NativeAction>()
            row.select("[onclick]:not([disabled])").forEach { control ->
                val call = control.attr("onclick")
                callNumber(call, UNLOCK_ABILITY)?.let { ability ->
                    action("form_unlockability", if (acquired) "升级" else "解锁", "unlock_ability" to ability)?.let(actions::add)
                }
                RESET_ABILITY.find(call)?.let { match ->
                    val args = match.groupValues[1].split(',')
                    val ability = args.first().trim()
                    val cost = args.getOrNull(1)?.trim() ?: "0"
                    action("form_resetability", "重置", "reset_ability" to ability)?.let {
                        actions += it.copy(confirmation = "$name\n$cost Soul Fragments")
                    }
                }
                callNumber(call, EQUIP_ABILITY)?.let { ability ->
                    action("form_equipslot", "装入", "equip_ability" to ability)?.let(actions::add)
                }
            }
            if (acquired) {
                abilityOptions.getOrPut(family) { mutableListOf() } += CharacterFieldOption(id, name)
            }
            val current = hover.getOrNull(2).orEmpty()
            val next = hover.getOrNull(3).orEmpty()
            val cost = row.children().getOrNull(3).hvText()
            val status = if (current == "Not Acquired") current else if (next == "At Maximum") next
                else cost
            val details = listOfNotNull(hover.getOrNull(1), current.takeUnless { it == "Not Acquired" },
                next.takeUnless { it == "At Maximum" }?.let { "Next: ${fragmentText(it)}" })
                .map(::fragmentText).filter { it.isNotBlank() }.joinToString("\n\n")
            CharacterSectionRow(name, value = status, actions = actions, expandedDetail = details,
                ability = CharacterAbilityInfo(id, family, acquired,
                    equippedSlotIds = abilitySlots.map { it.second }.filter {
                        it.equippedName.isNotBlank() && it.equippedName == name && it.family == family
                    }.map { it.id },
                    upgradeCost = ABILITY_COST
                        .matchEntire(cost)?.groupValues?.get(1).orEmpty(),
                    description = fragmentText(hover.getOrNull(1).orEmpty()),
                    tiers = abilityTiers(row, current, next),
                    upgradeRequirements = abilityUpgradeRequirements(next, currentLevel, availableAbilityPoints)))
        }
        groups += CharacterSectionGroup(links.firstOrNull { it.selected }?.label ?: "Abilities", rows)
        val slotCounts = mutableMapOf<String, Int>()
        val slotRows = abilitySlots.map { (slot, info) ->
            val id = info.id
            val hover = tooltipStrings(slot.attr("onmouseover"), "overability")
            val title = slot.parent()?.attr("title").orEmpty()
            val family = info.family
            val kind = title.substringBefore(" - ").removeSuffix(" Ability Slot")
                .ifBlank { SLOT_FAMILIES[family] ?: "Ability" }
            val ordinal = slotCounts.getOrDefault(kind, 0) + 1
            slotCounts[kind] = ordinal
            val slotLabel = "$kind $ordinal"
            val name = info.equippedName.ifBlank { "(Empty)" }
            val actions = mutableListOf<NativeAction>()
            callNumber(slot.attr("onclick"), UNLOCK_SLOT)?.let { number ->
                action("form_unlockslot", "解锁", "unlock_slot" to number)?.let(actions::add)
            }
            val unlocked = info.unlocked
            var slotForm: CharacterSectionForm? = null
            if (unlocked) {
                if (callNumber(slot.attr("onclick"), EQUIP_SLOT) != null)
                    action("form_equipslot", "清空", "equip_slot" to id, "equip_ability" to "0")?.let { actions += it }
                val available = abilityOptions[family].orEmpty()
                if (available.isNotEmpty()) action("form_equipslot", "装入", "equip_slot" to id)?.let {
                    val selected = available.firstOrNull { option -> option.label == name }?.value.orEmpty()
                    val choices = listOf(CharacterFieldOption("", "选择技能", enabled = false)) + available
                    slotForm = CharacterSectionForm(slotLabel, it, listOf(CharacterSectionField("equip_ability", "Ability",
                        selected, CharacterFieldKind.Choice, choices)))
                }
            }
            val detail = if (unlocked) name else title.substringAfter(" - ", title)
            CharacterSectionRow(slotLabel, detail, actions = actions, form = slotForm,
                expandedDetail = hover.drop(1).filterNot { it == "At Maximum" || it == "Not Acquired" }
                    .map(::fragmentText).filter { it.isNotBlank() }.joinToString("\n\n"), abilitySlot = info)
        }
        groups += CharacterSectionGroup("Ability Slots", slotRows)
        doc.select("#ability_top [onclick]").firstOrNull { it.attr("onclick").contains("do_reset_all(") }?.let { reset ->
            val cost = callNumber(reset.attr("onclick"), RESET_ALL) ?: "0"
            action("form_resetall", "重置全部", "reset_all" to "1")?.let {
                groups += CharacterSectionGroup("", listOf(CharacterSectionRow("Reset All", actions = listOf(
                    it.copy(confirmation = "重置全部技能点和精通点分配？\n$cost Soul Fragments")))))
            }
        }
        val currentFamilies = rows.mapNotNull { it.ability?.family?.takeIf(String::isNotBlank) }.toSet()
        val navigation = links.map { if (it.selected) it.copy(abilityFamilies = currentFamilies) else it }
        return CharacterSectionsPage(HvRoute.Abilities, summary = summary, navigation = navigation, groups = groups)
    }

    private fun abilityUpgradeRequirements(next: String, currentLevel: Int?, availableAbilityPoints: Int?): CharacterAbilityUpgradeRequirements? {
        val body = Jsoup.parseBodyFragment(next).body()
        body.select("div").remove()
        val match = ABILITY_REQUIREMENTS.matchEntire(body.text()) ?: return null
        val requiredLevel = match.groupValues[1].replace(",", "").toIntOrNull() ?: return null
        val requiredPoints = match.groupValues[2].replace(",", "").toIntOrNull() ?: return null
        return CharacterAbilityUpgradeRequirements(requiredLevel, requiredPoints, currentLevel, availableAbilityPoints)
    }

    private fun abilityTiers(row: Element, current: String, next: String): List<CharacterAbilityTier> {
        val bar = row.children().getOrNull(2) ?: return emptyList()
        if (bar.classNames().none { ABILITY_TIER_BAR.matches(it) }) return emptyList()
        val states = bar.children().map { pip ->
            val sprite = ABILITY_TIER_IMAGE.find(pip.attr("style"))?.groupValues?.get(1) ?: return emptyList()
            when (sprite.last()) {
                'f' -> CharacterAbilityTierState.Acquired
                'u' -> CharacterAbilityTierState.Available
                'x' -> CharacterAbilityTierState.Locked
                else -> return emptyList()
            }
        }
        val currentTier = states.count { it == CharacterAbilityTierState.Acquired }
        return states.mapIndexed { index, state ->
            val number = index + 1
            val detail = when (number) {
                currentTier -> current
                currentTier + 1 -> next
                else -> ""
            }.takeUnless { it == "Not Acquired" || it == "At Maximum" }.orEmpty()
            val body = Jsoup.parseBodyFragment(detail).body()
            val effects = body.children().filter { it.tagName() == "div" }.joinToString("\n") { it.text() }
            body.select("div").remove()
            CharacterAbilityTier(number, state, requirements = body.text(), effects = effects)
        }
    }

    /** 按角色表单规则保留有效控件及其文档顺序。
     * @param form Element，当前页面中的表单。
     * @param url HttpUrl，当前页面地址。
     * @return HvFormTemplate，限当前响应使用的表单。
     * Callers: CharacterSectionsParser.equipment、training、inventory、settings、abilities.action。
     */
    private fun formTemplate(form: Element, url: HttpUrl): HvFormTemplate {
        val action = form.attr("action")
        val target = if (action.isBlank()) url else requireNotNull(url.resolve(action))
        return HvFormTemplate(target, form.attr("method").ifBlank { "GET" }.uppercase(), successfulControls(form))
    }

    /** 读取启用的可提交字段，排除未选中的控件。
     * @param form Element，当前表单。
     * @return List<Pair<String, String>>，保留重名字段的键值对。Callers: CharacterSectionsParser.formTemplate。
     */
    private fun successfulControls(form: Element): List<Pair<String, String>> = form.select("input[name], select[name], textarea[name]")
        .filterNot { it.hasAttr("disabled") }.mapNotNull { input ->
            val type = input.attr("type").lowercase()
            when {
                type in setOf("submit", "button", "image", "reset", "file") -> null
                type in setOf("checkbox", "radio") && !input.hasAttr("checked") -> null
                input.tagName() == "select" -> (input.selectFirst("option[selected]") ?: input.selectFirst("option"))
                    ?.let { input.attr("name") to it.attr("value") }
                input.tagName() == "textarea" -> input.attr("name") to input.wholeText()
                else -> input.attr("name") to if (type == "checkbox" && !input.hasAttr("value")) "on" else input.attr("value")
            }
        }

    private fun location(call: String, url: HttpUrl): HttpUrl? =
        LOCATION.find(call)?.groupValues?.get(1)?.let(url::resolve)
    /** 提取已知数值调用的首个参数。
     * @param call String，事件文本。
     * @param pattern Regex，对应函数的匹配规则。
     * @return String?，首个数值参数。Callers: CharacterSectionsParser.training、inventory、abilities。
     */
    private fun callNumber(call: String, pattern: Regex): String? = pattern.find(call)?.groupValues?.get(1)?.substringBefore(',')?.trimEnd()

    /** 为固定函数名构造数值参数匹配规则。
     * @param name String，原始脚本函数名。
     * @return Regex，仅接受逗号分隔的数字参数。Callers: CharacterSectionsParser 的事件规则初始化。
     */
    private fun numericCall(name: String) = Regex(Regex.escape(name) + "\\(\\s*([0-9]+(?:\\s*,\\s*[0-9]+)*)\\s*\\)")

    private fun abilityFamily(slot: Element): String =
        ABILITY_FAMILY.find(slot.parent()?.attr("style").orEmpty())?.groupValues?.get(1).orEmpty()

    // Slot families are identified by the original slot backgrounds and their empty-slot titles.
    private val SLOT_FAMILIES = mapOf("r" to "Major", "g" to "Supportive", "b" to "Protection Augment", "p" to "Drain Augment")
    // Families observed in the saved original ability trees; mixed trees must stay in both pickers.
    private val TREE_FAMILIES = mapOf(
        "general" to setOf("r"), "onehanded" to setOf("r"), "twohanded" to setOf("r"),
        "dualwield" to setOf("r"), "niten" to setOf("r"), "staff" to setOf("r"),
        "cloth" to setOf("r"), "light" to setOf("r"), "heavy" to setOf("r"),
        "elemental" to setOf("r"), "divine" to setOf("r", "g"), "forbidden" to setOf("r", "g"),
        "supportive1" to setOf("g"), "supportive2" to setOf("g", "b"),
        "deprecating1" to setOf("g"), "deprecating2" to setOf("g", "p"),
    )
    private val EQUIPMENT_HOVER = Regex("""(?:equips\.set|hover_equip)\(\s*(\d+)""")
    private val EQUIPPED_ID = Regex("\\bshowequipped_eqid\\s*=\\s*(\\d+)")
    private val SET_IMAGE = Regex("set(\\d+)_")
    private val ABILITY_TREE_IMAGE = Regex("/t([ad])([a-z0-9]+)\\.png")
    private val ABILITY_COST = Regex("^Cost:\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val LOCATION = Regex("document\\.location\\s*=\\s*['\"]([^'\"]+)['\"]")
    private val ABILITY_FAMILY = Regex("/ab/([rgbp])[ul]\\.png")
    private val START_TRAINING = numericCall("training.start_training")
    private val SET_ITEM = numericCall("itemselector.set_item")
    private val COMMIT_SLOT = numericCall("itemselector.commit_slot")
    private val UNLOCK_ABILITY = numericCall("do_unlock_ability")
    private val RESET_ABILITY = numericCall("do_reset_ability")
    private val EQUIP_ABILITY = numericCall("do_equip_ability")
    private val UNLOCK_SLOT = numericCall("do_unlock_slot")
    private val EQUIP_SLOT = numericCall("do_equip_slot")
    private val RESET_ALL = numericCall("do_reset_all")
    private val ABILITY_TIER_BAR = Regex("aw[0-9]+")
    private val ABILITY_TIER_IMAGE = Regex("/ab/[0-9]+([rgbp][fu]|x)\\.png")
    private val ABILITY_REQUIREMENTS = Regex("Requires Level ([\\d,]+) and ([\\d,]+) Ability Points?")

}
