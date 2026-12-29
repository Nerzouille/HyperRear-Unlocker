// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.media.TrackInfo

/** Card buttons. Not exported: only our own explicit PendingIntents reach it. */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        private const val PREVIOUS = "io.github.nerzouille.hyperrear.action.PREVIOUS"
        private const val PLAY_PAUSE = "io.github.nerzouille.hyperrear.action.PLAY_PAUSE"
        private const val NEXT = "io.github.nerzouille.hyperrear.action.NEXT"
        private const val CUSTOM = "io.github.nerzouille.hyperrear.action.CUSTOM"
        private const val EXTRA_CUSTOM_ACTION = "custom_action"

        /** The cover: open the source app on the main display (see [OpenAppActivity]). */
        const val OPEN = "io.github.nerzouille.hyperrear.action.OPEN"

        fun intents(context: Context): Triple<PendingIntent, PendingIntent, PendingIntent> =
            Triple(pending(context, PREVIOUS, 1), pending(context, PLAY_PAUSE, 2), pending(context, NEXT, 3))

        /** The extra button: carries the session's custom action string. Updated in place for each card. */
        fun custom(
            context: Context,
            action: String,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                4,
                Intent(context, ActionReceiver::class.java).setAction(CUSTOM).putExtra(EXTRA_CUSTOM_ACTION, action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        private fun pending(
            context: Context,
            action: String,
            requestCode: Int,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                requestCode,
                Intent(context, ActionReceiver::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE,
            )
    }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action == OPEN) {
            OpenAppActivity.start(context, intent)
            return
        }
        val controller = RearState.controller
        if (controller == null) {
            Log.d { "Action ${intent.action} with no tracked session" }
            return
        }
        val controls = controller.transportControls
        when (intent.action) {
            PREVIOUS -> controls.skipToPrevious()
            NEXT -> controls.skipToNext()
            PLAY_PAUSE -> if (TrackInfo.isPlaying(controller.playbackState)) controls.pause() else controls.play()

            CUSTOM -> {
                // Sent only if the session still offers it, with the extras it declared.
                val action = intent.getStringExtra(EXTRA_CUSTOM_ACTION)
                val custom = controller.playbackState?.customActions?.firstOrNull { it.action == action }
                if (custom == null) {
                    Log.d { "Custom action $action no longer offered by ${controller.packageName}" }
                    return
                }
                controls.sendCustomAction(custom, custom.extras)
            }

            else -> return
        }
        Log.d { "Action ${intent.action?.substringAfterLast('.')} -> ${controller.packageName}" }
    }
}
