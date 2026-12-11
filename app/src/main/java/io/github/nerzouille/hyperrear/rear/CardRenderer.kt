// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Icon
import android.media.ThumbnailUtils
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.palette.graphics.Palette
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.media.Buttons
import io.github.nerzouille.hyperrear.media.ExtraAction
import io.github.nerzouille.hyperrear.media.PlaybackTime
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** What the card shows. [cover] is null only when no cover and no placeholder could be drawn. */
class CardContent(
    val title: CharSequence,
    val artist: CharSequence?,
    val cover: Bitmap?,
    val playing: Boolean,
    val buttons: Buttons,
    /** Elapsed / total, or null to hide it (live stream, unknown position, speed other than 1×). */
    val time: PlaybackTime?,
    /** The extra button, or null for none (setting off, or no known custom action). */
    val extra: ExtraAction?,
)

class CardIntents(
    val open: PendingIntent?,
    val previous: PendingIntent,
    val playPause: PendingIntent,
    val next: PendingIntent,
    /** Sends [CardContent.extra]'s action; null when there is no extra button. */
    val custom: PendingIntent?,
)

class RenderedCard(
    /** The miui.rear.* extras to add to the notification. */
    val extras: Bundle,
    /** Small copy of the rounded cover for the notification in the shade. */
    val shadeIcon: Bitmap?,
    /** Distinct bitmap bytes in rv + rvAOD + pics. */
    val bitmapBytes: Int,
    val cpuMs: Double,
)

/**
 * Builds the extras Xiaomi's rear-screen app (com.xiaomi.subscreencenter) reads to draw a notification as a custom
 * RemoteViews card: `miui.rear.rv` while the rear screen is on, `miui.rear.rvAOD` in AOD, plus the cover and actions.
 *
 * For a package outside subscreencenter's registry only businesses starting with `live_update_` pass its whitelist, so
 * the card declares `live_update_progress`; since `miui.rear.rv` is present, our RemoteViews are drawn instead of the
 * Live Update template.
 *
 * subscreencenter inflates a fresh view with RemoteViews.apply() on every post and never reapplies, so nothing can be
 * animated from code. Movement comes from views that run by themselves: an auto-starting ViewFlipper over
 * pre-rendered background frames, and a layout animation in rvAOD only.
 *
 * Runs off the main thread: Palette and the frames take a few milliseconds.
 */
object CardRenderer {
    private const val BUSINESS = "live_update_progress"

    private const val KEY_PARAM = "miui.rear.param"
    private const val KEY_RV = "miui.rear.rv"
    private const val KEY_RV_AOD = "miui.rear.rvAOD"
    private const val KEY_PICS = "miui.rear.pics"
    private const val KEY_ACTIONS = "miui.rear.actions"
    private const val PIC_COVER = "miui.rear.pic_cover"
    private const val ACTION_PREVIOUS = "miui.rear.action_previous"
    private const val ACTION_PLAY_PAUSE = "miui.rear.action_play_pause"
    private const val ACTION_NEXT = "miui.rear.action_next"

    // Off shows frame 0 still (flipper GONE) even while playing; a paused card is always still.
    private const val MOVING_BACKGROUND = true

    // Bitmaps stay at or under 256 px: the RemoteViews travel app -> system_server -> SystemUI -> subscreencenter.
    // 240 px is the 84 dp cover at the rear screen's density (2.8125).
    private const val COVER_PX = 240
    private const val COVER_RADIUS_PX = 34f
    private const val SHADE_ICON_PX = 128

    // Same aspect as the 976x596 px rear display; the gradients stay smooth when the ImageView scales this up.
    private const val BACKGROUND_WIDTH_PX = 128
    private const val BACKGROUND_HEIGHT_PX = 78

    // A swatch outside these bounds is near-grey, black or white and gives no usable hue.
    private const val MIN_HUE_SATURATION = 0.15f
    private const val MIN_HUE_VALUE = 0.12f
    private const val MAX_HUE_VALUE = 0.95f

    // Base: very deep, clearly tinted with the dominant hue, darker toward the top.
    private const val MIN_BASE_SATURATION = 0.5f
    private const val MAX_BASE_SATURATION = 0.7f
    private const val BASE_VALUE = 0.12f
    private const val TOP_VALUE_FACTOR = 0.6f
    private const val TOP_DARKENING_END = 0.55f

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

    // A cover without any colored swatch keeps a faint tint.
    private const val GREY_SATURATION = 0.08f

    private class CardColors(
        val base: Int,
        val main: Int,
        val accent: Int,
    )

    // Center as fractions of the card (y > 1 is below the bottom edge); radiusX of its width, radiusY of its height.
    private class Glow(
        val x: Float,
        val y: Float,
        val radiusX: Float,
        val radiusY: Float,
    )

    private class Frame(
        val main: Glow,
        val accent: Glow,
    )

    // Positions on a closed loop, so the last frame flows back into the first. The accent runs half a turn behind the
    // main glow, so they travel in opposite directions. A glow grows as it sinks: its top edge stays out of the top
    // ~45% of the card.
    private const val FRAME_COUNT = 5

    private val frames =
        List(FRAME_COUNT) { index ->
            val a = 2 * PI * index / FRAME_COUNT
            val o = a + PI
            Frame(
                main =
                    Glow(
                        x = 0.22f + 0.17f * cos(a).toFloat(),
                        y = 1.12f + 0.08f * sin(a).toFloat(),
                        radiusX = 0.70f * (1f + 0.18f * cos(a + PI / 2).toFloat()),
                        radiusY = 0.65f * (1f + 0.15f * sin(a).toFloat()),
                    ),
                accent =
                    Glow(
                        x = 0.82f + 0.15f * cos(o).toFloat(),
                        y = 1.06f + 0.07f * sin(o).toFloat(),
                        radiusX = 0.45f * (1f + 0.18f * cos(o + PI / 2).toFloat()),
                        radiusY = 0.52f * (1f + 0.15f * sin(o).toFloat()),
                    ),
            )
        }

    private val backgroundIds =
        intArrayOf(
            R.id.rear_background_0,
            R.id.rear_background_1,
            R.id.rear_background_2,
            R.id.rear_background_3,
            R.id.rear_background_4,
        )

    private val paramJson: String =
        JSONObject().put("rear_param_v1", JSONObject().put("business", BUSINESS)).toString()

    @Volatile
    private var placeholder: Bitmap? = null

    fun render(
        context: Context,
        content: CardContent,
        intents: CardIntents,
    ): RenderedCard {
        val cpuStart = Debug.threadCpuTimeNanos()
        val wallStart = SystemClock.elapsedRealtimeNanos()

        val source = (content.cover ?: placeholder(context))?.let(::software)
        val roundedCover = source?.let(::roundedCover)
        val colors = source?.let(::cardColors)
        // Only a playing card moves: a running flipper keeps the rear screen redrawing at the display's rate.
        val moving = MOVING_BACKGROUND && content.playing
        val backgrounds =
            colors?.let {
                if (moving) frames.map { frame -> background(it, frame) } else listOf(background(it, frames.first()))
            }

        val views =
            RemoteViews(context.packageName, R.layout.rear_card).apply {
                bindTrack(content, roundedCover)
                // Null with the "Show time" setting off: both time views stay GONE.
                bindTime(context, content.time)
                if (moving) {
                    backgroundIds.forEachIndexed { index, id -> setBitmapOrHide(id, backgrounds?.get(index)) }
                } else {
                    // The flipper's frames stay empty: GONE, it draws nothing and its flips trigger no frames.
                    setViewVisibility(R.id.rear_flipper, View.GONE)
                    setBitmapOrHide(R.id.rear_background_still, backgrounds?.first())
                }
                // Static icons toggled by visibility: no image setter may run on the button views. A button the
                // session doesn't advertise is INVISIBLE, not GONE, so the others keep their place in the row.
                val buttons = content.buttons
                val toggle = if (buttons.playPause) View.VISIBLE else View.INVISIBLE
                setViewVisibility(R.id.rear_play, if (content.playing) View.GONE else toggle)
                setViewVisibility(R.id.rear_pause, if (content.playing) toggle else View.GONE)
                setViewVisibility(R.id.rear_previous, if (buttons.previous) View.VISIBLE else View.INVISIBLE)
                setViewVisibility(R.id.rear_next, if (buttons.next) View.VISIBLE else View.INVISIBLE)
                intents.open?.let { setOnClickPendingIntent(R.id.rear_root, it) }
                setOnClickPendingIntent(R.id.rear_previous, intents.previous)
                setOnClickPendingIntent(R.id.rear_play, intents.playPause)
                setOnClickPendingIntent(R.id.rear_pause, intents.playPause)
                setOnClickPendingIntent(R.id.rear_next, intents.next)
                bindExtra(content.extra, intents.custom)
            }
        val aodViews =
            RemoteViews(context.packageName, R.layout.rear_card_aod).apply {
                bindTrack(content, roundedCover)
                setBitmapOrHide(R.id.rear_background_0, backgrounds?.first())
            }

        val pics = Bundle()
        roundedCover?.let { pics.putParcelable(PIC_COVER, Icon.createWithBitmap(it)) }
        val actions =
            Bundle().apply {
                putParcelable(ACTION_PREVIOUS, action(context, R.drawable.ic_rear_previous, R.string.action_previous, intents.previous))
                putParcelable(
                    ACTION_PLAY_PAUSE,
                    if (content.playing) {
                        action(context, R.drawable.ic_rear_pause, R.string.action_pause, intents.playPause)
                    } else {
                        action(context, R.drawable.ic_rear_play, R.string.action_play, intents.playPause)
                    },
                )
                putParcelable(ACTION_NEXT, action(context, R.drawable.ic_rear_next, R.string.action_next, intents.next))
            }

        val extras =
            Bundle().apply {
                putString(KEY_PARAM, paramJson)
                putParcelable(KEY_RV, views)
                putParcelable(KEY_RV_AOD, aodViews)
                putBundle(KEY_PICS, pics)
                putBundle(KEY_ACTIONS, actions)
            }
        val shadeIcon = roundedCover?.scale(SHADE_ICON_PX, SHADE_ICON_PX)

        // Each RemoteViews parcels its distinct bitmaps once; pics carries the cover again.
        val coverBytes = roundedCover?.allocationByteCount ?: 0
        val frameBytes = backgrounds?.distinct()?.sumOf { it.allocationByteCount } ?: 0
        val rvBytes = coverBytes + frameBytes
        val aodBytes = coverBytes + (backgrounds?.first()?.allocationByteCount ?: 0)
        val cpuMs = (Debug.threadCpuTimeNanos() - cpuStart) / 1e6
        Log.d {
            "Rendered cpu=%.1f ms wall=%.1f ms; bitmaps rv=%d aod=%d pics=%d shade=%d bytes; placeholder=%b".format(
                cpuMs,
                (SystemClock.elapsedRealtimeNanos() - wallStart) / 1e6,
                rvBytes,
                aodBytes,
                coverBytes,
                shadeIcon?.allocationByteCount ?: 0,
                content.cover == null,
            )
        }
        return RenderedCard(extras, shadeIcon, rvBytes + aodBytes + coverBytes, cpuMs)
    }

    // Both layouts use the same IDs for these views.
    private fun RemoteViews.bindTrack(
        content: CardContent,
        cover: Bitmap?,
    ) {
        setTextViewText(R.id.rear_title, content.title)
        if (content.artist.isNullOrBlank()) {
            setViewVisibility(R.id.rear_artist, View.GONE)
        } else {
            setTextViewText(R.id.rear_artist, content.artist)
        }
        setBitmapOrHide(R.id.rear_cover, cover)
    }

    /** Shows the one pre-placed icon for the extra action and its mode; every extra view is GONE by default. */
    private fun RemoteViews.bindExtra(
        extra: ExtraAction?,
        intent: PendingIntent?,
    ) {
        if (extra == null || intent == null) return
        val id =
            when (extra.kind) {
                ExtraAction.Kind.LIKE -> if (extra.state == ExtraAction.State.ON) R.id.rear_extra_liked else R.id.rear_extra_like
                ExtraAction.Kind.SHUFFLE -> if (extra.state == ExtraAction.State.ON) R.id.rear_extra_shuffle_on else R.id.rear_extra_shuffle
                ExtraAction.Kind.REPEAT ->
                    when (extra.state) {
                        ExtraAction.State.ON -> R.id.rear_extra_repeat_on
                        ExtraAction.State.ONE -> R.id.rear_extra_repeat_one
                        else -> R.id.rear_extra_repeat
                    }
            }
        setViewVisibility(id, View.VISIBLE)
        setOnClickPendingIntent(id, intent)
    }

    /** rv only: a clock ticking in AOD would keep waking the rear screen. Both time views are GONE by default. */
    private fun RemoteViews.bindTime(
        context: Context,
        time: PlaybackTime?,
    ) {
        val total = time?.let { DateUtils.formatElapsedTime(it.durationMs / 1000) }
        when (time) {
            null -> Unit

            is PlaybackTime.Running -> {
                // Chronometer formats its elapsed time into the single %s, the same way as formatElapsedTime.
                setChronometer(R.id.rear_time, time.baseRealtimeMs, context.getString(R.string.card_time, "%s", total), true)
                setViewVisibility(R.id.rear_time, View.VISIBLE)
            }

            is PlaybackTime.Still -> {
                val elapsed = DateUtils.formatElapsedTime(time.positionMs / 1000)
                setTextViewText(R.id.rear_time_still, context.getString(R.string.card_time, elapsed, total))
                setViewVisibility(R.id.rear_time_still, View.VISIBLE)
            }
        }
    }

    private fun RemoteViews.setBitmapOrHide(
        viewId: Int,
        bitmap: Bitmap?,
    ) {
        if (bitmap != null) {
            setImageViewBitmap(viewId, bitmap)
            setViewVisibility(viewId, View.VISIBLE)
        } else {
            setViewVisibility(viewId, View.GONE)
        }
    }

    private fun software(bitmap: Bitmap): Bitmap =
        if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap

    /** Neutral cover for media without artwork: a note on dark grey, which also gives grey glows. */
    private fun placeholder(context: Context): Bitmap? {
        placeholder?.let { return it }
        val note = ContextCompat.getDrawable(context, R.drawable.ic_music_note)?.mutate() ?: return null
        val bitmap = createBitmap(COVER_PX, COVER_PX)
        val canvas = Canvas(bitmap)
        canvas.drawColor(0xFF2E2E33.toInt())
        val inset = COVER_PX / 4
        note.setTint(0xFF8E8E96.toInt())
        note.setBounds(inset, inset, COVER_PX - inset, COVER_PX - inset)
        note.draw(canvas)
        placeholder = bitmap
        return bitmap
    }

    // RemoteViews can't clip, so the corners are cut into the bitmap.
    private fun roundedCover(source: Bitmap): Bitmap {
        val square = ThumbnailUtils.extractThumbnail(source, COVER_PX, COVER_PX)
        val rounded = createBitmap(COVER_PX, COVER_PX)
        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
        Canvas(rounded).drawRoundRect(0f, 0f, COVER_PX.toFloat(), COVER_PX.toFloat(), COVER_RADIUS_PX, COVER_RADIUS_PX, paint)
        return rounded
    }

    private fun cardColors(source: Bitmap): CardColors? {
        val palette = Palette.from(source).generate()
        val dominant = palette.dominantSwatch ?: return null
        val hued = palette.swatches.filter { hasHue(it.rgb) }
        val hueSource = if (hasHue(dominant.rgb)) dominant else hued.maxByOrNull { it.population }
        val hue = hsv((hueSource ?: dominant).rgb)[0]

        val baseSaturation =
            hueSource?.let { hsv(it.rgb)[1].coerceIn(MIN_BASE_SATURATION, MAX_BASE_SATURATION) } ?: GREY_SATURATION
        val base = Color.HSVToColor(floatArrayOf(hue, baseSaturation, BASE_VALUE))

        val vibrantNearHue =
            hued
                .filter { abs(signedHueDistance(hue, hsv(it.rgb)[0])) <= MAIN_HUE_RANGE }
                .maxByOrNull { hsv(it.rgb)[1] }
        val main =
            if (hueSource == null) {
                Color.HSVToColor(floatArrayOf(hue, GREY_SATURATION, MIN_MAIN_VALUE))
            } else {
                val reference = hsv((vibrantNearHue ?: hueSource).rgb)
                Color.HSVToColor(
                    floatArrayOf(
                        hue,
                        reference[1].coerceIn(MIN_MAIN_SATURATION, MAX_MAIN_SATURATION),
                        reference[2].coerceIn(MIN_MAIN_VALUE, MAX_MAIN_VALUE),
                    ),
                )
            }

        // Population x saturation favours a second color that is both present and vivid.
        val accentSource =
            hued
                .filter { abs(signedHueDistance(hue, hsv(it.rgb)[0])) >= MIN_ACCENT_HUE_DISTANCE }
                .maxByOrNull { it.population * hsv(it.rgb)[1] }
        val accent =
            if (accentSource != null) {
                val accentHsv = hsv(accentSource.rgb)
                Color.HSVToColor(floatArrayOf(accentHsv[0], accentHsv[1] * ACCENT_SATURATION_FACTOR, ACCENT_VALUE))
            } else {
                Color.HSVToColor(
                    floatArrayOf(
                        (hue + FALLBACK_ACCENT_HUE_SHIFT) % 360f,
                        hsv(main)[1] * ACCENT_SATURATION_FACTOR,
                        ACCENT_VALUE,
                    ),
                )
            }

        Log.d {
            "Colors dominant=#%06X hue=%.0f -> base=#%06X main=#%06X accent=#%06X (accent from %s)".format(
                dominant.rgb and 0xFFFFFF,
                hue,
                base and 0xFFFFFF,
                main and 0xFFFFFF,
                accent and 0xFFFFFF,
                accentSource?.let { "#%06X".format(it.rgb and 0xFFFFFF) } ?: "hue +20",
            )
        }
        return CardColors(base, main, accent)
    }

    private fun hsv(color: Int): FloatArray = FloatArray(3).also { Color.colorToHSV(color, it) }

    private fun hasHue(color: Int): Boolean =
        hsv(color).let { it[1] >= MIN_HUE_SATURATION && it[2] in MIN_HUE_VALUE..MAX_HUE_VALUE }

    // From -180 to 180 degrees, positive toward higher hues.
    private fun signedHueDistance(
        from: Float,
        to: Float,
    ): Float = ((to - from + 540f) % 360f) - 180f

    private fun background(
        colors: CardColors,
        frame: Frame,
    ): Bitmap {
        val width = BACKGROUND_WIDTH_PX.toFloat()
        val height = BACKGROUND_HEIGHT_PX.toFloat()
        val bitmap = createBitmap(BACKGROUND_WIDTH_PX, BACKGROUND_HEIGHT_PX)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        val baseHsv = hsv(colors.base)
        val top = Color.HSVToColor(floatArrayOf(baseHsv[0], baseHsv[1], baseHsv[2] * TOP_VALUE_FACTOR))
        paint.shader = LinearGradient(0f, 0f, 0f, height * TOP_DARKENING_END, top, colors.base, Shader.TileMode.CLAMP)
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
            canvas.save()
            canvas.scale(glow.radiusX * width / radius, 1f, centerX, centerY)
            canvas.drawCircle(centerX, centerY, radius, paint)
            canvas.restore()
        }
        glow(frame.main, colors.main, MAIN_ALPHA)
        glow(frame.accent, colors.accent, ACCENT_ALPHA)
        return bitmap
    }

    private fun action(
        context: Context,
        icon: Int,
        label: Int,
        intent: PendingIntent,
    ): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(context, icon), context.getString(label), intent).build()
}
