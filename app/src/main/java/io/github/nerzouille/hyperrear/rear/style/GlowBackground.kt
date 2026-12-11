// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Where a glow sits and how it moves; each slot has its own path on the frames' loop. */
enum class GlowSlot {
    LEFT,
    MIDDLE,
    RIGHT,
}

/** One glow: its color, peak opacity and slot. */
class GlowLayer(
    val color: Int,
    val alpha: Float,
    val slot: GlowSlot,
)

/**
 * What a glow background is painted with. [top] fades into [base] down to 55% of the height (the dark scrim behind
 * the text); then the [glows] are drawn in order, later ones on top. [glowScale] enlarges every glow and [glowLift]
 * raises it by that share of the card's height; [scrimOnTop] paints the scrim again over the glows, so raised glows
 * leave the top dark.
 */
class GlowColors(
    val top: Int,
    val base: Int,
    val glows: List<GlowLayer>,
    val glowScale: Float = 1f,
    val glowLift: Float = 0f,
    val scrimOnTop: Boolean = false,
)

/**
 * Paints the background frames shared by the glow styles: a vertical gradient, then soft elliptical glows below
 * the bottom edge on a closed loop of positions. The styles differ only in the [GlowColors] they choose.
 *
 * The frames are small (128x78 px, the rear display's aspect) and scaled up by the ImageView: the gradients stay
 * smooth, and each frame costs ~40 KB in the parcel.
 */
object GlowBackground {
    /** Frames of a moving background; rear_card.xml has one ImageView per frame in its ViewFlipper. */
    const val FRAME_COUNT = 5

    // Every style's frames: 128x78 px ARGB_8888, 39 936 B each.
    private const val WIDTH_PX = 128
    private const val HEIGHT_PX = 78
    private const val TOP_DARKENING_END = 0.55f

    // Center as fractions of the card (y > 1 is below the bottom edge); radiusX of its width, radiusY of its height.
    private class Glow(
        val x: Float,
        val y: Float,
        val radiusX: Float,
        val radiusY: Float,
    )

    private class Frame(
        val left: Glow,
        val middle: Glow,
        val right: Glow,
    ) {
        fun at(slot: GlowSlot) =
            when (slot) {
                GlowSlot.LEFT -> left
                GlowSlot.MIDDLE -> middle
                GlowSlot.RIGHT -> right
            }
    }

    // Positions on a closed loop, so the last frame flows back into the first. The right glow runs half a turn behind
    // the left one, so they travel in opposite directions; the middle one a quarter turn off both. A glow grows as it
    // sinks: its top edge stays out of the top ~45% of the card. LEFT and RIGHT are the Glow style's original main and
    // accent paths.
    private val frames =
        List(FRAME_COUNT) { index ->
            val a = 2 * PI * index / FRAME_COUNT
            val o = a + PI
            val m = a + PI / 2
            Frame(
                left =
                    Glow(
                        x = 0.22f + 0.17f * cos(a).toFloat(),
                        y = 1.12f + 0.08f * sin(a).toFloat(),
                        radiusX = 0.70f * (1f + 0.18f * cos(a + PI / 2).toFloat()),
                        radiusY = 0.65f * (1f + 0.15f * sin(a).toFloat()),
                    ),
                middle =
                    Glow(
                        x = 0.52f + 0.14f * cos(m).toFloat(),
                        y = 1.10f + 0.07f * sin(m).toFloat(),
                        radiusX = 0.55f * (1f + 0.18f * cos(m + PI / 2).toFloat()),
                        radiusY = 0.58f * (1f + 0.15f * sin(m).toFloat()),
                    ),
                right =
                    Glow(
                        x = 0.82f + 0.15f * cos(o).toFloat(),
                        y = 1.06f + 0.07f * sin(o).toFloat(),
                        radiusX = 0.45f * (1f + 0.18f * cos(o + PI / 2).toFloat()),
                        radiusY = 0.52f * (1f + 0.15f * sin(o).toFloat()),
                    ),
            )
        }

    /** [FRAME_COUNT] frames when [moving], else frame 0 alone (the still background). */
    fun frames(
        colors: GlowColors,
        moving: Boolean,
    ): List<Bitmap> = if (moving) frames.map { draw(colors, it) } else listOf(draw(colors, frames.first()))

    private fun draw(
        colors: GlowColors,
        frame: Frame,
    ): Bitmap {
        val width = WIDTH_PX.toFloat()
        val height = HEIGHT_PX.toFloat()
        val bitmap = createBitmap(WIDTH_PX, HEIGHT_PX)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        paint.shader = LinearGradient(0f, 0f, 0f, height * TOP_DARKENING_END, colors.top, colors.base, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width, height, paint)

        fun glow(
            glow: Glow,
            color: Int,
            peakAlpha: Float,
        ) {
            val centerX = glow.x * width
            val centerY = glow.y * height
            val radius = glow.radiusY * height
            val alpha = peakAlpha * 255
            // A few stops approximate a Gaussian falloff, so the glow has no visible edge.
            paint.shader =
                RadialGradient(
                    centerX,
                    centerY,
                    radius,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(color, alpha.toInt()),
                        ColorUtils.setAlphaComponent(color, (alpha * 0.7f).toInt()),
                        ColorUtils.setAlphaComponent(color, (alpha * 0.3f).toInt()),
                        ColorUtils.setAlphaComponent(color, (alpha * 0.08f).toInt()),
                        Color.TRANSPARENT,
                    ),
                    floatArrayOf(0f, 0.3f, 0.6f, 0.82f, 1f),
                    Shader.TileMode.CLAMP,
                )
            // A circle stretched horizontally into the requested ellipse.
            canvas.withScale(glow.radiusX * width / radius, 1f, centerX, centerY) {
                drawCircle(centerX, centerY, radius, paint)
            }
        }
        colors.glows.forEach {
            val g = frame.at(it.slot)
            glow(Glow(g.x, g.y - colors.glowLift, g.radiusX * colors.glowScale, g.radiusY * colors.glowScale), it.color, it.alpha)
        }
        if (colors.scrimOnTop) {
            paint.shader =
                LinearGradient(
                    0f,
                    0f,
                    0f,
                    height * TOP_DARKENING_END,
                    colors.top,
                    ColorUtils.setAlphaComponent(colors.top, 0),
                    Shader.TileMode.CLAMP,
                )
            canvas.drawRect(0f, 0f, width, height * TOP_DARKENING_END, paint)
        }
        return bitmap
    }
}
