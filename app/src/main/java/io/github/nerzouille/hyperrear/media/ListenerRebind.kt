// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.media

import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import io.github.nerzouille.hyperrear.Log

/**
 * Asks the system to bind [MediaListenerService] again. HyperOS sometimes leaves the listener unbound while access is
 * granted (seen after an update, and after the system dropped it): the card then silently stops. Every call is a
 * single request, never a loop; when it doesn't help, Home still shows the red row that toggles access.
 */
object ListenerRebind {
    fun component(context: Context) = ComponentName(context, MediaListenerService::class.java)

    fun hasAccess(context: Context): Boolean =
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    /** Requests a rebind if access is granted. [reason] is for the log. Returns whether it was requested. */
    fun request(
        context: Context,
        reason: String,
    ): Boolean {
        if (!hasAccess(context)) {
            Log.d { "Rebind skipped ($reason): no notification access" }
            return false
        }
        return try {
            NotificationListenerService.requestRebind(component(context))
            Log.d { "Rebind requested ($reason)" }
            true
        } catch (e: RuntimeException) {
            Log.w("Rebind refused ($reason)", e)
            false
        }
    }
}
