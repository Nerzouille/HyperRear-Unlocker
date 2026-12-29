// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.ColorUtils
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.mcu.hct.Hct
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Three soft drops of the cover's main color (CoverPalette's pick): the color itself, a lighter and a darker one, on a
 * dark base of the same hue, heavily blurred. While playing they drift and change shape on 5 frames of a closed loop:
 * each drop's outline is a circle with two slow waves running around it, so it bulges and narrows as it moves.
 * Greyscale covers get grey drops.
 */
object FluidStyle : CardStyle {
    // HCT tones of the base and the drops; drops at least this chroma (a dull main color still reads as a color).
    private const val BASE_TONE = 10.0
    private const val BASE_CHROMA = 20.0
    private const val MAIN_TONE = 50.0
    private const val LIGHT_TONE = 70.0
    private const val DARK_TONE = 28.0
    private const val MIN_DROP_CHROMA = 40.0
    private const val GREY_HUE = 0.0
    private const val BRIGHTNESS = 0.88f

    // Blur radius in sketch pixels (64 px wide), three passes.
    private const val BLUR_RADIUS = 5
    private const val OUTLINE_POINTS = 48

    // The top stays darker for the text: the base color at this alpha at the top, gone by 55% of the height.
    private const val SCRIM_ALPHA = 0.75f
    private const val SCRIM_END = 0.55f

    /**
     * One drop's path, in fractions of the card: center on an ellipse ([x], [y], radii [dx], [dy], start [phase],
     * travelling [turns] times per loop, negative = the other way), size [r] of the card's height, wobble phase [wobble].
     */
    private class Drop(
        val x: Float,
        val y: Float,
        val dx: Float,
        val dy: Float,
        val phase: Double,
        val turns: Int,
        val r: Float,
        val wobble: Double,
    )

    // Main bottom left, light lower middle, dark right; they keep low so the text area stays calm.
    private val drops =
        listOf(
            Drop(x = 0.30f, y = 0.86f, dx = 0.10f, dy = 0.08f, phase = 0.0, turns = 1, r = 0.62f, wobble = 0.0),
            Drop(x = 0.58f, y = 0.95f, dx = 0.12f, dy = 0.06f, phase = 2.1, turns = -1, r = 0.42f, wobble = 1.7),
            Drop(x = 0.86f, y = 0.70f, dx = 0.07f, dy = 0.10f, phase = 4.0, turns = 1, r = 0.50f, wobble = 3.4),
        )

    override fun backgrounds(
        cover: Bitmap,
        moving: Boolean,
    ): List<Bitmap> {
        val palette = CoverPalette.of(cover)
        val main = palette.pick?.main
        val hue = main?.hue ?: GREY_HUE
        val chroma = if (main == null) 0.0 else max(MIN_DROP_CHROMA, main.chroma)
        val base = Hct.from(hue, if (main == null) 0.0 else BASE_CHROMA, BASE_TONE).toInt()
        val colors =
            listOf(MAIN_TONE, LIGHT_TONE, DARK_TONE).map { Hct.from(hue, chroma, it).toInt() }
        Log.d {
            "Fluid colored=%.1f%% hue %.0f chroma %.0f -> base=#%06X drops=%s".format(
                palette.coloredShare * 100,
                hue,
                chroma,
                base and 0xFFFFFF,
                colors.joinToString { "#%06X".format(it and 0xFFFFFF) },
            )
        }
        val count = if (moving) GlowBackground.FRAME_COUNT else 1
        return List(count) { index -> frame(base, colors, 2 * PI * index / GlowBackground.FRAME_COUNT) }
    }

    private fun frame(
        base: Int,
        colors: List<Int>,
        a: Double,
    ): Bitmap {
        val sketch = SoftFrames.sketch()
        val width = sketch.width.toFloat()
        val height = sketch.height.toFloat()
        val canvas = Canvas(sketch)
        canvas.drawColor(base)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = SoftFrames.tone(1f, BRIGHTNESS) }
        drops.zip(colors).forEach { (drop, color) ->
            val t = drop.phase + drop.turns * a
            val cx = (drop.x + drop.dx * cos(t)).toFloat() * width
            val cy = (drop.y + drop.dy * sin(t)).toFloat() * height
            val radius = drop.r * height
            // Two waves around the outline, one turning with the loop and one against it at twice the speed: the
            // shape changes as the drop moves, and frame 5 flows back into frame 0.
            val path = Path()
            for (i in 0..OUTLINE_POINTS) {
                val theta = 2 * PI * i / OUTLINE_POINTS
                val wave = 1 + 0.20 * sin(2 * theta + a + drop.wobble) + 0.12 * sin(3 * theta - 2 * a + 2 * drop.wobble)
                val px = cx + (radius * 1.35f * wave * cos(theta)).toFloat()
                val py = cy + (radius * wave * sin(theta)).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            paint.color = color
            canvas.drawPath(path, paint)
        }
        SoftFrames.blur(sketch, BLUR_RADIUS)
        val baseHsv = Hsv.of(base)
        val top = ColorUtils.setAlphaComponent(Hsv.color(baseHsv[0], baseHsv[1], baseHsv[2] * 0.6f), (SCRIM_ALPHA * 255).toInt())
        return SoftFrames.frame(sketch, intArrayOf(top, ColorUtils.setAlphaComponent(top, 0)), floatArrayOf(0f, SCRIM_END))
    }
}
