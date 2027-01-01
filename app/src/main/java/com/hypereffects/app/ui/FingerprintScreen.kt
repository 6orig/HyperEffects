package com.hypereffects.app.ui

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hypereffects.app.core.FingerprintOverlay
import com.hypereffects.app.core.ModuleStatus
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.RingContext
import com.hypereffects.app.render.RING_OPTIONS
import com.hypereffects.app.render.RingStyle
import com.hypereffects.app.render.RingMotion
import com.hypereffects.app.render.RingPainter

/** The Finger print tab: try the ring, put it on the real sensor, and change how it looks. */
@Composable
fun FingerprintScreen() {
    val context = LocalContext.current
    val motion = remember { RingMotion() }
    val painter = remember { RingPainter() }
    var now by remember { mutableLongStateOf(0L) }
    var held by remember { mutableStateOf(false) }
    var pressLook by remember { mutableStateOf<RingStyle?>(null) }
    var round by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { round++ }
    val canDraw = remember(round) { Settings.canDrawOverlays(context) }

    LaunchedEffect(Unit) {
        while (true) {
            withFrameNanos {
                now = SystemClock.uptimeMillis()
                if (!held) motion.up(now)
                if (motion.finished(now)) {
                    motion.reset()
                    pressLook = null
                }
            }
        }
    }

    fun moved() = FingerprintOverlay.move(context)

    PageList("Finger print", "A glowing ring for your fingerprint sensor") {
        item(key = "preview") {
            Group("Press and hold to try it") {
                Canvas(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)).pointerInput(Unit) {
                        detectTapGestures(onPress = {
                            held = true
                            val look = RingContext.resolve(context, Prefs.ringStyle())
                            pressLook = look
                            motion.down(SystemClock.uptimeMillis(), look.number("speed"))
                            RingContext.buzz(context, look.number("vibe"))
                            tryAwaitRelease()
                            held = false
                        })
                    },
                ) {
                    drawRect(Brush.verticalGradient(listOf(Color(0xFFFF5A4A), Color(0xFFB8506E), Color(0xFF4A1F3D))))
                    drawCircle(Color(0x66FF6A55), size.width * .7f, androidx.compose.ui.geometry.Offset(size.width * 1.05f, -size.height * .25f))
                    val time = now
                    val look = pressLook ?: Prefs.ringStyle()
                    drawIntoCanvas {
                        painter.draw(
                            it.nativeCanvas, size.width / 2, size.height / 2,
                            size.width * .11f * look.percent("size"), motion.radius(time), motion.sparkAlpha(time),
                            motion.releaseProgress(time), time % 100_000 / 1000f, look, RingContext.label(context, look),
                        )
                    }
                }
            }
        }
        item(key = "sensor") {
            Group("On your fingerprint sensor") {
                SwitchRow(
                    "Play when I touch the sensor", Prefs.fpRing,
                    if (ModuleStatus.active) "Works on the lock screen. Restart System UI once after updating."
                    else "Needs LSPosed: enable HyperEffects for System UI, then reboot.",
                ) { Prefs.fpRing = it }
            }
        }
        for ((group, options) in RING_OPTIONS.groupBy { it.group }) {
            item(key = "g$group") {
                Group(group) {
                    val style = Prefs.ringStyle()
                    fun set(key: String, value: String) {
                        Prefs.fpOptions = Prefs.ringStyle().with(key, value).encode()
                        moved()
                    }
                    if (group == "Fake finger") InfoRow(
                        "How it works",
                        "A button on a swipe-only lock screen. Hold it and the phone opens. It never appears if you have a PIN, pattern or password. Needs LSPosed.",
                    )
                    for (o in options) when {
                        o.isSlider -> SliderRow(o.title, style.number(o.key).toFloat(), o.min.toFloat()..o.max.toFloat(), { "${it.toInt()}${o.unit}" }) { set(o.key, it.toInt().toString()) }
                        o.choices.isNotEmpty() -> ChoiceRow(o.title, o.choices, style.text(o.key)) { set(o.key, it) }
                        else -> SwitchRow(o.title, style.on(o.key), o.detail.ifEmpty { null }) { set(o.key, it.toString()) }
                    }
                }
            }
        }
        item(key = "reset") {
            Group {
                NavRow("Reset the ring", "Puts every ring setting back to the original") {
                    Prefs.fpOptions = ""
                    moved()
                }
            }
        }
        item(key = "overlay") {
            Group("Without LSPosed") {
                if (!canDraw) InfoRow(
                    "Needs permission",
                    "Allow HyperEffects to display over other apps first.",
                    trailing = {
                        FilledTonalButton({
                            context.startActivity(
                                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }) { Text("Allow") }
                    },
                )
                else SwitchRow(
                    "Show a looping ring over apps",
                    Prefs.fpOverlayOn,
                    "For placing it by hand. It can't react to your finger or show on a secure lock screen.",
                ) { on -> if (on) FingerprintOverlay.start(context) else FingerprintOverlay.stop(context) }
            }
        }
    }
}
