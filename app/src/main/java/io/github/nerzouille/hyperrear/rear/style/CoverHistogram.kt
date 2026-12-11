// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import androidx.core.graphics.scale
import io.github.nerzouille.hyperrear.mcu.hct.Hct
import java.util.PriorityQueue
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

    /** A color cluster from [medianCut]: the pixel-weighted mean color of its bins and their pixel count. */
    class Cluster(
        val argb: Int,
        val count: Int,
    ) {
        val hct: Hct by lazy { Hct.fromInt(argb) }
    }

    private class Box(
        val bins: List<Int>,
        val count: Int,
        /** Size in color space: the product of the box's three channel ranges, in bins. */
        val volume: Int,
    )

    /**
     * Median cut over [bins] (indexes of this histogram): the box with the largest volume in color space is split
     * along its widest channel at its pixel median, until there are [boxes] boxes or none can split (as in Xiaomi's
     * card: split by volume, then pick by pixels). Returns every box as a [Cluster], most populated first.
     */
    fun medianCut(
        bins: List<Int>,
        boxes: Int,
    ): List<Cluster> {
        fun channel(
            bin: Int,
            channel: Int,
        ) = keys[bin] shr (10 - 5 * channel) and 31

        fun range(
            of: List<Int>,
            c: Int,
        ) = of.maxOf { channel(it, c) } - of.minOf { channel(it, c) } + 1

        fun box(of: List<Int>) = Box(of, of.sumOf { counts[it] }, range(of, 0) * range(of, 1) * range(of, 2))

        val queue = PriorityQueue<Box>(compareByDescending { it.volume })
        queue.add(box(bins))
        val done = ArrayList<Box>()
        while (queue.isNotEmpty() && queue.size + done.size < boxes) {
            val largest = queue.poll() ?: break // Largest volume.
            if (largest.bins.size < 2) {
                done.add(largest)
                continue
            }
            val widest = (0..2).maxBy { c -> range(largest.bins, c) }
            val sorted = largest.bins.sortedBy { channel(it, widest) }
            var running = 0
            var split = 1
            for ((i, bin) in sorted.withIndex()) {
                running += counts[bin]
                if (running * 2 >= largest.count) {
                    split = (i + 1).coerceIn(1, sorted.size - 1)
                    break
                }
            }
            queue.add(box(sorted.subList(0, split)))
            queue.add(box(sorted.subList(split, sorted.size)))
        }
        return (queue + done).sortedByDescending { it.count }.map { box ->
            var r = 0L
            var g = 0L
            var b = 0L
            for (bin in box.bins) {
                val n = counts[bin]
                val argb = argb(keys[bin])
                r += (argb shr 16 and 0xFF).toLong() * n
                g += (argb shr 8 and 0xFF).toLong() * n
                b += (argb and 0xFF).toLong() * n
            }
            val n = box.count.coerceAtLeast(1)
            Cluster((0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt(), box.count)
        }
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
