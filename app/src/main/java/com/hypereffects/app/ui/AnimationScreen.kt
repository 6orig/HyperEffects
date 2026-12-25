package com.hypereffects.app.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.key
import com.hypereffects.app.render.Preset
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.ui.platform.LocalClipboardManager
import com.hypereffects.app.core.Projects
import com.hypereffects.app.render.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.unit.dp
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.MediaItem
import com.hypereffects.app.core.MediaKind
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.formatSize
import com.hypereffects.app.render.Presets
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.IOException

/** Whether the "Make my own" menu is open. Home opens it too. */
internal val makeRequest = mutableStateOf(false)

@Composable
fun AnimationScreen(open: (Page) -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val media by MediaLibrary.items.collectAsState()
    val mine = media.filter { it.kind != MediaKind.SOUND }
    var busy by remember { mutableStateOf(false) }
    var slot by rememberSaveable { mutableStateOf("wired") }
    var filter by rememberSaveable { mutableStateOf("all") }
    var query by rememberSaveable { mutableStateOf("") }
    var making by makeRequest
    var more by rememberSaveable { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val selected = when (slot) { "wireless" -> Prefs.animationWireless; "low" -> Prefs.animationLow; "night" -> Prefs.animationNight; else -> Prefs.animation }

    fun edit(p: Project) {
        if (Projects.byId(p.id) !== p) Projects.save(p)
        Prefs.editing = p.id
        open(Page.EDITOR)
    }

    fun take(text: String?) {
        val p = Projects.fromText(text.orEmpty())
        if (p == null) toast("That isn't a HyperEffects animation") else edit(p)
    }

    fun choose(ref: String) {
        Prefs.crashCount = 0
        when (slot) { "wireless" -> Prefs.animationWireless = ref; "low" -> Prefs.animationLow = ref; "night" -> Prefs.animationNight = ref; else -> Prefs.animation = ref }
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

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            take(withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() })
        }
    }
    if (making) PickDialog("Make my own", listOf("Blank page", "Surprise me", "Open a saved animation file", "Paste an animation from text"), { making = false }) {
        making = false
        when (it) {
            0 -> edit(Editor.blank())
            1 -> edit(Editor.mix())
            2 -> opener.launch(arrayOf("application/json", "text/*", "application/octet-stream"))
            else -> take(clipboard.getText()?.text)
        }
    }
    val q = query.trim()
    // One card per preset. Its designs that fit the search are the ones offered first.
    val topic = Presets.topics.firstOrNull { it.id == filter }
    val found = Presets.families.mapNotNull { family ->
        val fits = family.filter {
            (it.name.contains(q, true) || it.description.contains(q, true)) && when {
                filter == "fav" -> it.ref in Prefs.favourites
                topic != null -> Presets.inTopic(it, family[0], topic)
                else -> true
            }
        }
        if (fits.isEmpty()) null else family to fits[0]
    }
    val made = Projects.list.filter { it.name.contains(q, true) && (filter == "all" || filter == "fav" && Projects.ref(it) in Prefs.favourites) }

    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        Modifier.statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = BarSpace),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        fun full(key: String, content: @Composable () -> Unit) = item(key, span = { GridItemSpan(maxLineSpan) }) { content() }
        full("title") { PageTitle("Animation", "Tap to choose. 1, 2 and 3 are different designs.", null) }
        full("import") {
            Button(
                { picker.launch(arrayOf("video/*", "image/*", "application/json", "application/zip", "application/octet-stream")) },
                Modifier.fillMaxWidth(), enabled = !busy, contentPadding = PaddingValues(18.dp),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) else Icon(Icons.Rounded.VideoLibrary, null)
                Text(if (busy) "Adding" else "Use my own video or animation", Modifier.padding(start = 10.dp))
            }
        }
        full("make") {
            FilledTonalButton({ making = true }, Modifier.fillMaxWidth(), contentPadding = PaddingValues(18.dp)) {
                Icon(Icons.Rounded.Brush, null)
                Text("Make my own", Modifier.padding(start = 10.dp))
            }
        }
        full("options") {
            Group {
                NavRow("Customise look", "Motion blur, background, colours, size and text", Icons.Rounded.Tune) { open(Page.LOOK) }
                val ways = listOfNotNull("shuffled".takeIf { Prefs.shuffleAnimation }, "changing designs".takeIf { Prefs.shuffleDesigns }, "wireless".takeIf { Prefs.separateWireless }, "low battery".takeIf { Prefs.animationLow.isNotEmpty() }, "night".takeIf { Prefs.animationNight.isNotEmpty() })
                FoldRow("Shuffle and special times", if (ways.isEmpty()) "One animation, every time" else ways.joinToString(", ").replaceFirstChar(Char::uppercase), Icons.Rounded.Shuffle, more) { more = !more }
                if (more) {
                    SwitchRow("Shuffle", Prefs.shuffleAnimation, if (Prefs.favourites.isEmpty()) "A different preset each time. Mark favourites to limit it." else "Picks from your ${Prefs.favourites.size} favourites") { Prefs.shuffleAnimation = it }
                    SwitchRow("Change the design each time", Prefs.shuffleDesigns, "Keeps your preset and takes one of its three designs") { Prefs.shuffleDesigns = it }
                    SwitchRow("Different one for wireless", Prefs.separateWireless) { Prefs.separateWireless = it; slot = if (it) "wireless" else "wired" }
                    SwitchRow("Different one on a low battery", Prefs.animationLow.isNotEmpty()) { Prefs.animationLow = if (it) Prefs.animation else ""; slot = if (it) "low" else "wired" }
                    if (Prefs.animationLow.isNotEmpty()) IntSliderRow("Low means up to", Prefs.lowLevel, 5..50, 5, { "$it%" }) { Prefs.lowLevel = it }
                    SwitchRow("Different one at night", Prefs.animationNight.isNotEmpty()) { Prefs.animationNight = if (it) Prefs.animation else ""; slot = if (it) "night" else "wired" }
                    if (Prefs.animationNight.isNotEmpty()) {
                        IntSliderRow("Night starts", Prefs.nightStart, 0..23, label = { "%02d:00".format(it) }) { Prefs.nightStart = it }
                        IntSliderRow("Night ends", Prefs.nightEnd, 0..23, label = { "%02d:00".format(it) }) { Prefs.nightEnd = it }
                    }
                }
                val slots = listOfNotNull("wired" to "Usual", ("wireless" to "Wireless").takeIf { Prefs.separateWireless }, ("low" to "Low battery").takeIf { Prefs.animationLow.isNotEmpty() }, ("night" to "Night").takeIf { Prefs.animationNight.isNotEmpty() })
                if (slots.size > 1) ChoiceRow("Choosing for", slots, slot) { slot = it }
            }
        }
        if (mine.isNotEmpty()) {
            full("mine") { Header("Yours") }
            items(mine, key = { it.id }) { AnimationCard(it.ref, it.name, "${it.kind.name.lowercase().replaceFirstChar(Char::uppercase)}, ${formatSize(it.size)}", selected == it.ref, it, ::choose) }
        }
        if (made.isNotEmpty()) {
            full("made") { Header("Made by you") }
            items(made, key = { "mine-" + it.id }) { p -> AnimationCard(Projects.ref(p), p.name, p.about.ifBlank { "${p.layers.size} layers" }, selected == Projects.ref(p), null, ::choose) { edit(p) } }
        }
        full("presets") { Header("Presets") }
        full("find") {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search ${Presets.all.size} designs") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true, shape = CircleShape)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((id, name) in listOf("all" to "All", "fav" to "Favourites") + Presets.topics.map { it.id to it.name }) FilterChip(filter == id, { filter = id }, { Text(name) }, shape = CircleShape)
                }
            }
        }
        if (found.isEmpty()) full("none") { Text(if (filter == "fav" && q.isEmpty()) "Tap the heart on an animation to keep it here" else "Nothing matches", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(found, key = { it.first[0].id }) { (family, first) ->
            // The chosen design shows by itself, then the one that was looked at last.
            var shown by rememberSaveable(first.id, filter, q) { mutableStateOf((family.firstOrNull { it.ref == selected && q.isEmpty() && filter != "fav" } ?: first).id) }
            val p = family.firstOrNull { it.id == shown } ?: first
            AnimationCard(p.ref, p.name, p.description, selected == p.ref, null, ::choose, family, {
                shown = it.id
                // Looking through the designs of the preset in use changes it straight away.
                if (family.any { d -> d.ref == selected }) choose(it.ref)
            }) { edit(Projects.copyOf(p)) }
        }
    }
}

@Composable
private fun Header(text: String) = Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp, top = 8.dp))

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AnimationCard(ref: String, name: String, detail: String, selected: Boolean, item: MediaItem?, onChoose: (String) -> Unit, designs: List<Preset> = emptyList(), onDesign: (Preset) -> Unit = {}, onEdit: (() -> Unit)? = null) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)
    val preview = { ChargeHandler.preview(context, ref, withSound = false) }
    val touch = remember { MutableInteractionSource() }
    // The frame grows around the picture as it's chosen.
    val on by animateFloatAsState(if (selected) 1f else 0f, spring(.6f, 380f), label = "selected")
    val frame = 6.dp * on.coerceAtLeast(0f)
    Column(
        Modifier.appear().pressBounce(touch).clip(shape)
            .combinedClickable(touch, LocalIndication.current, role = Role.RadioButton, onLongClickLabel = "Preview", onLongClick = preview) { onChoose(ref) }
            .semantics { this.selected = selected; contentDescription = "$name. $detail" },
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(.82f)
                .then(if (on > .02f) Modifier.border(3.dp * on.coerceIn(0f, 1f), scheme.primary, shape).padding(frame) else Modifier),
        ) {
            HyperTheme(dark = true) {
                Surface(Modifier.fillMaxSize(), shape = RoundedCornerShape(26.dp - frame), color = MaterialTheme.colorScheme.surface) {
                    Box(Modifier.fillMaxSize().previewBackdrop())
                    val preset = Presets.byRef(ref)
                    // Thumbnails start one after another once the page has slid in, so the slide stays smooth.
                    var live by remember { mutableStateOf(false) }
                    LaunchedEffect(Unit) {
                        if (!live) delay(if (preset != null) 320L + (preset.id.hashCode() and 7) * 60 else 320L)
                        live = true
                    }
                    val seen by animateFloatAsState(if (live) 1f else 0f, tween(260), label = "thumbnail")
                    if (live) Box(Modifier.graphicsLayer { alpha = seen; scaleX = .9f + .1f * seen; scaleY = scaleX }) {
                        // Half frame rate keeps a grid of live thumbnails cheap.
                        if (preset != null) key(ref) { PresetCanvas(preset, .72f, startAt = 1.4f, halfRate = true, detail = .6f, centred = true) } else AnimationLayer(ref, .72f, centred = true)
                    }
                }
            }
            if (on > .02f) Surface(
                Modifier.align(Alignment.TopStart).padding(10.dp).graphicsLayer { scaleX = on; scaleY = on; rotationZ = (1 - on) * -90 },
                shape = CircleShape, color = scheme.primary,
            ) { Icon(Icons.Rounded.Check, null, Modifier.padding(5.dp).size(18.dp), tint = scheme.onPrimary) }
            val fav = ref in Prefs.favourites
            val beat by animateFloatAsState(if (fav) 1.15f else 1f, spring(.3f, 500f), label = "favourite")
            IconButton({ Prefs.favourites = if (fav) Prefs.favourites - ref else Prefs.favourites + ref }, Modifier.align(Alignment.TopEnd).graphicsLayer { scaleX = beat; scaleY = beat }) {
                Icon(if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (fav) "Remove $name from favourites" else "Add $name to favourites", tint = Color.White.copy(alpha = if (fav) 1f else .7f))
            }
            Row(Modifier.align(Alignment.BottomEnd)) {
                if (onEdit != null) IconButton(onEdit) { Icon(Icons.Rounded.Brush, if (ref.startsWith("preset:")) "Make your own $name" else "Edit $name", tint = Color.White) }
                if (item != null) IconButton({ editing = true }) { Icon(Icons.Rounded.Edit, "Edit $name", tint = Color.White) }
                IconButton(preview) { Icon(Icons.Rounded.PlayArrow, "Preview $name", tint = Color.White) }
            }
        }
        if (designs.size > 1) Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            designs.forEachIndexed { i, d ->
                val here = d.ref == ref
                Surface(
                    { onDesign(d) }, Modifier.weight(1f).heightIn(min = 40.dp).semantics { this.selected = here; contentDescription = "Design ${i + 1} of ${designs[0].name}, ${d.name}" },
                    shape = RoundedCornerShape(if (here) 20.dp else 10.dp), color = if (here) scheme.primaryContainer else scheme.surfaceContainerHigh,
                ) { Box(contentAlignment = Alignment.Center) { Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = if (here) scheme.onPrimaryContainer else scheme.onSurfaceVariant) } }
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

internal fun percent(v: Float) = "${(v * 100).toInt()}%"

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
                SliderRow("Motion blur", Prefs.motionBlur, 0f..1f, { if (it < .01f) "Off" else percent(it) }, "How far moving light smears") { Prefs.motionBlur = it }
                SwitchRow("Plug-in burst", Prefs.opening, "Light shoots up from the charging port at the start") { Prefs.opening = it }
                IntSliderRow("Fade in and out", Prefs.fadeMs, 0..1500, 50, { "$it ms" }) { Prefs.fadeMs = it }
                SwitchRow("Highest refresh rate", Prefs.fastest, "90, 120 or more frames per second where the screen can") { Prefs.fastest = it }
                SwitchRow("Save power", Prefs.limitFps, "Draws at about 30 frames per second") { Prefs.limitFps = it }
            }
        }
        item {
            Group("Background") {
                ChoiceRow("What's behind the animation", listOf("glass" to "See-through", "tonal" to "Tinted", "black" to "Black"), Prefs.backdrop, "The animation itself always stays solid") { Prefs.backdrop = it }
                if (Prefs.backdrop == "glass") {
                    IntSliderRow("Blur", Prefs.glassBlur, 0..200, 5, { if (it == 0) "Off" else "$it px" }, "Uses Android's own blur, or root where the phone has none") { Prefs.glassBlur = it }
                    SliderRow("Darken", Prefs.glassDim, 0f..0.95f, ::percent) { Prefs.glassDim = it }
                }
            }
        }
        item {
            Group("Colour") {
                SliderRow("Strength", Prefs.vivid, 0f..1f, ::percent, "From soft Material You tones to vivid light") { Prefs.vivid = it }
                ColourRows()
            }
        }
        item {
            Group("Layout") {
                SizeRow()
                ContentRow {
                    PlacePicker(Prefs.animX, Prefs.animY, "animation", { x, y -> Prefs.animX = x; Prefs.animY = y }) {
                        AnimationLayer(Prefs.animation, .72f, startAt = 1.4f)
                    }
                }
                PlaceRow("X: left to right", Prefs.animX) { Prefs.animX = it }
                PlaceRow("Y: top to bottom", Prefs.animY) { Prefs.animY = it }
            }
        }
        item {
            Group("On screen") {
                SwitchRow("Battery percentage", Prefs.showPercent) { Prefs.showPercent = it }
                SwitchRow("Clock", Prefs.showClock) { Prefs.showClock = it }
                if (Prefs.showClock) SwitchRow("Date", Prefs.showDate) { Prefs.showDate = it }
                if (Prefs.showClock) ChoiceRow("Clock style", listOf("auto" to "Like the phone", "12" to "12-hour", "24" to "24-hour"), Prefs.clockStyle) { Prefs.clockStyle = it }
                SwitchRow("Charging speed", Prefs.showSpeed) { Prefs.showSpeed = it }
                SwitchRow("Watts", Prefs.showWatts) { Prefs.showWatts = it }
                SwitchRow("Amps", Prefs.showAmps) { Prefs.showAmps = it }
                SwitchRow("Volts", Prefs.showVolts) { Prefs.showVolts = it }
                SwitchRow("Kind of charger", Prefs.showPlug) { Prefs.showPlug = it }
                SwitchRow("Temperature", Prefs.showTemp) { Prefs.showTemp = it }
                SwitchRow("Time until full", Prefs.showEta) { Prefs.showEta = it }
                SliderRow("Percentage size", Prefs.textScale, .5f..1.6f, ::percent) { Prefs.textScale = it }
                ChoiceRow("Percentage font", NumberFonts, Prefs.numberFont) { Prefs.numberFont = it }
                ChoiceRow("Percentage colour", listOf("white" to "White", "theme" to "Theme", "level" to "By battery"), Prefs.numberColour) { Prefs.numberColour = it }
                SwitchRow("Heavy percentage", Prefs.numberBold) { Prefs.numberBold = it }
                SwitchRow("Percent sign", Prefs.numberSign) { Prefs.numberSign = it }
                SwitchRow("Count up at the start", Prefs.countUp) { Prefs.countUp = it }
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
