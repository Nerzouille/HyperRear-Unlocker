// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import io.github.nerzouille.hyperrear.Log

/**
 * Follows the power state of Xiaomi's rear display.
 *
 * Public APIs don't expose a display's type, so the rear screen is matched as a non-default, non-private display
 * named like the main built-in screen (both come from the local display adapter). That rules out virtual displays
 * such as screen mirroring.
 */
class RearDisplay(
    context: Context,
    private val onActiveChanged: (Boolean) -> Unit,
) : DisplayManager.DisplayListener {
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private var rearId: Int? = null
    private var lastState: Int? = null

    /** False while the rear display is off or dozing; true when it is on or no rear display was found. */
    val isActive: Boolean
        get() = lastState?.let { it == Display.STATE_ON || it == Display.STATE_VR } ?: true

    fun start() {
        displayManager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
        match()
    }

    fun stop() {
        displayManager.unregisterDisplayListener(this)
    }

    override fun onDisplayAdded(displayId: Int) = match()

    override fun onDisplayRemoved(displayId: Int) = match()

    override fun onDisplayChanged(displayId: Int) {
        if (displayId == rearId) update()
    }

    private fun match() {
        val builtInName = displayManager.getDisplay(Display.DEFAULT_DISPLAY)?.name
        val rear =
            displayManager.displays.firstOrNull {
                it.displayId != Display.DEFAULT_DISPLAY && it.name == builtInName && it.flags and Display.FLAG_PRIVATE == 0
            }
        if (rear?.displayId != rearId) {
            rearId = rear?.displayId
            lastState = null
            Log.d { "Rear display matched id=$rearId" }
        }
        update()
    }

    private fun update() {
        val state = rearId?.let { displayManager.getDisplay(it)?.state } ?: return
        if (state == lastState) return
        val wasActive = isActive
        Log.d { "Rear display state ${lastState?.let(::stateName)} -> ${stateName(state)}" }
        lastState = state
        if (isActive != wasActive) onActiveChanged(isActive)
    }

    private fun stateName(state: Int): String =
        when (state) {
            Display.STATE_OFF -> "OFF"
            Display.STATE_ON -> "ON"
            Display.STATE_DOZE -> "DOZE"
            Display.STATE_DOZE_SUSPEND -> "DOZE_SUSPEND"
            Display.STATE_VR -> "VR"
            Display.STATE_ON_SUSPEND -> "ON_SUSPEND"
            else -> "UNKNOWN($state)"
        }
}
