// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nerzouille.hyperrear.HyperRearApp
import io.github.nerzouille.hyperrear.data.NativeApps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MediaApp(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?,
    val native: Boolean,
)

class AppRow(
    val app: MediaApp,
    val enabled: Boolean,
)

class AppsViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val settings = (application as HyperRearApp).settings
    private val pm = application.packageManager
    private val iconPx = (40 * application.resources.displayMetrics.density).toInt()
    private val iconCache = HashMap<String, ImageBitmap?>()

    val query = MutableStateFlow("")

    private val apps: StateFlow<List<MediaApp>?> =
        settings.seenPackages
            .map { seen -> loadApps(seen) }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Null while loading. */
    val rows: StateFlow<List<AppRow>?> =
        combine(apps, settings.rules, query.map { it.trim() }.distinctUntilChanged()) { apps, rules, q ->
            apps
                ?.filter { q.isEmpty() || it.label.contains(q, ignoreCase = true) || it.packageName.contains(q, ignoreCase = true) }
                ?.map { AppRow(it, rules.isEnabled(it.packageName)) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setEnabled(
        packageName: String,
        value: Boolean,
    ) {
        val app = getApplication<HyperRearApp>()
        app.appScope.launch { app.settings.setAppEnabled(packageName, value) }
    }

    /**
     * Media apps: those exposing a media service or media button receiver, those that had a session, and the apps with
     * Xiaomi's native card. Only installed ones, sorted by name.
     */
    private fun loadApps(seen: Set<String>): List<MediaApp> {
        val candidates = HashSet<String>()
        listOf(
            "android.media.browse.MediaBrowserService",
            "androidx.media3.session.MediaSessionService",
            "androidx.media3.session.MediaLibraryService",
        ).forEach { action ->
            pm.queryIntentServices(Intent(action), PackageManager.ResolveInfoFlags.of(0)).mapTo(candidates) {
                it.serviceInfo.packageName
            }
        }
        pm.queryBroadcastReceivers(Intent(Intent.ACTION_MEDIA_BUTTON), PackageManager.ResolveInfoFlags.of(0)).mapTo(candidates) {
            it.activityInfo.packageName
        }
        candidates += seen
        candidates += NativeApps.packages
        candidates -= getApplication<Application>().packageName
        return candidates
            .mapNotNull { packageName ->
                val info =
                    try {
                        pm.getApplicationInfo(packageName, 0)
                    } catch (_: PackageManager.NameNotFoundException) {
                        return@mapNotNull null
                    }
                val icon =
                    iconCache.getOrPut(packageName) {
                        try {
                            pm.getApplicationIcon(info).toBitmap(iconPx, iconPx).asImageBitmap()
                        } catch (_: Exception) {
                            null
                        }
                    }
                MediaApp(packageName, pm.getApplicationLabel(info).toString(), icon, NativeApps.isNative(packageName))
            }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
    }
}
