package com.mitahv.mobile.data

import com.mitahv.mobile.model.*
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.jsoup.Jsoup
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class BattleCheckTest {
    private val world = HvWorld.Persistent
    private val url = HvRoute.Armory.url(world).newBuilder().addQueryParameter("screen", "repair")
        .addQueryParameter("filter", "equipped").build()

    /** 读取项目脱敏样本。@param file String 资源路径。@return String 页面或字典。
     * Callers: overview、equipment、inventory、repair、activeSetOnly、missingReadoutAndEmptyInventory、
     * stockPrecedesFreshEquipment、equipmentProgressIsIndependent、renamedSlotAndMalformedStock。
     */
    private fun fixture(file: String) = requireNotNull(javaClass.getResource("/$file")).readText()
    private val overview = battleSlotOverview(Jsoup.parse(fixture("character-sections/equipment.html")))
    private val equipment = battleSlots(overview,
        listOf(fixture("character-sections/equipment-data.js")))
    private val inventory = battleSupplies(Jsoup.parse(fixture("character-sections/inventory.html")))
    private val repair = BazaarSectionsParser.parse(fixture("armory/repair-equipped.html"), HvRoute.Armory, world, url)

    /** 核对真实装备、空副手、超额耐久和库存顺序。无参数。@return Unit。Callers: JUnit 4。 */
    @Test fun realEquipmentAndStock() {
        val check = BattleCheck(equipment, repair)
        assertFalse(check.incomplete)
        assertEquals(7, check.slots.size)
        assertTrue(check.slots[1].emptyEquipmentSlot)
        assertEquals("106", check.slots.first().condition)
        assertEquals("106", check.slots.first().energy)
        assertEquals(9, inventory.size)
        assertEquals(Supply("Health Draught", 52519, 200), inventory[0])
        assertEquals(Supply("Health Potion", 12349, 100), inventory[3])
        assertEquals(Supply("Health Elixir", 883, 10), inventory[6])
        assertNull(check.quote(null).action)
    }

    /** 检查套装范围、合并材料、缺料禁止修理、单件提交与排除护符。无参数。@return Unit。Callers: JUnit 4。 */
    @Test fun activeSetOnly() {
        val rows = equipment.filterNot { it.emptyEquipmentSlot }
        val equipped = listOf(rows[0].copy(equipmentId = "316048964"), rows[1].copy(equipmentId = "310252307"))
        val html = fixture("armory/repair-equipped.html").replace("\"61501\":2", "\"61501\":2,\"62001\":1")
        val check = BattleCheck(equipped, BazaarSectionsParser.parse(html, HvRoute.Armory, world, url))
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
        val both = BattleCheck(equipped, BazaarSectionsParser.parse(funded, HvRoute.Armory, world, url))
        assertEquals(listOf("postoken" to "test-armory-token", "eqids[]" to "316048964", "eqids[]" to "310252307"),
            requireNotNull(both.quote(null).action).fields)
    }

    /** 缺少装备字典时不得修理，空库存报告为零。无参数。@return Unit。Callers: JUnit 4。 */
    @Test fun missingReadoutAndEmptyInventory() {
        val empty = battleSupplies(Jsoup.parse("<div id=item_outer><div id=inv_item></div></div>"))
        val gear = battleSlots(overview, emptyList())
        val check = BattleCheck(gear, repair)
        assertTrue(check.incomplete)
        assertTrue(empty.all { it.owned == 0L })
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

    /** 阻塞装备字典直至库存已交付，验证同一地址刷新时不沿用旧耐久，失败时不返回旧报价。
     * 无参数。@return Unit。Callers: JUnit 4。
     */
    @Test fun stockPrecedesFreshEquipment() {
        val pages = mapOf(
            HvRoute.Equipment.url(world) to fixture("character-sections/equipment.html").replace("<body>",
                """<body><script src="/dynjs/1795200978/example/equip-1234.js"></script>"""),
            HvRoute.ItemInventory.url(world) to fixture("character-sections/inventory.html"),
            url to fixture("armory/repair-equipped.html"),
        )
        val dictionary = fixture("character-sections/equipment-data.js")
        val delivered = CountDownLatch(1)
        val reads = AtomicInteger()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.method != "GET" || !request.cacheControl.noCache) throw IOException("Expected fresh GET")
            val body = if (request.url.encodedPath.endsWith("/equip-1234.js")) {
                if (!delivered.await(5, TimeUnit.SECONDS)) throw IOException("Inventory was blocked by equipment")
                when (reads.incrementAndGet()) {
                    1 -> dictionary
                    2 -> dictionary.replace("Condition: 106%", "Condition: 12.5%")
                    else -> throw IOException("Dictionary unavailable")
                }
            } else pages.getValue(request.url)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        val reader = BattleCheckReader(HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Main, http), HvSite.Main, HvWorld.Isekai)
        runBlocking {
            val first = reader.load(world, onSlots = {}) { stock ->
                assertEquals(inventory, stock)
                delivered.countDown()
            }
            assertEquals("106", first.slots.first().condition)
            val second = reader.load(world, onSlots = {}) { assertEquals(inventory, it) }
            assertEquals("12.5", second.slots.first().condition)
        }
        val error = assertThrows(IOException::class.java) { runBlocking { reader.load(world, onSlots = {}) { } } }
        assertEquals("Dictionary unavailable", error.message)
        assertEquals(3, reads.get())
    }

    /** 详情等待槽位展示，库存和军械库等待耐久展示，验证三个阶段可独立推进。
     * 无参数。@return Unit。Callers: JUnit 4。
     */
    @Test fun equipmentProgressIsIndependent() {
        val page = fixture("character-sections/equipment.html").replace("<body>",
            """<body><script src="/dynjs/1795200978/example/equip-1234.js"></script>""")
        val namesReady = CountDownLatch(1)
        val statusReady = CountDownLatch(1)
        val requests = AtomicInteger()
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests.incrementAndGet()
            val body = when (request.url) {
                HvRoute.Equipment.url(world) -> page
                HvRoute.ItemInventory.url(world), url -> {
                    if (!statusReady.await(5, TimeUnit.SECONDS)) throw IOException("Equipment blocked by stock or repair")
                    fixture(if (request.url == url) "armory/repair-equipped.html" else "character-sections/inventory.html")
                }
                else -> {
                    if (!namesReady.await(5, TimeUnit.SECONDS)) throw IOException("Names blocked by dictionary")
                    fixture("character-sections/equipment-data.js")
                }
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody()).build()
        }.build()
        val reader = BattleCheckReader(HentaiVerseClient(CookieJar.NO_COOKIES, HvSite.Main, http), HvSite.Main, world)
        val stages = mutableListOf<List<CheckedSlot>>()
        val caller = Thread.currentThread()
        val result = runBlocking {
            reader.load(world, onSlots = { slots ->
                assertSame(caller, Thread.currentThread())
                stages.add(slots)
                if (slots.first().condition == null) namesReady.countDown() else statusReady.countDown()
            }) { assertEquals(inventory, it) }
        }
        assertEquals(listOf(overview, equipment), stages)
        assertTrue(stages.first().first().detail.contains("Willow Staff"))
        assertEquals("106", stages.last().first().energy)
        assertFalse(result.incomplete)
        assertEquals(4, requests.get())
    }

    /** 校验精简解析保留改名、原名和当前装备编号，并拒绝无效的药品数量。
     * 无参数。@return Unit。Callers: JUnit 4。
     */
    @Test fun renamedSlotAndMalformedStock() {
        val html = fixture("character-sections/equipment.html").replace("<body>",
            """<body><script>var dynjs_equip={"303429104":{"t":"My staff","n":"Original staff"}};</script>""")
        val doc = Jsoup.parse(html)
        val slot = battleSlots(battleSlotOverview(doc), doc.select("script").map { it.data() }).first()
        assertEquals("303429104", slot.equipmentId)
        assertEquals("My staff", slot.detail)
        assertEquals("Original staff", slot.originalEquipmentName)
        assertNull(slot.condition)
        val invalid = fixture("character-sections/inventory.html").replace("52519", "?")
        assertThrows(PageParseException::class.java) { battleSupplies(Jsoup.parse(invalid)) }
    }
}
