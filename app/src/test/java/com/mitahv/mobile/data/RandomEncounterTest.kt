package com.mitahv.mobile.data

import org.junit.Assert.*
import org.junit.Test

class RandomEncounterTest {
    /** 检查真实弹窗格式、备用站链接及无事件新闻页。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun readsOnlyTheNewsEventPane() {
        val url = "https://hentaiverse.org/?s=Battle&amp;ss=ba&amp;encounter=A42%3D"
        val popup = """<a href="#" onclick="popUp('$url',1250,720); return false">Fight</a>"""
        assertEquals(EncounterEvent.Found("A42="), parseEncounterNews("<div id=eventpane>$popup</div>"))
        assertEquals(EncounterEvent.Found("A42="), parseEncounterNews(
            """<div id=eventpane><a href="${url.replace("hentaiverse.org", "alt.hentaiverse.org")}">Fight</a></div>"""))
        assertEquals(EncounterEvent.None, parseEncounterNews("<div id=newsinner>$popup</div>"))
        assertEquals(EncounterEvent.Dawn, parseEncounterNews("<div id=eventpane>It is the dawn of a new day!</div>"))
        assertThrows(PageParseException::class.java) { parseEncounterNews("<title>Login</title>") }
        assertThrows(PageParseException::class.java) {
            parseEncounterNews("<div id=eventpane>${popup.replace("hentaiverse.org", "example.org")}</div>")
        }
    }

    /** 同一入口只计一次，检测失败或重复黎明不重置计时。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun distinctPromptsStartOneCooldownEach() {
        val start = 20 * UTC_DAY
        val dawn = EncounterHistory().observe(EncounterEvent.Dawn, start)
        assertEquals(0, dawn.keys.size)
        assertEquals(dawn, dawn.observe(EncounterEvent.Dawn, start + 400))
        val time = start + ENCOUNTER_COOLDOWN
        val event = EncounterEvent.Found("first")
        val found = dawn.observe(event, time)
        assertEquals(found, found.observe(event, time + 42))
        assertEquals(found, found.observe(EncounterEvent.None, time + 500))
        assertEquals("first", found.today(time + ENCOUNTER_COOLDOWN).pending)
        val used = found.copy(pending = null)
        assertEquals(used, used.observe(event, time + 800))
        val second = used.observe(EncounterEvent.Found("second"), time + ENCOUNTER_COOLDOWN)
        assertEquals(2, second.keys.size)
        assertEquals(second, second.observe(event, time + ENCOUNTER_COOLDOWN + 10))
        assertEquals(0, second.today(start + UTC_DAY).keys.size)
    }
}
