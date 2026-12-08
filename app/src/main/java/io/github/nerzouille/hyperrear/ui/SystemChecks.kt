// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.media.MediaListenerService

/** Read-only checks and shortcuts into system settings for the Home screen. */
object SystemChecks {
    private val stores = setOf("com.android.vending", "com.xiaomi.market", "com.xiaomi.mipicks")

    fun listenerComponent(context: Context) = ComponentName(context, MediaListenerService::class.java)

    fun hasNotificationAccess(context: Context): Boolean =
        context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    fun canPostNotifications(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun hasNotificationPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Installed by a file or adb rather than a store: Android then blocks notification access behind a menu. */
    fun isSideloaded(context: Context): Boolean =
        try {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName !in stores
        } catch (_: Exception) {
            true
        }

    /**
     * Whether HyperOS lets this app post focus notifications. SystemUI may require it before forwarding rear extras.
     * The provider only answers for the calling package. Null when it can't be asked. Blocking: call off the main thread.
     */
    fun canShowFocus(context: Context): Boolean? =
        try {
            context.contentResolver
                .call(
                    "content://miui.statusbar.notification.public".toUri(),
                    "canShowFocus",
                    null,
                    Bundle().apply { putString("package", context.packageName) },
                )?.takeIf { it.containsKey("canShowFocus") }
                ?.getBoolean("canShowFocus")
        } catch (e: Exception) {
            Log.d { "canShowFocus unavailable: $e" }
            null
        }

    fun isIgnoringBatteryOptimizations(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

    /**
     * Asks the system to stop optimising HyperRear's battery use; once allowed, opens App info, where HyperOS keeps
     * its own per-app battery saver ("No restrictions").
     */
    fun openBatterySettings(
        context: Context,
        ask: Boolean,
    ) {
        if (ask) {
            @SuppressLint("BatteryLife") // Required: HyperOS stops the listener otherwise.
            val request =
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null))
            if (start(context, request)) return
        }
        openAppInfo(context)
    }

    // HyperOS's autostart switch: a private app-op in Xiaomi's range, edited in the Security app.
    private const val OP_AUTO_START = 10008
    private val autostartActivity =
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")

    fun hasAutostartSettings(context: Context): Boolean =
        context.packageManager.resolveActivity(Intent().setComponent(autostartActivity), 0) != null

    /** HyperOS autostart state, read through the hidden int-op check. Null when the system doesn't allow reading it. */
    fun autostartAllowed(context: Context): Boolean? =
        try {
            val appOps = context.getSystemService(AppOpsManager::class.java)
            val check =
                AppOpsManager::class.java.getMethod(
                    "checkOpNoThrow",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    String::class.java,
                )
            val mode = check.invoke(appOps, OP_AUTO_START, Process.myUid(), context.packageName) as Int
            Log.d { "Autostart op mode=$mode" }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            Log.d { "Autostart state unavailable: $e" }
            null
        }

    fun openAutostartSettings(context: Context) {
        val intent =
            Intent()
                .setComponent(autostartActivity)
                .putExtra("package_name", context.packageName)
                .putExtra("package_label", context.applicationInfo.loadLabel(context.packageManager).toString())
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            // The Security app may refuse outside callers: App info has the same switch under "Autostart".
            Log.d { "Autostart settings refused: $e" }
            openAppInfo(context)
        }
    }

    fun requestRebind(context: Context) {
        NotificationListenerService.requestRebind(listenerComponent(context))
    }

    fun openNotificationAccess(context: Context) {
        val detail =
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listenerComponent(context).flattenToString())
        if (!start(context, detail)) start(context, Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    fun openAppInfo(context: Context) {
        start(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    }

    fun openNotificationSettings(context: Context) {
        start(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
    }

    fun openUrl(
        context: Context,
        url: String,
    ) {
        start(context, Intent(Intent.ACTION_VIEW, url.toUri()))
    }

    private fun start(
        context: Context,
        intent: Intent,
    ): Boolean =
        try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
}
