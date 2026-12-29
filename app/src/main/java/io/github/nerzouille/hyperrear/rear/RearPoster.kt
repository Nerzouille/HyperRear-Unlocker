// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.Icon
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.data.AppRules
import io.github.nerzouille.hyperrear.data.CardOptions
import io.github.nerzouille.hyperrear.data.CardStyleId
import io.github.nerzouille.hyperrear.data.CoverTap
import io.github.nerzouille.hyperrear.data.NativeApps
import io.github.nerzouille.hyperrear.media.Buttons
import io.github.nerzouille.hyperrear.media.ExtraAction
import io.github.nerzouille.hyperrear.media.PlaybackTime
import io.github.nerzouille.hyperrear.media.SessionTracker
import io.github.nerzouille.hyperrear.media.TrackInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the source app's own media notification offers: a cover and a way back into the app. */
class SourceNotification(
    val title: String?,
    val largeIcon: Icon?,
    val contentIntent: PendingIntent?,
)

/**
 * Posts the one notification that carries the rear card, and reposts it only when what the card shows changes:
 * app, track, title, artist, play state, cover, buttons, or a seek (see [PlaybackTime.near]). Never on a timer or a
 * position update, since every post makes subscreencenter inflate the whole card again. Runs on the main thread;
 * rendering runs on a worker.
 */
class RearPoster(
    private val context: Context,
    private val scope: CoroutineScope,
    private val tracker: SessionTracker,
    private val sourceNotification: (String) -> SourceNotification?,
) {
    companion object {
        const val CHANNEL_ID = "rear_card"
        const val NOTIFICATION_ID = 1

        // Callbacks for one change (metadata, then state) often arrive together: one evaluation for all of them.
        private const val COALESCE_MS = 150L

        // Apps often send a track's metadata first and its artwork a moment later.
        private const val COVER_WAIT_MS = 800L

        // Some apps pass through a stopped or empty state between tracks: don't drop the card for that.
        private const val IDLE_GRACE_MS = 1_500L

        private const val ARTWORK_MAX_PX = 512

        // Dragging a seek bar sends a stream of positions: post once the position has held for this long.
        private const val SEEK_SETTLE_MS = 500L
    }

    private data class CardKey(
        val packageName: String,
        val trackId: String,
        val title: String,
        val artist: String?,
        val playing: Boolean,
        val coverId: Int?,
        val buttons: Buttons,
        val time: PlaybackTime?,
        val extra: ExtraAction?,
        val style: CardStyleId,
        val coverTap: CoverTap,
    ) {
        fun sameTrack(other: CardKey?) = other != null && packageName == other.packageName && trackId == other.trackId

        /** Differs from [other] only by its time: a seek. */
        fun onlyTimeDiffers(other: CardKey?) = other != null && time != other.time && copy(time = other.time) == other
    }

    private val notificationManager = context.getSystemService(NotificationManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val evaluateRunnable = Runnable { evaluate() }
    private val idleRunnable = Runnable { withdraw(CardStatus.Idle) }
    private val actionIntents = ActionReceiver.intents(context)
    private val labels = HashMap<String, String>()

    private val rearDisplay =
        RearDisplay(context) { active ->
            if (active) {
                Log.d { "Rear display on: sending held updates" }
                refresh()
            }
        }

    private var enabled = false
    private var rules = AppRules()
    private var options = CardOptions()
    private val appResources = HashMap<String, Resources?>()
    private var loggedCustomActions: String? = null
    private var started = false

    private var postedKey: CardKey? = null
    private var renderingKey: CardKey? = null
    private var renderJob: Job? = null

    // Home's preview while posts are held: the key it shows, and its render.
    private var previewKey: CardKey? = null
    private var previewJob: Job? = null
    private var holding = false
    private var postsForTrack = 0

    // A seek waiting to settle: the time it went to (null when the time is hidden), and since when (uptime).
    private var seekPending = false
    private var seekTime: PlaybackTime? = null
    private var seekSince = 0L

    // The user swiped our notification away: no repost until the track changes.
    private var dismissedKey: CardKey? = null

    // Cover state of the current track.
    private var coverTrack: String? = null
    private var coverDeadline = 0L
    private var uriCover: Bitmap? = null
    private var uriLoaded: Uri? = null
    private var uriJob: Job? = null
    private var notificationIcon: Icon? = null
    private var notificationCover: Bitmap? = null
    private var hashedBitmap: Bitmap? = null
    private var hashedId = 0

    fun start() {
        notificationManager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, context.getString(R.string.channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = context.getString(R.string.channel_description)
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
            },
        )
        rearDisplay.start()
        started = true
        refresh()
    }

    fun stop() {
        started = false
        rearDisplay.stop()
        handler.removeCallbacksAndMessages(null)
        uriJob?.cancel()
        withdraw(CardStatus.Disconnected)
    }

    fun configure(
        enabled: Boolean,
        rules: AppRules,
        options: CardOptions,
    ) {
        this.enabled = enabled
        this.rules = rules
        this.options = options
        refresh()
    }

    /** Schedules one evaluation shortly; repeated calls within the window collapse into it. */
    fun refresh() {
        if (!started) return
        handler.removeCallbacks(evaluateRunnable)
        handler.postDelayed(evaluateRunnable, COALESCE_MS)
    }

    /** Our notification was removed by the user. */
    fun onDismissedByUser() {
        Log.d { "Card notification dismissed by the user" }
        dismissedKey = postedKey
        postedKey = null
        // The rear screen no longer shows it: the preview falls back to the placeholder.
        previewJob?.cancel()
        previewKey = null
        RearState.setPreview(null)
    }

    private fun evaluate() {
        handler.removeCallbacks(evaluateRunnable)
        if (!enabled) return withdraw(CardStatus.Off)
        val controller = tracker.selected ?: return idle()
        val packageName = controller.packageName
        val label = label(packageName)
        if (!rules.isEnabled(packageName)) {
            return withdraw(CardStatus.Skipped(packageName, label, NativeApps.isNative(packageName)))
        }
        val metadata = controller.metadata
        val state = controller.playbackState
        if (metadata == null || !TrackInfo.isShowable(metadata, state)) return idle()
        handler.removeCallbacks(idleRunnable)

        val track = TrackInfo.from(metadata, label)
        // Read at evaluation time: the callbacks' own values can be a step behind.
        val playing = TrackInfo.isPlaying(state)
        val buttons = TrackInfo.buttons(state)
        val now = SystemClock.uptimeMillis()
        val trackKey = "$packageName|${track.id}"
        if (trackKey != coverTrack) {
            coverTrack = trackKey
            coverDeadline = now + COVER_WAIT_MS
            uriJob?.cancel()
            uriCover = null
            uriLoaded = null
            postsForTrack = 0
        }
        val cover = TrackInfo.bitmap(metadata) ?: uriCover(trackKey, track.artUri) ?: notificationCover(packageName, track)
        if (cover == null && now < coverDeadline) {
            handler.postAtTime(evaluateRunnable, coverDeadline)
            return
        }

        // With the time off it stays null: position changes and seeks then never repost.
        val rawTime = if (options.showTime) PlaybackTime.of(metadata, state, playing) else null
        // Matched even with the setting off: the debug log then still lists the session's custom actions.
        val extra = extraAction(packageName, state).takeIf { options.extraButton }
        val trackOnly =
            CardKey(packageName, track.id, track.title, track.artist, playing, cover?.let(::coverId), buttons, null, extra, options.style, options.coverTap)
        // Within tolerance of the card being rendered or shown, the time is theirs: position updates and the
        // drift of a buffering clock never repost.
        val time =
            sequenceOf(renderingKey, postedKey)
                .firstOrNull { it != null && it.sameTrack(trackOnly) && rawTime?.near(it.time) == true }
                ?.time ?: rawTime
        val key = trackOnly.copy(time = time)
        if (key == postedKey || key == renderingKey) return
        if (dismissedKey?.sameTrack(key) == true) return
        dismissedKey = null
        if (key.onlyTimeDiffers(postedKey)) {
            val sameSeek = if (time == null || seekTime == null) time == seekTime else time.near(seekTime)
            if (!seekPending || !sameSeek) {
                seekPending = true
                seekTime = time
                seekSince = now
            }
            if (now < seekSince + SEEK_SETTLE_MS) {
                handler.postAtTime(evaluateRunnable, seekSince + SEEK_SETTLE_MS)
                return
            }
        }
        seekPending = false
        seekTime = null
        if (!rearDisplay.isActive && key.sameTrack(postedKey)) {
            // In AOD every post re-inflates rvAOD and replays its slide-in: same-track changes wait for the screen.
            if (!holding) Log.d { "Holding same-track update while the rear display is off (playing=$playing)" }
            holding = true
            // Nothing is posted, but Home's preview shows the change at once (a style picked while the rear is off).
            renderPreview(controller, key, CardContent(track.title, track.artist, cover, playing, buttons, time, extra, options.style, options.coverTap))
            return
        }
        holding = false
        render(controller, key, CardContent(track.title, track.artist, cover, playing, buttons, time, extra, options.style, options.coverTap))
    }

    private fun renderPreview(
        controller: MediaController,
        key: CardKey,
        content: CardContent,
    ) {
        if (key == previewKey) return
        previewKey = key
        previewJob?.cancel()
        val intents = intents(controller, key).second
        previewJob =
            scope.launch {
                val card =
                    try {
                        withContext(Dispatchers.Default) { CardRenderer.render(context, content, intents) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("Rendering the preview failed", e)
                        previewKey = null
                        return@launch
                    }
                RearState.setPreview(PreviewCard(card.views, card.tint))
            }
    }

    /** The app's own intent (for the shade), and the card's intents. */
    private fun intents(
        controller: MediaController,
        key: CardKey,
    ): Pair<PendingIntent?, CardIntents> {
        val open = controller.sessionActivity ?: sourceNotification(key.packageName)?.contentIntent ?: launchIntent(key.packageName)
        val custom = key.extra?.let { ActionReceiver.custom(context, it.action) }
        // The cover goes through ActionReceiver and OpenAppActivity: a tap on the rear card launches on the rear display,
        // where HyperOS refuses apps. The notification keeps the app's own intent (the shade opens it on the main display).
        val cover = open?.takeIf { key.coverTap == CoverTap.OPEN_APP }?.let { OpenAppActivity.coverIntent(context, it) }
        return open to CardIntents(cover, actionIntents.first, actionIntents.second, actionIntents.third, custom)
    }

    private fun idle() {
        if (postedKey == null && renderingKey == null) return withdraw(CardStatus.Idle)
        if (!handler.hasCallbacks(idleRunnable)) handler.postDelayed(idleRunnable, IDLE_GRACE_MS)
    }

    private fun render(
        controller: MediaController,
        key: CardKey,
        content: CardContent,
    ) {
        renderingKey = key
        renderJob?.cancel()
        val (open, intents) = intents(controller, key)
        renderJob =
            scope.launch {
                val card =
                    try {
                        withContext(Dispatchers.Default) { CardRenderer.render(context, content, intents) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("Rendering the card failed", e)
                        renderingKey = null
                        return@launch
                    }
                post(controller, key, content, open, card)
            }
    }

    private fun post(
        controller: MediaController,
        key: CardKey,
        content: CardContent,
        open: PendingIntent?,
        card: RenderedCard,
    ) {
        renderingKey = null
        if (!notificationManager.areNotificationsEnabled()) {
            Log.w("Notifications are off for HyperRear: the card can't be posted")
            return
        }
        val notification =
            Notification
                .Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(content.title)
                .setContentText(content.artist)
                .setLargeIcon(card.shadeIcon?.let(Icon::createWithBitmap))
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                // Every post carries the extras: one without them would move the card back to the plain Live Update path.
                .addExtras(card.extras)
                .build()
        notificationManager.notify(NOTIFICATION_ID, notification)
        val previous = postedKey
        postedKey = key
        previewJob?.cancel()
        previewKey = key
        RearState.setPreview(PreviewCard(card.views, card.tint))
        RearState.controller = controller
        RearState.setStatus(CardStatus.Active(key.packageName, label(key.packageName)))
        postsForTrack++
        Log.d {
            val parcelBytes =
                Parcel.obtain().run {
                    try {
                        notification.writeToParcel(this, 0)
                        dataSize()
                    } finally {
                        recycle()
                    }
                }
            "Posted ${key.packageName} \"${key.title}\" playing=${key.playing} cover=${key.coverId != null} " +
                "post #$postsForTrack for this track (${changeOf(previous, key)}); bitmaps=${card.bitmapBytes} B " +
                "parcel=$parcelBytes B cpu=%.1f ms".format(card.cpuMs)
        }
    }

    private fun changeOf(
        previous: CardKey?,
        key: CardKey,
    ): String =
        when {
            previous == null -> "first"
            !key.sameTrack(previous) -> "track"
            previous.playing != key.playing -> "play state"
            previous.coverId != key.coverId -> "cover"
            previous.buttons != key.buttons -> "buttons"
            previous.time != key.time -> "time"
            previous.extra != key.extra -> "extra button"
            previous.style != key.style -> "style"
            previous.coverTap != key.coverTap -> "cover tap"
            else -> "text"
        }

    private fun withdraw(status: CardStatus) {
        handler.removeCallbacks(idleRunnable)
        renderJob?.cancel()
        renderingKey = null
        previewJob?.cancel()
        previewKey = null
        RearState.setPreview(null)
        if (postedKey != null) {
            notificationManager.cancel(NOTIFICATION_ID)
            Log.d { "Card withdrawn: $status" }
        }
        postedKey = null
        holding = false
        RearState.controller = null
        RearState.setStatus(status)
    }

    /** The extra button for the session's custom actions; logs them whenever they change (the matching inventory). */
    private fun extraAction(
        packageName: String,
        state: PlaybackState?,
    ): ExtraAction? {
        val resources =
            appResources.getOrPut(packageName) {
                try {
                    context.packageManager.getResourcesForApplication(packageName)
                } catch (_: Exception) {
                    null
                }
            }
        val extra = ExtraAction.find(state, resources)
        if (Log.enabled) {
            val described = "$packageName: ${ExtraAction.describe(state, resources)}"
            if (described != loggedCustomActions) {
                loggedCustomActions = described
                Log.d { "Custom actions $described -> extra=$extra" }
            }
        }
        return extra
    }

    private fun label(packageName: String): String =
        labels.getOrPut(packageName) {
            try {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
            } catch (_: Exception) {
                packageName
            }
        }

    private fun launchIntent(packageName: String): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

    /** Artwork the app gives only as a URI, loaded once per track; null until loaded or if it can't be read. */
    private fun uriCover(
        trackKey: String,
        uri: Uri?,
    ): Bitmap? {
        if (uri == null) return null
        if (uri == uriLoaded) return uriCover
        if (uriJob?.isActive == true) return null
        // No network access: only local content the app shared with us.
        if (uri.scheme != "content" && uri.scheme != "android.resource" && uri.scheme != "file") {
            uriLoaded = uri
            return null
        }
        uriJob =
            scope.launch {
                val bitmap =
                    withContext(Dispatchers.IO) {
                        try {
                            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                                val largest = maxOf(info.size.width, info.size.height)
                                if (largest > ARTWORK_MAX_PX) {
                                    val ratio = ARTWORK_MAX_PX.toFloat() / largest
                                    decoder.setTargetSize(
                                        (info.size.width * ratio).toInt().coerceAtLeast(1),
                                        (info.size.height * ratio).toInt().coerceAtLeast(1),
                                    )
                                }
                            }
                        } catch (e: Exception) {
                            Log.d { "Artwork URI unreadable: $uri ($e)" }
                            null
                        }
                    }
                if (coverTrack != trackKey) return@launch
                uriCover = bitmap
                uriLoaded = uri
                refresh()
            }
        return null
    }

    /** The source app's notification picture, only when that notification is about the same track. */
    private fun notificationCover(
        packageName: String,
        track: TrackInfo,
    ): Bitmap? {
        val source = sourceNotification(packageName) ?: return null
        if (source.title != null && source.title != track.title) return null
        val icon = source.largeIcon ?: return null
        if (icon !== notificationIcon) {
            notificationIcon = icon
            notificationCover =
                try {
                    icon.loadDrawable(context)?.toBitmap(config = Bitmap.Config.ARGB_8888)
                } catch (e: Exception) {
                    Log.d { "Notification picture unreadable: $e" }
                    null
                }
        }
        return notificationCover
    }

    /**
     * Identifies a cover by its content: apps send a new Bitmap object with every metadata update, even for the same
     * picture. An 8x8 thumbnail is enough to tell covers apart and costs well under a millisecond.
     */
    private fun coverId(bitmap: Bitmap): Int {
        if (bitmap === hashedBitmap) return hashedId
        val software = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        val thumb = software.scale(8, 8)
        val pixels = IntArray(64)
        thumb.getPixels(pixels, 0, 8, 0, 0, 8, 8)
        hashedBitmap = bitmap
        hashedId = pixels.contentHashCode()
        return hashedId
    }
}
