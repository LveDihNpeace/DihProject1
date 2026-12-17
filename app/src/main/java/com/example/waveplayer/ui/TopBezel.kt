package com.example.waveplayer.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

/*
 * Top bezel of the app: status bar + header share the page background colour (no separate band), and anything
 * that scrolls dissolves into that colour just below the header. Everything here is draw-only: no pointer input,
 * no semantics, no layout nodes, and no animation (the fade follows the scroll position, it is not timed).
 */

/** Height of the zone in which scrolled content dissolves into the background. */
val TopFadeHeight: Dp = 24.dp

// Smoothstep ramp 1 -> 0 (not a straight line), so the start of the fade has no visible edge.
private val FadeStops = floatArrayOf(0f, 0.2f, 0.4f, 0.6f, 0.8f, 1f)
private val FadeAlphas = floatArrayOf(1f, 0.896f, 0.648f, 0.352f, 0.104f, 0f)

/**
 * Draws the fade over the top [TopFadeHeight] of the container this modifier is put on (a LazyColumn, a grid or a
 * scrolling Column; put it BEFORE verticalScroll). [scrolledPx] is read in the draw phase only, so scrolling redraws
 * a rectangle and never recomposes. It is 0 while the content is at rest, so the first row is never faded at rest;
 * the fade grows with the first [TopFadeHeight] of scrolling. The colour is the theme's background, with the same
 * hue at alpha 0 (no grey fringe).
 */
@Composable
fun Modifier.topFade(scrolledPx: () -> Float): Modifier {
    val color = MaterialTheme.colorScheme.background
    val fadePx = with(LocalDensity.current) { TopFadeHeight.toPx() }
    return drawWithCache {
        val stops = Array(FadeStops.size) { FadeStops[it] to color.copy(alpha = FadeAlphas[it]) }
        val brush = Brush.verticalGradient(*stops, startY = 0f, endY = fadePx)
        val band = Size(size.width, fadePx)
        onDrawWithContent {
            drawContent()
            val amount = (scrolledPx() / fadePx).coerceIn(0f, 1f)
            if (amount > 0f) drawRect(brush, size = band, alpha = amount)
        }
    }
}

/** Scroll distance in px; "far" as soon as the first item has left the screen. */
fun LazyListState.scrolledPx(): Float = if (firstVisibleItemIndex > 0) Float.MAX_VALUE else firstVisibleItemScrollOffset.toFloat()
fun LazyGridState.scrolledPx(): Float = if (firstVisibleItemIndex > 0) Float.MAX_VALUE else firstVisibleItemScrollOffset.toFloat()
fun ScrollState.scrolledPx(): Float = value.toFloat()

private val ScrimExtra = 72.dp // below the status bar: covers the Now Playing top row (48 dp)
private val ScrimStops = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
private val ScrimAlphas = floatArrayOf(0.50f, 0.42f, 0.25f, 0.078f, 0f)

/**
 * Now Playing: black scrim over the artwork background behind the status bar and the top buttons, so the white icons
 * keep their contrast even on a very bright cover. Now Playing is always a dark screen (white text, dark gradient),
 * so the scrim is neutral black in every app theme. Draw-only, like [topFade].
 */
@Composable
fun TopScrim(modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val statusBar = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
    Box(
        modifier.fillMaxWidth().height(statusBar + ScrimExtra).drawWithCache {
            val stops = Array(ScrimStops.size) { ScrimStops[it] to Color.Black.copy(alpha = ScrimAlphas[it]) }
            val brush = Brush.verticalGradient(*stops, startY = 0f, endY = size.height)
            onDrawBehind { drawRect(brush) }
        },
    )
}

/**
 * Sets the colour of the status-bar icons while this is in the composition: dark icons when [darkIcons], light icons
 * otherwise, and puts the previous setting back when it leaves. The activity's default follows the SYSTEM theme,
 * which can be the opposite of the app theme, so the icons would not be readable on the bezel.
 */
@Composable
fun StatusBarIcons(darkIcons: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view, darkIcons) {
        val window = view.context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = darkIcons
        onDispose {
            if (controller != null && previous != null) controller.isAppearanceLightStatusBars = previous
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
