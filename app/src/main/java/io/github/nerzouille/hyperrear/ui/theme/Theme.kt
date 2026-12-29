// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// HyperRear's own scheme, never the wallpaper's (no dynamic color): Material 3 "tonal spot" from the violet of the app
// icon, seed #7B4DFF, 2021 spec, standard contrast. Generated once with Material Color Utilities (the Python port,
// materialyoucolor 3.1.2: SchemeTonalSpot(Hct.from_int(0xFF7B4DFF), dark, 0.0, spec_version="2021"), every role read
// through MaterialDynamicColors) and pasted here: nothing is computed at runtime.
private val LightColors =
    lightColorScheme(
        primary = Color(0xFF635690),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFE7DEFF),
        onPrimaryContainer = Color(0xFF4B3E76),
        inversePrimary = Color(0xFFCDBDFF),
        secondary = Color(0xFF615B71),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFE7DFF8),
        onSecondaryContainer = Color(0xFF494458),
        tertiary = Color(0xFF7D5262),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFFFD9E4),
        onTertiaryContainer = Color(0xFF633B4A),
        background = Color(0xFFFDF7FF),
        onBackground = Color(0xFF1C1B20),
        surface = Color(0xFFFDF7FF),
        onSurface = Color(0xFF1C1B20),
        surfaceVariant = Color(0xFFE6E0EC),
        onSurfaceVariant = Color(0xFF48454E),
        surfaceTint = Color(0xFF635690),
        inverseSurface = Color(0xFF312F35),
        inverseOnSurface = Color(0xFFF4EFF7),
        error = Color(0xFFBA1A1A),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFFDAD6),
        onErrorContainer = Color(0xFF93000A),
        outline = Color(0xFF79757F),
        outlineVariant = Color(0xFFCAC4CF),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFFFDF7FF),
        surfaceContainer = Color(0xFFF1ECF4),
        surfaceContainerHigh = Color(0xFFECE6EE),
        surfaceContainerHighest = Color(0xFFE6E1E9),
        surfaceContainerLow = Color(0xFFF7F2FA),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceDim = Color(0xFFDDD8E0),
    )

private val DarkColors =
    darkColorScheme(
        primary = Color(0xFFCDBDFF),
        onPrimary = Color(0xFF34275E),
        primaryContainer = Color(0xFF4B3E76),
        onPrimaryContainer = Color(0xFFE7DEFF),
        inversePrimary = Color(0xFF635690),
        secondary = Color(0xFFCBC3DC),
        onSecondary = Color(0xFF322E41),
        secondaryContainer = Color(0xFF494458),
        onSecondaryContainer = Color(0xFFE7DFF8),
        tertiary = Color(0xFFEEB8CA),
        onTertiary = Color(0xFF492533),
        tertiaryContainer = Color(0xFF633B4A),
        onTertiaryContainer = Color(0xFFFFD9E4),
        background = Color(0xFF141318),
        onBackground = Color(0xFFE6E1E9),
        surface = Color(0xFF141318),
        onSurface = Color(0xFFE6E1E9),
        surfaceVariant = Color(0xFF48454E),
        onSurfaceVariant = Color(0xFFCAC4CF),
        surfaceTint = Color(0xFFCDBDFF),
        inverseSurface = Color(0xFFE6E1E9),
        inverseOnSurface = Color(0xFF312F35),
        error = Color(0xFFFFB4AB),
        onError = Color(0xFF690005),
        errorContainer = Color(0xFF93000A),
        onErrorContainer = Color(0xFFFFDAD6),
        outline = Color(0xFF938F99),
        outlineVariant = Color(0xFF48454E),
        scrim = Color(0xFF000000),
        surfaceBright = Color(0xFF3A383E),
        surfaceContainer = Color(0xFF201F24),
        surfaceContainerHigh = Color(0xFF2B292F),
        surfaceContainerHighest = Color(0xFF36343A),
        surfaceContainerLow = Color(0xFF1C1B20),
        surfaceContainerLowest = Color(0xFF0F0D13),
        surfaceDim = Color(0xFF141318),
    )

@Composable
fun HyperRearTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
