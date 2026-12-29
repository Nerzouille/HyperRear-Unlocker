// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear

import android.app.Activity
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Display
import io.github.nerzouille.hyperrear.Log

/**
 * Invisible trampoline behind the card's cover: opens the source app on the main display.
 *
 * subscreencenter fires a cover tap with launch display 1 (the rear screen), and HyperOS refuses any app there
 * ("should not allow app … show on rear display", result 102). The sender's display wins over the creator's options,
 * so even an activity PendingIntent of ours aimed at display 0 is refused. The cover therefore sends a broadcast to
 * [ActionReceiver], which starts this activity on display 0; it asks to unlock if the keyguard is up, sends the app's
 * intent to display 0, then finishes. Not exported, no history, not in recents.
 */
class OpenAppActivity : Activity() {
    companion object {
        private const val EXTRA_TARGET = "target"

        /** The cover's click: a broadcast to [ActionReceiver] carrying the app's own [target] intent. */
        fun coverIntent(
            context: Context,
            target: PendingIntent,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                10,
                Intent(context, ActionReceiver::class.java).setAction(ActionReceiver.OPEN).putExtra(EXTRA_TARGET, target),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        /** From [ActionReceiver]: this activity on the main display, for the target carried by [broadcast]. */
        fun start(
            context: Context,
            broadcast: Intent,
        ) {
            val target = broadcast.getParcelableExtra(EXTRA_TARGET, PendingIntent::class.java) ?: return
            val intent =
                Intent(context, OpenAppActivity::class.java)
                    .putExtra(EXTRA_TARGET, target)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
            try {
                context.startActivity(intent, options.toBundle())
                Log.d { "Cover tap: trampoline requested on display 0 for ${target.creatorPackage}" }
            } catch (e: Exception) {
                Log.w("Cover tap: starting the trampoline failed", e)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val target = intent.getParcelableExtra(EXTRA_TARGET, PendingIntent::class.java)
        Log.d { "Cover tap: trampoline on display ${display.displayId}, target ${target?.creatorPackage}" }
        if (target == null) {
            finish()
            return
        }
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard.isKeyguardLocked) {
            // Shown over the lock screen so the unlock request has an activity to come from.
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            keyguard.requestDismissKeyguard(
                this,
                object : KeyguardManager.KeyguardDismissCallback() {
                    override fun onDismissSucceeded() = open(target)

                    override fun onDismissCancelled() {
                        Log.d { "Cover tap: unlock cancelled" }
                        finish()
                    }

                    override fun onDismissError() {
                        Log.d { "Cover tap: unlock request failed" }
                        finish()
                    }
                },
            )
        } else {
            open(target)
        }
    }

    private fun open(target: PendingIntent) {
        val options =
            ActivityOptions
                .makeBasic()
                .setLaunchDisplayId(Display.DEFAULT_DISPLAY)
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS)
        try {
            target.send(this, 0, null, null, null, null, options.toBundle())
            Log.d { "Cover tap: sent ${target.creatorPackage}'s intent to display 0" }
        } catch (e: PendingIntent.CanceledException) {
            Log.w("Cover tap: the app's intent was cancelled", e)
            target.creatorPackage?.let { packageManager.getLaunchIntentForPackage(it) }?.let {
                startActivity(it, options.toBundle())
            }
        }
        finish()
    }
}
