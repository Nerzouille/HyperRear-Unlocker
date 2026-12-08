// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.media

import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.net.Uri

/** The parts of a session's metadata the card uses, with fallbacks for apps that leave fields empty. */
data class TrackInfo(
    /** Identifies the track within its app: MEDIA_ID, else title, artist and album. */
    val id: String,
    val title: String,
    val artist: String?,
    val artUri: Uri?,
) {
    companion object {
        fun from(
            metadata: MediaMetadata,
            appLabel: String,
        ): TrackInfo {
            fun text(key: String): String? = metadata.getText(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() }

            val title = text(MediaMetadata.METADATA_KEY_TITLE) ?: text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            val artist =
                text(MediaMetadata.METADATA_KEY_ARTIST)
                    ?: text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                    ?: text(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            val album = text(MediaMetadata.METADATA_KEY_ALBUM)
            val id = text(MediaMetadata.METADATA_KEY_MEDIA_ID) ?: "t:$title|$artist|$album"
            val uri =
                sequenceOf(
                    MediaMetadata.METADATA_KEY_ART_URI,
                    MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
                    MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
                ).firstNotNullOfOrNull { key -> metadata.getString(key)?.takeIf { it.isNotBlank() } }
                    ?.let(Uri::parse)
            // An app that sends no title still gets its name on the card; a missing artist hides the second line.
            return TrackInfo(id, title ?: appLabel, artist, uri)
        }

        fun bitmap(metadata: MediaMetadata): Bitmap? =
            metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)

        /**
         * Buffering and the transitional states of a track change (connecting, skipping) count as playing, like
         * the system media controls: a track change then keeps the pause button, doesn't post a paused card in
         * between, and doesn't hand the card to another playing session for a moment.
         */
        fun isPlaying(state: PlaybackState?): Boolean =
            when (state?.state) {
                PlaybackState.STATE_PLAYING,
                PlaybackState.STATE_BUFFERING,
                PlaybackState.STATE_CONNECTING,
                PlaybackState.STATE_SKIPPING_TO_NEXT,
                PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
                PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
                PlaybackState.STATE_FAST_FORWARDING,
                PlaybackState.STATE_REWINDING,
                -> true

                else -> false
            }

        /** For logs: PlaybackState's own names are hidden API. */
        fun stateName(state: PlaybackState?): String =
            when (state?.state) {
                null -> "null"
                PlaybackState.STATE_NONE -> "NONE"
                PlaybackState.STATE_STOPPED -> "STOPPED"
                PlaybackState.STATE_PAUSED -> "PAUSED"
                PlaybackState.STATE_PLAYING -> "PLAYING"
                PlaybackState.STATE_FAST_FORWARDING -> "FAST_FORWARDING"
                PlaybackState.STATE_REWINDING -> "REWINDING"
                PlaybackState.STATE_BUFFERING -> "BUFFERING"
                PlaybackState.STATE_ERROR -> "ERROR"
                PlaybackState.STATE_CONNECTING -> "CONNECTING"
                PlaybackState.STATE_SKIPPING_TO_PREVIOUS -> "SKIPPING_TO_PREVIOUS"
                PlaybackState.STATE_SKIPPING_TO_NEXT -> "SKIPPING_TO_NEXT"
                PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> "SKIPPING_TO_QUEUE_ITEM"
                else -> state.state.toString()
            }

        /**
         * The card buttons the session advertises in [PlaybackState.getActions]. A session that advertises no action
         * at all gets every button: some apps leave the field empty and still handle the commands.
         */
        fun buttons(state: PlaybackState?): Buttons {
            val actions = state?.actions ?: 0L
            if (actions == 0L) return Buttons(previous = true, playPause = true, next = true)
            fun has(action: Long) = actions and action != 0L
            val toggle = if (isPlaying(state)) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
            return Buttons(
                previous = has(PlaybackState.ACTION_SKIP_TO_PREVIOUS),
                playPause = has(toggle) || has(PlaybackState.ACTION_PLAY_PAUSE),
                next = has(PlaybackState.ACTION_SKIP_TO_NEXT),
            )
        }

        /** A session worth a card: it has metadata and isn't stopped, errored or empty. */
        fun isShowable(
            metadata: MediaMetadata?,
            state: PlaybackState?,
        ): Boolean =
            metadata != null &&
                when (state?.state) {
                    null, PlaybackState.STATE_NONE, PlaybackState.STATE_STOPPED, PlaybackState.STATE_ERROR -> false
                    else -> true
                }
    }
}

/** Which card buttons to show. */
data class Buttons(
    val previous: Boolean,
    val playPause: Boolean,
    val next: Boolean,
)
