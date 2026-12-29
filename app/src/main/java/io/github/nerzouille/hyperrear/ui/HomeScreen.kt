// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HomeScreen(
    onOpenApps: () -> Unit,
    onOpenAbout: () -> Unit,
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

    // System state can change in Settings while we're away: read it again on every resume.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose { }
    }
    val access = remember(resumes) { SystemChecks.hasNotificationAccess(context) }
    val notifications = remember(resumes) { SystemChecks.canPostNotifications(context) }
    val sideloaded = remember { SystemChecks.isSideloaded(context) }
    val batteryFree = remember(resumes) { SystemChecks.isIgnoringBatteryOptimizations(context) }
    val hasAutostartSettings = remember { SystemChecks.hasAutostartSettings(context) }
    val autostart = remember(resumes) { SystemChecks.autostartAllowed(context) }
    val backgroundWindows = remember(resumes) { SystemChecks.backgroundWindowsAllowed(context) }
    var focus by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(resumes) {
        focus = withContext(Dispatchers.IO) { SystemChecks.canShowFocus(context) }
        // Access granted but the system hasn't bound the listener yet (or dropped it): ask again.
        if (access && RearState.status.value == CardStatus.Disconnected) SystemChecks.requestRebind(context)
    }

    var deniedOnce by remember { mutableStateOf(false) }
    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            resumes++
            // After a second refusal the system stops asking: the switch is only in Settings then.
            if (!granted && deniedOnce) SystemChecks.openNotificationSettings(context)
            if (!granted) deniedOnce = true
        }

    val good = MaterialTheme.colorScheme.primary
    val bad = MaterialTheme.colorScheme.error

    SettingsScaffold(title = stringResource(R.string.app_name), onBack = null) {
        item(key = "enable") {
            SwitchItem(
                title = stringResource(R.string.home_enable),
                summary = stringResource(R.string.home_enable_summary),
                checked = enabled,
                onCheckedChange = { value -> app.appScope.launch { app.settings.setEnabled(value) } },
                shape = groupShape(0, 1),
            )
        }

        sectionTitle(R.string.home_section_setup)
        val showRestricted = !access && sideloaded
        val setupKeys =
            buildList {
                add("access")
                if (showRestricted) add("restricted")
                add("notifications")
                if (hasAutostartSettings) add("autostart")
                add("battery")
                // Only a possible cause, not a required step: shown when HyperOS answers that it's off.
                if (focus == false) add("focus")
            }

        fun setupShape(key: String) = groupShape(setupKeys.indexOf(key), setupKeys.size)
        item(key = "access") {
            SettingsItem(
                title = stringResource(R.string.status_access_title),
                summary = stringResource(if (access) R.string.status_access_on else R.string.status_access_off),
                icon = if (access) R.drawable.ic_check_circle else R.drawable.ic_error,
                iconTint = if (access) good else bad,
                shape = setupShape("access"),
                onClick = { SystemChecks.openNotificationAccess(context) },
            )
        }
        if (showRestricted) {
            item(key = "restricted") {
                SettingsItem(
                    title = stringResource(R.string.status_restricted_title),
                    summary = stringResource(R.string.status_restricted_summary),
                    icon = R.drawable.ic_info,
                    shape = setupShape("restricted"),
                    trailing = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                    onClick = { SystemChecks.openAppInfo(context) },
                )
            }
        }
        item(key = "notifications") {
            SettingsItem(
                title = stringResource(R.string.status_notif_title),
                summary = stringResource(if (notifications) R.string.status_notif_on else R.string.status_notif_off),
                icon = if (notifications) R.drawable.ic_check_circle else R.drawable.ic_error,
                iconTint = if (notifications) good else bad,
                shape = setupShape("notifications"),
                onClick = {
                    // Not granted yet: ask. Granted but switched off in Settings: only Settings can turn it back on.
                    if (SystemChecks.hasNotificationPermission(context)) {
                        SystemChecks.openNotificationSettings(context)
                    } else {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
            )
        }
        if (hasAutostartSettings) {
            item(key = "autostart") {
                SettingsItem(
                    title = stringResource(R.string.status_autostart_title),
                    summary =
                        stringResource(
                            when (autostart) {
                                true -> R.string.status_autostart_on
                                false -> R.string.status_autostart_off
                                null -> R.string.status_autostart_unknown
                            },
                        ),
                    icon =
                        when (autostart) {
                            true -> R.drawable.ic_check_circle
                            false -> R.drawable.ic_error
                            null -> R.drawable.ic_info
                        },
                    iconTint =
                        when (autostart) {
                            true -> good
                            false -> bad
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    shape = setupShape("autostart"),
                    onClick = { SystemChecks.openAutostartSettings(context) },
                )
            }
        }
        item(key = "battery") {
            SettingsItem(
                title = stringResource(R.string.status_battery_title),
                summary = stringResource(if (batteryFree) R.string.status_battery_on else R.string.status_battery_off),
                icon = if (batteryFree) R.drawable.ic_check_circle else R.drawable.ic_error,
                iconTint = if (batteryFree) good else bad,
                shape = setupShape("battery"),
                onClick = { SystemChecks.openBatterySettings(context, ask = !batteryFree) },
            )
        }
        if (focus == false) {
            item(key = "focus") {
                SettingsItem(
                    title = stringResource(R.string.status_focus_title),
                    summary = stringResource(R.string.status_focus_off),
                    icon = R.drawable.ic_info,
                    shape = setupShape("focus"),
                )
            }
        }

        sectionTitle(R.string.home_section_status)
        item(key = "card") {
            val summary =
                when {
                    !enabled -> stringResource(R.string.status_card_off)
                    else ->
                        when (val s = status) {
                            CardStatus.Disconnected ->
                                stringResource(if (access) R.string.status_card_stuck else R.string.status_card_waiting)
                            CardStatus.Off -> stringResource(R.string.status_card_off)
                            CardStatus.Idle -> stringResource(R.string.status_card_idle)
                            is CardStatus.Active -> stringResource(R.string.status_card_active, s.appLabel)
                            is CardStatus.Skipped ->
                                if (s.native) {
                                    stringResource(R.string.status_card_native, s.appLabel)
                                } else {
                                    stringResource(R.string.status_card_disabled, s.appLabel)
                                }
                        }
                }
            SettingsItem(
                title = stringResource(R.string.status_card_title),
                summary = summary,
                icon = R.drawable.ic_phone_android,
                iconTint = if (enabled && status is CardStatus.Active) good else MaterialTheme.colorScheme.onSurfaceVariant,
                shape = groupShape(0, 1),
                // Access granted but the system never bound the listener (seen after an update): toggling access rebinds it.
                onClick =
                    if (enabled && access && status == CardStatus.Disconnected) {
                        { SystemChecks.openNotificationAccess(context) }
                    } else {
                        null
                    },
            )
        }

        sectionTitle(R.string.home_section_card)
        val cardKeys =
            buildList {
                add("card_style")
                add("show_time")
                add("extra_button")
                add("cover_tap")
                // Only "Open app" needs HyperOS's background-windows permission.
                if (coverTap == CoverTap.OPEN_APP) add("cover_tap_permission")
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
        if (coverTap == CoverTap.OPEN_APP) {
            item(key = "cover_tap_permission") {
                SettingsItem(
                    title = stringResource(R.string.status_background_windows_title),
                    summary =
                        stringResource(
                            when (backgroundWindows) {
                                true -> R.string.status_background_windows_on
                                false -> R.string.status_background_windows_off
                                null -> R.string.status_background_windows_unknown
                            },
                        ),
                    icon =
                        when (backgroundWindows) {
                            true -> R.drawable.ic_check_circle
                            false -> R.drawable.ic_error
                            null -> R.drawable.ic_info
                        },
                    iconTint =
                        when (backgroundWindows) {
                            true -> good
                            false -> bad
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    shape = cardShape("cover_tap_permission"),
                    onClick = { SystemChecks.openOtherPermissions(context) },
                )
            }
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
