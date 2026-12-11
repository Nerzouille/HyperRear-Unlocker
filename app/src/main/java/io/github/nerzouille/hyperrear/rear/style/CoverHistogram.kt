// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import androidx.core.graphics.scale
import io.github.nerzouille.hyperrear.mcu.hct.Hct
import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * The cover's colors, counted in 15-bit bins (5 bits per channel), with each occupied bin's HCT (hue, chroma, tone:
 * Material Color Utilities). The cover is first shrunk to at most [MAX_PIXELS], which is plenty for colors and keeps
 * the HCT conversions to a few thousand.
 */
internal class CoverHistogram private constructor(
    /** Occupied bins: key = r5 << 10 | g5 << 5 | b5. */
    val keys: IntArray,
    val counts: IntArray,
    val total: Int,
) {
    private val hcts = arrayOfNulls<Hct>(keys.size)

    fun hct(index: Int): Hct = hcts[index] ?: Hct.fromInt(argb(keys[index])).also { hcts[index] = it }

    /** Indexes of the bins whose color has at least [minChroma] and a tone within [minTone]..[maxTone]. */
    fun passing(
        minChroma: Double,
        minTone: Double,
        maxTone: Double,
    ): List<Int> =
        keys.indices.filter { i ->
            val hct = hct(i)
            hct.chroma >= minChroma && hct.tone in minTone..maxTone
        }

    companion object {
        const val MAX_PIXELS = 12_544

        /** The bin's color: the low corner of its 8x8x8 cube, like a 5-bit value shifted back up. */
        fun argb(key: Int): Int =
            (0xFF shl 24) or ((key shr 10 and 31) shl 19) or ((key shr 5 and 31) shl 11) or ((key and 31) shl 3)

        fun of(cover: Bitmap): CoverHistogram {
            val area = cover.width * cover.height
            val small =
                if (area <= MAX_PIXELS) {
                    cover
                } else {
                    val ratio = sqrt(MAX_PIXELS.toDouble() / area)
                    // Nearest neighbour: keeps real pixel colors instead of blends of them.
                    cover.scale(
                        ceil(cover.width * ratio).toInt().coerceAtLeast(1),
                        ceil(cover.height * ratio).toInt().coerceAtLeast(1),
                        filter = false,
                    )
                }
            val pixels = IntArray(small.width * small.height)
            small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
            val bins = IntArray(32_768)
            var total = 0
            for (pixel in pixels) {
                if (pixel ushr 24 < 128) continue // Transparent corners of a rounded or padded cover.
                val key = (pixel shr 19 and 31 shl 10) or (pixel shr 11 and 31 shl 5) or (pixel shr 3 and 31)
                bins[key]++
                total++
            }
            val keys = bins.indices.filter { bins[it] > 0 }.toIntArray()
            return CoverHistogram(keys, IntArray(keys.size) { bins[keys[it]] }, total)
        }
    }
}
