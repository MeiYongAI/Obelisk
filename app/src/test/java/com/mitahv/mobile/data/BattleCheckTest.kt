package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class BattleCheckTest {
    private val world = HvWorld.Persistent
    private val url = HvRoute.Armory.url(world).newBuilder().addQueryParameter("screen", "repair")
        .addQueryParameter("filter", "equipped").build()

    /** 读取项目脱敏样本。@param file String 资源路径。@return String 页面或字典。
     * Callers: equipment、inventory、repair、activeSetOnly、missingReadoutAndEmptyInventory。
     */
    private fun fixture(file: String) = requireNotNull(javaClass.getResource("/$file")).readText()
    private val equipment = CharacterSectionsParser.parse(fixture("character-sections/equipment.html"), HvRoute.Equipment,
        world, supplementalScripts = listOf(fixture("character-sections/equipment-data.js")))
    private val inventory = CharacterSectionsParser.parse(fixture("character-sections/inventory.html"), HvRoute.ItemInventory, world)
    private val repair = BazaarSectionsParser.parse(fixture("armory/repair-equipped.html"), HvRoute.Armory, world, url)

    /** 核对真实装备、空副手、超额耐久和库存顺序。无参数。@return Unit。Callers: JUnit 4。 */
    @Test fun realEquipmentAndStock() {
        val check = BattleCheck(equipment, inventory, repair)
        assertFalse(check.incomplete)
        assertEquals(7, check.slots.size)
        assertTrue(check.slots[1].row.emptyEquipmentSlot)
        assertEquals("106", check.slots.first().condition)
        assertEquals("106", check.slots.first().energy)
        assertEquals(9, check.supplies.size)
        assertEquals(Supply("Health Draught", 52519, 200), check.supplies[0])
        assertEquals(Supply("Health Potion", 12349, 100), check.supplies[3])
        assertEquals(Supply("Health Elixir", 883, 10), check.supplies[6])
        assertNull(check.quote(null).action)
    }

    /** 检查套装范围、合并材料、缺料禁止修理、单件提交与排除护符。无参数。@return Unit。Callers: JUnit 4。 */
    @Test fun activeSetOnly() {
        val rows = equipment.groups.first { it.title == "Equipment Slots" }.rows.filterNot { it.emptyEquipmentSlot }
        val equipped = equipment.copy(groups = listOf(CharacterSectionGroup("Equipment Slots", listOf(
            rows[0].copy(equipmentId = "316048964"), rows[1].copy(equipmentId = "310252307")))))
        val html = fixture("armory/repair-equipped.html").replace("\"61501\":2", "\"61501\":2,\"62001\":1")
        val check = BattleCheck(equipped, inventory, BazaarSectionsParser.parse(html, HvRoute.Armory, world, url))
        assertTrue(check.slots[1].damagedCharm)
        val all = check.quote(null)
        assertNull(all.action)
        assertEquals(setOf(Supply("Scrap Metal", 0, 9), Supply("Energy Cell", 74, 3),
            Supply("Featherweight Shard", 612, 2)), all.materials.toSet())
        val single = check.quote("310252307")
        val action = requireNotNull(single.action)
        assertEquals(url, action.url)
        assertEquals(listOf("postoken" to "test-armory-token", "eqids[]" to "310252307"), action.fields)
        assertNull(check.quote("317904202").action)
        val funded = html.replace("\"Scrap Metal\",\"c\":0", "\"Scrap Metal\",\"c\":9")
        val both = BattleCheck(equipped, inventory, BazaarSectionsParser.parse(funded, HvRoute.Armory, world, url))
        assertEquals(listOf("postoken" to "test-armory-token", "eqids[]" to "316048964", "eqids[]" to "310252307"),
            requireNotNull(both.quote(null).action).fields)
    }

    /** 缺少装备字典时不得修理，空库存报告为零。无参数。@return Unit。Callers: JUnit 4。 */
    @Test fun missingReadoutAndEmptyInventory() {
        val empty = CharacterSectionsParser.parse("<div id=item_outer><div id=inv_item></div></div>", HvRoute.ItemInventory, world)
        val gear = CharacterSectionsParser.parse(fixture("character-sections/equipment.html"), HvRoute.Equipment, world)
        val check = BattleCheck(gear, empty, repair)
        assertTrue(check.incomplete)
        assertTrue(check.supplies.all { it.owned == 0L })
        assertNull(check.quote(null).action)
    }

    /** 核对报价来源、世界、购买上限和表单校验，排除同名出售项。无参数。@return Unit。Callers: JUnit 4。 */
    @Test fun supplyPurchaseUsesFreshShopOffer() {
        val supply = Supply("Health Draught", 0, 200)
        val shop = """<div id=itshop_outer><div id=networth>Credits: 2,500</div>
            <form id=shopform method=post><input type=hidden name=storetoken value=fixture></form>
            <div id=item_pane><div onclick="itemshop.set_item('item_pane',11191,4,1)">Health Draught</div></div>
            <div id=shop_pane><div onclick="itemshop.set_item('shop_pane',11191,400,25)">Health Draught</div></div></div>"""
        var html = shop
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals(HvRoute.Bazaar.url(world), request.url)
            assertTrue(request.cacheControl.noCache)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(html.toResponseBody()).build()
        }.build()
        val reader = BattleCheckReader(HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Main, http), HvSite.Main, HvWorld.Isekai)
        val quote = requireNotNull(runBlocking { reader.offer(world, supply) })
        assertEquals(2500L, quote.balance)
        assertEquals(4L, quote.entry.shopItem!!.owned)
        val quantity = requireNotNull(quote.entry.quantity)
        assertEquals(100L, quantity.maximum)
        assertEquals(listOf("storetoken" to "fixture", "select_mode" to "shop_pane", "select_item" to "11191",
            "select_count" to "10"), quantity.submit(10).fields)
        assertThrows(IllegalArgumentException::class.java) { quantity.submit(101) }
        html = shop.replace("400,25", "3,25")
        assertEquals(3L, runBlocking { reader.offer(world, supply) }!!.entry.quantity!!.maximum)
        for (empty in listOf(shop.replace("2,500", "24"), shop.replace("400,25", "0,25"))) {
            html = empty
            assertFalse(runBlocking { reader.offer(world, supply) }!!.entry.enabled)
        }
        html = shop.replace("400,25)\">Health", "400,25)\">Mana")
        assertNull(runBlocking { reader.offer(world, supply) })
        for (bad in listOf("storetoken", "Credits:", "method=post", "id=shop_pane")) {
            html = shop.replace(bad, "")
            assertThrows(PageParseException::class.java) { runBlocking { reader.offer(world, supply) } }
        }
    }
}
