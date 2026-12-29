// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import io.github.nerzouille.hyperrear.mcu.hct.Hct
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The cover's colors, picked in HCT as CLAUDE.md's "Colors, style Cover colors" describes (rules 1 to 3): the main
 * color, the main and second color families, and which one is the base and which the accent. Moved out of
 * [CoverColorsStyle] unchanged on 2026-12-30, so Fluid and the app's theme share the same pick.
 */
object CoverPalette {
    private class Level(
        val minTone: Double,
        val maxTone: Double,
    )

    private const val MIN_CHROMA = 20.0
    private val levels = listOf(Level(20.0, 80.0), Level(10.0, 90.0), Level(5.0, 95.0))

    // Median cut only between these bin counts; outside them, the most frequent bin.
    private const val MIN_BINS_FOR_MEDIAN_CUT = 17
    private const val MAX_BINS_FOR_MEDIAN_CUT = 999
    private const val MEDIAN_CUT_BOXES = 16

    // A winning box this small is noise among evenly spread colors: the most frequent bin is steadier. Set from NO
    // BAP (1.9%, yellow instead of the native card's green); the next cover seen was Ivoire Feeling at 2.3%.
    private const val MIN_BOX_SHARE = 0.02

    // Color families.
    private const val FAMILY_HALF_WIDTH = 15.0
    private const val MIN_SECOND_FAMILY_DISTANCE = 40.0
    private const val MIN_SECOND_FAMILY_SHARE = 0.10

    // Below this the second family is too dull for an accent (NO BAP 22, MEGATRON 22; DIAMANT 36, N°14 53 kept).
    private const val MIN_SECOND_FAMILY_CHROMA = 30.0
    private const val SIMILAR_FAMILY_RATIO = 0.8

    /** Pixels of one hue family: how many, their mean tone, and their most common color. */
    class Family(
        val count: Int,
        val meanTone: Double,
        val top: Hct,
    )

    /** What the pick found. [baseHct] and [accentHct] come after the swap; [accentHct] null: none (main hue + 60). */
    class Pick(
        val mainArgb: Int,
        val how: String,
        val main: Hct,
        val coloredCount: Int,
        val mainFamily: Family?,
        val candidate: Family?,
        val second: Family?,
        val swapped: Boolean,
        val baseHct: Hct,
        val accentHct: Hct?,
    )

    /** [pick] is null for a greyscale cover ([greyscale]) or when nothing is found. */
    class Palette(
        val coloredShare: Float,
        val greyscale: Boolean,
        val pick: Pick?,
    )

    fun of(cover: Bitmap): Palette {
        val histogram = CoverHistogram.of(cover)
        val coloredShare = Graphite.coloredShare(histogram)
        if (Graphite.isGreyscale(coloredShare)) return Palette(coloredShare, true, null)
        return Palette(coloredShare, false, pick(histogram))
    }

    /**
     * The cover's main color (rule 1), or null for a greyscale cover (or none found). The app's theme is seeded with
     * it (CardRenderer, HyperRearTheme), whatever the card style: the same pick, not a second algorithm.
     */
    fun mainColor(cover: Bitmap): Int? {
        val histogram = CoverHistogram.of(cover)
        if (Graphite.isGreyscale(Graphite.coloredShare(histogram))) return null
        return mainColor(histogram)?.first
    }

    private fun hueDistance(
        a: Double,
        b: Double,
    ): Double = abs(((b - a + 540.0) % 360.0) - 180.0)

    private fun family(
        histogram: CoverHistogram,
        bins: List<Int>,
    ): Family? {
        if (bins.isEmpty()) return null
        val count = bins.sumOf { histogram.counts[it] }
        val meanTone = bins.sumOf { histogram.hct(it).tone * histogram.counts[it] } / count
        return Family(count, meanTone, histogram.hct(bins.maxBy { histogram.counts[it] }))
    }

    private fun mainColor(histogram: CoverHistogram): Pair<Int, String>? {
        for ((index, level) in levels.withIndex()) {
            val bins = histogram.passing(MIN_CHROMA, level.minTone, level.maxTone)
            if (bins.isEmpty()) continue
            val mostFrequent = CoverHistogram.argb(histogram.keys[bins.maxBy { histogram.counts[it] }])
            if (bins.size !in MIN_BINS_FOR_MEDIAN_CUT..MAX_BINS_FOR_MEDIAN_CUT) {
                return mostFrequent to "level $index, ${bins.size} bins, most frequent"
            }
            val box = histogram.medianCut(bins, MEDIAN_CUT_BOXES).first()
            val share = box.count.toDouble() / histogram.total
            val what = "level $index, ${bins.size} bins, median cut box #%06X %.1f%%".format(box.argb and 0xFFFFFF, share * 100)
            return if (share < MIN_BOX_SHARE) mostFrequent to "$what < 2%, most frequent" else box.argb to what
        }
        return null
    }

    private fun pick(histogram: CoverHistogram): Pick? {
        val (mainArgb, how) = mainColor(histogram) ?: return null
        val main = Hct.fromInt(mainArgb)

        val colored = histogram.passing(Graphite.MIN_CHROMA, Graphite.MIN_TONE, Graphite.MAX_TONE)
        val coloredCount = colored.sumOf { histogram.counts[it] }
        val mainFamily = family(histogram, colored.filter { hueDistance(histogram.hct(it).hue, main.hue) <= FAMILY_HALF_WIDTH })

        // The most populated 30-degree hue window among the hues far enough from the main one.
        val far = colored.filter { hueDistance(histogram.hct(it).hue, main.hue) >= MIN_SECOND_FAMILY_DISTANCE }
        val weights = DoubleArray(360)
        far.forEach { weights[histogram.hct(it).hue.toInt().mod(360)] += histogram.counts[it].toDouble() }
        val window = (2 * FAMILY_HALF_WIDTH).toInt()
        val start = (0 until 360).maxBy { s -> (0 until window).sumOf { weights[(s + it) % 360] } }
        val centre = (start + FAMILY_HALF_WIDTH) % 360.0
        val candidate =
            family(histogram, far.filter { hueDistance(histogram.hct(it).hue, centre) <= FAMILY_HALF_WIDTH })
                ?.takeIf { it.count >= MIN_SECOND_FAMILY_SHARE * coloredCount }
        val second = candidate?.takeIf { it.top.chroma >= MIN_SECOND_FAMILY_CHROMA }

        // Similar sizes: the darker family is the base, the lighter one the accent.
        val swapped =
            second != null && mainFamily != null &&
                min(second.count, mainFamily.count) >= SIMILAR_FAMILY_RATIO * max(second.count, mainFamily.count) &&
                second.meanTone < mainFamily.meanTone
        val baseHct = if (swapped) second!!.top else main
        val accentHct = if (swapped) mainFamily!!.top else second?.top

        return Pick(mainArgb, how, main, coloredCount, mainFamily, candidate, second, swapped, baseHct, accentHct)
    }
}
