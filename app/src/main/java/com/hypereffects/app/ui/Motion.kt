package com.hypereffects.app.ui

import android.app.Activity
import android.os.Build
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.hypereffects.app.core.Prefs
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Motion blur for anything in a graphics layer: smears along the direction of travel, in pixels.
 * Needs Android 12; older versions simply move without it.
 */
fun GraphicsLayerScope.smear(x: Float, y: Float, on: Boolean = Prefs.appMotionBlur) {
    renderEffect = if (Build.VERSION.SDK_INT >= 31 && on && (x > .5f || y > .5f)) {
        BlurEffect(x.coerceAtLeast(.01f), y.coerceAtLeast(.01f), TileMode.Decal)
    } else null
}

/** The same for the charging screen, as strong as its own motion blur setting. */
fun GraphicsLayerScope.filmSmear(x: Float, y: Float) = Prefs.motionBlur.let { smear(x * it * 2, y * it * 2, it > 0f) }

/** Slides a page in from the side it lives on, blurred by its own speed. [direction] is 1 or -1. */
@Composable
fun AnimatedVisibilityScope.pageMotion(direction: () -> Int): Modifier {
    val x by transition.animateFloat({ spring(.88f, 420f, .001f) }, label = "page") {
        when (it) {
            EnterExitState.PreEnter -> 1f
            EnterExitState.Visible -> 0f
            EnterExitState.PostExit -> -1f
        }
    }
    return Modifier.graphicsLayer {
        translationX = x * direction() * size.width * .38f
        val k = abs(x).coerceAtMost(1f)
        scaleX = 1 - .05f * k
        scaleY = 1 - .05f * k
        // Fastest in the middle of the slide, still at both ends.
        smear(k * (1 - k) * 4 * 26.dp.toPx(), 0f)
    }
}

/** Zooms content through as it changes, out of focus while it moves. */
@Composable
fun AnimatedVisibilityScope.zoomMotion(): Modifier {
    val x by transition.animateFloat({ spring(.72f, 300f, .001f) }, label = "zoom") {
        when (it) {
            EnterExitState.PreEnter -> -1f
            EnterExitState.Visible -> 0f
            EnterExitState.PostExit -> 1f
        }
    }
    return Modifier.graphicsLayer {
        val s = 1 + .28f * x
        scaleX = s
        scaleY = s
        val b = abs(x).coerceAtMost(1f) * 14.dp.toPx()
        smear(b, b)
    }
}

/** Springs into place the first time it's shown, a moment after the item before it. */
@Composable
fun Modifier.appear(order: Int = 0): Modifier {
    val k = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(order * 40L)
        k.animateTo(1f, spring(.74f, 300f))
    }
    return graphicsLayer {
        val left = 1 - k.value
        translationY = left * 40.dp.toPx()
        scaleX = 1 - .05f * left
        scaleY = 1 - .05f * left
        alpha = (k.value * 1.7f).coerceIn(0f, 1f)
        smear(0f, left.coerceAtLeast(0f) * 12.dp.toPx())
    }
}

/** Gives way under the finger and bounces back. */
@Composable
fun Modifier.pressBounce(source: InteractionSource, depth: Float = .045f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 1 - depth else 1f, spring(.42f, if (pressed) Spring.StiffnessMedium else 500f), label = "press")
    return graphicsLayer {
        scaleX = s
        scaleY = s
    }
}

/** Asks for the display's highest refresh rate at the current resolution. */
fun Activity.runFastest() {
    @Suppress("DEPRECATION")
    val d = windowManager.defaultDisplay ?: return
    val now = d.mode
    val best = if (Prefs.fastest && !Prefs.limitFps) d.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate }?.modeId ?: 0 else 0
    val lp = window.attributes
    if (lp.preferredDisplayModeId != best) {
        lp.preferredDisplayModeId = best
        window.attributes = lp
    }
}
