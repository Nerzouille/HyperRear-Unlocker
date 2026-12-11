// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import android.graphics.Color
import io.github.nerzouille.hyperrear.data.CardStyleId

/**
 * A card style draws the card's background from the cover. Every style uses the same layouts, view IDs and rules
 * (see CardRenderer): it only returns bitmaps, which CardRenderer puts into the background ImageViews.
 *
 * To add a style: a [CardStyleId] entry (its stored key and default), an object implementing this, a line in
 * [CardStyles.of], and its name in strings.xml (CardStyleNames in the UI).
 */
interface CardStyle {
    /**
     * Background frames for a software [cover] (never HARDWARE): [GlowBackground.FRAME_COUNT] of them when [moving],
     * else one, the still background. Each at most 256 px on its longest side: they travel in the notification's parcel.
     */
    fun backgrounds(
        cover: Bitmap,
        moving: Boolean,
    ): List<Bitmap>
}

object CardStyles {
    fun of(id: CardStyleId): CardStyle =
        when (id) {
            CardStyleId.GLOW -> GlowStyle
            CardStyleId.COVER_COLORS -> CoverColorsStyle
        }
}

/** HSV helpers shared by the styles. Hue in degrees, saturation and value from 0 to 1. */
internal object Hsv {
    fun of(color: Int): FloatArray = FloatArray(3).also { Color.colorToHSV(color, it) }

    fun color(
        hue: Float,
        saturation: Float,
        value: Float,
    ): Int = Color.HSVToColor(floatArrayOf(((hue % 360f) + 360f) % 360f, saturation.coerceIn(0f, 1f), value.coerceIn(0f, 1f)))

    /** From -180 to 180 degrees, positive toward higher hues. */
    fun signedDistance(
        from: Float,
        to: Float,
    ): Float = ((to - from + 540f) % 360f) - 180f
}
