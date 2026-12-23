package com.hypereffects.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.MediaItem
import com.hypereffects.app.core.MediaKind
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.formatSize
import com.hypereffects.app.render.Presets
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
fun AnimationScreen(open: (Page) -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val media by MediaLibrary.items.collectAsState()
    val mine = media.filter { it.kind != MediaKind.SOUND }
    var busy by remember { mutableStateOf(false) }
    var forWireless by rememberSaveable { mutableStateOf(false) }
    val wireless = forWireless && Prefs.separateWireless
    val selected = if (wireless) Prefs.animationWireless else Prefs.animation

    fun choose(ref: String) {
        Prefs.crashCount = 0
        if (wireless) Prefs.animationWireless = ref else Prefs.animation = ref
        if (Prefs.shuffleAnimation) {
            Prefs.shuffleAnimation = false
            toast("Shuffle turned off so ${Presets.nameOf(ref)} always plays")
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val item = MediaLibrary.import(context, uri, wantSound = false)
                choose(item.ref)
                toast("${item.name} will play when you charge")
            } catch (e: IOException) {
                toast(e.message ?: "Couldn't add that file")
            } finally {
                busy = false
            }
        }
    }

    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        Modifier.statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = BarSpace),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        fun full(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }) { content() }
        full("title") { PageTitle("Animation", "Tap to choose, press play to see it full screen", null) }
        full("import") {
            Button(
                { picker.launch(arrayOf("video/*", "image/*", "application/json", "application/zip", "application/octet-stream")) },
                Modifier.fillMaxWidth(), enabled = !busy, contentPadding = PaddingValues(18.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) else Icon(Icons.Rounded.VideoLibrary, null)
                Text(if (busy) "Adding" else "Use my own video or animation", Modifier.padding(start = 10.dp))
            }
        }
        full("options") {
            Group {
                NavRow("Customise look", "Speed, size, colours, text and background", Icons.Rounded.Tune) { open(Page.LOOK) }
                SwitchRow("Shuffle", Prefs.shuffleAnimation, if (Prefs.favourites.isEmpty()) "A different preset each time. Mark favourites to limit it." else "Picks from your ${Prefs.favourites.size} favourites") { Prefs.shuffleAnimation = it }
                SwitchRow("Different one for wireless", Prefs.separateWireless) { Prefs.separateWireless = it; forWireless = it }
                if (Prefs.separateWireless) ChoiceRow("Choosing for", listOf("wired" to "Cable", "wireless" to "Wireless"), if (forWireless) "wireless" else "wired") { forWireless = it == "wireless" }
            }
        }
        if (mine.isNotEmpty()) {
            full("mine") { Header("Yours") }
            items(mine, key = { it.id }) { AnimationCard(it.ref, it.name, "${it.kind.name.lowercase().replaceFirstChar(Char::uppercase)}, ${formatSize(it.size)}", selected == it.ref, it, ::choose) }
        }
        full("presets") { Header("Presets") }
        items(Presets.all, key = { it.id }) { AnimationCard(it.ref, it.name, it.description, selected == it.ref, null, ::choose) }
    }
}

@Composable
private fun Header(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp, top = 8.dp))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AnimationCard(ref: String, name: String, detail: String, selected: Boolean, item: MediaItem?, onChoose: (String) -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)
    val preview = { ChargeHandler.preview(context, ref, withSound = false) }
    Column(
        Modifier.clip(shape)
            .combinedClickable(role = Role.RadioButton, onLongClickLabel = "Preview", onLongClick = preview) { onChoose(ref) }
            .semantics { this.selected = selected; contentDescription = "$name. $detail" },
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(.82f)
                .then(if (selected) Modifier.border(3.dp, scheme.primary, shape).padding(6.dp) else Modifier),
        ) {
            HyperTheme(dark = true) {
                Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(if (selected) 20.dp else 26.dp), color = MaterialTheme.colorScheme.surface) {
                    val preset = Presets.byRef(ref)
                    // Half frame rate keeps a grid of live thumbnails cheap.
                    if (preset != null) PresetCanvas(preset, .72f, startAt = 1.4f, halfRate = true) else AnimationLayer(ref, .72f)
                }
            }
            if (selected) Surface(Modifier.align(Alignment.TopStart).padding(10.dp), shape = CircleShape, color = scheme.primary) {
                Icon(Icons.Rounded.Check, null, Modifier.padding(5.dp).size(18.dp), tint = scheme.onPrimary)
            }
            val fav = ref in Prefs.favourites
            IconButton({ Prefs.favourites = if (fav) Prefs.favourites - ref else Prefs.favourites + ref }, Modifier.align(Alignment.TopEnd)) {
                Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (fav) "Remove $name from favourites" else "Add $name to favourites", tint = Color.White.copy(alpha = if (fav) 1f else .7f))
            }
            Row(Modifier.align(Alignment.BottomEnd)) {
                if (item != null) IconButton({ editing = true }) { Icon(Icons.Rounded.Edit, "Edit $name", tint = Color.White) }
                IconButton(preview) { Icon(Icons.Rounded.PlayArrow, "Preview $name", tint = Color.White) }
            }
        }
        Column(Modifier.padding(8.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (selected) scheme.primary else scheme.onSurface)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (editing && item != null) EditMediaDialog(item) { editing = false }
}

@Composable
fun EditMediaDialog(item: MediaItem, onClose: () -> Unit) {
    var name by remember { mutableStateOf(item.name) }
    val toast = LocalToast.current
    AlertDialog(
        onClose,
        title = { Text("Edit file") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton({ MediaLibrary.delete(item); toast("${item.name} deleted"); onClose() }) {
                    Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error)
                    Text("Delete from HyperEffects", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton({ MediaLibrary.rename(item, name); onClose() }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClose) { Text("Cancel") } },
    )
}

private fun percent(v: Float) = "${(v * 100).toInt()}%"

@Composable
fun LookScreen(back: () -> Unit) {
    val context = LocalContext.current
    PageList("Customise look", Presets.nameOf(Prefs.animation), back) {
        item {
            Button({ ChargeHandler.preview(context, Prefs.animation, withSound = false) }, Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Icon(Icons.Rounded.PlayArrow, null)
                Text("Preview", Modifier.padding(start = 8.dp))
            }
        }
        item {
            Group("Motion") {
                SliderRow("Speed", Prefs.speed, .4f..2.5f, { "%.1f×".format(it) }) { Prefs.speed = it }
                SliderRow("Particles", Prefs.density, .3f..2.5f, ::percent) { Prefs.density = it }
                IntSliderRow("Show for", Prefs.durationSec, 2..60, label = { "$it s" }) { Prefs.durationSec = it }
                SwitchRow("Keep showing until unplugged", Prefs.keepUntilUnplug, "The screen stays on") { Prefs.keepUntilUnplug = it }
                IntSliderRow("Fade in and out", Prefs.fadeMs, 0..1500, 50, { "$it ms" }) { Prefs.fadeMs = it }
                SwitchRow("Save power", Prefs.limitFps, "Draws at about 30 frames per second") { Prefs.limitFps = it }
            }
        }
        item {
            Group("Colour") {
                ChoiceRow("Colours from", listOf("dynamic" to "Wallpaper", "icon" to "App icon", "custom" to "My colour"), Prefs.colorSource, "Used by the app and the presets") { Prefs.colorSource = it }
                if (Prefs.colorSource == "custom") SliderRow("Hue", Prefs.customHue, 0f..360f, { "${it.toInt()}°" }) { Prefs.customHue = it }
            }
        }
        item {
            Group("Layout") {
                SliderRow("Size", Prefs.scale, .6f..1.6f, ::percent) { Prefs.scale = it }
                SliderRow("Distance from the top", Prefs.centerY, .3f..0.7f, ::percent) { Prefs.centerY = it }
                ChoiceRow("Background", listOf("tonal" to "Tinted", "black" to "Black", "glass" to "See-through"), Prefs.backdrop) { Prefs.backdrop = it }
                if (Prefs.backdrop == "glass") {
                    SliderRow("Darken what's behind", Prefs.glassDim, 0f..0.95f, ::percent) { Prefs.glassDim = it }
                    IntSliderRow("Blur what's behind", Prefs.glassBlur, 0..150, 5, { "$it px" }, "Needs Android 12 and window blur support") { Prefs.glassBlur = it }
                }
            }
        }
        item {
            Group("On screen") {
                SwitchRow("Battery percentage", Prefs.showPercent) { Prefs.showPercent = it }
                SwitchRow("Clock and date", Prefs.showClock) { Prefs.showClock = it }
                SwitchRow("Charging speed", Prefs.showSpeed) { Prefs.showSpeed = it }
                SwitchRow("Watts", Prefs.showWatts) { Prefs.showWatts = it }
                SwitchRow("Temperature", Prefs.showTemp) { Prefs.showTemp = it }
                SwitchRow("Time until full", Prefs.showEta) { Prefs.showEta = it }
                SliderRow("Percentage size", Prefs.textScale, .5f..1.6f, ::percent) { Prefs.textScale = it }
                ContentRow {
                    OutlinedTextField(Prefs.message, { Prefs.message = it.take(120) }, label = { Text("Your message") }, placeholder = { Text("Shown under the animation") }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        item {
            Group("Screen") {
                ChoiceRow("Close with", listOf("tap" to "Tap", "double" to "Double tap", "off" to "Back gesture only"), Prefs.dismiss) { Prefs.dismiss = it }
                SwitchRow("Set brightness", Prefs.overrideBrightness, "Only while the animation shows") { Prefs.overrideBrightness = it }
                if (Prefs.overrideBrightness) SliderRow("Brightness", Prefs.brightness, .02f..1f, ::percent) { Prefs.brightness = it }
                SwitchRow("Always upright", Prefs.lockPortrait, "Don't rotate with the phone") { Prefs.lockPortrait = it }
                SwitchRow("Hide the navigation bar", Prefs.hideNavBar, "Android may cover the animation with a note until you tap Got it") { Prefs.hideNavBar = it }
            }
        }
        item {
            Group("Your own files") {
                ChoiceRow("Fit", listOf("crop" to "Fill the screen", "fit" to "Show all of it"), Prefs.videoFit) { Prefs.videoFit = it }
                SwitchRow("Play the video's sound", Prefs.videoSound, "On top of your charging sound") { Prefs.videoSound = it }
            }
        }
    }
}
