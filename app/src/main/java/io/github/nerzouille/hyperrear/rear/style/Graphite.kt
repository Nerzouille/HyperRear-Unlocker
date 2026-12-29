// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

/**
 * Black-and-white covers. They still carry a few faintly tinted pixels (paper, film grain, compression noise), and
 * building colors from those painted a hue the picture doesn't have (Xiaomi's own card does that too). Such a cover
 * gets a neutral graphite background: no hue at all, the same dark scrim and grey glows. Shared by every style, so
 * they agree on which covers are grey.
 */
internal object Graphite {
    // A pixel counts as colored with at least this HCT chroma, at a tone that isn't near black or white: the
    // loosest of the native card's filters.
    const val MIN_CHROMA = 20.0
    const val MIN_TONE = 5.0
    const val MAX_TONE = 95.0

    // Below this share of colored pixels, the cover is greyscale. Tune it with the logged share.
    private const val MIN_COLORED_SHARE = 0.05f

    private const val PLACEHOLDER_BASE = 0xFF3A3A40.toInt()

    val colors =
        GlowColors(
            top = Hsv.color(0f, 0f, 0.07f),
            base = Hsv.color(0f, 0f, 0.12f),
            glows =
                listOf(
                    GlowLayer(Hsv.color(0f, 0f, 0.6f), 0.8f, GlowSlot.LEFT),
                    GlowLayer(Hsv.color(0f, 0f, 0.82f), 0.55f, GlowSlot.RIGHT),
                ),
        )

    /**
     * Home's preview while nothing plays (CardRenderer.placeholder): a lighter graphite than [colors], two soft grey
     * glows and a lighter top scrim (the base's value x 0.8 instead of 0.6).
     */
    val placeholder =
        GlowColors(
            top = Hsv.of(PLACEHOLDER_BASE).let { Hsv.color(it[0], it[1], it[2] * 0.8f) },
            base = PLACEHOLDER_BASE,
            glows =
                listOf(
                    GlowLayer(0xFF9A9AA2.toInt(), 0.55f, GlowSlot.LEFT),
                    GlowLayer(0xFF7A7A83.toInt(), 0.45f, GlowSlot.RIGHT),
                ),
        )

    /** Share of the cover's pixels that are clearly colored, 0 to 1. */
    fun coloredShare(histogram: CoverHistogram): Float {
        if (histogram.total == 0) return 0f
        val colored = histogram.passing(MIN_CHROMA, MIN_TONE, MAX_TONE).sumOf { histogram.counts[it] }
        return colored.toFloat() / histogram.total
    }

    fun isGreyscale(coloredShare: Float): Boolean = coloredShare < MIN_COLORED_SHARE
}
