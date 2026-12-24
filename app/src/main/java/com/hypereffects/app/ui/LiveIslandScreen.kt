package com.hypereffects.app.ui

import android.Manifest
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Root
import com.hypereffects.app.island.ChargeFx
import com.hypereffects.app.island.CutStyle
import com.hypereffects.app.island.Glyph
import com.hypereffects.app.island.Island
import com.hypereffects.app.island.IslandAccess
import com.hypereffects.app.island.IslandAction
import com.hypereffects.app.island.IslandEvent
import com.hypereffects.app.island.IslandListener
import com.hypereffects.app.island.IslandService
import com.hypereffects.app.island.IslandStyles
import com.hypereffects.app.island.IslandView
import com.hypereffects.app.island.Kind
import com.hypereffects.app.island.LiveTime
import com.hypereffects.app.island.RainAhead
import com.hypereffects.app.island.Weather
import com.hypereffects.app.island.islandLook
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A sample of each kind of thing, to try the island without waiting for it to happen. */
private fun sample(kind: Kind, context: android.content.Context): IslandEvent = when (kind) {
    Kind.CHARGING -> IslandEvent(kind, "Fast charging", "33.0 W · 31.0 °C · 24 min until full", trailing = "64%", level = .64f)
    Kind.MUSIC -> IslandEvent(
        kind, "Night drive", "Sample artist", playing = true, accent = 0xFFFF2D8A.toInt(), level = .4f,
        actions = listOf(IslandAction("Previous", Glyph.PREVIOUS, true) {}, IslandAction("Pause", Glyph.PAUSE, true) {}, IslandAction("Next", Glyph.NEXT, true) {}),
    )
    Kind.TIMER -> IslandEvent(
        kind, "Timer", "Clock", ongoing = true, time = LiveTime(System.currentTimeMillis() + 5 * 60_000, true),
        actions = listOf(IslandAction("Pause", keepOpen = true) {}, IslandAction("Lap", keepOpen = true) {}, IslandAction("Stop") {}),
    )
    Kind.RAIN -> Weather.event(
        context, RainAhead(System.currentTimeMillis() + 25 * 60_000, 2.4f, listOf(0f, .2f, .8f, 1.6f, 2.4f, 2f, 1.1f, .7f, .4f, .2f, 0f, 0f)),
        Prefs.islandPlace.ifEmpty { "your town" },
    )
    Kind.MESSAGE -> IslandEvent(kind, "Sample message", "Are you on your way?", trailing = "Chat", actions = listOf(IslandAction("Reply") {}, IslandAction("Mark read") {}))
    else -> IslandEvent(kind, kind.label, kind.group, trailing = kind.group)
}

@Composable
private fun Preview() {
    val context = LocalContext.current
    var kind by rememberSaveable { mutableStateOf(Kind.MUSIC.name) }
    var open by rememberSaveable { mutableStateOf(true) }
    var taps by remember { mutableIntStateOf(0) }
    val look = islandLook()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = RoundedCornerShape(32.dp), color = Color.Transparent) {
            Box(
                Modifier.fillMaxWidth().height(300.dp).background(Brush.verticalGradient(listOf(Color(0xFF5B8CFF), Color(0xFFB36BFF), Color(0xFFFF8FA3)))),
                contentAlignment = Alignment.TopCenter,
            ) {
                AndroidView(
                    { c ->
                        IslandView(c, object : IslandView.Host {
                            override fun tapped() { open = !open; taps++ }
                            override fun doubleTapped() { kind = Kind.entries[(Kind.valueOf(kind).ordinal + 1) % Kind.entries.size].name; taps++ }
                            override fun longPressed() = Unit
                            override fun swiped(sideways: Boolean, down: Boolean) { if (!sideways) { open = down; taps++ } }
                            override fun outside() = Unit
                            override fun resize(width: Float, height: Float) = Unit
                        })
                    },
                    Modifier.fillMaxWidth().height(300.dp),
                ) { view ->
                    taps // redraw after a gesture
                    view.look = look.copy(showIdle = true)
                    view.show(sample(Kind.valueOf(kind), context), emptyList(), 0, open)
                }
            }
        }
        Group {
            ChoiceRow(
                "Try it", listOf(Kind.MUSIC, Kind.CHARGING, Kind.TIMER, Kind.RAIN, Kind.MESSAGE, Kind.CALL, Kind.TORCH_ON).map { it.name to it.label } +
                    Kind.entries.filter { it !in listOf(Kind.MUSIC, Kind.CHARGING, Kind.TIMER, Kind.RAIN, Kind.MESSAGE, Kind.CALL, Kind.TORCH_ON) }.map { it.name to it.label },
                kind, "Tap the island to open or close it, double-tap for the next one",
            ) { kind = it }
        }
    }
}

/** Adds the island to the enabled accessibility services, keeping the ones already there. */
private suspend fun turnOnAccess(context: android.content.Context): Boolean {
    val name = ComponentName(context, IslandAccess::class.java).flattenToString()
    val script = """
        appops set ${context.packageName} ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null
        cur=${'$'}(settings get secure enabled_accessibility_services) || exit 1
        [ "${'$'}cur" = null ] && cur=
        case ":${'$'}cur:" in *":$name:"*) ;; *) cur="${'$'}{cur:+${'$'}cur:}$name" ;; esac
        settings put secure enabled_accessibility_services "${'$'}cur" && settings put secure accessibility_enabled 1
    """.trimIndent()
    return Root.sh(script, 45).ok
}

@Composable
fun liveIslandItems(): LazyListScope.() -> Unit {
    val context = LocalContext.current
    val toast = LocalToast.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    var overlay by remember { mutableStateOf(false) }
    var access by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(false) }
    var resumed by remember { mutableIntStateOf(0) }
    var town by rememberSaveable { mutableStateOf("") }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        overlay = Settings.canDrawOverlays(context)
        access = IslandAccess.running != null
        notes = IslandListener.allowed(context)
        resumed++
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val settings = listOf(
        Prefs.islandEnabled, Prefs.islandStyle, Prefs.islandScale, Prefs.islandWidth, Prefs.islandHeight, Prefs.islandX, Prefs.islandY,
        Prefs.islandAlpha, Prefs.islandBounce, Prefs.islandSpeed, Prefs.islandShake, Prefs.islandBlur, Prefs.islandGradient, Prefs.islandHaptic,
        Prefs.islandIdle, Prefs.islandFx, Prefs.islandCharge, Prefs.islandHideLandscape, Prefs.islandPlace,
    )
    LaunchedEffect(settings, resumed) { IslandService.sync(context) }
    fun go(action: String, own: Boolean = false) {
        val i = Intent(action)
        if (own) i.data = Uri.parse("package:${context.packageName}")
        runCatching { context.startActivity(i) }.onFailure { toast("Open it from Android Settings") }
    }

    return {
        item {
            Group {
                SwitchRow("Turn on the island", Prefs.islandEnabled, "Charging, Spotify, Lark Player, timers, notifications and more") {
                    Prefs.islandEnabled = it
                    Prefs.unlockedMode = if (it) "pill" else "full"
                    if (it && Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                SwitchRow("Permanent island", Prefs.islandIdle, "Stays on screen when nothing is happening. Off: it only appears for events.") { Prefs.islandIdle = it }
            }
        }
        item {
            Group("Place it over your camera") {
                SwitchRow("Move the island", Island.moving, "Drag it where you want, then tap it once to finish") {
                    if (it && !Prefs.islandEnabled) toast("Turn on the island first") else Island.moving = it
                }
                NavRow("Snap to my camera", "Centres it on the camera cutout") {
                    val screen = context.resources.displayMetrics
                    val hole = view.rootWindowInsets?.displayCutout?.boundingRects?.firstOrNull { it.top < screen.heightPixels / 4 }
                    if (hole == null) toast("This phone doesn't report a camera cutout. Move it by hand.") else {
                        val style = IslandStyles.find(Prefs.islandStyle).shape
                        val tall = style.height * Prefs.islandHeight * Prefs.islandScale
                        Prefs.islandX = (hole.exactCenterX() - screen.widthPixels / 2f) / screen.density
                        Prefs.islandY = if (style.style == CutStyle.NOTCH) 0f else hole.exactCenterY() / screen.density - tall / 2 - style.top
                        toast(if (access) "Placed on your camera" else "Placed. Turn on Accessibility so it can reach the camera.")
                    }
                }
                if (!access) {
                    InfoRow("It can't reach the camera yet", "Android keeps the island under the status bar until Accessibility is on.")
                    NavRow("Turn it on with root", "One tap on a rooted phone") {
                        scope.launch {
                            val ok = turnOnAccess(context)
                            delay(1500)
                            access = IslandAccess.running != null
                            resumed++
                            toast(if (ok) "Accessibility is on" else "Root didn't work. Turn it on in Accessibility settings.")
                        }
                    }
                    NavRow("Turn it on in settings", "Choose \"HyperEffects island\"") { go(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
                }
                NavRow("Put it back in the middle") { Prefs.islandX = 0f; Prefs.islandY = 0f }
            }
        }
        item { Preview() }
        item {
            Group("Permissions") {
                NavRow("Over the status bar", if (access) "On" else "Turn on \"HyperEffects island\" in Accessibility. Without it the island sits below the status bar.") { go(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
                NavRow("Notifications, music and timers", if (notes) "On" else "Allow notification access") { go(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
                NavRow("Display over other apps", if (overlay) "On" else "Needed if Accessibility is off") { go(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true) }
                NavRow("A switch above is greyed out?", "Open app info, tap the menu, then \"Allow restricted settings\"") { go(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true) }
            }
        }
        item {
            Group("Phone style") {
                val style = IslandStyles.find(Prefs.islandStyle)
                ChoiceRow("Shape", IslandStyles.shapes.map { it.id to it.name }, style.shape.id, "${IslandStyles.all.size} styles with the finishes below") { Prefs.islandStyle = "$it:${style.finish.id}" }
                ChoiceRow("Finish", com.hypereffects.app.island.Finish.entries.map { it.id to it.label }, style.finish.id) { Prefs.islandStyle = "${style.shape.id}:$it" }
            }
        }
        item {
            Group("Size and place") {
                SliderRow("Size", Prefs.islandScale, .6f..1.6f, ::percent) { Prefs.islandScale = it }
                SliderRow("Width", Prefs.islandWidth, .5f..1.8f, ::percent) { Prefs.islandWidth = it }
                SliderRow("Height", Prefs.islandHeight, .6f..1.6f, ::percent) { Prefs.islandHeight = it }
                SliderRow("Left or right", Prefs.islandX, -220f..220f, { "${it.toInt()}" }) { Prefs.islandX = it }
                SliderRow("Up or down", Prefs.islandY, -40f..200f, { "${it.toInt()}" }) { Prefs.islandY = it }
                SliderRow("Opacity", Prefs.islandAlpha, .3f..1f, ::percent) { Prefs.islandAlpha = it }
            }
        }
        item {
            Group("Motion") {
                SliderRow("Bounce", 1.2f - Prefs.islandBounce, .2f..0.75f, ::percent) { Prefs.islandBounce = 1.2f - it }
                SliderRow("Speed", Prefs.islandSpeed, .5f..2f, ::percent) { Prefs.islandSpeed = it }
                SwitchRow("Small shake on touch", Prefs.islandShake) { Prefs.islandShake = it }
                SwitchRow("Motion blur", Prefs.islandBlur, "Needs Android 12") { Prefs.islandBlur = it }
                SwitchRow("Vibrate on touch", Prefs.islandHaptic) { Prefs.islandHaptic = it }
                SwitchRow("Colour along the bottom", Prefs.islandGradient, "Music takes the main colour of its cover") { Prefs.islandGradient = it }
            }
        }
        item {
            Group("Touches") {
                val actions = listOf("expand" to "Open or close", "open" to "Open the app", "cycle" to "Next activity", "dismiss" to "Dismiss", "settings" to "Island settings", "none" to "Nothing")
                ChoiceRow("Tap", actions, Prefs.islandTap) { Prefs.islandTap = it }
                ChoiceRow("Double-tap", actions, Prefs.islandDouble) { Prefs.islandDouble = it }
                ChoiceRow("Press and hold", actions, Prefs.islandLong, "Swipe sideways to dismiss, down to open, up to close") { Prefs.islandLong = it }
                IntSliderRow("Short events stay", Prefs.islandSeconds, 2..15, label = { "$it s" }) { Prefs.islandSeconds = it }
                SwitchRow("Hide in landscape", Prefs.islandHideLandscape) { Prefs.islandHideLandscape = it }
            }
        }
        item {
            Group("Charging animation") {
                ChoiceRow("Style", listOf("looks" to "Designed looks", "presets" to "Animated presets"), Prefs.islandCharge, "Designed looks are set up in the tabs above") { Prefs.islandCharge = it }
                val fx = ChargeFx.find(Prefs.islandFx)
                ChoiceRow("Motion", ChargeFx.motions.map { it.id to it.name }, fx.motion.id, "${ChargeFx.presets.size} presets with the colours below. Choose \"Charger connected\" above to see them.") { Prefs.islandFx = "$it:${fx.ink.id}" }
                ChoiceRow("Colours", ChargeFx.inks.map { it.id to it.name }, fx.ink.id) { Prefs.islandFx = "${fx.motion.id}:$it" }
            }
        }
        item {
            Group("Rain") {
                ContentRow {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(if (Prefs.islandPlace.isEmpty()) "Type your town to hear about rain" else "Watching ${Prefs.islandPlace}", style = MaterialTheme.typography.bodyLarge)
                        OutlinedTextField(town, { town = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Town or city") }, singleLine = true)
                        Button({ Weather.find(town) { toast(it?.let { p -> "Watching $p" } ?: "Couldn't find it. Check the name and your internet.") } }, enabled = town.isNotBlank()) { Text("Save") }
                        Text("Forecast from Open-Meteo.com. Only the town's position is sent.", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        for ((group, kinds) in Kind.entries.groupBy { it.group }) item {
            Group(group) {
                for (k in kinds) SwitchRow(k.label, k.id !in Prefs.islandOff) { Prefs.islandOff = if (it) Prefs.islandOff - k.id else Prefs.islandOff + k.id }
            }
        }
    }
}
