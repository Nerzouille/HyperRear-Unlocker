// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear

import android.app.Application
import io.github.nerzouille.hyperrear.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class HyperRearApp : Application() {
    /** Lives as long as the process; used for settings writes that must outlive a screen. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    lateinit var settings: Settings
        private set

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        appScope.launch { settings.debugLogging.collect { Log.enabled = BuildConfig.DEBUG || it } }
    }
}
