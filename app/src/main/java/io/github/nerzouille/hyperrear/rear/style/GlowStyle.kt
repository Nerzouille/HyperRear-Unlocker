// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import androidx.palette.graphics.Palette
import io.github.nerzouille.hyperrear.Log
import kotlin.math.abs

/**
 * The original style: a deep base tinted with the cover's dominant hue, a vivid main glow of that hue and a pastel
 * accent of the cover's most distinct second color. Colors are HSV, from androidx Palette swatches.
 */
object GlowStyle : CardStyle {
    // A swatch outside these bounds is near-grey, black or white and gives no usable hue.
    private const val MIN_HUE_SATURATION = 0.15f
    private const val MIN_HUE_VALUE = 0.12f
    private const val MAX_HUE_VALUE = 0.95f

    // Base: very deep, clearly tinted with the dominant hue, darker toward the top.
    private const val MIN_BASE_SATURATION = 0.5f
    private const val MAX_BASE_SATURATION = 0.7f
    private const val BASE_VALUE = 0.12f
    private const val TOP_VALUE_FACTOR = 0.6f

    // Main glow: the dominant hue with the saturation and value of the most vibrant swatch near it, clamped.
    private const val MAIN_HUE_RANGE = 25f
    private const val MIN_MAIN_SATURATION = 0.7f
    private const val MAX_MAIN_SATURATION = 0.85f
    private const val MIN_MAIN_VALUE = 0.7f
    private const val MAX_MAIN_VALUE = 0.8f
    private const val MAIN_ALPHA = 0.85f

    // Accent glow: the cover's most distinct second color, softened to a pastel.
    private const val MIN_ACCENT_HUE_DISTANCE = 40f
    private const val ACCENT_SATURATION_FACTOR = 0.55f
    private const val ACCENT_VALUE = 0.85f
    private const val FALLBACK_ACCENT_HUE_SHIFT = 20f
    private const val ACCENT_ALPHA = 0.6f

    override fun backgrounds(
        cover: Bitmap,
        moving: Boolean,
    ): List<Bitmap> = GlowBackground.frames(colors(cover), moving)

    private fun colors(cover: Bitmap): GlowColors {
        // A black-and-white cover still has a few faintly tinted swatches (paper, film grain, JPEG noise): taking
        // their hue invented a muddy brown or red that isn't in the picture.
        val coloredShare = Graphite.coloredShare(CoverHistogram.of(cover))
        if (Graphite.isGreyscale(coloredShare)) {
            Log.d { "Colors (glow) colored=%.1f%% -> graphite".format(coloredShare * 100) }
            return Graphite.colors
        }
        val palette = Palette.from(cover).generate()
        val dominant = palette.dominantSwatch ?: return Graphite.colors
        val hued = palette.swatches.filter { hasHue(it.rgb) }
        val hueSource = if (hasHue(dominant.rgb)) dominant else hued.maxByOrNull { it.population } ?: return Graphite.colors
        val hue = Hsv.of(hueSource.rgb)[0]

        val baseSaturation = Hsv.of(hueSource.rgb)[1].coerceIn(MIN_BASE_SATURATION, MAX_BASE_SATURATION)
        val base = Hsv.color(hue, baseSaturation, BASE_VALUE)
        val top = Hsv.color(hue, baseSaturation, BASE_VALUE * TOP_VALUE_FACTOR)

        val vibrantNearHue =
            hued
                .filter { abs(Hsv.signedDistance(hue, Hsv.of(it.rgb)[0])) <= MAIN_HUE_RANGE }
                .maxByOrNull { Hsv.of(it.rgb)[1] }
        val reference = Hsv.of((vibrantNearHue ?: hueSource).rgb)
        val main =
            Hsv.color(
                hue,
                reference[1].coerceIn(MIN_MAIN_SATURATION, MAX_MAIN_SATURATION),
                reference[2].coerceIn(MIN_MAIN_VALUE, MAX_MAIN_VALUE),
            )

        // Population x saturation favours a second color that is both present and vivid.
        val accentSource =
            hued
                .filter { abs(Hsv.signedDistance(hue, Hsv.of(it.rgb)[0])) >= MIN_ACCENT_HUE_DISTANCE }
                .maxByOrNull { it.population * Hsv.of(it.rgb)[1] }
        val accent =
            if (accentSource != null) {
                val accentHsv = Hsv.of(accentSource.rgb)
                Hsv.color(accentHsv[0], accentHsv[1] * ACCENT_SATURATION_FACTOR, ACCENT_VALUE)
            } else {
                Hsv.color(hue + FALLBACK_ACCENT_HUE_SHIFT, Hsv.of(main)[1] * ACCENT_SATURATION_FACTOR, ACCENT_VALUE)
            }

        Log.d {
            "Colors (glow) colored=%.1f%% dominant=#%06X hue=%.0f -> base=#%06X main=#%06X accent=#%06X (accent from %s)".format(
                coloredShare * 100,
                dominant.rgb and 0xFFFFFF,
                hue,
                base and 0xFFFFFF,
                main and 0xFFFFFF,
                accent and 0xFFFFFF,
                accentSource?.let { "#%06X".format(it.rgb and 0xFFFFFF) } ?: "hue +20",
            )
        }
        return GlowColors(
            top,
            base,
            listOf(GlowLayer(main, MAIN_ALPHA, GlowSlot.LEFT), GlowLayer(accent, ACCENT_ALPHA, GlowSlot.RIGHT)),
        )
    }

    private fun hasHue(color: Int): Boolean =
        Hsv.of(color).let { it[1] >= MIN_HUE_SATURATION && it[2] in MIN_HUE_VALUE..MAX_HUE_VALUE }
}
