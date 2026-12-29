// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.mcu.hct.Hct
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The Glow look with Xiaomi-style colors (spec: CLAUDE.md, "Colors, style Cover colors"). Main color picked the way
 * Xiaomi's native rear music card picks it (behaviour observed on HyperOS OS4.0.31.0, written from that description,
 * not from Xiaomi's code); the accent is the cover's second color family when it has one.
 *
 * 1. Main color: the cover's most common clearly colored color. Only pixels with HCT chroma >= 20 and a tone of
 *    20..80 count; if none, tone 10..90, then 5..95. Among 17..999 distinct colors (15-bit bins) a median cut keeps
 *    the most populated box; otherwise, or when that box holds under 2% of the cover's pixels (colors spread
 *    evenly, as on NO BAP's yellow-to-green cover), the single most frequent bin wins.
 * 2. Families among the colored pixels (chroma >= 20, tone 5..95): the main family is the hues within 15 degrees of
 *    the main hue; the second family is the most populated 30-degree hue window at least 40 degrees from the main
 *    hue. It counts if it holds >= 10% of the colored pixels and its most common color has a chroma >= 30: a dull
 *    family (NO BAP's ochre facade, chroma ~22) gives a muddy accent, so the main hue + 60 degrees is used instead,
 *    as on the native card (green to teal on MOOSE).
 * 3. Families of similar size (the smaller >= 80% of the larger): the darker one (lower mean tone) is the base, the
 *    lighter one the accent.
 * 4. Base main hue, chroma 18, tone 12 (with our darker top scrim, painted again over the glows); glows 1.3x
 *    larger and 0.17 of the card higher than Glow's: main hue tone 20 left (0.7), main hue tone 60 middle (0.5),
 *    accent tone 70 right (0.65). Main-hue glows use the chroma max(56, main's), as Material's primary palette;
 *    the accent keeps its own chroma, capped at 40, or without a second family is the main hue + 60 degrees at
 *    chroma 24.
 *
 * Greyscale covers get [Graphite].
 */
object CoverColorsStyle : CardStyle {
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

    private const val PRIMARY_CHROMA = 56.0
    private const val MAX_ACCENT_CHROMA = 40.0
    private const val TERTIARY_CHROMA = 24.0
    private const val TERTIARY_HUE_SHIFT = 60.0
    // The base is dark and barely tinted: the color comes from the glows (native card: chroma ~13-20, tone ~10-13).
    private const val BASE_CHROMA = 18.0
    private const val BASE_TONE = 12.0
    private const val LEFT_TONE = 20.0
    private const val MIDDLE_TONE = 60.0
    private const val RIGHT_TONE = 70.0
    private const val LEFT_ALPHA = 0.7f
    private const val MIDDLE_ALPHA = 0.5f
    private const val RIGHT_ALPHA = 0.65f

    // Glows larger and higher than Glow's, as on the native card (fit of 2026-12-11); the scrim is painted again on
    // top so the upper card stays dark.
    private const val GLOW_SCALE = 1.3f
    private const val GLOW_LIFT = 0.17f

    // Our darker top: the base at this share of its HSV value, fading into the base by 55% of the height.
    private const val TOP_VALUE_FACTOR = 0.6f

    /** Pixels of one hue family: how many, their mean tone, and their most common color. */
    private class Family(
        val count: Int,
        val meanTone: Double,
        val top: Hct,
    )

    override fun backgrounds(
        cover: Bitmap,
        moving: Boolean,
    ): List<Bitmap> = GlowBackground.frames(colors(cover), moving)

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

    /**
     * The cover's main color (rule 1 above), or null for a greyscale cover (or none found). The app's theme is seeded
     * with it (CardRenderer, HyperRearTheme), whatever the card style: the same pick, not a second algorithm.
     */
    fun mainColor(cover: Bitmap): Int? {
        val histogram = CoverHistogram.of(cover)
        if (Graphite.isGreyscale(Graphite.coloredShare(histogram))) return null
        return mainColor(histogram)?.first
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

    private fun colors(cover: Bitmap): GlowColors {
        val histogram = CoverHistogram.of(cover)
        val coloredShare = Graphite.coloredShare(histogram)
        if (Graphite.isGreyscale(coloredShare)) {
            Log.d { "Colors (cover) colored=%.1f%% -> graphite".format(coloredShare * 100) }
            return Graphite.colors
        }
        // Unreachable past the greyscale check (5% colored pixels pass the loosest level), kept for safety.
        val (mainArgb, how) = mainColor(histogram) ?: return Graphite.colors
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

        val hue = baseHct.hue
        val primaryChroma = max(PRIMARY_CHROMA, baseHct.chroma)
        val base = Hct.from(hue, BASE_CHROMA, BASE_TONE).toInt()
        val baseHsv = Hsv.of(base)
        val top = Hsv.color(baseHsv[0], baseHsv[1], baseHsv[2] * TOP_VALUE_FACTOR)
        val left = Hct.from(hue, primaryChroma, LEFT_TONE).toInt()
        val middle = Hct.from(hue, primaryChroma, MIDDLE_TONE).toInt()
        val right =
            if (accentHct != null) {
                Hct.from(accentHct.hue, min(accentHct.chroma, MAX_ACCENT_CHROMA), RIGHT_TONE).toInt()
            } else {
                Hct.from((hue + TERTIARY_HUE_SHIFT) % 360.0, TERTIARY_CHROMA, RIGHT_TONE).toInt()
            }

        Log.d {
            fun describe(f: Family?) =
                f?.let {
                    "hue %.0f chroma %.0f share %.0f%% tone %.0f".format(it.top.hue, it.top.chroma, 100.0 * it.count / coloredCount, it.meanTone)
                } ?: "none"
            "Colors (cover) colored=%.1f%% %s: main=#%06X (hue %.0f chroma %.0f tone %.0f); families main{%s} second{%s}; base from %s, accent from %s -> base=#%06X left=#%06X middle=#%06X right=#%06X".format(
                coloredShare * 100,
                how,
                mainArgb and 0xFFFFFF,
                main.hue,
                main.chroma,
                main.tone,
                describe(mainFamily),
                describe(candidate) + if (candidate != null && second == null) " too dull" else "",
                if (swapped) "second (darker, similar size)" else "main",
                when {
                    swapped -> "main family"
                    second != null -> "second family"
                    else -> "main hue +60"
                },
                base and 0xFFFFFF,
                left and 0xFFFFFF,
                middle and 0xFFFFFF,
                right and 0xFFFFFF,
            )
        }
        return GlowColors(
            top,
            base,
            listOf(
                GlowLayer(left, LEFT_ALPHA, GlowSlot.LEFT),
                GlowLayer(middle, MIDDLE_ALPHA, GlowSlot.MIDDLE),
                GlowLayer(right, RIGHT_ALPHA, GlowSlot.RIGHT),
            ),
            glowScale = GLOW_SCALE,
            glowLift = GLOW_LIFT,
            scrimOnTop = true,
        )
    }
}
