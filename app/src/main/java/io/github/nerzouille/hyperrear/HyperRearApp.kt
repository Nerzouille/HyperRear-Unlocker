// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear

import android.app.Application
import io.github.nerzouille.hyperrear.data.Settings
import io.github.nerzouille.hyperrear.media.ListenerRebind
import io.github.nerzouille.hyperrear.rear.CardStatus
import io.github.nerzouille.hyperrear.rear.RearState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
        appScope.launch {
            // When the system starts the process for the listener, it connects well within this delay. Still
            // disconnected after it, with access granted: the system didn't bind us, so ask once.
            delay(REBIND_CHECK_MS)
            if (RearState.status.value == CardStatus.Disconnected) ListenerRebind.request(this@HyperRearApp, "app start")
        }
    }

    private companion object {
        const val REBIND_CHECK_MS = 2_000L
    }
}
