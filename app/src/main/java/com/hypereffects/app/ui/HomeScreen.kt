package com.hypereffects.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SmartButton
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hypereffects.app.R
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.Engine
import com.hypereffects.app.core.ModuleStatus
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Root
import com.hypereffects.app.core.SoundPlayer
import com.hypereffects.app.core.rememberBattery
import com.hypereffects.app.render.Presets
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(open: (Page) -> Unit) {
    val battery by rememberBattery()
    LazyColumn(
        Modifier.statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = BarSpace),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(Modifier.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo_mark), null, Modifier.size(44.dp), colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary))
                Text("HyperEffects", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 10.dp))
            }
        }
        item { ModeCard() }
        item { Hero(battery) }
        item { Group { SizeRow() } }
        item {
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Tile("Choose animation", if (Prefs.shuffleAnimation) "Shuffling" else Presets.nameOf(Prefs.animation), Icons.Rounded.AutoAwesome, MaterialTheme.colorScheme.secondaryContainer, Modifier.weight(1f)) { open(Page.ANIMATION) }
                Tile("Choose sound", if (Prefs.shuffleSound) "Shuffling" else SoundPlayer.name(Prefs.soundConnect), Icons.Rounded.LibraryMusic, MaterialTheme.colorScheme.tertiaryContainer, Modifier.weight(1f)) { open(Page.SOUND) }
            }
        }
        item {
            Group {
                NavRow("Island", if (Prefs.unlockedMode == "pill") "On while you use the phone" else "Off. A small charging display that floats over other apps.", Icons.Rounded.SmartButton) { open(Page.ISLAND) }
                NavRow("Make your own animation", "${Presets.all.size} to start from, or a blank page", Icons.Rounded.Brush) { makeRequest.value = true; open(Page.ANIMATION) }
            }
        }
        item { StatusCard() }
        item { BatteryCard(battery) }
        item {
            Group {
                NavRow("Fix problems", "Check everything and repair it", Icons.Rounded.Build) { open(Page.FIX) }
                NavRow("Charging history", Prefs.lastEvent.ifEmpty { "Nothing yet. Plug in your charger." }, Icons.Rounded.History) { open(Page.HISTORY) }
            }
        }
    }
}

@Composable
private fun ModeCard() {
    val on = Prefs.enabled
    val scheme = MaterialTheme.colorScheme
    val touch = remember { MutableInteractionSource() }
    val card by animateColorAsState(if (on) scheme.primaryContainer else scheme.surfaceContainerHigh, spring(stiffness = 250f), label = "card")
    val disc by animateColorAsState(if (on) scheme.primary else scheme.outline, spring(stiffness = 250f), label = "disc")
    val kick by animateFloatAsState(if (on) 1f else 0f, spring(.32f, 260f), label = "kick")
    Surface(
        Modifier.appear().pressBounce(touch, .025f).fillMaxWidth().clip(RoundedCornerShape(28.dp)).toggleable(on, touch, LocalIndication.current, role = Role.Switch) { Prefs.enabled = it },
        color = card,
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(Modifier.graphicsLayer { scaleX = .86f + .14f * kick; scaleY = scaleX; rotationZ = (1 - kick) * -28 }, shape = CircleShape, color = disc) {
                Icon(Icons.Rounded.Bolt, null, Modifier.padding(12.dp).size(26.dp), tint = if (on) scheme.onPrimary else scheme.surface)
            }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text("Charging mode", style = MaterialTheme.typography.titleLarge)
                Text(if (on) "Plays when you plug in" else "Off, your phone behaves as normal", style = MaterialTheme.typography.bodyMedium)
            }
            Switch(on, null)
        }
    }
}

@Composable
private fun Hero(battery: BatteryInfo) {
    val context = LocalContext.current
    val ref = Prefs.animation
    val name = Presets.nameOf(ref)
    val touch = remember { MutableInteractionSource() }
    HyperTheme(dark = true) {
        Surface(Modifier.appear(1), shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.surface) {
            Box(Modifier.fillMaxWidth().height(330.dp).previewBackdrop().semantics { contentDescription = "Preview of $name" }) {
                AnimatedContent(ref, transitionSpec = { fadeIn(tween(320, 60)) togetherWith fadeOut(tween(240)) }, label = "hero") { shown ->
                    Box(Modifier.fillMaxSize().then(zoomMotion())) { AnimationLayer(shown, battery.level / 100f, startAt = .01f) }
                }
                Presets.byRef(ref)?.let { SceneNumber(it.project, battery.level) }
                Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        name, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 4.dp, end = 8.dp),
                    )
                    Button({ ChargeHandler.preview(context) }, Modifier.pressBounce(touch, .08f), interactionSource = touch, contentPadding = PaddingValues(start = 16.dp, end = 22.dp)) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Text("Try it", Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(title: String, value: String, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    Surface(modifier.appear(2).pressBounce(touch).fillMaxHeight().clip(RoundedCornerShape(28.dp)).clickable(touch, LocalIndication.current, role = Role.Button, onClick = onClick), color = color) {
        Column(Modifier.padding(18.dp)) {
            Icon(icon, null)
            Spacer(Modifier.height(22.dp))
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(value, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StatusCard() {
    val scope = rememberCoroutineScope()
    val toast = LocalToast.current
    val ui = Engine.SYSTEM_UI in Engine.reports
    val server = Engine.SERVER in Engine.reports
    val service = Engine.serviceRunning.value
    val scheme = MaterialTheme.colorScheme
    Group("Status") {
        InfoRow(
            when {
                ui && server -> "LSPosed is active"
                ui || server -> "LSPosed is partly active"
                ModuleStatus.active -> "LSPosed is on, reboot to finish"
                else -> "LSPosed isn't active"
            },
            when {
                ui && server -> "Ready. The stock sound and animation are replaced."
                ui -> "Tick System framework in LSPosed to mute the stock sound"
                server -> "Tick SystemUI in LSPosed to detect the charger"
                service -> "Using the background service instead"
                else -> "Turn the module on in LSPosed, then reboot"
            },
        ) { Pip(if (ui && server) scheme.primary else if (service) scheme.tertiary else scheme.error) }
        InfoRow(
            if (Root.granted) "Root is granted" else "Root isn't granted",
            if (Root.granted) "One-tap fixes are available" else "Used for fixes, and to mute the stock sound without LSPosed",
        ) {
            if (Root.granted) Pip(scheme.primary)
            else FilledTonalButton({ scope.launch { toast(if (Root.request()) "Root granted" else "No root access. Check your root manager.") } }) { Text("Grant") }
        }
    }
}

@Composable
private fun Pip(color: Color) = Surface(Modifier.size(12.dp), shape = CircleShape, color = color) {}

@Composable
private fun BatteryCard(b: BatteryInfo) {
    Group("Battery") {
        ContentRow {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(listOfNotNull(b.speedLabel, b.plugName.takeIf { b.connected && !b.wireless }, b.etaLabel).joinToString(", "), style = MaterialTheme.typography.bodyLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("%.1f W".format(b.watts), "Power", Modifier.weight(1f))
                    Stat("%.1f °C".format(b.tempC), "Temperature", Modifier.weight(1.3f))
                    Stat("%.2f V".format(b.volts), "Voltage", Modifier.weight(1f))
                    Stat(b.health, "Health", Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) = Column(modifier) {
    Text(value, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
