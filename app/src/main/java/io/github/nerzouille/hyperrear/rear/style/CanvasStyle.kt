// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.core.graphics.ColorUtils
import io.github.nerzouille.hyperrear.Log
import androidx.core.graphics.scale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * The cover itself as the background: enlarged to fill the card, heavily blurred, more saturated and darker, under a
 * black scrim at the top for the text. While playing it drifts very slowly: 5 frames on a closed loop of zoom
 * (1.08 to 1.15) and a small offset. The artist line is brighter than on the other styles (white 72%).
 */
object CanvasStyle : CardStyle {
    private const val SATURATION = 1.3f
    private const val BRIGHTNESS = 0.7f

    // Cap on the blurred background's mean luminance (before the scrim). Measured 2026-12-30: pasSommeil. 0.115,
    // WINDOW SHOPPER 0.166, Double P Majuscule 0.220 (untouched); 4D 0.392, its white T-shirt, darkened x0.61.
    private const val MAX_LUMINANCE = 0.24f

    // Blur radius in sketch pixels (64 px wide), three passes.
    private const val BLUR_RADIUS = 4

    // Zoom over the cover cropped to the card's shape: frame 0 (the still background) at the largest.
    private const val ZOOM_MID = 1.115f
    private const val ZOOM_SWING = 0.035f

    // Drift as fractions of the card.
    private const val DRIFT_X = 0.03f
    private const val DRIFT_Y = 0.025f

    // Black scrim: alpha 0.86 at the top, 0.55 at 30%, 0.12 at 60%, 0 at 78% of the height.
    private val scrimColors =
        intArrayOf(
            ColorUtils.setAlphaComponent(Color.BLACK, (0.86f * 255).toInt()),
            ColorUtils.setAlphaComponent(Color.BLACK, (0.55f * 255).toInt()),
            ColorUtils.setAlphaComponent(Color.BLACK, (0.12f * 255).toInt()),
            Color.TRANSPARENT,
        )
    private val scrimStops = floatArrayOf(0f, 0.30f, 0.60f, 0.78f)

    override val artistColor: Int = ColorUtils.setAlphaComponent(Color.WHITE, (0.72f * 255).toInt())

    override fun backgrounds(
        cover: Bitmap,
        moving: Boolean,
    ): List<Bitmap> {
        // Shrunk by halves first: one big bilinear step would alias the cover's detail into the blur.
        var small = cover
        while (small.width > 2 * SoftFrames.SKETCH_WIDTH_PX) small = small.scale(small.width / 2, small.height / 2, filter = true)
        val count = if (moving) GlowBackground.FRAME_COUNT else 1
        val sketches = List(count) { index -> sketch(small, 2 * PI * index / GlowBackground.FRAME_COUNT) }
        // A light cover would leave the white text and buttons on a pale background: darken every frame by the same
        // factor (no flicker between frames) until frame 0's mean luminance is at most MAX_LUMINANCE. Darker covers
        // are left alone.
        val luminance = meanLuminance(sketches.first())
        val factor = if (luminance > MAX_LUMINANCE) MAX_LUMINANCE / luminance else 1f
        Log.d { "Canvas mean luminance %.3f, darkened x%.2f".format(luminance, factor) }
        return sketches.map { sketch ->
            if (factor < 1f) {
                val darker = SoftFrames.sketch()
                val paint = Paint().apply { colorFilter = SoftFrames.tone(1f, factor) }
                Canvas(darker).drawBitmap(sketch, 0f, 0f, paint)
                SoftFrames.frame(darker, scrimColors, scrimStops)
            } else {
                SoftFrames.frame(sketch, scrimColors, scrimStops)
            }
        }
    }

    /** Mean relative luminance (sRGB coefficients on the 8-bit values), 0 to 1. */
    private fun meanLuminance(bitmap: Bitmap): Float {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return pixels.sumOf { p -> 0.2126 * Color.red(p) + 0.7152 * Color.green(p) + 0.0722 * Color.blue(p) }.toFloat() / (255f * pixels.size)
    }

    private fun sketch(
        cover: Bitmap,
        a: Double,
    ): Bitmap {
        val sketch = SoftFrames.sketch()
        val width = sketch.width.toFloat()
        val height = sketch.height.toFloat()
        val zoom = ZOOM_MID + ZOOM_SWING * cos(a).toFloat()
        // Cover cropped to the card's shape (centerCrop), zoomed about the center, then offset.
        val fill = max(width / cover.width, height / cover.height) * zoom
        val matrix =
            Matrix().apply {
                setTranslate(-cover.width / 2f, -cover.height / 2f)
                postScale(fill, fill)
                postTranslate(
                    width / 2f + DRIFT_X * width * sin(a).toFloat(),
                    height / 2f + DRIFT_Y * height * sin(2 * a + PI / 3).toFloat(),
                )
            }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = SoftFrames.tone(SATURATION, BRIGHTNESS) }
        Canvas(sketch).drawBitmap(cover, matrix, paint)
        SoftFrames.blur(sketch, BLUR_RADIUS)
        return sketch
    }
}
