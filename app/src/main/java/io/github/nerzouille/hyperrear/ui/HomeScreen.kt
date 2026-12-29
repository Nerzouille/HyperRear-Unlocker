// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nerzouille.hyperrear.HyperRearApp
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.data.CardStyleId
import io.github.nerzouille.hyperrear.data.CoverTap
import io.github.nerzouille.hyperrear.rear.CardStatus
import io.github.nerzouille.hyperrear.rear.RearState
import io.github.nerzouille.hyperrear.ui.components.FixButton
import io.github.nerzouille.hyperrear.ui.components.PageBackground
import io.github.nerzouille.hyperrear.ui.components.ROW_GAP
import io.github.nerzouille.hyperrear.ui.components.SettingsItem
import io.github.nerzouille.hyperrear.ui.components.SwitchItem
import io.github.nerzouille.hyperrear.ui.components.groupShape
import io.github.nerzouille.hyperrear.ui.components.sectionTitle
import kotlinx.coroutines.launch

// Doto Black, cut down to the letters of "HyperRear" (the only text set in it, in every language).
private val TitleFont = FontFamily(Font(R.font.doto_black))

@Composable
fun HomeScreen(
    onOpenApps: () -> Unit,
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

    var deniedOnce by remember { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.refresh()
            // After a second refusal the system stops asking: the switch is only in Settings then.
            if (!granted && deniedOnce) SystemChecks.openNotificationSettings(context)
            if (!granted) deniedOnce = true
        }

    Box(Modifier.fillMaxSize()) {
        PageBackground()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = 16.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
            verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        ) {
            item(key = "title") {
                Text(
                    stringResource(R.string.app_name),
                    fontFamily = TitleFont,
                    fontSize = 38.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 4.dp, top = 92.dp, bottom = 22.dp).semantics { heading() },
                )
            }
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

            setup?.let { state ->
                setupSection(
                    state = state,
                    // Access granted, card on, but the system never bound the listener (seen after an update).
                    listenerStuck = enabled && state.access && status == CardStatus.Disconnected,
                    onNotifications = {
                        // Not granted yet: ask. Granted but switched off in Settings: only Settings can turn it back on.
                        if (state.notificationPermission) {
                            SystemChecks.openNotificationSettings(context)
                        } else {
                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
            }

            sectionTitle(R.string.home_section_card)
            val backgroundWindows = setup?.backgroundWindows
            val cardKeys =
                buildList {
                    add("card_style")
                    add("cover_tap")
                    // Only "Open app" needs HyperOS's background-windows permission.
                    if (coverTap == CoverTap.OPEN_APP) add("cover_tap_permission")
                    add("show_time")
                    add("extra_button")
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
            item(key = "cover_tap") {
                SettingsItem(
                    title = stringResource(R.string.home_cover_tap),
                    summary = stringResource(coverTap.label),
                    icon = R.drawable.ic_touch_app,
                    shape = cardShape("cover_tap"),
                    onClick = { choosingCoverTap = true },
                )
            }
            if (coverTap == CoverTap.OPEN_APP) {
                item(key = "cover_tap_permission") {
                    CheckItem(
                        title = stringResource(R.string.status_background_windows_title),
                        ok = backgroundWindows,
                        on = R.string.status_background_windows_on,
                        off = R.string.status_background_windows_off,
                        unknown = R.string.status_background_windows_unknown,
                        shape = cardShape("cover_tap_permission"),
                        onFix = { SystemChecks.openOtherPermissions(context) },
                    )
                }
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

            sectionTitle(R.string.home_section_more)
            item(key = "apps") {
                SettingsItem(
                    title = stringResource(R.string.home_apps),
                    summary = stringResource(R.string.home_apps_summary),
                    icon = R.drawable.ic_apps,
                    shape = groupShape(0, 2),
                    trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    onClick = onOpenApps,
                )
            }
            item(key = "about") {
                SettingsItem(
                    title = stringResource(R.string.home_about),
                    icon = R.drawable.ic_info,
                    shape = groupShape(1, 2),
                    trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                    onClick = onOpenAbout,
                )
            }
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
                app.appScope.launch { app.settings.setCoverTap(choice) }
            },
            onDismiss = { choosingCoverTap = false },
        )
    }
}

/**
 * Setup: one collapsed "Setup complete" row when every step is done (it expands to show them), else every step, with a
 * "Fix" button on the failing ones. The focus hint shows on its own whenever HyperOS answers that it's off.
 */
private fun LazyListScope.setupSection(
    state: SetupState,
    listenerStuck: Boolean,
    onNotifications: () -> Unit,
) {
    sectionTitle(R.string.home_section_setup)
    val complete = state.complete && !listenerStuck
    item(key = "setup_rows") {
        val context = LocalContext.current
        var expanded by rememberSaveable { mutableStateOf(false) }
        val showRestricted = !state.access && state.sideloaded
        val keys =
            buildList {
                if (complete) add("complete")
                if (!complete || expanded) {
                    if (listenerStuck) add("listener")
                    add("access")
                    if (showRestricted) add("restricted")
                    add("notifications")
                    if (state.hasAutostartSettings) add("autostart")
                    add("battery")
                }
                // Only a possible cause, not a required step.
                if (state.focus == false) add("focus")
            }

        fun shape(key: String) = groupShape(keys.indexOf(key), keys.size)
        Column(verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
            if ("complete" in keys) {
                SettingsItem(
                    title = stringResource(R.string.setup_complete),
                    summary = stringResource(R.string.setup_complete_summary),
                    icon = R.drawable.ic_check_circle,
                    iconTint = MaterialTheme.colorScheme.primary,
                    shape = shape("complete"),
                    trailing = {
                        Icon(
                            painterResource(R.drawable.ic_chevron_right),
                            contentDescription = null,
                            modifier = Modifier.rotate(if (expanded) 90f else 0f),
                        )
                    },
                    onClick = { expanded = !expanded },
                )
            }
            if ("listener" in keys) {
                CheckItem(
                    title = stringResource(R.string.status_listener_title),
                    ok = false,
                    on = R.string.status_card_stuck,
                    off = R.string.status_card_stuck,
                    unknown = R.string.status_card_stuck,
                    shape = shape("listener"),
                    // Toggling notification access off and on rebinds the listener.
                    onFix = { SystemChecks.openNotificationAccess(context) },
                )
            }
            if ("access" in keys) {
                CheckItem(
                    title = stringResource(R.string.status_access_title),
                    ok = state.access,
                    on = R.string.status_access_on,
                    off = R.string.status_access_off,
                    unknown = R.string.status_access_off,
                    shape = shape("access"),
                    onFix = { SystemChecks.openNotificationAccess(context) },
                )
            }
            if ("restricted" in keys) {
                SettingsItem(
                    title = stringResource(R.string.status_restricted_title),
                    summary = stringResource(R.string.status_restricted_summary),
                    icon = R.drawable.ic_info,
                    shape = shape("restricted"),
                    trailing = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                    onClick = { SystemChecks.openAppInfo(context) },
                )
            }
            if ("notifications" in keys) {
                CheckItem(
                    title = stringResource(R.string.status_notif_title),
                    ok = state.notifications,
                    on = R.string.status_notif_on,
                    off = R.string.status_notif_off,
                    unknown = R.string.status_notif_off,
                    shape = shape("notifications"),
                    onFix = onNotifications,
                )
            }
            if ("autostart" in keys) {
                CheckItem(
                    title = stringResource(R.string.status_autostart_title),
                    ok = state.autostart,
                    on = R.string.status_autostart_on,
                    off = R.string.status_autostart_off,
                    unknown = R.string.status_autostart_unknown,
                    shape = shape("autostart"),
                    onFix = { SystemChecks.openAutostartSettings(context) },
                )
            }
            if ("battery" in keys) {
                CheckItem(
                    title = stringResource(R.string.status_battery_title),
                    ok = state.batteryFree,
                    on = R.string.status_battery_on,
                    off = R.string.status_battery_off,
                    unknown = R.string.status_battery_off,
                    shape = shape("battery"),
                    onFix = { SystemChecks.openBatterySettings(context, ask = !state.batteryFree) },
                )
            }
            if ("focus" in keys) {
                SettingsItem(
                    title = stringResource(R.string.status_focus_title),
                    summary = stringResource(R.string.status_focus_off),
                    icon = R.drawable.ic_info,
                    shape = shape("focus"),
                )
            }
        }
    }
}

/**
 * One check: a check icon when [ok], else the error icon and a filled "Fix" button (never a red background). [ok] null:
 * HyperOS doesn't let us read it, so a neutral info icon and no button. The whole row opens the setting either way.
 */
@Composable
private fun CheckItem(
    title: String,
    ok: Boolean?,
    on: Int,
    off: Int,
    unknown: Int,
    shape: androidx.compose.ui.graphics.Shape,
    onFix: () -> Unit,
) {
    SettingsItem(
        title = title,
        summary = stringResource(
            when (ok) {
                true -> on
                false -> off
                null -> unknown
            },
        ),
        icon =
            when (ok) {
                true -> R.drawable.ic_check_circle
                false -> R.drawable.ic_error
                null -> R.drawable.ic_info
            },
        iconTint =
            when (ok) {
                true -> MaterialTheme.colorScheme.primary
                false -> MaterialTheme.colorScheme.error
                null -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        shape = shape,
        trailing = if (ok == false) ({ FixButton(onFix) }) else null,
        onClick = onFix,
    )
}

private val CardStyleId.label: Int
    get() =
        when (this) {
            CardStyleId.GLOW -> R.string.card_style_glow
            CardStyleId.COVER_COLORS -> R.string.card_style_cover_colors
        }

private val CardStyleId.description: Int
    get() =
        when (this) {
            CardStyleId.GLOW -> R.string.card_style_glow_summary
            CardStyleId.COVER_COLORS -> R.string.card_style_cover_colors_summary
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
