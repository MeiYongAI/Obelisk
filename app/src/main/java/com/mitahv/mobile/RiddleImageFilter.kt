package com.mitahv.mobile

import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Per-image scratch space for a contrast pass followed by an unsharp mask, used on one worker at a time. */
internal class RiddleImageFilter(private val width: Int, private val height: Int) {
    private val channel = FloatArray(width * height)
    private val scratch = FloatArray(width * height)

    /**
     * Adjusts the RGB channels of a fresh copy of the source without changing alpha.
     * @param pixels IntArray of row-major ARGB pixels, replaced in place.
     * @param contrast Float multiplier around the midpoint of each channel.
     * @param radius Float standard deviation in source pixels; zero disables sharpening.
     * @return Unit. Callers: RiddleScreen.kt:rememberAdjustedImage and RiddleImageFilterTest.
     */
    fun apply(pixels: IntArray, contrast: Float, radius: Float) {
        require(pixels.size == channel.size)
        val levels = FloatArray(256) { ((it - 127.5f) * contrast + 127.5f).coerceIn(0f, 255f) }
        for (shift in 0..16 step 8) {
            if (radius > 0f) {
                for (i in pixels.indices) channel[i] = levels[pixels[i] ushr shift and 255]
                // Three separable box passes approximate a Gaussian without work proportional to its area.
                repeat(3) {
                    blurAndTranspose(channel, scratch, width, height, radius)
                    blurAndTranspose(scratch, channel, height, width, radius)
                }
            }
            val keep = (255 shl shift).inv()
            for (i in pixels.indices) {
                val original = levels[pixels[i] ushr shift and 255]
                val result = if (radius == 0f) original else original + 0.3f * (original - channel[i])
                pixels[i] = (pixels[i] and keep) or (result.roundToInt().coerceIn(0, 255) shl shift)
            }
        }
    }

    /**
     * Blurs each row with clamped edges and transposes it so the next pass also reads contiguous pixels.
     * @param source FloatArray of channel intensities. @param target FloatArray for the transposed result.
     * @param columns Int row width. @param rows Int row count.
     * @param sigma Float desired standard deviation after three passes per axis.
     * @return Unit. Callers: RiddleImageFilter.apply.
     */
    private fun blurAndTranspose(source: FloatArray, target: FloatArray, columns: Int, rows: Int, sigma: Float) {
        // Interpolate neighbouring boxes: three boxes of half-width r have variance r * (r + 1).
        val variance = sigma * sigma
        val r = (sqrt(variance + 0.25f) - 0.5f).toInt()
        val fraction = (variance - r * (r + 1)) / (2 * r + 2)
        val edgeWeight = fraction / (2 * r + 3)
        val weight = (1f - 2f * edgeWeight) / (2 * r + 1)
        for (y in 0 until rows) {
            val start = y * columns
            val end = start + columns - 1
            var sum = source[start] * (r + 1)
            for (k in 1..r) sum += source[minOf(start + k, end)]
            var out = y
            for (i in start..end) {
                val left = source[maxOf(i - r - 1, start)]
                val right = source[minOf(i + r + 1, end)]
                target[out] = sum * weight + (left + right) * edgeWeight
                sum += right - source[maxOf(i - r, start)]
                out += rows
            }
        }
    }
}
