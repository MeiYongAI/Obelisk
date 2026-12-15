package com.mitahv.mobile.data

import org.junit.Assert.*
import org.junit.Test

class RandomEncounterTest {
    /** 检查事件区控件携带的入场地址，拒绝其他站点及无效链接。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun eventControlsCanCarryTheBattleLink() {
        val query = "?s=Battle&amp;ss=ba&amp;encounter=sample%3D"
        val url = "https://hentaiverse.org/$query"
        for (control in listOf(
            """<button onclick="return popUp('$url',1250,720)">Fight</button>""",
            """<a href="javascript:popUp('$url',1250,720)">Fight</a>""",
            """<a onclick="window.open('/$query')">Fight</a>""",
            """<a href="$url">Fight</a>""",
        )) {
            assertEquals(control, EncounterEvent.Found("sample="), parseEncounterNews("<div id=eventpane>$control</div>"))
        }
        for (invalid in listOf("https://other.invalid/$query", "https://alt.hentaiverse.org/isekai/$query",
            "$url&amp;encounter=second", "$url&amp;action=other", "http://hentaiverse.org/$query")) {
            assertThrows(PageParseException::class.java) {
                parseEncounterNews("""<div id=eventpane><button onclick="popUp('$invalid')">Fight</button></div>""")
            }
        }
        assertThrows(PageParseException::class.java) {
            parseEncounterNews("<div id=eventpane>You have encountered a monster! <a href='#'>Fight</a></div>")
        }
    }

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

    /** 验证空结果只推迟自动轮询，手动刷新仍可用。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun emptyResultsThrottleOnlyAutomaticChecks() {
        val now = 20 * UTC_DAY
        val empty = EncounterHistory().observe(EncounterEvent.None, now)
        assertEquals(0L, empty.cooldown(now))
        assertEquals(now + ENCOUNTER_CHECK_INTERVAL, empty.automaticCheckAt)
        assertEquals(0L, empty.cooldown(now + 1))
        val dawn = empty.observe(EncounterEvent.Dawn, now + 1000)
        val due = now + 1000 + ENCOUNTER_COOLDOWN
        assertEquals(due, dawn.automaticCheckAt)
        assertEquals(1L, dawn.cooldown(due - 1))
        assertEquals(0L, dawn.cooldown(due))
        val checked = dawn.observe(EncounterEvent.None, due)
        assertTrue(checked.checkedAt > checked.lastEvent)
        assertEquals(0L, checked.cooldown(due))
        assertEquals(due + ENCOUNTER_CHECK_INTERVAL, checked.automaticCheckAt)
    }

    /** 验证只计算当日次数，达到上限后前后台同时等到次日。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun checksRespectTheDailyLimit() {
        val now = 20 * UTC_DAY + 4000
        val full = EncounterHistory(day = 20, keys = (1..ENCOUNTER_LIMIT).map { it.toString() }.toSet())
        assertEquals(UTC_DAY - 4000, full.cooldown(now))
        assertEquals(21 * UTC_DAY, full.automaticCheckAt)
        assertEquals(0L, full.cooldown(21 * UTC_DAY))
        val empty = EncounterHistory().observe(EncounterEvent.None, 21 * UTC_DAY - 500)
        assertEquals(21 * UTC_DAY, empty.automaticCheckAt)
    }

    /** 同一入口只计一次，检测失败或重复黎明不重置计时。无参数，返回 Unit。Callers: JUnit。 */
    @Test fun distinctPromptsStartOneCooldownEach() {
        val start = 20 * UTC_DAY
        val dawn = EncounterHistory().observe(EncounterEvent.Dawn, start)
        assertEquals(0, dawn.keys.size)
        assertEquals(dawn.copy(checkedAt = start + 400), dawn.observe(EncounterEvent.Dawn, start + 400))
        val time = start + ENCOUNTER_COOLDOWN
        val event = EncounterEvent.Found("first")
        val found = dawn.observe(event, time)
        assertEquals(found.copy(checkedAt = time + 42), found.observe(event, time + 42))
        assertEquals(found.copy(checkedAt = time + 500), found.observe(EncounterEvent.None, time + 500))
        assertEquals("first", found.today(time + ENCOUNTER_COOLDOWN).pending)
        val used = found.copy(pending = null)
        assertEquals(used.copy(checkedAt = time + 800), used.observe(event, time + 800))
        val second = used.observe(EncounterEvent.Found("second"), time + ENCOUNTER_COOLDOWN)
        assertEquals(2, second.keys.size)
        assertEquals(second.copy(checkedAt = time + ENCOUNTER_COOLDOWN + 10), second.observe(event, time + ENCOUNTER_COOLDOWN + 10))
        assertEquals(0, second.today(start + UTC_DAY).keys.size)
    }
}
