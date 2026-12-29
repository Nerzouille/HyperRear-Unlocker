// SPDX-License-Identifier: MIT
// Copyright (c) 2026 Nerzouille

package io.github.nerzouille.hyperrear.ui

import android.annotation.SuppressLint
import android.content.Context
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import io.github.nerzouille.hyperrear.data.CardStyleId
import io.github.nerzouille.hyperrear.R
import io.github.nerzouille.hyperrear.HyperRearApp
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
        value = withContext(Dispatchers.Default) { CardRenderer.placeholderCard(context).let { PreviewCard(it.views, it.seed) } }
    }
    val card = live ?: placeholder
    val app = context.applicationContext as HyperRearApp
    val style by app.settings.cardStyle.collectAsStateWithLifecycle(initialValue = CardStyleId.DEFAULT)
    val dark = isSystemInDarkTheme()
    val shape = RoundedCornerShape(CARD_CORNER)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .aspectRatio(CARD_ASPECT)
            .cardDepth(MaterialTheme.colorScheme.primary, dark)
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
            // Dot sets the preview's clock in Doto too. On the rear screen the pill is Xiaomi's and keeps its font.
            RearChrome(dotClock = live != null && style == CardStyleId.DOT)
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
private fun RearChrome(dotClock: Boolean) {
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
                    fontFamily = if (dotClock) DotoFont else null,
                    fontWeight = if (dotClock) FontWeight.Black else null,
                    fontSize = 11.sp,
                    textAlign = TextAlign.Center,
                    fontFeatureSettings = "tnum",
                ),
        )
    }
}

private val DotoFont = FontFamily(Font(R.font.doto_black, FontWeight.Black))

private val LENS_CENTER_X = 55.dp
private val LENS_CENTERS_Y = listOf(60.dp, 160.dp)
private val LENS_RADIUS = 43.dp

private fun clockText(context: Context): String =
    DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", System.currentTimeMillis()).toString()

/**
 * Depth, one physical rule for both themes: light comes from above, so the only shadow is under the card. A tight key
 * shadow (2 dp down, 4 dp blur) and a soft ambient one (8 dp down, 20 dp blur). Light theme: black tinted slightly
 * toward [primary], alphas 0.18 / 0.12, so the card rests on the page. Dark theme: black at higher alphas (they hardly
 * show on a dark page) and a 1 dp highlight along the top edge only (white 8%, following the corners). Static.
 */
private fun Modifier.cardDepth(
    primary: Color,
    dark: Boolean,
): Modifier =
    drawWithCache {
        val corner = CornerRadius(CARD_CORNER.toPx())
        val shadowColor = if (dark) Color.Black else lerp(Color.Black, primary, 0.15f)

        fun shadow(
            dy: Float,
            blur: Float,
            alpha: Float,
        ) = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            // Hidden under the card: only its shadow shows.
            color = android.graphics.Color.BLACK
            setShadowLayer(blur, 0f, dy, shadowColor.copy(alpha = alpha).toArgb())
        }
        val key = shadow(2.dp.toPx(), 4.dp.toPx(), if (dark) 0.40f else 0.18f)
        val ambient = shadow(8.dp.toPx(), 20.dp.toPx(), if (dark) 0.30f else 0.12f)
        val edge = 1.dp.toPx()
        // Fades out down the corners, so it reads as the top edge catching the light.
        val highlight =
            Brush.verticalGradient(0f to Color.White.copy(alpha = 0.08f), 1f to Color.Transparent, endY = corner.y)
        onDrawWithContent {
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, corner.x, corner.y, ambient)
                canvas.nativeCanvas.drawRoundRect(0f, 0f, size.width, size.height, corner.x, corner.y, key)
            }
            drawContent()
            if (dark) {
                clipRect(bottom = corner.y) {
                    drawRoundRect(highlight, Offset(edge / 2, edge / 2), Size(size.width - edge, size.height - edge), corner, style = Stroke(edge))
                }
            }
        }
    }
