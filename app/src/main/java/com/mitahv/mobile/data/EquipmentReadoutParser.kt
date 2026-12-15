package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import okhttp3.HttpUrl
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

internal object EquipmentReadoutParser {
    /** Reads the item heading, rolls and provenance from a public equipment page.
     * @param html Authenticated HTML from the validated public equipment URL.
     * @return [EquipmentDetail] with the display and original names. Throws on missing detail or expired sign-in.
     * Callers: HentaiVerseClient.fetchLinkedEquipment.
     */
    fun parsePublicPage(html: String): EquipmentDetail {
        val doc = Jsoup.parse(html)
        val pane = doc.selectFirst(".showequip") ?: run {
            if (doc.body().text().contains("You must be logged on to visit the HentaiVerse", ignoreCase = true))
                throw LoginException("Equipment requires sign-in")
            throw PageParseException()
        }
        val heading = pane.children().firstOrNull() ?: throw PageParseException()
        val title = heading.hvText()
        val original = heading.children().lastOrNull().hvText()
            .takeIf { it.startsWith('(') && it.endsWith(')') && it != title }
        val name = if (original == null) title else title.removeSuffix(original).trimEnd()
        if (name.isBlank()) throw PageParseException()
        val originalName = original?.removeSurrounding("(", ")")
        val stats = parse(pane, originalName ?: name, doc.selectFirst("#charmslots")) ?: throw PageParseException()
        val provenance = pane.select("> div > p").map { it.hvText() }.filter { it.isNotBlank() }
        return EquipmentDetail(name, stats.copy(metadata = stats.metadata + provenance), originalName)
    }

    private val tier = Regex("""(?i)\bTier\s+(\d+)\s*/\s*(\d+)\s*/\s*(\d+)""")
    private val base = Regex("""(?i)\bBase:\s*([+-]?\d+(?:\.\d+)?)""")
    private val number = Regex("""^([+-]?\d+(?:\.\d+)?)(?:\s+(.+))?$""")
    private val equipmentPenalty = Regex("""(Burden|Interference):\s*(None|\d+(?:\.\d+)?)""")

    /** 将装备字典中的原名、详情和公开链接绑定到同一件实物。
     * @param page HttpUrl，来源页面。@param id String?，装备编号。@param record JSONObject?，对应装备记录。
     * @param label String，页面显示的名称。@param comparison String，换装页当前装备的独立详情。
     * @return EquipmentReadout?，没有可读的详情时为空。
     * Callers: CharacterSectionsParser.equipment、BazaarSectionsParser.Page.armory/mail、ArmoryStatFusionParser.parse、BattleModesParser.itemWorld。
     */
    fun parseRecord(page: HttpUrl, id: String?, record: JSONObject?, label: String, comparison: String = ""): EquipmentReadout? {
        val name = (record?.opt("n") as? String)?.takeIf(String::isNotBlank)
            ?: (record?.opt("t") as? String)?.takeIf(String::isNotBlank) ?: label
        val html = comparison.ifBlank { record?.optString("d").orEmpty() }
        return parse(html, name)?.copy(equipmentId = id, publicUrl = EquipmentLink.fromRecord(page, id, record)?.url)
    }

    /** Reads one game-provided equipment tooltip.
     * @param html HTML from the equipment record. @param name Original equipment name.
     * @return Structured readout, or null if the record contains no tooltip. Callers: parseRecord and parser tests.
     */
    fun parse(html: String, name: String): EquipmentReadout? =
        if (html.isBlank()) null else parse(Jsoup.parseBodyFragment(html), name)

    /** Reads base rolls and installed charms, separating forge and IW levels from free-form metadata.
     * @param root Container of this equipment's stats. @param name Canonical name for quality and affixes.
     * @param charmSlots Slot container belonging to this equipment.
     * @return Parsed metadata, groups and roll values, or null for an empty equipment pane.
     * Callers: parse(String, String), parsePublicPage, HentaiVerseClient and BazaarSectionsParser.
     */
    fun parse(root: Element?, name: String, charmSlots: Element? = null): EquipmentReadout? {
        val eq = root?.selectFirst(".eq") ?: return null
        val category = eq.selectFirst(".eqt").hvText()
        val tierLabel = tier.find(category)
        val levels = tierLabel?.groupValues?.drop(1)?.map { it.toInt() }
        val canonical = name.trimStart { !it.isLetter() }
        val grade = canonical.substringBefore(' ')
        val quality = when (grade) {
            "Fine" -> RollQuality.Superior
            "Flimsy" -> RollQuality.Crude
            else -> RollQuality.entries.find { it.name == grade }
        }
        val current = levels?.let { it[0] + it[1] } ?: 0
        val target = levels?.let { 2 * it[2] } ?: quality?.forgeCap
        val installed = EquipmentForge.installed(charmSlots)
        val forge = EquipmentForge(canonical, category, levels != null, installed)
        val lines = mutableListOf<String>()
        val metadata = mutableListOf<String>()
        val groups = linkedMapOf<String, MutableList<EquipmentStat>>()
        val penalties = mutableListOf<EquipmentStat>()
        for (block in eq.children()) {
            if (block.hasClass("ex") || block.hasClass("ep")) {
                lines += block.children().map { it.hvText() }
                val header = block.children().firstOrNull()?.takeIf { block.hasClass("ep") && it.childrenSize() == 0 }
                val rows = block.children().filter { it !== header }
                for (row in rows) {
                    val group = header.hvText()
                    if (row.hvText().isNotBlank()) groups.getOrPut(group) { mutableListOf() } += stat(row, group, forge, current, target)
                }
            } else {
                val line = block.hvText()
                if (line.isBlank()) continue
                lines += line
                if (block.hasClass("eqt") && tierLabel != null) {
                    metadata += category.split(tierLabel.value).map(String::trim).filter(String::isNotBlank)
                } else if (block.hasClass("eqc") && equipmentPenalty.containsMatchIn(line)) {
                    for (match in equipmentPenalty.findAll(line)) {
                        val (label, displayed) = match.destructured
                        val amount = if (displayed == "None") 0.0 else displayed.toDouble()
                        penalties += EquipmentStat(label, if (displayed == "None") "0" else displayed, amount = amount)
                    }
                } else if (block.hasAttr("title") && base.containsMatchIn(block.attr("title"))) {
                    groups.getOrPut("") { mutableListOf() } += stat(block, "", forge, current, target)
                } else if (line != name && line != canonical) {
                    metadata += block.wholeText().split(Regex("""(?:\s*\u00a0\s*)+|\s{2,}"""))
                        .map(String::trim).filter(String::isNotBlank)
                }
            }
        }
        if (penalties.isNotEmpty()) groups.getOrPut("") { mutableListOf() }.addAll(penalties)
        return EquipmentReadout(quality, metadata, groups.map { EquipmentStatGroup(it.key, it.value) },
            current, target, lines.filter(String::isNotBlank), charmBonuses = forge.fixedCharms(),
            levels = levels?.let { EquipmentLevels(it[0], it[1]) }, installedCharms = installed,
            charmCapacity = charmSlots?.select(".eqcharm")?.size ?: 0, category = category,
            canonicalName = canonical.trimEnd()).takeIf { it.sourceLines.isNotEmpty() }
    }

    /** Preserves the displayed units while extracting the raw roll and forgeable numeric part.
     * @param row HTML stat row. @param group Parent stat group. @param forge Equipment-specific forge rules.
     * @param current Current tier total. @param target Maximum tier total, if known.
     * @return EquipmentStat with the original display and available calculations. Callers: parse(Element, String, Element).
     */
    private fun stat(row: Element, group: String, forge: EquipmentForge, current: Int, target: Int?): EquipmentStat {
        val span = row.selectFirst("span")
        val match = number.matchEntire(span.hvText())
        val first = row.children().firstOrNull()
        val damageLabel = match?.groupValues?.get(2).orEmpty()
        val label = damageLabel.ifEmpty { first?.takeIf { it !== span }?.hvText().orEmpty().removeSuffix(":") }
        if (label.isBlank() || match == null) return EquipmentStat(row.hvText(), "")
        val digits = match.groupValues[1]
        val unit = if (damageLabel.isEmpty()) row.children().drop(2).joinToString("") { it.hvText() } else ""
        val value = if (damageLabel.isEmpty()) row.children().drop(1).joinToString("") { it.hvText() }
            else row.hvText().substringBefore(damageLabel).trim()
        val roll = base.find(row.attr("title"))?.groupValues?.get(1)?.toDoubleOrNull()
        val amount = if (value.startsWith('-') || value.startsWith('−')) -kotlin.math.abs(digits.toDouble()) else digits.toDouble()
        val projection = target?.let { forge.project(label, group, amount, current, it) }
        return EquipmentStat(label, value, roll, projection?.value, projection?.estimated == true, unit, amount)
    }
}
