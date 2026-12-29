// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.nerzouille.hyperrear.HyperRearApp
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.data.CoverTap
import io.github.nerzouille.hyperrear.rear.CardStatus
import io.github.nerzouille.hyperrear.rear.RearState
import io.github.nerzouille.hyperrear.ui.components.FixButton
import io.github.nerzouille.hyperrear.ui.components.SettingsItem
import io.github.nerzouille.hyperrear.ui.components.SettingsScaffold
import io.github.nerzouille.hyperrear.ui.components.groupShape
import kotlinx.coroutines.delay

/** One row of the permission checks, shown on the Permissions screen and, while it fails, on Home. */
enum class Check {
    /** Access granted, card on, but the system never bound the listener (seen after an update). */
    LISTENER,
    ACCESS,

    /** How to get past Android's restricted settings: only while access is missing on a sideloaded install. */
    RESTRICTED,
    NOTIFICATIONS,
    AUTOSTART,
    BATTERY,

    /** Only with Cover tap = Open app. Never in Home's Setup section: Home shows it under Cover tap. */
    BACKGROUND_WINDOWS,

    /** Only a possible cause, not a step: shown when HyperOS answers that it's off. */
    FOCUS,
}

/** Every check that applies, in order, for the Permissions screen. */
fun SetupState.allChecks(
    listenerStuck: Boolean,
    coverTap: CoverTap,
): List<Check> =
    buildList {
        if (listenerStuck) add(Check.LISTENER)
        add(Check.ACCESS)
        if (!access && sideloaded) add(Check.RESTRICTED)
        add(Check.NOTIFICATIONS)
        if (hasAutostartSettings) add(Check.AUTOSTART)
        add(Check.BATTERY)
        if (coverTap == CoverTap.OPEN_APP) add(Check.BACKGROUND_WINDOWS)
        if (focus == false) add(Check.FOCUS)
    }

/**
 * The checks that break the card and fail now, for Home's Setup section. An autostart state HyperOS won't let us read
 * is not counted as failing.
 */
fun SetupState.failingChecks(listenerStuck: Boolean): List<Check> =
    buildList {
        if (listenerStuck) add(Check.LISTENER)
        if (!access) add(Check.ACCESS)
        if (!access && sideloaded) add(Check.RESTRICTED)
        if (!notifications) add(Check.NOTIFICATIONS)
        if (hasAutostartSettings && autostart == false) add(Check.AUTOSTART)
        if (!batteryFree) add(Check.BATTERY)
    }

/**
 * Card on, access granted, but no listener connected for [LISTENER_GRACE_MS]: the system binds it a moment after the
 * process starts, so a cold start must not flash the row.
 */
@Composable
fun rememberListenerStuck(
    enabled: Boolean,
    state: SetupState?,
): Boolean {
    val status by RearState.status.collectAsStateWithLifecycle()
    val disconnected = enabled && state?.access == true && status == CardStatus.Disconnected
    var stuck by remember { mutableStateOf(false) }
    LaunchedEffect(disconnected) {
        if (disconnected) delay(LISTENER_GRACE_MS)
        stuck = disconnected
    }
    return stuck
}

private const val LISTENER_GRACE_MS = 3_000L

/**
 * What "Fix" does for notifications: not granted yet, ask; granted but switched off in Settings (or refused twice, after
 * which the system stops asking), open Settings.
 */
@Composable
fun rememberNotificationsFix(viewModel: HomeViewModel): (SetupState) -> Unit {
    val context = LocalContext.current
    var deniedOnce by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.refresh()
            if (!granted && deniedOnce) SystemChecks.openNotificationSettings(context)
            if (!granted) deniedOnce = true
        }
    return { state ->
        if (state.notificationPermission) {
            SystemChecks.openNotificationSettings(context)
        } else {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

/** The row for [check]: its state, and a "Fix" button while it fails. */
@Composable
fun CheckRow(
    check: Check,
    state: SetupState,
    shape: Shape,
    onNotifications: (SetupState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    when (check) {
        Check.LISTENER ->
            CheckItem(
                title = stringResource(R.string.status_listener_title),
                ok = false,
                on = R.string.status_card_stuck,
                off = R.string.status_card_stuck,
                unknown = R.string.status_card_stuck,
                shape = shape,
                modifier = modifier,
                // Toggling notification access off and on rebinds the listener.
                onFix = { SystemChecks.openNotificationAccess(context) },
            )
        Check.ACCESS ->
            CheckItem(
                title = stringResource(R.string.status_access_title),
                ok = state.access,
                on = R.string.status_access_on,
                off = R.string.status_access_off,
                unknown = R.string.status_access_off,
                shape = shape,
                modifier = modifier,
                onFix = { SystemChecks.openNotificationAccess(context) },
            )
        Check.RESTRICTED ->
            SettingsItem(
                title = stringResource(R.string.status_restricted_title),
                summary = stringResource(R.string.status_restricted_summary),
                icon = R.drawable.ic_info,
                shape = shape,
                modifier = modifier,
                trailing = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                onClick = { SystemChecks.openAppInfo(context) },
            )
        Check.NOTIFICATIONS ->
            CheckItem(
                title = stringResource(R.string.status_notif_title),
                ok = state.notifications,
                on = R.string.status_notif_on,
                off = R.string.status_notif_off,
                unknown = R.string.status_notif_off,
                shape = shape,
                modifier = modifier,
                onFix = { onNotifications(state) },
            )
        Check.AUTOSTART ->
            CheckItem(
                title = stringResource(R.string.status_autostart_title),
                ok = state.autostart,
                on = R.string.status_autostart_on,
                off = R.string.status_autostart_off,
                unknown = R.string.status_autostart_unknown,
                shape = shape,
                modifier = modifier,
                onFix = { SystemChecks.openAutostartSettings(context) },
            )
        Check.BATTERY ->
            CheckItem(
                title = stringResource(R.string.status_battery_title),
                ok = state.batteryFree,
                on = R.string.status_battery_on,
                off = R.string.status_battery_off,
                unknown = R.string.status_battery_off,
                shape = shape,
                modifier = modifier,
                onFix = { SystemChecks.openBatterySettings(context, ask = !state.batteryFree) },
            )
        Check.BACKGROUND_WINDOWS ->
            CheckItem(
                title = stringResource(R.string.status_background_windows_title),
                ok = state.backgroundWindows,
                on = R.string.status_background_windows_on,
                off = R.string.status_background_windows_off,
                unknown = R.string.status_background_windows_unknown,
                shape = shape,
                modifier = modifier,
                onFix = { SystemChecks.openOtherPermissions(context) },
            )
        Check.FOCUS ->
            SettingsItem(
                title = stringResource(R.string.status_focus_title),
                summary = stringResource(R.string.status_focus_off),
                icon = R.drawable.ic_info,
                shape = shape,
                modifier = modifier,
            )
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
    shape: Shape,
    modifier: Modifier,
    onFix: () -> Unit,
) {
    SettingsItem(
        title = title,
        modifier = modifier,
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

/** Every permission HyperRear uses, with its state; opened from Home › More. */
@Composable
fun PermissionsScreen(
    onBack: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val app = LocalContext.current.applicationContext as HyperRearApp
    val enabled by app.settings.enabled.collectAsStateWithLifecycle(initialValue = true)
    val coverTap by app.settings.coverTap.collectAsStateWithLifecycle(initialValue = CoverTap.DEFAULT)
    val setup by viewModel.setup.collectAsStateWithLifecycle()
    val listenerStuck = rememberListenerStuck(enabled, setup)
    val onNotifications = rememberNotificationsFix(viewModel)

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    SettingsScaffold(title = stringResource(R.string.permissions_title), onBack = onBack) {
        val state = setup ?: return@SettingsScaffold
        val checks = state.allChecks(listenerStuck, coverTap)
        checks.forEachIndexed { index, check ->
            item(key = check.name) {
                CheckRow(check, state, groupShape(index, checks.size), onNotifications, Modifier.animateItem())
            }
        }
    }
}
