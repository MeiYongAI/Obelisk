package com.mitahv.mobile

import com.mitahv.mobile.data.CharacterSectionsParser
import com.mitahv.mobile.data.EquipmentLink
import com.mitahv.mobile.data.EquipmentReadoutParser
import com.mitahv.mobile.model.HvRoute
import com.mitahv.mobile.model.HvSite
import com.mitahv.mobile.model.HvWorld
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EquipmentShareTest {
    private val item = "Legendary Ethereal Estoc of Slaughter"
    private val detail = """<div class="eq"><div class="eqt">Two-handed Weapon &nbsp; Level 494 &nbsp; Tradeable</div>
        <div title="Base: 190">+<span>1234 Piercing Damage</span></div><div class="ep"><div>Primary Attributes</div>
        <div title="Base: 183"><div>Strength</div><div>+<span>65</span></div></div>
        <div title="Base: 190"><div>Dexterity</div><div>+<span>60</span></div></div>
        <div title="Base: 179"><div>Agility</div><div>+<span>57</span></div></div></div></div>"""
    private val page = HvRoute.Equipment.url(HvWorld.Persistent, HvSite.Alt)
    private val id = "319245714"
    private val key = "c788b566ca"
    private val url = "https://alt.hentaiverse.org/equip/$id/$key"

    /** 从配装页的改名实物生成完整示例，并验证可从论坛代码直接打开该链接。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun renamedEstocMatchesHvutAndRoundTrips() {
        val html = """<div id="eqch_outer"><div id="eqsb"><div class="eqb"><div>Main Hand</div>
            <div data-eid="$id">Alias</div></div></div></div>"""
        val record = JSONObject().put("k", key).put("t", "Alias").put("n", item).put("d", detail)
        val result = CharacterSectionsParser.parse(html, HvRoute.Equipment, HvWorld.Persistent, page,
            listOf("var dynjs_equip=${JSONObject().put(id, record)};"))
        val readout = requireNotNull(result.groups.single().rows.single().readout)
        assertEquals(url, readout.publicUrl.toString())
        val code = requireNotNull(readout.forumCode())
        assertEquals("[319245714] [url=https://alt.hentaiverse.org/equip/319245714/c788b566ca]" +
            "[b][color=#f90]Legendary[/color][/b] [color=#f00]Ethereal[/color] [b]Estoc[/b] " +
            "[b]of Slaughter[/b][/url] (Lv.494, AVG: 186, SDA)", code)
        assertEquals(url, EquipmentLink.fromSharedText(code)?.url.toString())
    }

    /** 核对世界、站点和公开地址格式，拒绝非法标识。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun linkRequiresPublicKeyAndExcludesPageFields() {
        val record = JSONObject().put("k", key).put("t", item).put("d", detail)
        for (world in HvWorld.entries) for (site in HvSite.entries) {
            val source = HvRoute.Armory.url(world, site).newBuilder().addQueryParameter("screen", "modify").build()
            val readout = requireNotNull(EquipmentReadoutParser.parseRecord(source, id, record, item))
            assertEquals("${world.baseUrl(site)}equip/$id/$key", readout.publicUrl.toString())
        }
        for (invalid in listOf(null, JSONObject.NULL, "", "../x", "abc?other", "x/y", 123)) {
            val readout = requireNotNull(EquipmentReadoutParser.parseRecord(page, id, record.put("k", invalid), item))
            assertNull(readout.publicUrl)
            assertNull(readout.forumCode())
        }
    }

    /** 核对防具、法杖、盾牌和无双装备的标记层级，以及绑定与未定级的输出。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun stylesAndMetadataUseGameValues() {
        val record = JSONObject().put("k", key).put("d", detail.replace("Level 494 &nbsp; Tradeable", "Tier 2 / 3 / 25 Soulbound"))
        val armor = requireNotNull(EquipmentReadoutParser.parseRecord(page, id, record, "Magnificent Savage Power Helmet of Slaughter"))
        assertEquals("[$id] [url=$url][color=#69f]Magnificent[/color] [color=#f00]Savage[/color] [b]Power[/b] Helmet " +
            "[b]of Slaughter[/b][/url] (Soulbound, AVG: 186, SDA)", armor.forumCode())
        val staff = armor.copy(canonicalName = "Exquisite Tempestuous Willow Staff of Destruction", category = "Staff Level Unassigned")
        assertEquals("[$id] [url=$url][color=#3c3]Exquisite[/color] [color=#f00]Tempestuous[/color] " +
            "[b]Willow Staff[/b] [b]of Destruction[/b][/url] (Unassigned, AVG: 186, SDA)", staff.forumCode())
        val shield = armor.copy(canonicalName = "Peerless Force Shield of Protection", groups = emptyList())
        val code = requireNotNull(shield.forumCode())
        assertTrue(code.startsWith("[$id] [url=$url][b][color=#f00]P[/color][color=#f90]e[/color]"))
        assertTrue(code.endsWith(" Force Shield of Protection[/b][/url] (Soulbound)"))
        assertNull(shield.copy(canonicalName = "[/url]invalid").forumCode())
    }
}
