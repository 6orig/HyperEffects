package com.hypereffects.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalContext
import com.hypereffects.app.core.FingerprintOverlay
import com.hypereffects.app.core.Prefs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Length of one full grow-and-shrink cycle, in seconds at 1x speed. */
private const val CYCLE_SECONDS = 4f

/**
 * The Finger print tab. The animation is drawn in code, not loaded from a file. It is an
 * approximation of the reference frames (glowing ring, sparks, coral background), not a copy.
 */
@Composable
fun FingerprintScreen() {
    var speed by remember { mutableFloatStateOf(1f) }
    var time by remember { mutableFloatStateOf(0f) }
    val currentSpeed by rememberUpdatedState(speed)

    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) time += (now - last) / 1_000_000_000f * currentSpeed
                last = now
            }
        }
    }

    val context = LocalContext.current
    val canDraw = Settings.canDrawOverlays(context)

    PageList("Finger print", "A glowing ring you place by hand") {
        item(key = "preview") {
            Group("Preview") {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp))) {
                    drawRingScene(time)
                }
            }
        }
        item(key = "overlay") {
            Group("Over the screen") {
                if (!canDraw) InfoRow(
                    "Needs permission",
                    "Allow HyperEffects to display over other apps first.",
                    trailing = {
                        FilledTonalButton({
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}"),
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }) { Text("Allow") }
                    },
                )
                else SwitchRow(
                    "Show the ring",
                    Prefs.fpOverlayOn,
                    "Shows while the phone is unlocked.",
                ) { on ->
                    Prefs.fpOverlayOn = on
                    if (on) FingerprintOverlay.start(context) else FingerprintOverlay.stop(context)
                }
                SwitchRow(
                    "Show on the lock screen",
                    Prefs.fpLockOn,
                    "Plays the ring when the screen lights up, over a PIN or password. Uses the same position.",
                ) { on ->
                    Prefs.fpLockOn = on
                    if (on) FingerprintOverlay.start(context) else FingerprintOverlay.stop(context)
                }
                SliderRow(
                    "Position",
                    Prefs.fpYPercent.toFloat(),
                    0f..100f,
                    { "${it.toInt()}% from the top" },
                    "Move it up or down. The size stays fixed.",
                ) { v ->
                    Prefs.fpYPercent = v.toInt()
                    FingerprintOverlay.move(context)
                }
            }
        }
        item(key = "speed") {
            Group("Speed") {
                SliderRow("Animation speed", speed, 0.25f..2f, { "%.2fx".format(it) }, "Slower or faster") { speed = it }
            }
        }
    }
}

private fun smooth(x: Float): Float {
    val c = x.coerceIn(0f, 1f)
    return c * c * (3 - 2 * c)
}

private fun fract(x: Float): Float = x - floor(x)

private fun DrawScope.drawRingScene(t: Float) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)

    // Background: coral at the top, plum at the bottom, with a large curved shape top-right.
    drawRect(Brush.verticalGradient(listOf(Color(0xFFFF5A4A), Color(0xFFB8506E), Color(0xFF4A1F3D))))
    drawCircle(Color(0xFFFF6A55).copy(alpha = .8f), radius = w * .7f, center = Offset(w * 1.05f, -h * .25f))

    // The ring grows for the first half of the cycle, then shrinks back.
    val p = fract(t / CYCLE_SECONDS)
    val grow = if (p < .55f) smooth(p / .55f) else 1f - smooth((p - .55f) / .45f)
    val r = w * (.16f + .2f * grow)
    val stroke = w * .018f

    drawCircle(Color.White.copy(alpha = .14f), radius = r * 1.12f, center = c)
    drawCircle(Color(0x66402030), radius = r * .98f, center = c)

    // Sparks drifting outward.
    for (i in 0 until 24) {
        val a = i * (2 * PI.toFloat() / 24f) + t * .2f
        val d = r * (1.15f + fract(t * .3f + i * .04f) * .6f)
        val x = c.x + cos(a) * d
        val y = c.y + sin(a) * d
        val len = w * .02f
        drawLine(
            Color.White.copy(alpha = .8f),
            Offset(x, y),
            Offset(x + cos(a) * len, y + sin(a) * len),
            strokeWidth = stroke * .5f,
            cap = StrokeCap.Round,
        )
    }

    // Chromatic aberration: a blue fringe on the left, a red fringe on the right.
    val shift = stroke * .9f
    drawCircle(
        Color(0xFF3D7BFF).copy(alpha = .6f), radius = r, center = Offset(c.x - shift, c.y),
        style = Stroke(width = stroke * 1.6f), blendMode = BlendMode.Screen,
    )
    drawCircle(
        Color(0xFFFF3B4E).copy(alpha = .6f), radius = r, center = Offset(c.x + shift, c.y),
        style = Stroke(width = stroke * 1.6f), blendMode = BlendMode.Screen,
    )

    // The ring itself, with a glow.
    drawCircle(Color.White.copy(alpha = .35f), radius = r, center = c, style = Stroke(width = stroke * 3f))
    drawCircle(Color.White, radius = r, center = c, style = Stroke(width = stroke))
}
