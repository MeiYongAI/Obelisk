package com.mitahv.mobile.data

import com.mitahv.mobile.model.CharacterAttribute
import com.mitahv.mobile.model.CharacterPage
import com.mitahv.mobile.model.CharacterStat
import com.mitahv.mobile.model.CharacterStatGroup
import com.mitahv.mobile.model.LevelExperience
import com.mitahv.mobile.model.PersonaOption
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import kotlin.math.pow

internal object CharacterPageParser {
    fun parse(html: String): CharacterPage = parse(Jsoup.parse(html))

    /** Reads persona, attributes, bonuses and player experience from the same server response.
     * An empty dynamic cost cell requires both operands of the page's current level calculation.
     * @param document Document containing the character form and optional navigation header.
     * @return CharacterPage for this snapshot. Callers: parse(String), parseLoadedPage, HentaiVerseClient.fetchBattlePersonas and tests.
     */
    fun parse(document: Document): CharacterPage {
        require(document.selectFirst("#mainpane #attr_table") != null) {
            "Character page structure was not found"
        }

        val scripts = document.select("script").joinToString("\n") { it.data() }
        val currentAttributes = scriptObject(scripts, "attr_current")
        val attributeDeltas = scriptObject(scripts, "attr_delta")
        val usableExperience = scriptLong(scripts, "usable_exp")
            ?: document.selectFirst("#remaining_exp").hvText().gameLong()
        val personaForm = document.selectFirst("#persona_form")
        val personaSelect = personaForm?.selectFirst("select[name=persona_set]")
        val personaOptions = personaSelect?.select("option").orEmpty()
        // A native select defaults to its first option when no selected attribute is present.
        val selectedPersona = personaOptions.firstOrNull { it.hasAttr("selected") }
            ?: personaOptions.firstOrNull()
        val hasPersonaForm = personaForm?.attr("method").equals("post", ignoreCase = true) &&
            personaSelect != null && !personaSelect.hasAttr("disabled") &&
            !selectedPersona?.attr("value").isNullOrBlank()
        val usedSlotsText = document.selectFirst("#persona_used").hvText()
        val slotCounts = SLOT_COUNTS.find(usedSlotsText)
        val usedCount = slotCounts?.groupValues?.get(1)?.toIntOrNull()
        val capacity = slotCounts?.groupValues?.get(2)?.toIntOrNull()
        val hasFreeSlots = usedCount != null && capacity != null && usedCount < capacity
        val createActions = document.select("#persona_new img[onclick]")
            .filter { !it.hasAttr("disabled") && !it.attr("src").substringBefore('?').endsWith("_d.png") }
            .map { it.attr("onclick") }
        val attributeForm = document.selectFirst("#attr_form")
        var attributesComplete = usableExperience != null && usableExperience >= 0 &&
            attributeForm?.attr("method").equals("post", ignoreCase = true) &&
            attributeForm?.selectFirst("input[name=attr_apply]:not([disabled])")?.attr("value") == "1"
        val attributes = document.select("#attr_table tbody tr").mapNotNull { row ->
            val display = row.selectFirst("td[id$=_display]") ?: return@mapNotNull null
            val key = display.id().removeSuffix("_display")
            if (key !in ATTRIBUTE_KEYS) return@mapNotNull null
            val cells = row.select("td")
            val deltaInput = attributeForm?.selectFirst("input[name=${key}_delta]")
            val pendingDelta = attributeDeltas.intValue(key)
                ?: deltaInput?.attr("value")?.toIntOrNull()
                ?: row.selectFirst("td[id$=_text]").hvText().gameInt()
            val baseValue = currentAttributes.intValue(key)
            val value = if (baseValue != null && pendingDelta != null) {
                (baseValue.toLong() + pendingDelta).takeIf { it in 0..Int.MAX_VALUE }?.toInt()
            } else {
                display.hvText().gameInt()
            }
            val costText = row.selectFirst("td[id=${key}_left]")?.hvText()
            val nextExperience = if (costText == "" && baseValue != null && pendingDelta != null && value != null) {
                AttributeAllocation.nextExperienceCost(value).takeUnless { it == Long.MAX_VALUE }
            } else costText?.gameLong()
            attributesComplete = attributesComplete && value != null && value >= 0 &&
                pendingDelta != null && nextExperience != null && nextExperience >= 0 &&
                deltaInput != null && !deltaInput.hasAttr("disabled")
            CharacterAttribute(
                key = key,
                name = cells.firstOrNull().hvText(),
                value = value ?: 0,
                artifactBonus = cells.getOrNull(2).hvText(),
                equipmentBonus = cells.getOrNull(3).hvText(),
                pendingDelta = pendingDelta ?: 0,
                nextExperience = nextExperience ?: 0L,
            )
        }

        val level = document.selectFirst("#level_readout").hvText()
        return CharacterPage(
            worldName = document.selectFirst("#world_readout").hvText(),
            level = level,
            levelExperience = levelExperience(level.hvPlayerLevel(), document.selectFirst("#level_details").hvText()),
            isekaiBonus = document.selectFirst("#pabonus")?.hvText()?.substringAfter(':')?.trim()?.takeIf { it.isNotEmpty() },
            stamina = document.selectFirst("#stamina_readout").hvText(),
            personaId = selectedPersona?.attr("value").orEmpty(),
            personaName = selectedPersona.hvText(),
            personaOptions = personaOptions.map { PersonaOption(it.attr("value"), it.hvText()) },
            usedPersonaSlots = usedSlotsText,
            usedPersonaCount = usedCount,
            personaSlotCapacity = capacity,
            canClonePersona = hasPersonaForm && hasFreeSlots &&
                personaForm?.selectFirst("input[name=persona_create]") != null &&
                createActions.any { CLONE_ACTION.containsMatchIn(it) },
            canCreateBlankPersona = hasPersonaForm && hasFreeSlots &&
                personaForm?.selectFirst("input[name=persona_create]") != null &&
                createActions.any { BLANK_ACTION.containsMatchIn(it) },
            availableExperience = usableExperience ?: 0L,
            attributes = attributes,
            proficiencyGroups = document.select("#prof_outer > div").mapNotNull { it.toStatGroup() },
            statGroups = document.select("#stats_scrollable > .spc").mapNotNull { heading ->
                val table = heading.nextElementSibling()?.takeIf { it.tagName() == "table" }
                    ?: return@mapNotNull null
                CharacterStatGroup(
                    name = heading.hvText(title = true),
                    values = table.select("tbody tr").mapNotNull { row ->
                        val cells = row.select("td")
                        if (cells.size < 2) null else CharacterStat(
                            label = cells[1].hvStatLabel(),
                            value = cells[0].hvText(),
                        )
                    },
                )
            },
            canEditAttributes = attributesComplete &&
                attributes.map { it.key }.toSet() == ATTRIBUTE_KEYS &&
                attributes.size == ATTRIBUTE_KEYS.size,
            canRenamePersona = hasPersonaForm &&
                personaForm?.selectFirst("input[name=persona_rename]") != null &&
                document.select("#persona_select [onclick]")
                    .any { RENAME_ACTION.containsMatchIn(it.attr("onclick")) },
            canSwitchPersona = hasPersonaForm,
            messages = document.select("#messagebox_inner > p").map { it.hvText() }
                .filter(String::isNotBlank),
        )
    }

    /** Validates cumulative EXP and the server's remaining amount before calculating progress.
     * @param level Int? from the player readout. @param details String from the level tooltip.
     * @return LevelExperience? absent at the cap or without a consistent reading. Callers: parse(Document).
     */
    private fun levelExperience(level: Int?, details: String): LevelExperience? {
        if (level == null || level !in 1 until 500) return null
        val fields = LEVEL_DETAILS.matchEntire(details)?.groupValues ?: return null
        val total = fields[1].gameLong() ?: return null
        val target = fields[2].gameLong() ?: return null
        val remaining = fields[3].gameLong() ?: return null
        // HVUT's cumulative EXP curve starts at zero for a new character.
        val start = if (level == 1) 0L else Math.round((level + 3.0).pow(2.850263212287058.pow(1.0 + level / 1000.0)))
        if (total < start || target <= total || remaining != target - total) return null
        return LevelExperience(level, total, start, target)
    }

    private fun Element.toStatGroup(): CharacterStatGroup? {
        val title = children().firstOrNull { it.tagName() == "div" }.hvText()
        val table = children().firstOrNull { it.tagName() == "table" } ?: return null
        if (title.isBlank()) return null
        return CharacterStatGroup(
            name = title,
            values = table.select("tbody tr").mapNotNull { row ->
                val cells = row.select("td")
                if (cells.size < 2) null else CharacterStat(
                    label = cells[0].hvText(),
                    value = cells[1].hvText(),
                )
            },
        )
    }

    private fun scriptObject(scripts: String, name: String): JSONObject? =
        Regex("""\b${Regex.escape(name)}\s*=\s*(\{[^{}]*\})\s*;""")
            .find(scripts)?.groupValues?.get(1)
            ?.let { runCatching { JSONObject(it) }.getOrNull() }

    private fun scriptLong(scripts: String, name: String): Long? =
        Regex("""\b${Regex.escape(name)}\s*=\s*(-?\d+)\s*;""")
            .find(scripts)?.groupValues?.get(1)?.toLongOrNull()

    private fun JSONObject?.intValue(key: String): Int? =
        this?.opt(key)?.toString()?.toIntOrNull()

    private fun String.gameLong(): Long? = replace(",", "").trim().toLongOrNull()

    private fun String.gameInt(): Int? =
        gameLong()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.toInt()

    private val ATTRIBUTE_KEYS = setOf("str", "dex", "agi", "end", "int", "wis")
    private val LEVEL_DETAILS = Regex("""([\d,]+)\s*/\s*([\d,]+)\s*Next:\s*([\d,]+)""", RegexOption.IGNORE_CASE)
    private val SLOT_COUNTS = Regex("""(\d+)\s*/\s*(\d+)""")
    private val CLONE_ACTION = Regex("""\bdo_persona_create_clone\s*\(""")
    private val BLANK_ACTION = Regex("""\bdo_persona_create_blank\s*\(""")
    private val RENAME_ACTION = Regex("""\bdo_persona_rename\s*\(""")
}

