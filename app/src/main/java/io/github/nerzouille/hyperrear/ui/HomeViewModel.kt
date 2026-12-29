// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.nerzouille.hyperrear.rear.CardStatus
import io.github.nerzouille.hyperrear.rear.RearState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The system state the Setup section shows. Null fields: HyperOS doesn't let us read that one. */
data class SetupState(
    val access: Boolean,
    val notifications: Boolean,
    val notificationPermission: Boolean,
    val sideloaded: Boolean,
    val batteryFree: Boolean,
    val hasAutostartSettings: Boolean,
    val autostart: Boolean?,
    val backgroundWindows: Boolean?,
    val focus: Boolean?,
) {
    /** Every required step is done (focus is only a possible cause, not a step). */
    val complete: Boolean
        get() = access && notifications && batteryFree && (!hasAutostartSettings || autostart == true)
}

/**
 * Reads the system checks off the main thread: some go through the package manager, reflection or a content provider,
 * and run again on every resume (state can change in Settings while we're away).
 */
class HomeViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val _setup = MutableStateFlow<SetupState?>(null)
    val setup: StateFlow<SetupState?> = _setup.asStateFlow()

    private var job: Job? = null

    fun refresh() {
        job?.cancel()
        job =
            viewModelScope.launch {
                val context = getApplication<Application>()
                val state =
                    withContext(Dispatchers.IO) {
                        SetupState(
                            access = SystemChecks.hasNotificationAccess(context),
                            notifications = SystemChecks.canPostNotifications(context),
                            notificationPermission = SystemChecks.hasNotificationPermission(context),
                            sideloaded = SystemChecks.isSideloaded(context),
                            batteryFree = SystemChecks.isIgnoringBatteryOptimizations(context),
                            hasAutostartSettings = SystemChecks.hasAutostartSettings(context),
                            autostart = SystemChecks.autostartAllowed(context),
                            backgroundWindows = SystemChecks.backgroundWindowsAllowed(context),
                            focus = SystemChecks.canShowFocus(context),
                        )
                    }
                _setup.value = state
                // Access granted but the system hasn't bound the listener yet (or dropped it): ask again.
                if (state.access && RearState.status.value == CardStatus.Disconnected) SystemChecks.requestRebind(context)
            }
    }
}
