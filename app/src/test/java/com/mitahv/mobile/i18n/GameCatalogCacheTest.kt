package com.mitahv.mobile.i18n

import com.mitahv.mobile.model.AppLanguage
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class GameCatalogCacheTest {
    @Test fun simultaneousRequestsShareTheCatalogAndPageIndex() {
        val cache = GameCatalogCache()
        val reads = AtomicInteger()
        val start = CyclicBarrier(4)
        val pool = Executors.newFixedThreadPool(4)
        try {
            val tasks = List(4) {
                pool.submit(Callable {
                    start.await(5, TimeUnit.SECONDS)
                    val game = cache.get(AppLanguage.SimplifiedChinese) {
                        reads.incrementAndGet()
                        GameTranslator(HvTextTranslator("""{"groups":[{"routes":["Character/ab"],
                            "rules":[{"text":"Abilities","value":"技能"}]}]}"""))
                    }
                    val label = game.forPage("https://hentaiverse.org/?s=Character&ss=ab", false).translate("Abilities")
                    game to label
                })
            }
            val results = tasks.map { it.get(10, TimeUnit.SECONDS) }
            assertEquals(1, reads.get())
            results.forEach { (game, label) ->
                assertSame(results.first().first, game)
                assertEquals("技能", label)
            }
        } finally {
            pool.shutdownNow()
        }
    }

    @Test fun regionalCatalogsDoNotLeakAcrossLanguageSwitches() {
        val cache = GameCatalogCache()
        val text = """{"groups":[{"rules":[{"text":"label","value":"default"}]}]}"""
        fun get(tag: String) = cache.get(AppLanguage.fromTag(tag)) {
            GameTranslator(HvTextTranslator(text, region = mapOf("default" to tag)))
        }
        val taiwan = get("zh-TW")
        assertSame(taiwan, get("zh-Hant-TW"))
        val hongKong = get("zh-HK")
        assertNull(cache.peek(AppLanguage.Taiwan))
        assertEquals("zh-HK", hongKong.translate("label"))
        assertEquals("zh-TW", taiwan.translate("label"))
        assertEquals("zh-CN", get("zh-CN").translate("label"))
    }

    @Test fun battleSuffixIsScopedEvenWithIdenticalRuleGroups() {
        val text = """{"groups":[{"rules":[{"pattern":"^Hit$","value":"命中"}]}]}"""
        val source = "Hit (20% resisted)"
        for (first in listOf(true, false)) {
            val catalog = HvTextTranslator(text)
            for (battle in listOf(first, !first, first)) {
                val translate = catalog.translatorFor(battle = battle)
                assertEquals(if (battle) "命中（抵抗 20%）。" else source, translate(source))
            }
        }
    }
}
