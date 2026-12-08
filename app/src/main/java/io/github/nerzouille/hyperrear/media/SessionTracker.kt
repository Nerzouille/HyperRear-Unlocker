// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.media

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import io.github.nerzouille.hyperrear.Log

/**
 * Follows every active media session and picks one: the playing one (the most recently started if several play),
 * else the most recently active session that still has something to show. A session playing on the phone wins over
 * one playing elsewhere (remote playback such as KDE Connect's mirror of a computer's player, or a cast session).
 * Runs on the main thread.
 */
class SessionTracker(
    context: Context,
    private val listener: ComponentName,
    /** Called on any change that may affect the card: selection, metadata or playback state. */
    private val onChange: () -> Unit,
    /** Called with the packages of all active sessions whenever that set changes. */
    private val onSessionsChanged: (Set<String>) -> Unit,
) {
    private class Entry(
        val controller: MediaController,
        var lastActive: Long,
        var playing: Boolean,
    ) {
        lateinit var callback: MediaController.Callback
    }

    private val ownPackage = context.packageName
    private val sessionManager = context.getSystemService(MediaSessionManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val entries = LinkedHashMap<MediaSession.Token, Entry>()

    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers -> update(controllers.orEmpty()) }

    val selected: MediaController?
        get() {
            val candidates = entries.values.filter { it.controller.packageName != ownPackage }
            val playing = candidates.filter { TrackInfo.isPlaying(it.controller.playbackState) }
            return (
                playing.filterNot { isRemote(it.controller) }.maxByOrNull { it.lastActive }
                    ?: playing.maxByOrNull { it.lastActive }
                    ?: candidates
                        .filter { TrackInfo.isShowable(it.controller.metadata, it.controller.playbackState) }
                        .maxByOrNull { it.lastActive }
            )?.controller
        }

    private var trackedPackage: String? = null

    /** Every change goes through here; with debug logging on, a change of tracked session is logged. */
    private fun changed() {
        if (Log.enabled) {
            val tracked = selected?.packageName
            if (tracked != trackedPackage) {
                trackedPackage = tracked
                Log.d {
                    "Tracking $tracked; " +
                        entries.values.joinToString {
                            "${it.controller.packageName}=${TrackInfo.stateName(it.controller.playbackState)}"
                        }
                }
            }
        }
        onChange()
    }

    // Remote sessions report REMOTE playback with their own volume (KDE Connect: volumeType=REMOTE, max 100).
    private fun isRemote(controller: MediaController): Boolean =
        controller.playbackInfo.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE

    /** Throws SecurityException when notification access isn't granted. */
    fun start() {
        sessionManager.addOnActiveSessionsChangedListener(sessionsListener, listener, handler)
        update(sessionManager.getActiveSessions(listener))
    }

    fun stop() {
        sessionManager.removeOnActiveSessionsChangedListener(sessionsListener)
        entries.values.forEach { it.controller.unregisterCallback(it.callback) }
        entries.clear()
    }

    private fun update(controllers: List<MediaController>) {
        val now = SystemClock.elapsedRealtime()
        val tokens = controllers.map { it.sessionToken }.toSet()
        entries.keys.filter { it !in tokens }.forEach(::remove)
        // The system lists sessions by priority, most recent first: newcomers keep that order among themselves.
        controllers.forEachIndexed { index, controller ->
            if (controller.sessionToken in entries) return@forEachIndexed
            val lastActive = if (TrackInfo.isPlaying(controller.playbackState)) now else now - controllers.size + index - 1_000
            val entry = Entry(controller, lastActive, TrackInfo.isPlaying(controller.playbackState))
            entry.callback = callbackFor(entry)
            controller.registerCallback(entry.callback, handler)
            entries[controller.sessionToken] = entry
        }
        Log.d {
            "Sessions: " + entries.values.joinToString {
                "${it.controller.packageName}(${TrackInfo.stateName(it.controller.playbackState)})"
            }
        }
        onSessionsChanged(entries.values.mapTo(HashSet()) { it.controller.packageName })
        changed()
    }

    private fun remove(token: MediaSession.Token) {
        entries.remove(token)?.let { it.controller.unregisterCallback(it.callback) }
    }

    private fun callbackFor(entry: Entry) =
        object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                // Starting and stopping both count as activity: a session just paused (from the card or the app)
                // stays the most recent one, and the card doesn't jump to an app that played earlier.
                val playing = TrackInfo.isPlaying(state)
                if (playing || entry.playing) entry.lastActive = SystemClock.elapsedRealtime()
                entry.playing = playing
                changed()
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) = changed()

            // A session can switch between local and remote playback (casting starts or stops).
            override fun onAudioInfoChanged(info: MediaController.PlaybackInfo) = changed()

            override fun onSessionDestroyed() {
                remove(entry.controller.sessionToken)
                changed()
            }
        }
}
