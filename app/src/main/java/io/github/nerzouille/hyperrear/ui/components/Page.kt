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

/** HyperRear's one brand color, rgb(139, 63, 166). It tints the top of every page and never follows the cover. */
private val Brand = Color(0xFF8B3FA6)

/**
 * Every page's background, behind all content, from the very top of the screen (edge to edge, behind the status bar):
 * the theme's surface and the brand tint fading out over the top 440 dp. Drawn in its own layer, so scrolling the
 * content above never repaints it.
 */
@Composable
fun PageBackground(modifier: Modifier = Modifier) {
    val dark = isSystemInDarkTheme()
    val surface = MaterialTheme.colorScheme.surface
    Box(
        modifier
            .fillMaxSize()
            .graphicsLayer()
            .drawWithCache {
                val tintHeight = 440.dp.toPx()
                val (tintTop, tintMiddle) = if (dark) 0.20f to 0.08f else 0.16f to 0.07f
                val tint =
                    Brush.verticalGradient(
                        0f to Brand.copy(alpha = tintTop),
                        0.45f to Brand.copy(alpha = tintMiddle),
                        1f to Brand.copy(alpha = 0f),
                        endY = tintHeight,
                    )
                onDrawBehind {
                    drawRect(surface)
                    drawRect(tint, size = Size(size.width, tintHeight))
                }
            },
    )
}
