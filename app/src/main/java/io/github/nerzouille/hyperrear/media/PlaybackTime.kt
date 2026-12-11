// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.media

import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.SystemClock
import kotlin.math.abs

/**
 * The elapsed time the card shows, as "1:23 / 3:45". A playing card hands a base to a `Chronometer`, which counts by
 * itself in subscreencenter (both processes share [SystemClock.elapsedRealtime]); a paused card shows fixed text.
 * Part of the repost key: a value within [TOLERANCE_MS] of the posted one counts as the same ([near]), so position
 * updates never repost and a seek, a pause or a resume does.
 */
sealed interface PlaybackTime {
    val durationMs: Long

    /** Counting: elapsed = elapsedRealtime() − [baseRealtimeMs]. */
    data class Running(
        val baseRealtimeMs: Long,
        override val durationMs: Long,
    ) : PlaybackTime

    /** Stopped at [positionMs]. Fixed text: a stopped Chronometer recomputes its text from its base when inflated. */
    data class Still(
        val positionMs: Long,
        override val durationMs: Long,
    ) : PlaybackTime

    fun near(other: PlaybackTime?): Boolean =
        when {
            other == null || other.durationMs != durationMs -> false
            this is Running && other is Running -> abs(baseRealtimeMs - other.baseRealtimeMs) <= TOLERANCE_MS
            this is Still && other is Still -> abs(positionMs - other.positionMs) < STILL_TOLERANCE_MS
            else -> false
        }

    companion object {
        // Further than this from where the posted card's clock is, the position moved by itself: a seek.
        const val TOLERANCE_MS = 2_000L

        // A paused card shows whole seconds: less than one is invisible.
        private const val STILL_TOLERANCE_MS = 1_000L

        private const val SPEED_EPSILON = 0.01f

        /**
         * The time to show, or null to hide it: unknown duration (live streams), unknown position, or a playback
         * speed other than 1×, which a Chronometer can't count at.
         */
        fun of(
            metadata: MediaMetadata,
            state: PlaybackState?,
            playing: Boolean,
            nowRealtimeMs: Long = SystemClock.elapsedRealtime(),
        ): PlaybackTime? {
            val duration = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
            if (state == null || duration <= 0) return null
            if (state.position == PlaybackState.PLAYBACK_POSITION_UNKNOWN || state.position < 0) return null
            val speed = state.playbackSpeed
            var position = state.position
            // Only PLAYING moves on from the reported position. Buffering, connecting and skipping count as playing
            // for the card but stand still: their clock starts from the reported position and the next PLAYING
            // lands within the tolerance unless it took long.
            if (state.state == PlaybackState.STATE_PLAYING && speed > 0f) {
                if (abs(speed - 1f) > SPEED_EPSILON) return null
                position += ((nowRealtimeMs - state.lastPositionUpdateTime) * speed).toLong()
            }
            position = position.coerceIn(0, duration)
            return if (playing) Running(nowRealtimeMs - position, duration) else Still(position, duration)
        }
    }
}
