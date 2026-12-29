// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.mcu.hct.Hct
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

    override fun backgrounds(
        cover: Bitmap,
        moving: Boolean,
    ): List<Bitmap> = GlowBackground.frames(colors(cover), moving)

    /** The cover's main color, or null for a greyscale cover: [CoverPalette.mainColor]. */
    fun mainColor(cover: Bitmap): Int? = CoverPalette.mainColor(cover)

    private fun colors(cover: Bitmap): GlowColors {
        val palette = CoverPalette.of(cover)
        val coloredShare = palette.coloredShare
        if (palette.greyscale) {
            Log.d { "Colors (cover) colored=%.1f%% -> graphite".format(coloredShare * 100) }
            return Graphite.colors
        }
        // Unreachable past the greyscale check (5% colored pixels pass the loosest level), kept for safety.
        val pick = palette.pick ?: return Graphite.colors
        val mainArgb = pick.mainArgb
        val how = pick.how
        val main = pick.main
        val coloredCount = pick.coloredCount
        val mainFamily = pick.mainFamily
        val candidate = pick.candidate
        val second = pick.second
        val swapped = pick.swapped
        val baseHct = pick.baseHct
        val accentHct = pick.accentHct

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
            fun describe(f: CoverPalette.Family?) =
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
