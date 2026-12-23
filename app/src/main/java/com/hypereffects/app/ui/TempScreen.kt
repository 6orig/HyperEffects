package com.hypereffects.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hypereffects.app.TempActivity
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.TempBits
import com.hypereffects.app.core.TempCentre
import com.hypereffects.app.core.TempDesign
import com.hypereffects.app.core.TempDesigns
import com.hypereffects.app.core.TempEdge
import com.hypereffects.app.core.TempMode
import com.hypereffects.app.core.rememberBattery
import com.hypereffects.app.render.TempCanvas
import org.json.JSONObject

private fun chosen(mode: TempMode) = if (mode == TempMode.COLD) Prefs.coldDesign else Prefs.hotDesign
private fun choose(d: TempDesign) {
    if (d.mode == TempMode.COLD) Prefs.coldDesign = d.id else Prefs.hotDesign = d.id
}

@Composable
fun TempScreen() {
    val context = LocalContext.current
    val toast = LocalToast.current
    val battery by rememberBattery()
    var tab by rememberSaveable { mutableStateOf(TempMode.COLD.name) }
    val mode = TempMode.valueOf(tab)
    // The design open in build mode, kept as text so it survives rotation.
    var draft by rememberSaveable { mutableStateOf("") }
    var overlay by remember { mutableStateOf(Settings.canDrawOverlays(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { overlay = Settings.canDrawOverlays(context) }
    val play: (TempDesign) -> Unit = { context.startActivity(TempActivity.intent(context, it)) }

    if (draft.isNotEmpty()) {
        val d = remember(draft) { TempDesign.fromJson(JSONObject(draft)) }
        BuildMode(d, { draft = it.toJson().toString() }, { draft = "" }, play) { saved ->
            Prefs.tempCustom = TempDesigns.encode(TempDesigns.custom(Prefs.tempCustom).filter { it.id != saved.id } + saved)
            choose(saved)
            tab = saved.mode.name
            draft = ""
            toast("Saved and selected")
        }
        return
    }

    val custom = TempDesigns.custom(Prefs.tempCustom)
    val current = TempDesigns.find(chosen(mode), mode, Prefs.tempCustom)
    PageList("TempDes", "Battery is at %.1f °C now".format(battery.tempC)) {
        item {
            Group {
                SwitchRow("TempDes", Prefs.tempEnabled, "Play an animation when the phone is too cold or too hot") { Prefs.tempEnabled = it }
                if (Prefs.tempEnabled && !overlay) NavRow("Allow \"Display over other apps\"", "Needed to open the animation over other apps") {
                    context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                }
                SwitchRow("Freezing animation", Prefs.coldOn) { Prefs.coldOn = it }
                if (Prefs.coldOn) IntSliderRow("Too cold at or below", Prefs.coldLimit, -10..25, label = { "$it °C" }) { Prefs.coldLimit = it }
                SwitchRow("Overheating animation", Prefs.hotOn) { Prefs.hotOn = it }
                if (Prefs.hotOn) IntSliderRow("Too hot at or above", Prefs.hotLimit, 30..55, label = { "$it °C" }) { Prefs.hotLimit = it }
                IntSliderRow("Stay on screen", Prefs.tempSeconds, 3..30, label = { "$it s" }) { Prefs.tempSeconds = it }
                IntSliderRow("Wait before repeating", Prefs.tempGapMin, 0..60, 5, { "$it min" }) { Prefs.tempGapMin = it }
            }
        }
        item {
            Group {
                ChoiceRow("Designs for", listOf(TempMode.COLD.name to "Cold", TempMode.HOT.name to "Hot"), tab) { tab = it }
            }
        }
        item {
            Surface(shape = RoundedCornerShape(32.dp), color = Color.Black) {
                Box(Modifier.fillMaxWidth().height(330.dp).semantics { contentDescription = "Preview of ${current.name}" }) {
                    TempCanvas(current, Modifier.fillMaxWidth().height(330.dp))
                    Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(current.name, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Button({ play(current) }) { Text("Preview") }
                    }
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ draft = current.copy(id = "my_${System.currentTimeMillis()}", name = "My design").toJson().toString() }, Modifier.weight(1f)) { Text("Build mode") }
                if (custom.any { it.id == current.id }) {
                    FilledTonalButton({ draft = current.toJson().toString() }) { Text("Edit") }
                    FilledTonalButton({
                        Prefs.tempCustom = TempDesigns.encode(custom.filter { it.id != current.id })
                        toast("Deleted")
                    }) { Text("Delete") }
                }
            }
        }
        val all = custom.filter { it.mode == mode } + TempDesigns.presets.filter { it.mode == mode }
        items(all.chunked(3).size) { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val cells = all.chunked(3)[row]
                for (d in cells) Thumb(d, d.id == current.id, Modifier.weight(1f)) { choose(d) }
                repeat(3 - cells.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Thumb(d: TempDesign, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(.65f).clip(shape).background(Color.Black)
                .border(BorderStroke(if (on) 3.dp else 0.dp, if (on) MaterialTheme.colorScheme.primary else Color.Transparent), shape)
                .clickable(onClick = onClick),
        ) { TempCanvas(d, Modifier.fillMaxWidth().aspectRatio(.65f)) }
        Text(d.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BuildMode(d: TempDesign, change: (TempDesign) -> Unit, close: () -> Unit, play: (TempDesign) -> Unit, save: (TempDesign) -> Unit) {
    BackHandler(onBack = close)
    PageList("Build mode", "Make your own temperature design", close) {
        item {
            Surface(shape = RoundedCornerShape(32.dp), color = Color.Black) {
                TempCanvas(d, Modifier.fillMaxWidth().height(300.dp))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ save(d) }, Modifier.weight(1f)) { Text("Save") }
                FilledTonalButton({ play(d) }) { Text("Preview") }
                TextButton(close) { Text("Cancel") }
            }
        }
        item {
            OutlinedTextField(d.name, { change(d.copy(name = it.take(40))) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
        }
        item {
            OutlinedTextField(d.message, { change(d.copy(message = it.take(80))) }, Modifier.fillMaxWidth(), label = { Text("Message on screen") }, singleLine = true)
        }
        item {
            Group("Parts") {
                ChoiceRow("Plays when", listOf(TempMode.COLD.name to "Too cold", TempMode.HOT.name to "Too hot"), d.mode.name) { change(d.copy(mode = TempMode.valueOf(it))) }
                ChoiceRow("Edges", TempEdge.entries.map { it.name to it.label }, d.edge.name) { change(d.copy(edge = TempEdge.valueOf(it))) }
                ChoiceRow("Particles", TempBits.entries.map { it.name to it.label }, d.bits.name) { change(d.copy(bits = TempBits.valueOf(it))) }
                ChoiceRow("Centre", TempCentre.entries.map { it.name to it.label }, d.centre.name) { change(d.copy(centre = TempCentre.valueOf(it))) }
            }
        }
        item {
            Group("Colours") {
                Swatches("Main", d.main) { change(d.copy(main = it)) }
                Swatches("Accent", d.accent) { change(d.copy(accent = it)) }
                Swatches("Background", d.back) { change(d.copy(back = it)) }
            }
        }
        item {
            Group("Feel") {
                SliderRow("Amount", d.amount, .2f..2f, ::percent, instant = true) { change(d.copy(amount = it)) }
                SliderRow("Speed", d.speed, .2f..3f, ::percent, instant = true) { change(d.copy(speed = it)) }
                SliderRow("Size", d.size, .4f..2f, ::percent, instant = true) { change(d.copy(size = it)) }
                SliderRow("Darkness behind", d.dim, 0f..1f, ::percent, instant = true) { change(d.copy(dim = it)) }
            }
        }
    }
}

@Composable
private fun Swatches(title: String, value: Int, pick: (Int) -> Unit) {
    ContentRow {
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in TempDesigns.swatches) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                            .border(if (c == value) 3.dp else 1.dp, if (c == value) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                            .semantics { contentDescription = "$title colour #%06X".format(c and 0xFFFFFF) }
                            .clickable { pick(c) },
                    )
                }
            }
        }
    }
}
