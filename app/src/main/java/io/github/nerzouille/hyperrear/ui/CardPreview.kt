// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color.HSVToColor
import android.graphics.Color.colorToHSV
import android.text.format.DateFormat
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nerzouille.hyperrear.rear.CardRenderer
import io.github.nerzouille.hyperrear.rear.PreviewCard
import io.github.nerzouille.hyperrear.rear.RearState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// The rear display: 976x596 px at density 2.8125.
private val CARD_WIDTH = 347.dp
private val CARD_HEIGHT = 212.dp
private const val CARD_ASPECT = 358f / 218f
private val CARD_CORNER = 24.dp

/**
 * Home's hero: the real rear card. It applies the same RemoteViews CardRenderer built for the rear screen (the posted
 * card, or a placeholder through the same renderer while nothing plays), laid out at the rear display's size in dp and
 * scaled to the page. The camera lenses and Xiaomi's clock pill, which aren't part of our card, are drawn over it.
 *
 * Taps go through Compose: a gesture that turns into a scroll never clicks a card button.
 */
@Composable
fun CardPreview(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val live by RearState.preview.collectAsStateWithLifecycle()
    // Rendered again when the language changes: its texts come from resources.
    val locales = LocalConfiguration.current.locales
    val placeholder by produceState<PreviewCard?>(null, locales) {
        value = withContext(Dispatchers.Default) { CardRenderer.placeholderCard(context).let { PreviewCard(it.views, it.tint) } }
    }
    val card = live ?: placeholder
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(CARD_CORNER)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .aspectRatio(CARD_ASPECT)
            .cardDepth(if (live != null) card?.tint else null, dark)
            .clip(shape)
            .background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val scale = maxWidth / CARD_WIDTH
        val holder = remember { CardHolder() }
        Box(
            Modifier
                .requiredSize(CARD_WIDTH, CARD_HEIGHT)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            if (card != null) {
                AndroidView(
                    factory = { TouchlessFrame(it).also { frame -> holder.frame = frame } },
                    update = { frame -> holder.show(frame, card.views) },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            RearChrome()
        }
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(scale) {
                    detectTapGestures { tap ->
                        val root = holder.frame?.getChildAt(0) ?: return@detectTapGestures
                        // From the scaled box (centred) to the card's own coordinates.
                        val x = (tap.x - size.width / 2f) / scale + root.width / 2f
                        val y = (tap.y - size.height / 2f) / scale + root.height / 2f
                        clickableAt(root, x, y)?.performClick()
                    }
                },
        )
    }
}

/** The applied card, and which RemoteViews it came from: they're applied again only when they change. */
private class CardHolder {
    var frame: FrameLayout? = null
    private var shown: RemoteViews? = null

    fun show(
        frame: FrameLayout,
        views: RemoteViews,
    ) {
        if (views === shown && frame.childCount > 0) return
        frame.removeAllViews()
        frame.addView(views.apply(frame.context, frame))
        shown = views
    }
}

/** Never lets its children see a touch: CardPreview's tap detector decides what is clicked. */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class TouchlessFrame(
    context: Context,
) : FrameLayout(context) {
    override fun onInterceptTouchEvent(ev: MotionEvent?): Boolean = true

    override fun onTouchEvent(event: MotionEvent?): Boolean = false
}

/** The deepest visible view at ([x], [y]) (in [view]'s coordinates) that has a click, or null. */
private fun clickableAt(
    view: View,
    x: Float,
    y: Float,
): View? {
    if (view.visibility != View.VISIBLE || x < 0 || y < 0 || x >= view.width || y >= view.height) return null
    if (view is ViewGroup) {
        for (i in view.childCount - 1 downTo 0) {
            val child = view.getChildAt(i)
            clickableAt(child, x + view.scrollX - child.left, y + view.scrollY - child.top)?.let { return it }
        }
    }
    return view.takeIf { it.hasOnClickListeners() }
}

/**
 * The rear screen around our card: the two camera lenses in the cutout on the left, and Xiaomi's clock pill
 * (measured on the device: 43.7x18.5 dp at 283, 20 dp). In the card's own dp, scaled with it.
 */
@Composable
private fun RearChrome() {
    val context = LocalContext.current
    Canvas(Modifier.fillMaxSize()) {
        val radius = LENS_RADIUS.toPx()
        val ring = Stroke(1.dp.toPx())
        for (centerY in LENS_CENTERS_Y) {
            val center = Offset(LENS_CENTER_X.toPx(), centerY.toPx())
            drawCircle(Color(0xFF050505), radius, center)
            drawCircle(Color.White.copy(alpha = 0.16f), radius - ring.width / 2, center, style = ring)
        }
    }
    val time by produceState(clockText(context)) {
        while (true) {
            value = clockText(context)
            delay(60_000L - System.currentTimeMillis() % 60_000L)
        }
    }
    Box(
        Modifier
            .offset(283.dp, 20.dp)
            .size(44.dp, 18.5.dp)
            .background(Color.White.copy(alpha = 0.12f), RoundedCornerShape(50)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            time,
            style =
                TextStyle(
                    color = Color.White.copy(alpha = 0.72f),
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    fontFeatureSettings = "tnum",
                ),
        )
    }
}

private val LENS_CENTER_X = 55.dp
private val LENS_CENTERS_Y = listOf(60.dp, 160.dp)
private val LENS_RADIUS = 43.dp

private fun clockText(context: Context): String =
    DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", System.currentTimeMillis()).toString()

/**
 * The card looks extruded from the page, not floating. Both themes: a 1 dp rim, light at the top left (white tinted
 * toward the cover's color), dark at the bottom right. Dark theme: a 3 dp side wall on the bottom and right in a dark
 * tone of the cover's color (graphite for the placeholder) and a short soft shadow. Light theme: no wall, only a
 * tight contact shadow. [tint] null: the placeholder. Static: nothing here animates.
 */
private fun Modifier.cardDepth(
    tint: Int?,
    dark: Boolean,
): Modifier =
    drawWithCache {
        val corner = CornerRadius(CARD_CORNER.toPx())
        val wall = if (dark) 3.dp.toPx() else 0f
        val wallColor = if (tint == null) Color(0xFF2C2C31) else Color(toneOf(tint, value = 0.22f))
        val shadow =
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = if (dark) wallColor.toArgb() else android.graphics.Color.WHITE
                if (dark) {
                    setShadowLayer(6.dp.toPx(), 0f, 2.dp.toPx(), Color.Black.copy(alpha = 0.55f).toArgb())
                } else {
                    setShadowLayer(1.5.dp.toPx(), 0f, 1.dp.toPx(), Color.Black.copy(alpha = 0.18f).toArgb())
                }
            }
        val highlight = if (tint == null) Color.White else Color(blend(android.graphics.Color.WHITE, toneOf(tint, value = 1f), 0.25f))
        val rim = 1.dp.toPx()
        val rimBrush =
            Brush.linearGradient(
                0f to highlight.copy(alpha = 0.8f),
                0.35f to Color.Transparent,
                0.65f to Color.Transparent,
                1f to Color.Black.copy(alpha = 0.45f),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
        onDrawWithContent {
            // The wall: the card's outline swept 3 dp down and right, one pixel at a time, with the shadow under its
            // last step.
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRoundRect(wall, wall, size.width + wall, size.height + wall, corner.x, corner.y, shadow)
            }
            var step = 1f
            while (step < wall) {
                drawRoundRect(wallColor, Offset(step, step), size, corner)
                step += 1f
            }
            drawContent()
            drawRoundRect(rimBrush, Offset(rim / 2, rim / 2), Size(size.width - rim, size.height - rim), corner, style = Stroke(rim))
        }
    }

private fun toneOf(
    color: Int,
    value: Float,
): Int {
    val hsv = FloatArray(3).also { colorToHSV(color, it) }
    return HSVToColor(floatArrayOf(hsv[0], hsv[1].coerceAtMost(0.6f), value))
}

private fun blend(
    from: Int,
    to: Int,
    amount: Float,
): Int = androidx.core.graphics.ColorUtils.blendARGB(from, to, amount)
