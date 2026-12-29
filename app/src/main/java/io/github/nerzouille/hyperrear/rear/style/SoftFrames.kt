// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale

/**
 * Shared by the blurred styles (Canvas, Fluid): they paint a small sketch, blur it heavily, then enlarge it to the
 * frame size every style uses (128x78 px, 39 936 B), so the gradients stay smooth and the parcel stays small.
 */
internal object SoftFrames {
    const val WIDTH_PX = 128
    const val HEIGHT_PX = 78

    // The sketch: half the frame's size. Blurring there costs a quarter of the work and blurs twice as far.
    const val SKETCH_WIDTH_PX = 64
    const val SKETCH_HEIGHT_PX = 39

    fun sketch(): Bitmap = createBitmap(SKETCH_WIDTH_PX, SKETCH_HEIGHT_PX)

    /** Three box blurs of [radius] px (close to a Gaussian), in place, edges clamped. */
    fun blur(
        bitmap: Bitmap,
        radius: Int,
    ) {
        val width = bitmap.width
        val height = bitmap.height
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        val scratch = IntArray(pixels.size)
        repeat(3) {
            boxPass(pixels, scratch, width, height, radius, horizontal = true)
            boxPass(scratch, pixels, width, height, radius, horizontal = false)
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    private fun boxPass(
        source: IntArray,
        target: IntArray,
        width: Int,
        height: Int,
        radius: Int,
        horizontal: Boolean,
    ) {
        val lines = if (horizontal) height else width
        val length = if (horizontal) width else height
        val span = 2 * radius + 1
        for (line in 0 until lines) {
            fun index(i: Int): Int {
                val clamped = i.coerceIn(0, length - 1)
                return if (horizontal) line * width + clamped else clamped * width + line
            }
            var a = 0
            var r = 0
            var g = 0
            var b = 0
            for (i in -radius..radius) {
                val p = source[index(i)]
                a += p ushr 24
                r += (p shr 16) and 0xFF
                g += (p shr 8) and 0xFF
                b += p and 0xFF
            }
            for (i in 0 until length) {
                target[index(i)] = ((a / span) shl 24) or ((r / span) shl 16) or ((g / span) shl 8) or (b / span)
                val out = source[index(i - radius)]
                val add = source[index(i + radius + 1)]
                a += (add ushr 24) - (out ushr 24)
                r += ((add shr 16) and 0xFF) - ((out shr 16) and 0xFF)
                g += ((add shr 8) and 0xFF) - ((out shr 8) and 0xFF)
                b += (add and 0xFF) - (out and 0xFF)
            }
        }
    }

    /** Saturation and brightness as a color filter (brightness multiplies RGB). */
    fun tone(
        saturation: Float,
        brightness: Float,
    ): ColorMatrixColorFilter {
        val matrix = ColorMatrix().apply { setSaturation(saturation) }
        matrix.postConcat(ColorMatrix().apply { setScale(brightness, brightness, brightness, 1f) })
        return ColorMatrixColorFilter(matrix)
    }

    /** The sketch enlarged to a frame, with an optional vertical scrim (colors at positions of the height) on top. */
    fun frame(
        sketch: Bitmap,
        scrimColors: IntArray? = null,
        scrimStops: FloatArray? = null,
    ): Bitmap {
        val frame = sketch.scale(WIDTH_PX, HEIGHT_PX, filter = true).copy(Bitmap.Config.ARGB_8888, true)
        if (scrimColors != null) {
            val paint = Paint(Paint.DITHER_FLAG)
            paint.shader = LinearGradient(0f, 0f, 0f, HEIGHT_PX.toFloat(), scrimColors, scrimStops, Shader.TileMode.CLAMP)
            Canvas(frame).drawRect(0f, 0f, WIDTH_PX.toFloat(), HEIGHT_PX.toFloat(), paint)
        }
        return frame
    }
}
