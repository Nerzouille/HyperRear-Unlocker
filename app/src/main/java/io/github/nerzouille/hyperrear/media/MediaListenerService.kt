// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.media

import android.app.Notification
import android.content.ComponentName
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.nerzouille.hyperrear.HyperRearApp
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.rear.CardStatus
import io.github.nerzouille.hyperrear.rear.RearPoster
import io.github.nerzouille.hyperrear.rear.RearState
import io.github.nerzouille.hyperrear.rear.SourceNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Notification access is what lets an app read other apps' media sessions, so this listener is the app's engine:
 * it follows the sessions, remembers each media app's own notification (cover and tap action fallbacks) and drives
 * the rear card. The system keeps it bound while access is granted.
 */
class MediaListenerService : NotificationListenerService() {
    private var scope: CoroutineScope? = null
    private var tracker: SessionTracker? = null
    private var poster: RearPoster? = null
    private val sources = HashMap<String, SourceNotification>()

    override fun onListenerConnected() {
        Log.d { "Listener connected" }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { this.scope = it }
        val settings = (application as HyperRearApp).settings
        val tracker =
            SessionTracker(
                context = this,
                listener = ComponentName(this, MediaListenerService::class.java),
                onChange = { poster?.refresh() },
                onSessionsChanged = { packages -> scope.launch { settings.markSeen(packages) } },
            )
        val poster = RearPoster(this, scope, tracker) { sources[it] }
        this.tracker = tracker
        this.poster = poster

        try {
            activeNotifications?.forEach(::remember)
        } catch (e: SecurityException) {
            Log.w("Could not read active notifications", e)
        }
        RearState.setStatus(CardStatus.Idle)
        poster.start()
        try {
            tracker.start()
        } catch (e: SecurityException) {
            Log.w("Media sessions refused", e)
        }
        scope.launch {
            combine(settings.enabled, settings.rules, settings.cardOptions, ::Triple).collect { (enabled, rules, options) ->
                poster.configure(enabled, rules, options)
            }
        }
    }

    override fun onListenerDisconnected() {
        Log.d { "Listener disconnected" }
        tearDown()
        // The system unbinds a listener for its own reasons (memory, updates) and doesn't always come back while
        // access is granted. A revoked access also lands here: ListenerRebind then does nothing.
        ListenerRebind.request(this, "listener disconnected")
    }

    private fun tearDown() {
        tracker?.stop()
        poster?.stop()
        scope?.cancel()
        tracker = null
        poster = null
        scope = null
        sources.clear()
        RearState.setStatus(CardStatus.Disconnected)
    }

    override fun onDestroy() {
        if (scope != null) tearDown()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (remember(sbn)) poster?.refresh()
    }

    override fun onNotificationRemoved(
        sbn: StatusBarNotification,
        rankingMap: RankingMap,
        reason: Int,
    ) {
        if (sbn.packageName == packageName) {
            if (sbn.id == RearPoster.NOTIFICATION_ID && reason == REASON_CANCEL) poster?.onDismissedByUser()
            return
        }
        if (isMedia(sbn.notification) && sources.remove(sbn.packageName) != null) poster?.refresh()
    }

    /** Keeps the latest media notification of each app. Returns whether one was stored. */
    private fun remember(sbn: StatusBarNotification): Boolean {
        if (sbn.packageName == packageName) return false
        val notification = sbn.notification
        if (!isMedia(notification)) return false
        sources[sbn.packageName] =
            SourceNotification(
                title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim(),
                largeIcon = notification.getLargeIcon(),
                contentIntent = notification.contentIntent,
            )
        return true
    }

    private fun isMedia(notification: Notification): Boolean =
        notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
            notification.category == Notification.CATEGORY_TRANSPORT
}
