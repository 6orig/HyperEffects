package com.hypereffects.app.xposed

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.View
import com.hypereffects.app.core.RingContext
import com.hypereffects.app.core.RingWindow
import com.hypereffects.app.render.RingMotion
import com.hypereffects.app.render.RingStyle
import de.robv.android.xposed.XC_MethodHook
import java.lang.reflect.Method

/**
 * Plays the ring when a finger lands on the under-display sensor. Hooks only watch: they never
 * change what SystemUI does, so fingerprint unlock behaves as before even if the ring fails.
 */
internal class FingerprintHooks(private val host: HookHost) {
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var window: RingWindow? = null
    private val fake by lazy {
        FakeFinger(host, { spot -> press(null, spot) }, { release() })
    }

    /** A touch that never reports "up" must not leave the ring on screen. */
    private val giveUp = Runnable { release() }

    private val style get() = RingStyle.decode(host.config.ringStyle)

    fun install(loader: ClassLoader) {
        var touch = 0
        // HyperOS and MIUI
        for (name in listOf(
            "com.miui.keyguard.biometrics.fod.MiuiGxzwIconView",
            "com.android.keyguard.fod.MiuiGxzwIconView",
        )) {
            val cls = host.find(loader, name) ?: continue
            touch += watch(cls, { it.name == "onTouchDown" }) { press(it) }
            watch(cls, { it.name == "onTouchUp" }) { release() }
        }
        // Android's own, used by Pixel-like ROMs
        host.find(loader, "com.android.systemui.biometrics.UdfpsController")?.let { cls ->
            touch += watch(cls, { it.name == "onFingerDown" }) { press(it) }
            watch(cls, { it.name == "onFingerUp" }) { release() }
        }
        if (touch > 0) return

        // Neither is there: follow what the fingerprint reader reports to the lock screen.
        val monitor = host.find(loader, "com.android.keyguard.KeyguardUpdateMonitor")
        var reader = 0
        if (monitor != null) {
            reader = host.hook(monitor, "Ring: reader", { it.name == "handleFingerprintAcquired" }, after { p ->
                if (p.args.firstOrNull() == ACQUIRED_START) press(null)
            })
            host.hook(monitor, "Ring: result", {
                it.name == "handleFingerprintAuthenticated" || it.name == "handleFingerprintAuthFailed"
            }, after { release() })
        }
        if (reader == 0) host.failures += "Fingerprint ring: no touch method found on this ROM"
    }

    private fun watch(cls: Class<*>, match: (Method) -> Boolean, then: (Any?) -> Unit): Int =
        host.hook(cls, "Ring: ${cls.simpleName}", match, after { then(it.thisObject) })

    private fun after(block: (XC_MethodHook.MethodHookParam) -> Unit) = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            try {
                block(param)
            } catch (t: Throwable) {
                host.log("Fingerprint ring: $t")
            }
        }
    }

    /** Reads the settings again and puts up or takes down the resting ring. */
    fun refresh(context: Context) = main.post {
        runCatching {
            val s = style
            val power = context.getSystemService(PowerManager::class.java)
            val locked = context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
            val idle = (host.config.ringOn || s.on("fake")) && s.on("idle") && locked && power.isInteractive
            val ring = window
            if (idle) {
                ring(context).apply {
                    keepIdle = true
                    show()
                }
            } else if (ring != null) {
                ring.keepIdle = false
                // A press still playing out leaves by itself; unlocking must not cut it off.
                val now = SystemClock.uptimeMillis()
                val resting = ring.motion.radius(now) == 1f && ring.motion.sparkAlpha(now) == 0f
                if (!power.isInteractive || (!ring.motion.pressed && resting)) ring.hide()
            }
            fake.refresh(context, s)
        }.onFailure { host.log("Fingerprint ring: $it") }
    }

    /** Follows the lock screen for the resting ring. */
    fun listen(context: Context) {
        host.register(context, { refresh(context) }, Intent.ACTION_SCREEN_ON, Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT)
    }

    private fun ring(context: Context): RingWindow {
        val ring = window ?: RingWindow(context, TYPE_SYSTEM_PANEL, 1f).also { window = it }
        ring.style = style
        return ring
    }

    private fun press(source: Any?, fakeSpot: Pair<Int, Int>? = null) {
        val base = style
        if (fakeSpot == null && !host.config.ringOn) return
        val context = host.context ?: return
        val spot = fakeSpot ?: runCatching { sensorCentre(context, source) }.getOrNull()
        main.post {
            runCatching {
                if (!RingContext.allowed(context, base)) return@post
                val ring = ring(context)
                if (spot != null) ring.sensor = spot
                if (ring.motion.pressed) return@post
                val look = RingContext.resolve(context, base)
                ring.pressStyle = look
                ring.motion.down(SystemClock.uptimeMillis(), look.number("speed"))
                ring.show()
                main.removeCallbacks(giveUp)
                main.postDelayed(giveUp, 5_000)
                RingContext.buzz(context, look.number("vibe"))
                if (look.on("pulse")) main.postDelayed({
                    if (ring.motion.pressed) RingContext.buzz(context, maxOf(look.number("vibe"), 40), 15)
                }, (RingMotion.FULL_MS * 100 / look.number("speed")).toLong())
            }.onFailure { host.log("Fingerprint ring: $it") }
        }
    }

    private fun release() {
        main.post {
            main.removeCallbacks(giveUp)
            window?.motion?.up(SystemClock.uptimeMillis())
        }
    }

    /** Where the sensor is, from the view that was touched or Android's own sensor bounds. */
    private fun sensorCentre(context: Context, source: Any?): Pair<Int, Int>? {
        if (source is View) {
            val screen = context.resources.displayMetrics.widthPixels
            if (source.width in 1 until screen / 2 && source.height > 0) {
                val at = IntArray(2)
                source.getLocationOnScreen(at)
                return at[0] + source.width / 2 to at[1] + source.height / 2
            }
            return null
        }
        if (source == null) return null
        val params = field(source, "mOverlayParams") ?: field(source, "overlayParams") ?: return null
        val bounds = (field(params, "sensorBounds") ?: field(params, "mSensorBounds")) as? Rect ?: return null
        return if (bounds.isEmpty) null else bounds.centerX() to bounds.centerY()
    }

    private fun field(target: Any, name: String): Any? = runCatching {
        target.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(target)
    }.getOrNull()

    private companion object {
        /** WindowManager's navigation bar panel: above the lock screen, open to SystemUI only. */
        const val TYPE_SYSTEM_PANEL = 2024
        const val ACQUIRED_START = 7
    }
}
