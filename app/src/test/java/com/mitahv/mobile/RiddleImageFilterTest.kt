package com.mitahv.mobile

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RiddleImageFilterTest {
    /** Verifies identity and contrast clipping without changing alpha. No parameters. @return Unit. Callers: JUnit. */
    @Test fun contrastOnly() {
        val pixels = intArrayOf(0x7f4080bf, 0x12ff00ff, 0x50aa55cc)
        val original = pixels.copyOf()
        val filter = RiddleImageFilter(3, 1)
        filter.apply(pixels, 1f, 0f)
        assertArrayEquals(original, pixels)
        filter.apply(pixels, 2f, 0f)
        assertArrayEquals(intArrayOf(0x7f0181ff, 0x12ff00ff, 0x50d52bff), pixels)
    }

    /** Checks wide blur kernels, clamped boundaries and channel isolation. No parameters. @return Unit. Callers: JUnit. */
    @Test fun uniformPixelsRemainUniformEvenAtMaximumRadius() {
        val pixels = IntArray(15) { 0x754368af }
        val original = pixels.copyOf()
        RiddleImageFilter(3, 5).apply(pixels, 1f, 50f)
        assertArrayEquals(original, pixels)
    }

    /** Checks signed detail enhancement, symmetry and subpixel radii. No parameters. @return Unit. Callers: JUnit. */
    @Test fun sharpensOnlyTheChangingChannel() {
        val filter = RiddleImageFilter(7, 5)
        val pixels = IntArray(35) { 0x10306090 }.also { it[17] = 0x10906090 }
        val soft = pixels.copyOf()
        filter.apply(soft, 1f, 0.5f)
        filter.apply(pixels, 1f, 1f)
        assertTrue(soft[17] in 0x10906091 until pixels[17])
        assertTrue(pixels[16] < 0x10306090)
        assertEquals(pixels[16], pixels[18])
        assertEquals(pixels[16], pixels[10])
        assertEquals(pixels[16], pixels[24])
        assertTrue(pixels.all { it and 0xff00ffff.toInt() == 0x10006090 })
    }

    /** Checks that rotated rectangles fit both the inline and portrait viewports. No parameters. @return Unit. Callers: JUnit. */
    @Test fun rotationFitsTheWholeImage() {
        assertEquals(1f, RiddleImageFit(2f, 200f, 100f, 0f).scale, 0.0001f)
        assertEquals(0.5f, RiddleImageFit(2f, 200f, 100f, 90f).scale, 0.0001f)
        assertEquals(2f, RiddleImageFit(2f, 100f, 200f, -90f).scale, 0.0001f)
        assertEquals(0.7071f, RiddleImageFit(1f, 100f, 100f, 45f).scale, 0.0001f)
        assertEquals(1f, RiddleImageFit(2f, 100f, 100f, -180f).scale, 0.0001f)
    }

    /** Prevents panning into empty space when the image turns. No parameters. @return Unit. Callers: JUnit. */
    @Test fun panLimitsFollowRotatedBounds() {
        val pan = Offset(300f, 300f)
        assertEquals(Offset(50f, 0f), RiddleImageFit(2f, 100f, 100f, 0f).boundedPan(pan, 2f))
        assertEquals(Offset(0f, 50f), RiddleImageFit(2f, 100f, 100f, 90f).boundedPan(pan, 2f))
    }
}
