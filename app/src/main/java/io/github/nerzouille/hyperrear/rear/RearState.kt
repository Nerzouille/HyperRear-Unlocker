// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.rear

import android.media.session.MediaController
import android.widget.RemoteViews
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What the rear card is doing, shown on the Home screen. */
sealed interface CardStatus {
    /** The listener isn't connected (no notification access, or not bound yet). */
    data object Disconnected : CardStatus

    data object Off : CardStatus

    data object Idle : CardStatus

    data class Active(
        val packageName: String,
        val appLabel: String,
    ) : CardStatus

    /** The playing app is skipped: [native] when it keeps Xiaomi's own card, else turned off by the user. */
    data class Skipped(
        val packageName: String,
        val appLabel: String,
        val native: Boolean,
    ) : CardStatus
}

/** The rear card as last rendered, for Home's preview: the same RemoteViews, and its tint (see RenderedCard). */
class PreviewCard(
    val views: RemoteViews,
    val tint: Int,
)

/** Process-wide state shared by the listener service, the card buttons and the UI. Written on the main thread. */
object RearState {
    private val _status = MutableStateFlow<CardStatus>(CardStatus.Disconnected)
    val status: StateFlow<CardStatus> = _status.asStateFlow()

    private val _preview = MutableStateFlow<PreviewCard?>(null)

    /**
     * The card for the current track, null when none is posted. Also set while posts are held (rear screen off), so
     * Home's preview follows the style and the track right away.
     */
    val preview: StateFlow<PreviewCard?> = _preview.asStateFlow()

    /** Controller of the session the posted card belongs to; the card buttons act on it. */
    @Volatile
    var controller: MediaController? = null

    fun setStatus(status: CardStatus) {
        _status.value = status
    }

    fun setPreview(preview: PreviewCard?) {
        _preview.value = preview
    }
}
