// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear.style

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import android.util.DisplayMetrics
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import io.github.nerzouille.hyperrear.R
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Dot-matrix, after Nothing's look: flat near-black, the cover as a halftone of round dots, the title in Doto 900 and
 * uppercase, the artist uppercase in grey, play/pause in red. Fully static, playing or paused (one frame, nothing
 * redraws).
 *
 * subscreencenter inflates RemoteViews with a restricted context, where a TextView won't load an app's font
 * (android:fontFamily="@font/..." shows the system font on the rear screen; tested 2026-12-30). So the title is drawn
 * here into bitmap tiles of at most 256 px; the artist stays a TextView in the system font.
 */
object DotStyle : CardStyle {
    private const val BACKGROUND = 0xFF0A0A0A.toInt()
    private const val COVER_BACKGROUND = 0xFF141414.toInt()
    private const val ARTIST = 0xFF9A9A9A.toInt()

    // Halftone: dots every PITCH px on the 240 px cover (about 1:1 on the rear screen), diameter DOT of the pitch at
    // full brightness; with FOLLOW_LUMINANCE the diameter follows the pixel's brightness (area proportional to it).
    private const val COVER_PX = 240
    private const val COVER_RADIUS_PX = 34f
    private const val PITCH = 9f
    private const val DOT = 0.55f
    private const val FOLLOW_LUMINANCE = true
    private const val CONTRAST = 1.35f
    private const val BRIGHTNESS = 1.15f

    // The title: 21 sp at the rear screen's density (2.8125), over the content column (591 px: 976 minus the 105 dp
    // cutout margin and 2 x 16 dp padding), in tiles of at most 256 px.
    private const val REAR_DENSITY = 2.8125f
    private const val TITLE_SP = 21f
    private const val COLUMN_PX = 591
    private const val TILE_PX = 197
    const val MAX_TILES = 3

    override val static: Boolean = true
    override val uppercase: Boolean = true
    override val artistColor: Int = ARTIST
    override val accentPlayPause: Boolean = true

    override fun backgrounds(
        cover: Bitmap,
        moving: Boolean,
    ): List<Bitmap> = listOf(createBitmap(8, 5).apply { eraseColor(BACKGROUND) })

    override fun cover(source: Bitmap): Bitmap {
        val cells = ceil(COVER_PX / PITCH).toInt()
        // One averaged sample per dot (shrunk by halves first, so the average sees the whole cell).
        var small = source
        while (small.width > 2 * cells) small = small.scale(small.width / 2, small.height / 2, filter = true)
        val grid = small.scale(cells, cells, filter = true)
        val bitmap = createBitmap(COVER_PX, COVER_PX)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = COVER_BACKGROUND
        canvas.drawRoundRect(0f, 0f, COVER_PX.toFloat(), COVER_PX.toFloat(), COVER_RADIUS_PX, COVER_RADIUS_PX, paint)
        val dots = createBitmap(COVER_PX, COVER_PX)
        val dotCanvas = Canvas(dots)
        paint.color = Color.WHITE
        val offset = (COVER_PX - (cells - 1) * PITCH) / 2f
        for (row in 0 until cells) {
            for (column in 0 until cells) {
                val p = grid.getPixel(column, row)
                val luminance = (0.2126f * Color.red(p) + 0.7152f * Color.green(p) + 0.0722f * Color.blue(p)) / 255f
                val value = (((luminance - 0.5f) * CONTRAST + 0.5f) * BRIGHTNESS).coerceIn(0f, 1f)
                if (value <= 0.02f) continue
                val diameter = PITCH * DOT * if (FOLLOW_LUMINANCE) min(1.45f, sqrt(value) * 1.45f) else 1f
                if (!FOLLOW_LUMINANCE) paint.alpha = (value * 255).toInt()
                dotCanvas.drawCircle(offset + column * PITCH, offset + row * PITCH, diameter / 2f, paint)
            }
        }
        // The dots, clipped to the rounded square (RemoteViews can't clip).
        val clip = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(dots, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        canvas.drawRoundRect(0f, 0f, COVER_PX.toFloat(), COVER_PX.toFloat(), COVER_RADIUS_PX, COVER_RADIUS_PX, clip)
        return bitmap
    }

    /**
     * The title in Doto 900, uppercase, white, ellipsized to the column, cut into tiles of [TILE_PX] (the last one
     * narrower). Letters Doto lacks (CJK, most scripts besides Latin) fall back to the system font inside the bitmap.
     * The tiles carry the rear screen's density, so they show at their pixel size there and in dp in the preview.
     */
    override fun titleTiles(
        context: Context,
        title: CharSequence,
    ): List<Bitmap> {
        val paint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = ResourcesCompat.getFont(context, R.font.doto_black)
                textSize = TITLE_SP * REAR_DENSITY
                color = Color.WHITE
            }
        val text = TextUtils.ellipsize(title.toString().uppercase(), paint, COLUMN_PX.toFloat(), TextUtils.TruncateAt.END).toString()
        val width = ceil(paint.measureText(text)).toInt().coerceIn(1, COLUMN_PX)
        val metrics = paint.fontMetrics
        val height = ceil(metrics.descent - metrics.ascent).toInt()
        val density = (REAR_DENSITY * DisplayMetrics.DENSITY_DEFAULT).toInt()
        val tiles = ceil(width / TILE_PX.toFloat()).toInt().coerceAtMost(MAX_TILES)
        return List(tiles) { i ->
            val tileWidth = min(TILE_PX, width - i * TILE_PX)
            createBitmap(tileWidth, height).apply {
                this.density = density
                Canvas(this).drawText(text, -i * TILE_PX.toFloat(), -metrics.ascent, paint)
            }
        }
    }
}
