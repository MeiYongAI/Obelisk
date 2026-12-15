package com.mitahv.mobile

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import com.mitahv.mobile.model.ColorStyle
import org.junit.Assert.*
import org.junit.Test

class ThemeColorTest {
    /** Checks text contrast in every preset, style and brightness including extreme custom colors.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun generatedRolesRemainReadable() {
        for (seed in themeSwatches.keys + listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())) {
            for (style in ColorStyle.entries) for (dark in listOf(false, true)) {
                val colors = appColors(seed, style, dark, false, null)
                for ((ink, paper) in listOf(colors.onSurface to colors.surface, colors.onPrimary to colors.primary,
                    colors.onPrimaryContainer to colors.primaryContainer, colors.onSecondaryContainer to colors.secondaryContainer,
                    colors.onSurfaceVariant to colors.surfaceContainerLow, colors.primary to colors.surface,
                    colors.upgradeAccent to colors.surface, colors.upgradeAccent to colors.upgradeButton,
                    colors.upgradeAccent to colors.surfaceContainerLow, colors.upgradeAccent to colors.upgradePanel,
                    colors.onSurfaceVariant to colors.upgradePanel, colors.bonusInk to colors.upgradePanel,
                    colors.error to colors.upgradePanel, colors.bonusInk to colors.surfaceContainerLow,
                    colors.error to colors.surfaceContainerLow)) {
                    val a = ink.luminance() + .05f
                    val b = paper.luminance() + .05f
                    assertTrue("$seed $style $dark $ink $paper", maxOf(a,b) / minOf(a,b) >= 4.5f)
                }
            }
        }
    }

    /** 验证属性增减方向、实际值和模拟值在明暗主题下的文字与配色。
     * 无参数。@return Unit。Callers: JUnit。
     */
    @Test fun upgradeColorsFollowBenefitAndKeepOriginalReadings() {
        for (dark in listOf(false, true)) {
            val colors = appColors(themeSwatches.keys.first(), ColorStyle.Standard, dark, dark, null)
            assertEquals(3, setOf(colors.bonusInk, colors.error, colors.upgradeAccent).size)
            for (stat in listOf("Burden", "Interference", "Mana Cost Modifier")) {
                assertEquals(colors.bonusInk, colors.equipmentDeltaColor(stat, -1))
                assertEquals(colors.error, colors.equipmentDeltaColor(stat, 1))
            }
            assertEquals(colors.bonusInk, colors.equipmentDeltaColor("Mana Conservation", 1))
            assertEquals(colors.onSurfaceVariant, colors.equipmentDeltaColor("Accuracy", 0))
            val gain = colors.upgradeResult("Piercing Damage", "300", "384", 84.0, showDelta = true)
            assertEquals("300 → 384 (+84)", gain.text)
            assertEquals(listOf(colors.onSurfaceVariant, colors.bonusInk, colors.bonusInk), gain.spanStyles.map { it.item.color })
            val loss = colors.upgradeResult("Physical", "50%", "49%", -1.0, showDelta = false)
            assertEquals("50% → 49%", loss.text)
            assertEquals(colors.error, loss.spanStyles.last().item.color)
            val less = colors.upgradeResult("Burden", "12", "6", -6.0, showDelta = true)
            assertEquals("12 → 6 (-6)", less.text)
            assertEquals(colors.bonusInk, less.spanStyles.last().item.color)
            assertTrue(colors.upgradeLevel("IW", 4, 4).spanStyles.isEmpty())
            val level = colors.upgradeLevel("IW", 4, 7)
            assertEquals("IW 4→7", level.text)
            assertEquals(colors.upgradeAccent, level.spanStyles.single().item.color)
        }
    }

    /** Checks the three observed server colors against the battle card, its surface and the slot number.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun enemyOutlinesAndSlotNumbersStayDistinctAcrossThemes() {
        for (dark in listOf(false, true)) {
            val accents = listOf(0xA60091, 0xBD1F05, 0xBD7400).map { battleEnemyAccent(it, dark) }
            assertEquals(3, accents.distinct().size)
            for (accent in accents) {
                val ink = if (dark) Color.Black else Color.White
                val a = accent.luminance() + .05f
                val b = ink.luminance() + .05f
                assertTrue(maxOf(a, b) / minOf(a, b) >= 4.5f)
                for (seed in themeSwatches.keys) {
                    val scheme = appColors(seed, ColorStyle.Vivid, dark, false, null)
                    val card = lerp(scheme.surfaceContainer, accent, .08f)
                    for (surface in listOf(card, scheme.surface)) {
                        val c = surface.luminance() + .05f
                        assertTrue("$seed $dark $accent $surface", maxOf(a, c) / minOf(a, c) >= 3f)
                    }
                }
            }
        }
    }

    /** Ensures only dark backgrounds are replaced and standard system colors remain intact.
     * No parameters. @return Unit. Callers: JUnit.
     */
    @Test fun blackCanvasAndDynamicPalette() {
        val light = lightColorScheme()
        assertSame(light, appColors(-1, ColorStyle.Standard, false, true, light))
        val black = appColors(-1, ColorStyle.Vivid, true, true, null)
        assertEquals(Color.Black, black.background)
        assertEquals(Color.Black, black.surface)
        assertNotEquals(Color.Black, black.surfaceContainerLow)
    }
}
