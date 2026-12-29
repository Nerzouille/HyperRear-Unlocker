// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nerzouille.hyperrear.HyperRearApp
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.data.CardStyleId
import io.github.nerzouille.hyperrear.data.CoverTap
import io.github.nerzouille.hyperrear.rear.CardStatus
import io.github.nerzouille.hyperrear.rear.RearState
import io.github.nerzouille.hyperrear.ui.components.SettingsItem
import io.github.nerzouille.hyperrear.ui.components.SettingsScaffold
import io.github.nerzouille.hyperrear.ui.components.SwitchItem
import io.github.nerzouille.hyperrear.ui.components.groupShape
import io.github.nerzouille.hyperrear.ui.components.sectionTitle
import kotlinx.coroutines.launch

// Doto Black, cut down to the letters of "HyperRear" (the only text set in it, in every language).
private val TitleFont = FontFamily(Font(R.font.doto_black, FontWeight.Black))

@Composable
fun HomeScreen(
    onOpenApps: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAbout: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val context = LocalContext.current
    val app = context.applicationContext as HyperRearApp
    val enabled by app.settings.enabled.collectAsStateWithLifecycle(initialValue = true)
    val extraButton by app.settings.extraButton.collectAsStateWithLifecycle(initialValue = false)
    val showTime by app.settings.showTime.collectAsStateWithLifecycle(initialValue = false)
    val cardStyle by app.settings.cardStyle.collectAsStateWithLifecycle(initialValue = CardStyleId.DEFAULT)
    val coverTap by app.settings.coverTap.collectAsStateWithLifecycle(initialValue = CoverTap.DEFAULT)
    var choosingStyle by remember { mutableStateOf(false) }
    var choosingCoverTap by remember { mutableStateOf(false) }
    val status by RearState.status.collectAsStateWithLifecycle()
    val setup by viewModel.setup.collectAsStateWithLifecycle()

    // System state can change in Settings while we're away: read it again on every resume, off the main thread.
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    val listenerStuck = rememberListenerStuck(enabled, setup)
    val onNotifications = rememberNotificationsFix(viewModel)
    // "Open app" picked without the background-windows permission: Settings was opened; on return, apply it only if
    // the permission is now granted.
    var pendingOpenApp by rememberSaveable { mutableStateOf(false) }
    var askingBackgroundWindows by remember { mutableStateOf(false) }

    // System state can change in Settings while we're away: read it again on every resume, off the main thread.
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh { state ->
            if (pendingOpenApp) {
                pendingOpenApp = false
                if (state.backgroundWindows != false) app.appScope.launch { app.settings.setCoverTap(CoverTap.OPEN_APP) }
            }
        }
        onPauseOrDispose { }
    }

    SettingsScaffold(title = stringResource(R.string.app_name), onBack = null, titleFont = TitleFont) {
        item(key = "preview") { CardPreview(Modifier.padding(bottom = 16.dp)) }
        item(key = "enable") {
            val summary =
                when (val s = status) {
                    is CardStatus.Active -> stringResource(R.string.home_enable_playing, s.appLabel)
                    is CardStatus.Skipped ->
                        stringResource(if (s.native) R.string.home_enable_native else R.string.home_enable_disabled, s.appLabel)
                    else -> stringResource(R.string.home_enable_summary)
                }
            SwitchItem(
                title = stringResource(R.string.home_enable),
                summary = if (enabled) summary else stringResource(R.string.home_enable_summary),
                checked = enabled,
                onCheckedChange = { value -> app.appScope.launch { app.settings.setEnabled(value) } },
                shape = groupShape(0, 1),
            )
        }

        // Setup: only while something that breaks the card is missing, with only the failing rows. A fixed row leaves
        // with the list's item animation; the section leaves with its last row.
        val state = setup
        val failing = state?.failingChecks(listenerStuck).orEmpty()
        if (state != null && failing.isNotEmpty()) {
            sectionTitle(R.string.home_section_setup)
            failing.forEachIndexed { index, check ->
                item(key = "setup:${check.name}") {
                    CheckRow(check, state, groupShape(index, failing.size), onNotifications, Modifier.animateItem())
                }
            }
        }

        sectionTitle(R.string.home_section_card)
        // Only "Open app" needs HyperOS's background-windows permission: a row here only while it's revoked.
        val backgroundWindowsDenied = coverTap == CoverTap.OPEN_APP && state?.backgroundWindows == false
        val cardKeys =
            buildList {
                add("card_style")
                add("show_time")
                add("extra_button")
                add("cover_tap")
                if (backgroundWindowsDenied) add("cover_tap_permission")
            }

        fun cardShape(key: String) = groupShape(cardKeys.indexOf(key), cardKeys.size)
        item(key = "card_style") {
            SettingsItem(
                title = stringResource(R.string.home_card_style),
                summary = stringResource(cardStyle.label),
                icon = R.drawable.ic_palette,
                shape = cardShape("card_style"),
                onClick = { choosingStyle = true },
            )
        }
        item(key = "show_time") {
            SwitchItem(
                title = stringResource(R.string.home_show_time),
                summary = stringResource(R.string.home_show_time_summary),
                checked = showTime,
                onCheckedChange = { value -> app.appScope.launch { app.settings.setShowTime(value) } },
                shape = cardShape("show_time"),
                icon = R.drawable.ic_schedule,
            )
        }
        item(key = "extra_button") {
            SwitchItem(
                title = stringResource(R.string.home_extra_button),
                summary = stringResource(R.string.home_extra_button_summary),
                checked = extraButton,
                onCheckedChange = { value -> app.appScope.launch { app.settings.setExtraButton(value) } },
                shape = cardShape("extra_button"),
                icon = R.drawable.ic_rear_favorite,
            )
        }
        item(key = "cover_tap") {
            SettingsItem(
                title = stringResource(R.string.home_cover_tap),
                summary = stringResource(coverTap.label),
                icon = R.drawable.ic_touch_app,
                shape = cardShape("cover_tap"),
                onClick = { choosingCoverTap = true },
            )
        }
        if (backgroundWindowsDenied && state != null) {
            item(key = "cover_tap_permission") {
                CheckRow(Check.BACKGROUND_WINDOWS, state, cardShape("cover_tap_permission"), onNotifications, Modifier.animateItem())
            }
        }

        sectionTitle(R.string.home_section_more)
        item(key = "apps") {
            SettingsItem(
                title = stringResource(R.string.home_apps),
                summary = stringResource(R.string.home_apps_summary),
                icon = R.drawable.ic_apps,
                shape = groupShape(0, 3),
                trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                onClick = onOpenApps,
            )
        }
        item(key = "permissions") {
            val allSet = failing.isEmpty() && !backgroundWindowsDenied
            SettingsItem(
                title = stringResource(R.string.permissions_title),
                summary = stringResource(if (allSet) R.string.permissions_all_set else R.string.permissions_missing),
                icon = R.drawable.ic_verified_user,
                shape = groupShape(1, 3),
                trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                onClick = onOpenPermissions,
            )
        }
        item(key = "about") {
            SettingsItem(
                title = stringResource(R.string.home_about),
                icon = R.drawable.ic_info,
                shape = groupShape(2, 3),
                trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                onClick = onOpenAbout,
            )
        }
    }
    if (choosingStyle) {
        ChoiceDialog(
            title = R.string.home_card_style,
            choices = CardStyleId.entries,
            selected = cardStyle,
            label = { it.label },
            description = { it.description },
            onSelect = { style ->
                choosingStyle = false
                app.appScope.launch { app.settings.setCardStyle(style) }
            },
            onDismiss = { choosingStyle = false },
        )
    }
    if (choosingCoverTap) {
        ChoiceDialog(
            title = R.string.home_cover_tap,
            choices = CoverTap.entries,
            selected = coverTap,
            label = { it.label },
            description = { it.description },
            onSelect = { choice ->
                choosingCoverTap = false
                if (choice == CoverTap.OPEN_APP && coverTap != CoverTap.OPEN_APP) {
                    // Read the permission now, not the state of the last resume. Refused: ask first. Unknown (HyperOS
                    // didn't answer): apply; the row under Cover tap shows only a known refusal.
                    viewModel.refresh { state ->
                        if (state.backgroundWindows == false) {
                            askingBackgroundWindows = true
                        } else {
                            app.appScope.launch { app.settings.setCoverTap(choice) }
                        }
                    }
                } else {
                    app.appScope.launch { app.settings.setCoverTap(choice) }
                }
            },
            onDismiss = { choosingCoverTap = false },
        )
    }
    if (askingBackgroundWindows) {
        AlertDialog(
            onDismissRequest = { askingBackgroundWindows = false },
            title = { Text(stringResource(R.string.background_windows_dialog_title)) },
            text = { Text(stringResource(R.string.background_windows_dialog_text)) },
            confirmButton = {
                TextButton(onClick = {
                    askingBackgroundWindows = false
                    pendingOpenApp = true
                    SystemChecks.openOtherPermissions(context)
                }) { Text(stringResource(R.string.background_windows_dialog_open)) }
            },
            dismissButton = {
                TextButton(onClick = { askingBackgroundWindows = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

private val CardStyleId.label: Int
    get() =
        when (this) {
            CardStyleId.COVER_COLORS -> R.string.card_style_cover_colors
            CardStyleId.GLOW -> R.string.card_style_glow
            CardStyleId.FLUID -> R.string.card_style_fluid
            CardStyleId.CANVAS -> R.string.card_style_canvas
            CardStyleId.DOT -> R.string.card_style_dot
        }

private val CardStyleId.description: Int
    get() =
        when (this) {
            CardStyleId.COVER_COLORS -> R.string.card_style_cover_colors_summary
            CardStyleId.GLOW -> R.string.card_style_glow_summary
            CardStyleId.FLUID -> R.string.card_style_fluid_summary
            CardStyleId.CANVAS -> R.string.card_style_canvas_summary
            CardStyleId.DOT -> R.string.card_style_dot_summary
        }

private val CoverTap.label: Int
    get() =
        when (this) {
            CoverTap.NONE -> R.string.cover_tap_none
            CoverTap.OPEN_APP -> R.string.cover_tap_open_app
            CoverTap.PLAY_PAUSE -> R.string.cover_tap_play_pause
        }

private val CoverTap.description: Int
    get() =
        when (this) {
            CoverTap.NONE -> R.string.cover_tap_none_summary
            CoverTap.OPEN_APP -> R.string.cover_tap_open_app_summary
            CoverTap.PLAY_PAUSE -> R.string.cover_tap_play_pause_summary
        }

/** One choice among [choices], each with a label and a one-line description. */
@Composable
private fun <T> ChoiceDialog(
    title: Int,
    choices: List<T>,
    selected: T,
    label: (T) -> Int,
    description: (T) -> Int,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Column(Modifier.selectableGroup()) {
                choices.forEach { choice ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = choice == selected, role = Role.RadioButton, onClick = { onSelect(choice) })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = choice == selected, onClick = null)
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(stringResource(label(choice)), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(description(choice)),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}
