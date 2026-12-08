// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Used when the system offers no wallpaper colors.
private val FallbackLight =
    lightColorScheme(
        primary = Color(0xFF65558F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE9DDFF),
        onPrimaryContainer = Color(0xFF4D3D75),
        secondary = Color(0xFF625B70),
        secondaryContainer = Color(0xFFE8DEF8),
        onSecondaryContainer = Color(0xFF4A4458),
        surface = Color(0xFFFDF7FF),
        surfaceContainerLow = Color(0xFFF7F2FA),
        surfaceContainer = Color(0xFFF2ECF4),
        surfaceContainerHigh = Color(0xFFECE6EE),
    )

private val FallbackDark =
    darkColorScheme(
        primary = Color(0xFFCFBDFE),
        onPrimary = Color(0xFF36275D),
        primaryContainer = Color(0xFF4D3D75),
        onPrimaryContainer = Color(0xFFE9DDFF),
        secondary = Color(0xFFCCC2DB),
        secondaryContainer = Color(0xFF4A4458),
        onSecondaryContainer = Color(0xFFE8DEF8),
        surface = Color(0xFF141218),
        surfaceContainerLow = Color(0xFF1D1B20),
        surfaceContainer = Color(0xFF211F26),
        surfaceContainerHigh = Color(0xFF2B2930),
    )

@Composable
fun HyperRearTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors =
        try {
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } catch (_: Exception) {
            if (dark) FallbackDark else FallbackLight
        }
    MaterialTheme(colorScheme = colors, content = content)
}
