// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui.components

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * Every page's background, behind all content, from the very top of the screen (edge to edge, behind the status bar):
 * the theme's surface and its primary color fading out over the top 440 dp (the theme follows the cover, so does the
 * tint). Drawn in its own layer, so scrolling the
 * content above never repaints it.
 */
@Composable
fun PageBackground(modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val surface = MaterialTheme.colorScheme.surface
    val primary = MaterialTheme.colorScheme.primary
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer()
            .drawWithCache {
                val tintHeight = 440.dp.toPx()
                val (tintTop, tintMiddle) = if (dark) 0.20f to 0.08f else 0.16f to 0.07f
                val tint =
                    Brush.verticalGradient(
                        0f to primary.copy(alpha = tintTop),
                        0.45f to primary.copy(alpha = tintMiddle),
                        1f to primary.copy(alpha = 0f),
                        endY = tintHeight,
                    )
                onDrawBehind {
                    drawRect(surface)
                    drawRect(tint, size = Size(size.width, tintHeight))
                }
            },
    )
}
