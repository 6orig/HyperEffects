package com.hypereffects.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.Behind
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.IslandOverlay
import com.hypereffects.app.core.IslandStore
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Root
import com.hypereffects.app.core.SoundPlayer
import com.hypereffects.app.core.rememberBattery
import com.hypereffects.app.ui.ChargeScene
import com.hypereffects.app.ui.HyperTheme
import com.hypereffects.app.ui.runFastest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The full-screen charging animation, shown over the lock screen or whatever is open. */
class ChargeActivity : ComponentActivity() {
    private var animation by mutableStateOf("")
    private var runId by mutableIntStateOf(0)
    private var closing by mutableStateOf(false)
    private var isTest = false
    private var wasOff = false
    private var liveBlur = false
    private var listening = false

    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (!isTest) dismiss()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!accept(intent)) return
        current = WeakReference(this)
        setUpWindow()
        registerReceiver(unplugged, IntentFilter(Intent.ACTION_POWER_DISCONNECTED))
        listening = true
        setContent { HyperTheme(dark = true, styled = false) { key(runId) { Content() } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (accept(intent)) {
            closing = false
            runId++
        }
    }

    /** Only launches that carry our private token are ours. */
    private fun accept(i: Intent): Boolean {
        if (i.getStringExtra(ChargeHandler.EXTRA_TOKEN) != Prefs.token) {
            finish()
            return false
        }
        lastCreated = SystemClock.elapsedRealtime()
        animation = i.getStringExtra(ChargeHandler.EXTRA_ANIMATION) ?: Prefs.animation
        isTest = i.getBooleanExtra(ChargeHandler.EXTRA_TEST, false)
        wasOff = i.getBooleanExtra(ChargeHandler.EXTRA_WAS_OFF, false)
        return true
    }

    private fun setUpWindow() {
        setShowWhenLocked(true)
        if (Prefs.wakeScreen) setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            // Hiding the navigation bar makes Android cover the animation with a "Viewing full screen" note.
            hide(if (Prefs.hideNavBar) WindowInsetsCompat.Type.systemBars() else WindowInsetsCompat.Type.statusBars())
            isAppearanceLightNavigationBars = false
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Prefs.lockPortrait) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val lp = window.attributes
        if (Prefs.overrideBrightness) lp.screenBrightness = Prefs.brightness.coerceIn(.02f, 1f)
        liveBlur = Behind.wanted && Behind.systemBlur(this)
        if (Build.VERSION.SDK_INT >= 31 && liveBlur) lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
        window.attributes = lp
        runFastest()
    }

    private fun blurBehind(radius: Int) {
        if (Build.VERSION.SDK_INT < 31 || !liveBlur) return
        val lp = window.attributes
        if (lp.blurBehindRadius == radius) return
        lp.blurBehindRadius = radius
        window.attributes = lp
    }

    fun dismiss() {
        closing = true
    }

    @Composable
    private fun Content() {
        val battery by rememberBattery()
        val show = remember { Animatable(0f) }
        var behind by remember { mutableStateOf<ImageBitmap?>(null) }
        var ready by remember { mutableStateOf(false) }
        // The blur deepens as the animation opens. Eight steps look smooth and stay cheap.
        LaunchedEffect(Unit) { snapshotFlow { (show.value * 8).roundToInt() }.collect { blurBehind(Prefs.glassBlur * it / 8) } }
        LaunchedEffect(Unit) {
            if (Behind.wanted && !liveBlur && Prefs.rootGranted) {
                behind = withContext(Dispatchers.IO) { Behind.capture(this@ChargeActivity) }?.asImageBitmap()
            }
            ready = true
            show.animateTo(1f, tween(Prefs.fadeMs))
            // Something rendered, so an earlier crash was a one-off.
            if (Prefs.crashCount in 1..2) Prefs.crashCount = 0
            if (isTest || !Prefs.keepUntilUnplug) {
                delay(Prefs.durationSec * 1000L)
                dismiss()
            }
        }
        LaunchedEffect(closing) {
            if (closing) {
                show.animateTo(0f, tween(Prefs.fadeMs.coerceAtMost(600)))
                // Plugged in again during the fade: the next run has this window now.
                if (closing) close()
            }
        }
        BackHandler { dismiss() }

        // Nudge the picture around when it stays up for hours, to protect OLED screens.
        val drift by produceState(0) { while (true) { delay(60_000); value++ } }
        val shift = if (Prefs.keepUntilUnplug && drift > 0) 6 else 0
        Box(
            Modifier.fillMaxSize()
                .offset((sin(drift * 1.1) * shift).dp, (cos(drift * .7) * shift).dp)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (Prefs.dismiss == "tap") dismiss() },
                        onDoubleTap = if (Prefs.dismiss == "double") ({ dismiss() }) else null,
                    )
                },
        ) {
            if (ready) ChargeScene(
                animation, if (isTest && !battery.connected) battery.copy(plugged = 1, charging = true) else battery, withSound = Prefs.videoSound,
                visible = { show.value }, leaving = closing, behind = behind, blurred = liveBlur || behind != null,
            )
        }
    }

    private fun close() {
        if (isTest) SoundPlayer.stop()
        else if (IslandStore.values.b("after_full") && IslandOverlay.welcome(this)) BatteryInfo.read(this).let { if (it.connected) IslandOverlay.show(this, it) }
        if (Prefs.sleepAfter && wasOff && !isTest) {
            ChargeHandler.worker.execute {
                if (!Root.run("input keyevent 223").ok) AppLog.w("engine", "Turning the screen off again needs root")
            }
        }
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        // A newer charging screen may already have taken over, so this one always tidies up after itself.
        if (listening) unregisterReceiver(unplugged)
        super.onDestroy()
    }

    companion object {
        @Volatile var current: WeakReference<ChargeActivity>? = null
        @Volatile var lastCreated = 0L
    }
}
