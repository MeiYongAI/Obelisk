package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup

internal data class Supply(val name: String, val owned: Long, val minimum: Long)
internal data class SupplyOffer(val entry: BazaarSectionsEntry, val balance: Long)
internal data class CheckedSlot(val row: CharacterSectionRow, val condition: String?, val energy: String?, val damagedCharm: Boolean)
internal data class RepairQuote(val materials: List<Supply>, val action: NativeAction?)

private val conditionPattern = Regex("""Condition:\s*(\d+(?:\.\d+)?)%""")
private val energyPattern = Regex("""Energy:\s*(\d+(?:\.\d+)?)%""")

/** One world's current loadout. Other equipment sets can also appear in the armory's Equipped filter. */
internal class BattleCheck(equipment: CharacterSectionsPage, inventory: CharacterSectionsPage, armory: BazaarSectionsPage) {
    private val form = armory.forms.singleOrNull { it.equipmentMode == "repair" }
    private val repairable: Set<String>
    val slots = equipment.groups.singleOrNull { it.title == "Equipment Slots" }?.rows?.map { row ->
        val text = row.readout?.sourceLines.orEmpty().joinToString(" ")
        val costs = form?.equipmentCosts?.get(row.equipmentId)?.items
        CheckedSlot(row, conditionPattern.find(text)?.groupValues?.get(1), energyPattern.find(text)?.groupValues?.get(1),
            costs?.keys?.any { it.toIntOrNull() in charmMaterialIds } == true)
    }?.takeIf { it.isNotEmpty() } ?: throw PageParseException()
    val supplies: List<Supply>
    val incomplete = slots.any { slot ->
        !slot.row.emptyEquipmentSlot && (slot.condition == null || slot.row.equipmentId == null ||
            (slot.condition.toDouble() == 0.0 || slot.energy?.toDouble() == 0.0) && slot.row.equipmentId !in form?.equipmentCosts.orEmpty())
    }

    init {
        val active = slots.filterNot { it.row.emptyEquipmentSlot }.mapNotNull { it.row.equipmentId }.toSet()
        repairable = form?.equipmentCosts?.filterKeys { it in active }?.filterValues { cost ->
            val items = cost.items?.filterKeys { it.toIntOrNull() !in charmMaterialIds } ?: throw PageParseException()
            if (items.any { (id, count) -> id !in form.materials || count <= 0 }) throw PageParseException()
            items.isNotEmpty()
        }?.keys.orEmpty()
        val stock = inventory.groups.single { it.title == "Item Inventory" }.rows.associateBy { it.title }
        supplies = listOf("Draught" to 200L, "Potion" to 100L, "Elixir" to 10L).flatMap { (kind, threshold) ->
            listOf("Health", "Mana", "Spirit").map { stat ->
                val row = stock["$stat $kind"]
                val count = if (row == null) 0L else row.value.replace(",", "").toLongOrNull() ?: throw PageParseException()
                Supply("$stat $kind", count, threshold)
            }
        }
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
    /** 并行读取当前穿戴、消耗品和军械库的修理报价。
     * @param target HvWorld 实际开战世界。
     * @return BattleCheck 当前世界状态。Callers: BattlePreparation。
     */
    suspend fun load(target: HvWorld): BattleCheck = withContext(Dispatchers.Default) {
        val gear = async { client.fetchBattleEquipmentPage(target, withBonuses = true, refreshDetails = true) }
        val items = async {
            val url = HvRoute.ItemInventory.url(target, site)
            val response = client.fetchPage(target, url, forceNetwork = true)
            val doc = Jsoup.parse(response.html, url.toString())
            if (response.url != url || doc.selectFirst("#item_outer #inv_item") == null) throw PageParseException()
            CharacterSectionsParser.parse(doc, HvRoute.ItemInventory, target, url)
        }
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
        val gearPage = gear.await() ?: throw PageParseException()
        gearPage.detailFailure?.let { throw it }
        BattleCheck(gearPage.page, items.await(), armory)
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
