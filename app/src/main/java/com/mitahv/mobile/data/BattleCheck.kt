package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

internal data class Supply(val name: String, val owned: Long, val minimum: Long)
internal data class SupplyOffer(val entry: BazaarSectionsEntry, val balance: Long)
internal data class CheckedSlot(
    val title: String, val detail: String, val originalEquipmentName: String?, val emptyEquipmentSlot: Boolean,
    val equipmentId: String?, val condition: String?, val energy: String?, val damagedCharm: Boolean = false,
)
internal data class RepairQuote(val materials: List<Supply>, val action: NativeAction?)

private val conditionPattern = Regex("""Condition:\s*(\d+(?:\.\d+)?)%""")
private val energyPattern = Regex("""Energy:\s*(\d+(?:\.\d+)?)%""")

private val supplyTargets = listOf("Draught" to 200L, "Potion" to 100L, "Elixir" to 10L).flatMap { (kind, minimum) ->
    listOf("Health", "Mana", "Spirit").map { stat -> "$stat $kind" to minimum }
}.toMap()

/** 仅从背包物品表中读取九种药品，不构建装入槽位的表单和提示说明。
 * @param doc Document 本次请求的物品页。
 * @return List<Supply> 按药品种类排列的库存。Callers: BattleCheckReader.load、BattleCheckTest。
 */
internal fun battleSupplies(doc: Document): List<Supply> {
    val inventory = doc.selectFirst("#item_outer #inv_item") ?: throw PageParseException()
    val counts = mutableMapOf<String, Long>()
    for (row in inventory.select("tr")) {
        val cells = row.select("td")
        val item = cells.firstOrNull()?.selectFirst("[id^=item_]") ?: continue
        val name = item.hvText()
        if (name in supplyTargets) counts[name] = cells.getOrNull(1).hvText().replace(",", "").toLongOrNull()
            ?: throw PageParseException()
    }
    return supplyTargets.map { (name, minimum) -> Supply(name, counts[name] ?: 0L, minimum) }
}

/** 提取当前套装的槽位和显示名称，无需等待装备字典。
 * @param doc Document 当前装备概览。@return List<CheckedSlot> 按页面排序的槽位。
 * Callers: HentaiVerseClient.fetchBattleSlots、BattleCheckTest。
 */
internal fun battleSlotOverview(doc: Document): List<CheckedSlot> {
    if (doc.selectFirst("#eqch_outer") == null) throw PageParseException()
    return doc.select("#eqsb .eqb").map { slot ->
        val item = slot.children().getOrNull(1)
        CheckedSlot(slot.children().firstOrNull().hvText(title = true), item.hvText(), null,
            item?.hasClass("eqempty") == true, CharacterSectionsParser.equippedId(slot), null, null)
    }.ifEmpty { throw PageParseException() }
}

/** 用本次装备字典补齐原名、耐久和能量，护符损坏由军械库报价判定。
 * @param slots List<CheckedSlot> 当前套装概览。@param scripts List<String> 页面内嵌和外部装备字典。
 * @return List<CheckedSlot> 按槽位排序的装备状态。Callers: HentaiVerseClient.fetchBattleSlots、BattleCheckTest。
 */
internal fun battleSlots(slots: List<CheckedSlot>, scripts: List<String>): List<CheckedSlot> {
    val equipment = scripts.firstNotNullOfOrNull { HvScriptObjectParser.parse(it, "dynjs_equip") } ?: return slots
    return slots.map { slot ->
        if (slot.emptyEquipmentSlot || slot.equipmentId == null) return@map slot
        val data = equipment.optJSONObject(slot.equipmentId) ?: return@map slot
        val original = data.optString("n").takeIf(String::isNotBlank)
        val label = if (original != null) data.optString("t").ifBlank { slot.detail } else slot.detail
        val text = data.optString("d").takeIf(String::isNotBlank)?.let {
            Jsoup.parseBodyFragment(it).selectFirst(".eq").hvText()
        }.orEmpty()
        slot.copy(detail = label, originalEquipmentName = original,
            condition = conditionPattern.find(text)?.groupValues?.get(1), energy = energyPattern.find(text)?.groupValues?.get(1))
    }
}

/** One world's current loadout. Other equipment sets can also appear in the armory's Equipped filter. */
internal class BattleCheck(equipment: List<CheckedSlot>, armory: BazaarSectionsPage) {
    private val form = armory.forms.singleOrNull { it.equipmentMode == "repair" }
    private val repairable: Set<String>
    val slots = equipment.map { slot ->
        val costs = form?.equipmentCosts?.get(slot.equipmentId)?.items
        slot.copy(damagedCharm = costs?.keys?.any { it.toIntOrNull() in charmMaterialIds } == true)
    }
    val incomplete = slots.any { slot ->
        !slot.emptyEquipmentSlot && (slot.condition == null || slot.equipmentId == null ||
            (slot.condition.toDouble() == 0.0 || slot.energy?.toDouble() == 0.0) && slot.equipmentId !in form?.equipmentCosts.orEmpty())
    }

    init {
        val active = slots.filterNot { it.emptyEquipmentSlot }.mapNotNull { it.equipmentId }.toSet()
        repairable = form?.equipmentCosts?.filterKeys { it in active }?.filterValues { cost ->
            val items = cost.items?.filterKeys { it.toIntOrNull() !in charmMaterialIds } ?: throw PageParseException()
            if (items.any { (id, count) -> id !in form.materials || count <= 0 }) throw PageParseException()
            items.isNotEmpty()
        }?.keys.orEmpty()
    }

    /** 只报价当前套装的基础修理，排除其他套装和更换护符的费用。
     * @param selected String? 单件编号，null 表示全部穿戴装备。
     * @return RepairQuote 材料需求与通过库存校验的操作。Callers: BattleCheckContent、BattleCheckTest。
     */
    fun quote(selected: String?): RepairQuote {
        val repair = form ?: return RepairQuote(emptyList(), null)
        val values = repair.fields.filter { it.kind == "checkbox" }.associate { field ->
            val include = field.name == "eqids[]" && field.value in repairable && (selected == null || selected == field.value)
            field.key to if (include) field.value else ""
        }
        val materials = repair.equipmentMaterialTotals(values).filterKeys { it.toIntOrNull() !in charmMaterialIds }.map { (id, required) ->
            val material = repair.materials.getValue(id)
            Supply(material.name, material.owned, required)
        }
        val action = repair.actions.singleOrNull()?.takeIf { !incomplete && materials.isNotEmpty() && it.method == "POST" &&
            repair.validationError(it, values) == null }?.let { repair.submit(it, values) }
        return RepairQuote(materials, action)
    }
}

/** 战前状态只在用户打开面板时读取，遭遇战始终使用永久世界。 */
internal class BattleCheckReader(private val client: HentaiVerseClient, private val site: HvSite, val world: HvWorld) {
    /** 并行读取穿戴、库存和修理报价，按各自的到达顺序在调用方上下文交付数据。
     * @param onSlots (List<CheckedSlot>) -> Unit 有外部字典时先交付槽位，读取详情后交付实时状态。
     * @param target HvWorld 实际开战世界。@param onSupplies (List<Supply>) -> Unit 在调用方上下文展示本次库存。
     * @return BattleCheck 当前世界的装备状态和修理报价。Callers: BattlePreparation、BattleCheckTest。
     */
    suspend fun load(target: HvWorld, onSlots: (List<CheckedSlot>) -> Unit,
        onSupplies: (List<Supply>) -> Unit): BattleCheck = coroutineScope {
        val gear = async { client.fetchBattleSlots(target, onSlots).also(onSlots) }
        val armory = async(Dispatchers.Default) { readArmory(target) }
        val supplies = withContext(Dispatchers.Default) {
            val url = HvRoute.ItemInventory.url(target, site)
            val response = client.fetchPage(target, url, forceNetwork = true)
            if (response.url != url) throw PageParseException()
            battleSupplies(Jsoup.parse(response.html, url.toString()))
        }
        onSupplies(supplies)
        BattleCheck(gear.await(), armory.await())
    }

    /** 核对已装备物品的修理页面和提交凭据。
     * @param target HvWorld 实际开战世界。@return BazaarSectionsPage 本次修理报价。Callers: load。
     */
    private suspend fun readArmory(target: HvWorld): BazaarSectionsPage {
        val url = HvRoute.Armory.url(target, site).newBuilder().addQueryParameter("screen", "repair")
            .addQueryParameter("filter", "equipped").build()
        val response = client.fetchPage(target, url, forceNetwork = true)
        val doc = Jsoup.parse(response.html, url.toString())
        if (response.url != url || doc.selectFirst("#armory_outer #equipform #equiplist") == null) throw PageParseException()
        val armory = BazaarSectionsParser.parse(doc, HvRoute.Armory, target, url)
        if (doc.selectFirst("#equiplist input[name='eqids[]']") != null) {
            val form = armory.forms.singleOrNull { it.equipmentMode == "repair" } ?: throw PageParseException()
            val action = form.actions.singleOrNull() ?: throw PageParseException()
            if (action.url != url || action.method != "POST" || action.fields.none { it.first == "postoken" && it.second.isNotBlank() })
                throw PageParseException()
        }
        return armory
    }

    /** 读取本次选中药品的实时商店报价，只接受购买栏中唯一匹配的商品。
     * @param target HvWorld 战斗所属世界。@param supply Supply 九宫格选中的药品。
     * @return SupplyOffer? 含余额和数量上限的报价，商店未列出该药品时为空。Callers: BattlePreparation、BattleCheckTest。
     */
    suspend fun offer(target: HvWorld, supply: Supply): SupplyOffer? = withContext(Dispatchers.Default) {
        val url = HvRoute.Bazaar.url(target, site)
        val response = client.fetchPage(target, url, forceNetwork = true)
        val doc = Jsoup.parse(response.html, url.toString())
        if (response.url != url || doc.selectFirst("#itshop_outer #shop_pane") == null) throw PageParseException()
        val shop = BazaarSectionsParser.parse(doc, HvRoute.Bazaar, target, url)
        val balance = shop.shopBalance ?: throw PageParseException()
        val matches = shop.sections.single { it.title == "Item Shop" }.entries.filter { it.title == supply.name }
        if (matches.isEmpty()) return@withContext null
        val entry = matches.singleOrNull() ?: throw PageParseException()
        val quantity = entry.quantity ?: throw PageParseException()
        val action = quantity.action
        if (action.url != url || action.method != "POST" || quantity.unitCost == null || quantity.unitCost <= 0 ||
            action.fields.singleOrNull { it.first == "storetoken" }?.second.isNullOrBlank()) throw PageParseException()
        SupplyOffer(entry, balance)
    }

    /** 提交已确认的修理或购买表单并读取对应页面的服务器消息，不重试交易。
     * @param target HvWorld 报价所属世界。@param action NativeAction 已校验的请求。
     * @return List<String> 服务器回执。Callers: BattlePreparation。
     */
    suspend fun submit(target: HvWorld, action: NativeAction): List<String> = withContext(Dispatchers.Default) {
        val root = if (action.url == HvRoute.Bazaar.url(target, site)) "#itshop_outer" else "#armory_outer"
        val response = client.executeNativeAction(target, action)
        val doc = Jsoup.parse(response.html)
        if (doc.selectFirst(root) == null) throw PageParseException()
        doc.select("#messagebox_inner > p").map { it.hvText() }.filter(String::isNotBlank)
    }
}
