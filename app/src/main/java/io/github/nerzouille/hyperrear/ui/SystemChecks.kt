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
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.media.ListenerRebind

/** Read-only checks and shortcuts into system settings for the Home screen. */
object SystemChecks {
    private val stores = setOf("com.android.vending", "com.xiaomi.market", "com.xiaomi.mipicks")

    fun listenerComponent(context: Context) = ListenerRebind.component(context)

    fun hasNotificationAccess(context: Context): Boolean = ListenerRebind.hasAccess(context)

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

    /** HyperOS autostart state. Null when the system doesn't allow reading it. */
    fun autostartAllowed(context: Context): Boolean? = miuiOpAllowed(context, OP_AUTO_START, "Autostart")

    // HyperOS's "Open new windows while running in the background" (后台弹出界面), also in Xiaomi's op range. The cover
    // tap's "Open app" needs it: without it HyperOS drops the trampoline's start (see OpenAppActivity).
    private const val OP_BACKGROUND_WINDOWS = 10021

    /** HyperOS background-windows permission. Null when the system doesn't allow reading it. */
    fun backgroundWindowsAllowed(context: Context): Boolean? =
        miuiOpAllowed(context, OP_BACKGROUND_WINDOWS, "Background windows")

    /** A Xiaomi app-op, read through the hidden int-op check (allowed by the hidden-API policy on this build). */
    private fun miuiOpAllowed(
        context: Context,
        op: Int,
        name: String,
    ): Boolean? =
        try {
            val appOps = context.getSystemService(AppOpsManager::class.java)
            val check =
                AppOpsManager::class.java.getMethod(
                    "checkOpNoThrow",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    String::class.java,
                )
            val mode = check.invoke(appOps, op, Process.myUid(), context.packageName) as Int
            Log.d { "$name op mode=$mode" }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (e: Exception) {
            Log.d { "$name state unavailable: $e" }
            null
        }

    /** HyperRear's page in the Security app ("Other permissions"), else App info. */
    fun openOtherPermissions(context: Context) {
        val intent =
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                .putExtra("extra_pkgname", context.packageName)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.d { "Permission editor refused: $e" }
            openAppInfo(context)
        }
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
        ListenerRebind.request(context, "Home opened while disconnected")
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
