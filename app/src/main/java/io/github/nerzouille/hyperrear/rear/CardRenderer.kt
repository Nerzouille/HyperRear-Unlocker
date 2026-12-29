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
import io.github.nerzouille.hyperrear.BuildConfig
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.media.Buttons
import io.github.nerzouille.hyperrear.media.ExtraAction
import io.github.nerzouille.hyperrear.media.PlaybackTime
import io.github.nerzouille.hyperrear.data.CardStyleId
import io.github.nerzouille.hyperrear.data.CoverTap
import io.github.nerzouille.hyperrear.rear.style.CardStyles
import io.github.nerzouille.hyperrear.rear.style.GlowBackground
import io.github.nerzouille.hyperrear.rear.style.Graphite
import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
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
    val style: CardStyleId,
    /** What tapping the cover does (Home › Card › "Cover tap"). */
    val coverTap: CoverTap,
    /** Home's preview while nothing plays: graphite background whatever the style (see [Graphite.placeholder]). */
    val placeholder: Boolean = false,
)

class CardIntents(
    /** Opens the source app on the main display ([OpenAppActivity.coverIntent]); null unless the cover tap opens the app. */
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
    /** The card shown while the rear screen is on (also in [extras]); Home's preview applies it too. */
    val views: RemoteViews,
    /** The background's dominant color at full brightness, for the preview's rim light and side wall. */
    val tint: Int,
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
        if (BuildConfig.DEBUG && content.cover != null && source != null) dumpCover(context, source, content.title)
        val roundedCover = source?.let(::roundedCover)
        // Only a playing card moves: a running flipper keeps the rear screen redrawing at the display's rate.
        val moving = MOVING_BACKGROUND && content.playing
        val backgrounds =
            source?.let {
                if (content.placeholder) GlowBackground.frames(Graphite.placeholder, moving) else CardStyles.of(content.style).backgrounds(it, moving)
            }

        val views =
            RemoteViews(context.packageName, R.layout.rear_card).apply {
                bindTrack(content, roundedCover)
                // Null with the "Show time" setting off: both time views stay GONE.
                bindTime(context, content.time)
                if (moving) {
                    backgroundIds.forEachIndexed { index, id -> setBitmapOrHide(id, backgrounds?.getOrNull(index)) }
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
                bindCoverTap(context, content, intents)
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
        val tint = backgrounds?.first()?.let(::tintOf) ?: Color.GRAY
        return RenderedCard(extras, views, tint, shadeIcon, rvBytes + aodBytes + coverBytes, cpuMs)
    }

    /**
     * Home's preview while no card is posted: the no-artwork cover, "Unknown title" / "Unknown artist", the graphite
     * placeholder background, paused (still background), every button. Its buttons send the usual broadcasts, which do
     * nothing without a session.
     */
    fun placeholderCard(context: Context): RenderedCard {
        val (previous, playPause, next) = ActionReceiver.intents(context)
        val content =
            CardContent(
                title = context.getString(R.string.preview_unknown_title),
                artist = context.getString(R.string.preview_unknown_artist),
                cover = null,
                playing = false,
                buttons = Buttons(previous = true, playPause = true, next = true),
                time = null,
                extra = null,
                style = CardStyleId.DEFAULT,
                coverTap = CoverTap.NONE,
                placeholder = true,
            )
        return render(context, content, CardIntents(null, previous, playPause, next, null))
    }

    /**
     * Hue and saturation of [frame]'s colored pixels (weighted by saturation x value, so the glows count and the dark
     * base hardly does), at full value. A grey background gives a grey tint.
     */
    private fun tintOf(frame: Bitmap): Int {
        val pixels = IntArray(frame.width * frame.height)
        frame.getPixels(pixels, 0, frame.width, 0, 0, frame.width, frame.height)
        val hsv = FloatArray(3)
        var x = 0.0
        var y = 0.0
        var saturation = 0.0
        var weights = 0.0
        for (pixel in pixels) {
            Color.colorToHSV(pixel, hsv)
            val weight = (hsv[1] * hsv[2]).toDouble()
            val angle = Math.toRadians(hsv[0].toDouble())
            x += cos(angle) * weight
            y += sin(angle) * weight
            saturation += hsv[1] * weight
            weights += weight
        }
        if (weights < 1e-6) return Color.HSVToColor(floatArrayOf(0f, 0f, 1f))
        val hue = ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
        return Color.HSVToColor(floatArrayOf(hue, (saturation / weights).toFloat(), 1f))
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
    /**
     * The cover's click, from the "Cover tap" setting. The rest of the card has none: a whole-card tap fired while
     * swiping between rear cards. Without a click the cover gets no description (it's a picture, not a button).
     */
    private fun RemoteViews.bindCoverTap(
        context: Context,
        content: CardContent,
        intents: CardIntents,
    ) {
        val (intent, description) =
            when (content.coverTap) {
                CoverTap.NONE -> null to null
                CoverTap.OPEN_APP -> intents.open to R.string.action_open_app
                CoverTap.PLAY_PAUSE ->
                    intents.playPause to if (content.playing) R.string.action_pause else R.string.action_play
            }
        if (intent == null || description == null) return
        setOnClickPendingIntent(R.id.rear_cover, intent)
        setContentDescription(R.id.rear_cover, context.getString(description))
    }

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
        // Its spacer: the four buttons then spread evenly over the column.
        setViewVisibility(R.id.rear_extra_space, View.VISIBLE)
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
                // Chronometer formats its elapsed time into the single %s, the same way as formatElapsedTime
                // ("00:50"); RemoteViews can't change that format, so the paused text below uses it too.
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

    /**
     * Debug builds only: keeps the last covers as PNG in the app's cache (covers/), to check the colors offline:
     * `adb shell run-as io.github.nerzouille.hyperrear.debug ls cache/covers`.
     */
    private fun dumpCover(
        context: Context,
        cover: Bitmap,
        title: CharSequence,
    ) {
        try {
            val dir = File(context.cacheDir, "covers").apply { mkdirs() }
            val name = title.toString().replace(Regex("[^A-Za-z0-9]+"), "_").take(40) + ".png"
            File(dir, name).outputStream().use { cover.compress(Bitmap.CompressFormat.PNG, 100, it) }
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(20)?.forEach { it.delete() }
        } catch (e: Exception) {
            Log.d { "Cover dump failed: $e" }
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

    private fun action(
        context: Context,
        icon: Int,
        label: Int,
        intent: PendingIntent,
    ): Notification.Action =
        Notification.Action.Builder(Icon.createWithResource(context, icon), context.getString(label), intent).build()
}
