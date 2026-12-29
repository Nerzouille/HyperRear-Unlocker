// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nerzouille.hyperrear.Log
import io.github.nerzouille.hyperrear.mcu.dynamiccolor.ColorSpec.SpecVersion
import io.github.nerzouille.hyperrear.mcu.dynamiccolor.DynamicColor
import io.github.nerzouille.hyperrear.mcu.dynamiccolor.DynamicScheme
import io.github.nerzouille.hyperrear.mcu.dynamiccolor.MaterialDynamicColors
import io.github.nerzouille.hyperrear.mcu.hct.Hct
import io.github.nerzouille.hyperrear.mcu.scheme.SchemeTonalSpot
import io.github.nerzouille.hyperrear.rear.RearState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The theme follows the music: a Material 3 "tonal spot" scheme (2021 spec, standard contrast) seeded with the playing
 * cover's main color, the same pick as the Cover colors style (CoverColorsStyle.mainColor, carried by
 * RearState.preview). Never dynamic color (Material You). Nothing playing, a greyscale cover or no pick: the brand
 * scheme, seeded with the icon's violet #7B4DFF.
 *
 * The brand scheme is kept precomputed below (generated with materialyoucolor 3.1.2, the Python port of Material Color
 * Utilities: SchemeTonalSpot(Hct.from_int(0xFF7B4DFF), dark, 0.0, spec_version="2021")), so the first frame needs no
 * computation; the debug log checks it against the runtime result. Cover schemes are computed with the vendored Java
 * utilities (mcu/) off the main thread, only when the seed or the light/dark mode changes, and cross-faded over 400 ms.
 */

/** The roles we set, in the order of every role array below. */
private val ROLES =
    listOf(
        "primary",
        "onPrimary",
        "primaryContainer",
        "onPrimaryContainer",
        "inversePrimary",
        "secondary",
        "onSecondary",
        "secondaryContainer",
        "onSecondaryContainer",
        "tertiary",
        "onTertiary",
        "tertiaryContainer",
        "onTertiaryContainer",
        "background",
        "onBackground",
        "surface",
        "onSurface",
        "surfaceVariant",
        "onSurfaceVariant",
        "surfaceTint",
        "inverseSurface",
        "inverseOnSurface",
        "error",
        "onError",
        "errorContainer",
        "onErrorContainer",
        "outline",
        "outlineVariant",
        "scrim",
        "surfaceBright",
        "surfaceContainer",
        "surfaceContainerHigh",
        "surfaceContainerHighest",
        "surfaceContainerLow",
        "surfaceContainerLowest",
        "surfaceDim",
    )

private val BrandLight =
    intArrayOf(
        0xFF635690.toInt(), 0xFFFFFFFF.toInt(), 0xFFE7DEFF.toInt(), 0xFF4B3E76.toInt(), 0xFFCDBDFF.toInt(), 0xFF615B71.toInt(),
        0xFFFFFFFF.toInt(), 0xFFE7DFF8.toInt(), 0xFF494458.toInt(), 0xFF7D5262.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFD9E4.toInt(),
        0xFF633B4A.toInt(), 0xFFFDF7FF.toInt(), 0xFF1C1B20.toInt(), 0xFFFDF7FF.toInt(), 0xFF1C1B20.toInt(), 0xFFE6E0EC.toInt(),
        0xFF48454E.toInt(), 0xFF635690.toInt(), 0xFF312F35.toInt(), 0xFFF4EFF7.toInt(), 0xFFBA1A1A.toInt(), 0xFFFFFFFF.toInt(),
        0xFFFFDAD6.toInt(), 0xFF93000A.toInt(), 0xFF79757F.toInt(), 0xFFCAC4CF.toInt(), 0xFF000000.toInt(), 0xFFFDF7FF.toInt(),
        0xFFF1ECF4.toInt(), 0xFFECE6EE.toInt(), 0xFFE6E1E9.toInt(), 0xFFF7F2FA.toInt(), 0xFFFFFFFF.toInt(), 0xFFDDD8E0.toInt(),
    )

private val BrandDark =
    intArrayOf(
        0xFFCDBDFF.toInt(), 0xFF34275E.toInt(), 0xFF4B3E76.toInt(), 0xFFE7DEFF.toInt(), 0xFF635690.toInt(), 0xFFCBC3DC.toInt(),
        0xFF322E41.toInt(), 0xFF494458.toInt(), 0xFFE7DFF8.toInt(), 0xFFEEB8CA.toInt(), 0xFF492533.toInt(), 0xFF633B4A.toInt(),
        0xFFFFD9E4.toInt(), 0xFF141318.toInt(), 0xFFE6E1E9.toInt(), 0xFF141318.toInt(), 0xFFE6E1E9.toInt(), 0xFF48454E.toInt(),
        0xFFCAC4CF.toInt(), 0xFFCDBDFF.toInt(), 0xFFE6E1E9.toInt(), 0xFF312F35.toInt(), 0xFFFFB4AB.toInt(), 0xFF690005.toInt(),
        0xFF93000A.toInt(), 0xFFFFDAD6.toInt(), 0xFF938F99.toInt(), 0xFF48454E.toInt(), 0xFF000000.toInt(), 0xFF3A383E.toInt(),
        0xFF201F24.toInt(), 0xFF2B292F.toInt(), 0xFF36343A.toInt(), 0xFF1C1B20.toInt(), 0xFF0F0D13.toInt(), 0xFF141318.toInt(),
    )

private const val BRAND_SEED = 0xFF7B4DFF.toInt()
private const val CROSSFADE_MS = 400

private fun colorScheme(
    argb: IntArray,
    dark: Boolean,
): ColorScheme =
    if (dark) {
        darkColorScheme(
            primary = Color(argb[0]),
            onPrimary = Color(argb[1]),
            primaryContainer = Color(argb[2]),
            onPrimaryContainer = Color(argb[3]),
            inversePrimary = Color(argb[4]),
            secondary = Color(argb[5]),
            onSecondary = Color(argb[6]),
            secondaryContainer = Color(argb[7]),
            onSecondaryContainer = Color(argb[8]),
            tertiary = Color(argb[9]),
            onTertiary = Color(argb[10]),
            tertiaryContainer = Color(argb[11]),
            onTertiaryContainer = Color(argb[12]),
            background = Color(argb[13]),
            onBackground = Color(argb[14]),
            surface = Color(argb[15]),
            onSurface = Color(argb[16]),
            surfaceVariant = Color(argb[17]),
            onSurfaceVariant = Color(argb[18]),
            surfaceTint = Color(argb[19]),
            inverseSurface = Color(argb[20]),
            inverseOnSurface = Color(argb[21]),
            error = Color(argb[22]),
            onError = Color(argb[23]),
            errorContainer = Color(argb[24]),
            onErrorContainer = Color(argb[25]),
            outline = Color(argb[26]),
            outlineVariant = Color(argb[27]),
            scrim = Color(argb[28]),
            surfaceBright = Color(argb[29]),
            surfaceContainer = Color(argb[30]),
            surfaceContainerHigh = Color(argb[31]),
            surfaceContainerHighest = Color(argb[32]),
            surfaceContainerLow = Color(argb[33]),
            surfaceContainerLowest = Color(argb[34]),
            surfaceDim = Color(argb[35]),
        )
    } else {
        lightColorScheme(
            primary = Color(argb[0]),
            onPrimary = Color(argb[1]),
            primaryContainer = Color(argb[2]),
            onPrimaryContainer = Color(argb[3]),
            inversePrimary = Color(argb[4]),
            secondary = Color(argb[5]),
            onSecondary = Color(argb[6]),
            secondaryContainer = Color(argb[7]),
            onSecondaryContainer = Color(argb[8]),
            tertiary = Color(argb[9]),
            onTertiary = Color(argb[10]),
            tertiaryContainer = Color(argb[11]),
            onTertiaryContainer = Color(argb[12]),
            background = Color(argb[13]),
            onBackground = Color(argb[14]),
            surface = Color(argb[15]),
            onSurface = Color(argb[16]),
            surfaceVariant = Color(argb[17]),
            onSurfaceVariant = Color(argb[18]),
            surfaceTint = Color(argb[19]),
            inverseSurface = Color(argb[20]),
            inverseOnSurface = Color(argb[21]),
            error = Color(argb[22]),
            onError = Color(argb[23]),
            errorContainer = Color(argb[24]),
            onErrorContainer = Color(argb[25]),
            outline = Color(argb[26]),
            outlineVariant = Color(argb[27]),
            scrim = Color(argb[28]),
            surfaceBright = Color(argb[29]),
            surfaceContainer = Color(argb[30]),
            surfaceContainerHigh = Color(argb[31]),
            surfaceContainerHighest = Color(argb[32]),
            surfaceContainerLow = Color(argb[33]),
            surfaceContainerLowest = Color(argb[34]),
            surfaceDim = Color(argb[35]),
        )
    }

/** The roles of the tonal-spot scheme for [seed], in [ROLES] order. A few ms: call it off the main thread. */
private fun roles(
    seed: Int,
    dark: Boolean,
): IntArray {
    val scheme: DynamicScheme = SchemeTonalSpot(Hct.fromInt(seed), dark, 0.0, SpecVersion.SPEC_2021, DynamicScheme.DEFAULT_PLATFORM)
    val colors = MaterialDynamicColors()
    val dynamic: List<DynamicColor> =
        listOf(
            colors.primary(),
            colors.onPrimary(),
            colors.primaryContainer(),
            colors.onPrimaryContainer(),
            colors.inversePrimary(),
            colors.secondary(),
            colors.onSecondary(),
            colors.secondaryContainer(),
            colors.onSecondaryContainer(),
            colors.tertiary(),
            colors.onTertiary(),
            colors.tertiaryContainer(),
            colors.onTertiaryContainer(),
            colors.background(),
            colors.onBackground(),
            colors.surface(),
            colors.onSurface(),
            colors.surfaceVariant(),
            colors.onSurfaceVariant(),
            colors.surfaceTint(),
            colors.inverseSurface(),
            colors.inverseOnSurface(),
            colors.error(),
            colors.onError(),
            colors.errorContainer(),
            colors.onErrorContainer(),
            colors.outline(),
            colors.outlineVariant(),
            colors.scrim(),
            colors.surfaceBright(),
            colors.surfaceContainer(),
            colors.surfaceContainerHigh(),
            colors.surfaceContainerHighest(),
            colors.surfaceContainerLow(),
            colors.surfaceContainerLowest(),
            colors.surfaceDim(),
        )
    return IntArray(dynamic.size) { dynamic[it].getArgb(scheme) }
}

/**
 * Schemes already computed in this process, by seed and mode: a screen created again (rotation, dark mode, reopening
 * the app) shows the cover's scheme at once instead of fading in from the brand one. Main thread only.
 */
private object Schemes {
    private const val MAX = 16
    private val cache = LinkedHashMap<Long, IntArray>()

    private fun key(
        seed: Int,
        dark: Boolean,
    ) = (seed.toLong() shl 1) or (if (dark) 1L else 0L)

    fun get(
        seed: Int,
        dark: Boolean,
    ): IntArray? = if (seed == BRAND_SEED) (if (dark) BrandDark else BrandLight) else cache[key(seed, dark)]

    fun put(
        seed: Int,
        dark: Boolean,
        roles: IntArray,
    ) {
        if (cache.size >= MAX) cache.remove(cache.keys.first())
        cache[key(seed, dark)] = roles
    }
}

private fun lerp(
    from: IntArray,
    to: IntArray,
    fraction: Float,
): IntArray = IntArray(from.size) { lerp(Color(from[it]), Color(to[it]), fraction).toArgb() }

@Composable
fun HyperRearTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val preview by RearState.preview.collectAsStateWithLifecycle()
    val seed = preview?.seed ?: BRAND_SEED
    val brand = if (dark) BrandDark else BrandLight

    // What is shown, and the cross-fade from the previous target to the new one.
    val initial = remember { Schemes.get(seed, dark) ?: brand }
    var from by remember { mutableStateOf(initial) }
    var to by remember { mutableStateOf(initial) }
    val progress = remember { Animatable(1f) }
    LaunchedEffect(seed, dark) {
        val target =
            Schemes.get(seed, dark)
                ?: withContext(Dispatchers.Default) { roles(seed, dark) }.also { Schemes.put(seed, dark, it) }
        if (target.contentEquals(to) && progress.value >= 1f) return@LaunchedEffect
        // Start from what is on screen, even mid-fade, so a quick change of track never jumps.
        from = lerp(from, to, progress.value)
        to = target
        progress.snapTo(0f)
        progress.animateTo(1f, tween(CROSSFADE_MS, easing = LinearEasing))
    }
    LaunchedEffect(Unit) {
        Log.d {
            val runtime = withContext(Dispatchers.Default) { roles(BRAND_SEED, dark) }
            val differing = ROLES.indices.filter { runtime[it] != brand[it] }.map { ROLES[it] }
            "Theme: brand scheme precomputed vs runtime: " + if (differing.isEmpty()) "identical" else "differ in $differing"
        }
    }
    val argb = if (progress.value >= 1f) to else lerp(from, to, progress.value)
    MaterialTheme(colorScheme = remember(argb, dark) { colorScheme(argb, dark) }, content = content)
}
