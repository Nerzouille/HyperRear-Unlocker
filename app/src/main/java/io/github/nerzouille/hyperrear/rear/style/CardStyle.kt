// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import io.github.nerzouille.hyperrear.data.CardStyleId

/**
 * A card style draws the card's background from the cover. Every style uses the same layouts, view IDs and rules
 * (see CardRenderer): it only returns bitmaps, which CardRenderer puts into the background ImageViews.
 *
 * To add a style: a [CardStyleId] entry (its stored key; the entries' order is the picker's), an object implementing
 * this, a line in [CardStyles.of], and its name and summary in strings.xml (labels in HomeScreen). Beyond the
 * background a style may change the artist color, the case, the cover, the title (as bitmaps) and play/pause's color.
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

    /** Never moves, even while playing: one background, no flipper (Dot). */
    val static: Boolean get() = false

    /** Artist line color; null keeps the layouts' white 55%. Set with RemoteViews.setTextColor. */
    val artistColor: Int? get() = null

    /** Title and artist in uppercase. */
    val uppercase: Boolean get() = false

    /** Play/pause in the accent red (rear_play_dot / rear_pause_dot, tinted in XML). */
    val accentPlayPause: Boolean get() = false

    /** The cover as the card shows it, 240 px with its rounded corners cut in; null: the plain rounded cover. */
    fun cover(source: Bitmap): Bitmap? = null

    /** The title drawn into bitmap tiles of at most 256 px (rear_title_tile_*); null: the title TextView. */
    fun titleTiles(
        context: Context,
        title: CharSequence,
    ): List<Bitmap>? = null
}

object CardStyles {
    fun of(id: CardStyleId): CardStyle =
        when (id) {
            CardStyleId.COVER_COLORS -> CoverColorsStyle
            CardStyleId.GLOW -> GlowStyle
            CardStyleId.FLUID -> FluidStyle
            CardStyleId.CANVAS -> CanvasStyle
            CardStyleId.DOT -> DotStyle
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
