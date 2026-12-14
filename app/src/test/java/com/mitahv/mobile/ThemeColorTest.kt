package com.mitahv.mobile

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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
                    colors.onSurfaceVariant to colors.surfaceContainerLow, colors.primary to colors.surface)) {
                    val a = ink.luminance() + .05f
                    val b = paper.luminance() + .05f
                    assertTrue("$seed $style $dark $ink $paper", maxOf(a,b) / minOf(a,b) >= 4.5f)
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
