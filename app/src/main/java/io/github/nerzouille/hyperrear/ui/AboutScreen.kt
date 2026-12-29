// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nerzouille.hyperrear.BuildConfig
import io.github.nerzouille.hyperrear.HyperRearApp
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.ui.components.SettingsItem
import io.github.nerzouille.hyperrear.ui.components.SettingsScaffold
import io.github.nerzouille.hyperrear.ui.components.SwitchItem
import io.github.nerzouille.hyperrear.ui.components.groupShape
import kotlinx.coroutines.launch

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as HyperRearApp
    val debugLogging by app.settings.debugLogging.collectAsStateWithLifecycle(initialValue = false)
    val sourceUrl = stringResource(R.string.about_source_url)

    SettingsScaffold(title = stringResource(R.string.about_title), onBack = onBack) {
        item(key = "icon") { AppIcon() }
        item(key = "version") {
            SettingsItem(
                title = stringResource(R.string.about_version),
                summary = BuildConfig.VERSION_NAME,
                icon = R.drawable.ic_info,
                shape = groupShape(0, 6),
            )
        }
        item(key = "source") {
            SettingsItem(
                title = stringResource(R.string.about_source),
                summary = sourceUrl.removePrefix("https://"),
                icon = R.drawable.ic_code,
                shape = groupShape(1, 6),
                trailing = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                onClick = { SystemChecks.openUrl(context, sourceUrl) },
            )
        }
        item(key = "license") {
            SettingsItem(
                title = stringResource(R.string.about_license),
                summary = stringResource(R.string.about_license_summary),
                icon = R.drawable.ic_gavel,
                shape = groupShape(2, 6),
            )
        }
        item(key = "credits") {
            SettingsItem(
                title = stringResource(R.string.about_credits),
                summary = stringResource(R.string.about_credits_summary),
                icon = R.drawable.ic_music_note,
                shape = groupShape(3, 6),
            )
        }
        item(key = "credits_colors") {
            SettingsItem(
                title = stringResource(R.string.about_credits_colors),
                summary = stringResource(R.string.about_credits_colors_summary),
                icon = R.drawable.ic_palette,
                shape = groupShape(4, 6),
            )
        }
        item(key = "credits_font") {
            SettingsItem(
                title = stringResource(R.string.about_credits_font),
                summary = stringResource(R.string.about_credits_font_summary),
                icon = R.drawable.ic_code,
                shape = groupShape(5, 6),
            )
        }
        item(key = "device") {
            SettingsItem(
                title = stringResource(R.string.about_device),
                summary = stringResource(R.string.about_device_summary),
                icon = R.drawable.ic_phone_android,
                shape = groupShape(0, 2),
            )
        }
        item(key = "debug") {
            SwitchItem(
                title = stringResource(R.string.about_debug),
                summary = stringResource(R.string.about_debug_summary),
                checked = debugLogging || BuildConfig.DEBUG,
                onCheckedChange = { value -> app.appScope.launch { app.settings.setDebugLogging(value) } },
                shape = groupShape(1, 2),
                icon = R.drawable.ic_bug_report,
            )
        }
    }
}

/**
 * The launcher icon, centred above the version. Taken from the package manager rather than painterResource, which
 * can't draw an adaptive icon: this way it also gets the device's icon shape, as on the home screen.
 */
@Composable
private fun AppIcon() {
    val context = LocalContext.current
    val sizePx = with(LocalDensity.current) { APP_ICON_SIZE.roundToPx() }
    val icon =
        remember(sizePx) {
            context.packageManager.getApplicationIcon(context.applicationInfo).toBitmap(sizePx, sizePx).asImageBitmap()
        }
    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), contentAlignment = Alignment.Center) {
        // Decorative: the app's name is already the screen's context.
        Image(icon, contentDescription = null, modifier = Modifier.size(APP_ICON_SIZE))
    }
}

private val APP_ICON_SIZE = 56.dp
