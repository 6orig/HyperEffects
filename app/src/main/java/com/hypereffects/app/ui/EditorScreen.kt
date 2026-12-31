package com.hypereffects.app.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Battery5Bar
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Projects
import com.hypereffects.app.render.Control
import com.hypereffects.app.render.Frame
import com.hypereffects.app.render.Island
import com.hypereffects.app.render.Outlines
import com.hypereffects.app.render.Palette
import com.hypereffects.app.render.Project
import com.hypereffects.app.render.Studio
import com.hypereffects.app.render.Presets
import com.hypereffects.app.render.StudioRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** A question asked in a small window. */
internal class Ask(val title: String, val start: String, val number: Boolean = false, val detail: String? = null, val done: (String) -> Unit)

private const val FULL = "${Projects.MAX_LAYERS} layers is the most an animation can have"

@Composable
fun EditorScreen(back: () -> Unit) {
    val first = remember { Projects.byId(Prefs.editing) }
    if (first == null) {
        LaunchedEffect(Unit) { back() }
        return
    }
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val e = remember { Editor(first) }
    val palette = rememberPalette()
    var ask by remember { mutableStateOf<Ask?>(null) }
    var adding by remember { mutableStateOf(false) }
    var borrowing by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val gone = remember { booleanArrayOf(false) }

    // Saved a moment after each change, and again on the way out.
    fun save() { if (!gone[0] && e.project !== Projects.byId(e.project.id)) Projects.save(e.project) }
    LaunchedEffect(e.project) { delay(500); save() }
    DisposableEffect(Unit) { onDispose { save() } }

    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { toast(if (write(context, uri, Projects.toJson(e.project).toString(1).toByteArray())) "Saved to your phone" else "Couldn't write the file") }
    }
    val picture = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) scope.launch {
            val png = withContext(Dispatchers.Default) { runCatching { png(e.shown, palette, e.time, e.level) }.getOrNull() }
            toast(
                when {
                    png == null -> "This one can only be drawn on screen. Take a screenshot instead."
                    write(context, uri, png) -> "Picture saved"
                    else -> "Couldn't write the picture"
                },
            )
        }
    }

    fun act(what: String) {
        when (what) {
            "Rename" -> ask = Ask("Name of this animation", e.project.name) { if (it.isNotBlank()) e.title(it) }
            "Use it when charging" -> {
                save()
                Prefs.animation = Projects.ref(e.project)
                Prefs.shuffleAnimation = false
                Prefs.crashCount = 0
                toast("${e.project.name} will play when you charge")
            }
            "Save a copy" -> { Projects.save(e.project.copy(id = Projects.newId(), name = "${e.project.name} copy".take(40))); toast("Copy saved under Made by you") }
            "Copy as text" -> { clipboard.setText(AnnotatedString(Projects.toJson(e.project).toString())); toast("Copied. Paste it into HyperEffects on another phone.") }
            "Share" -> context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Projects.toJson(e.project).toString()), "Share ${e.project.name}"))
            "Save as a file" -> export.launch("${e.project.name}.json")
            "Save a picture" -> picture.launch("${e.project.name}.png")
            "Surprise me" -> { e.surprise(); e.time = 0f }
            "Start over" -> e.startOver()
            "Delete" -> deleting = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        val wide = maxWidth > maxHeight
        // With the keyboard up there's no room for the preview.
        val short = maxHeight < 440.dp
        val top: @Composable () -> Unit = { TopRow(e, back, ::act) { save(); ChargeHandler.preview(context, Projects.ref(e.project), withSound = false) } }
        val panel: @Composable (Modifier) -> Unit = { m -> Panel(e, palette, { ask = it }, { adding = true }, { borrowing = true }, m) }
        if (wide) Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) { top(); Stage(e, palette, Modifier.weight(1f).fillMaxWidth()); Transport(e) }
            panel(Modifier.weight(1f).fillMaxHeight())
        } else Column(Modifier.fillMaxSize()) {
            top()
            if (!short) { Stage(e, palette, Modifier.weight(.48f).fillMaxWidth()); Transport(e) }
            panel(Modifier.weight(.52f))
        }
    }

    ask?.let { a -> AskDialog(a) { ask = null } }
    if (adding) PickDialog("Add a layer", Studio.starts.map { it.name }, { adding = false }) { i ->
        if (!e.add(Studio.starts[i].name, Studio.starts[i].v)) toast(FULL)
        adding = false
    }
    if (borrowing) {
        val all = remember { (Projects.list + Presets.all.mapNotNull { it.project }).filter { it.id != e.project.id }.flatMap { p -> p.layers.map { p.name to it } } }
        PickDialog("Borrow a layer", all.map { "${it.second.name}, from ${it.first}" }, { borrowing = false }) { i ->
            if (!e.add(all[i].second.name, all[i].second.v)) toast(FULL)
            borrowing = false
        }
    }
    if (deleting) AlertDialog(
        { deleting = false }, title = { Text("Delete ${e.project.name}?") }, text = { Text("This can't be undone.") },
        confirmButton = { TextButton({ gone[0] = true; Projects.delete(e.project); back() }) { Text("Delete") } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } },
    )
}

private suspend fun write(context: Context, uri: Uri, bytes: ByteArray) = withContext(Dispatchers.IO) {
    runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) } }.isSuccess
}

/** The moment on screen as a see-through picture. Throws for built-in animations that need the graphics chip. */
private fun png(p: Project, palette: Palette, time: Float, level: Float): ByteArray {
    val b = Bitmap.createBitmap(1080, 2160, Bitmap.Config.ARGB_8888)
    val f = Frame(palette)
    f.w = 1080f
    f.h = 2160f
    f.t = time
    f.level = level
    f.shutter = Prefs.motionBlur * .1f
    f.scale = Prefs.scale
    f.centerX = Prefs.centerX
    f.centerY = Prefs.centerY
    StudioRenderer(p).render(android.graphics.Canvas(b), f)
    return java.io.ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}

@Composable
private fun TopRow(e: Editor, back: () -> Unit, act: (String) -> Unit, play: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text(e.project.name, Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = "Rename") { act("Rename") }.padding(8.dp), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        IconButton({ e.undo() }, enabled = e.canUndo) { Icon(Icons.AutoMirrored.Rounded.Undo, "Undo") }
        IconButton({ e.redo() }, enabled = e.canRedo) { Icon(Icons.AutoMirrored.Rounded.Redo, "Redo") }
        IconButton(play) { Icon(Icons.Rounded.Fullscreen, "Play full screen") }
        Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
            DropdownMenu(menu, { menu = false }) {
                for (item in listOf("Use it when charging", "Save a copy", "Rename", "-", "Share", "Copy as text", "Save as a file", "Save a picture", "-", "Surprise me", "Start over", "Delete")) {
                    if (item == "-") HorizontalDivider() else DropdownMenuItem({ Text(item) }, { menu = false; act(item) })
                }
            }
        }
    }
}

/** The preview. One finger moves the chosen layer, two resize and turn it, a tap pauses. */
@Composable
private fun Stage(e: Editor, palette: Palette, modifier: Modifier) {
    val renderer = remember { StudioRenderer(e.shown) }
    val frame = remember { Frame(palette) }
    LaunchedEffect(e.playing) {
        var last = 0L
        while (e.playing) withFrameNanos { now ->
            if (last != 0L) e.time += ((now - last) / 1e9f).coerceAtMost(.1f) * e.rate
            if (e.time > if (e.loop) 6f else 600f) e.time = 0f
            last = now
        }
    }
    HyperTheme(dark = true) {
        Box(
            modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface)
                .then(
                    when (e.behind) {
                        "dark" -> Modifier.background(Color.Black)
                        "light" -> Modifier.background(Brush.verticalGradient(listOf(Color(0xFFE6E4EC), Color(0xFFBFC4D6))))
                        else -> Modifier.previewBackdrop()
                    },
                )
                .pointerInput(Unit) { detectTransformGestures { _, pan, zoom, turn -> frame.w = size.width.toFloat(); frame.h = size.height.toFloat(); e.gesture(pan.x / frame.spanX, pan.y / frame.spanY, zoom, turn) } }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { e.time = 0f }, onTap = { e.playing = !e.playing }) }
                .semantics { contentDescription = "Preview of ${e.project.name}" },
        ) {
            val shutter = Prefs.motionBlur * .1f
            val centerX = Prefs.centerX
            val centerY = Prefs.centerY
            Canvas(Modifier.fillMaxSize()) {
                renderer.project = e.shown
                frame.palette = palette
                frame.w = size.width
                frame.h = size.height
                frame.t = e.time
                frame.level = e.level
                frame.shutter = shutter
                frame.centerX = centerX
                frame.centerY = centerY
                drawIntoCanvas { renderer.render(it.nativeCanvas, frame) }
                if (e.guides) {
                    val strong = Color.White.copy(alpha = .4f)
                    val faint = Color.White.copy(alpha = .16f)
                    drawLine(strong, Offset(frame.cx, 0f), Offset(frame.cx, size.height))
                    drawLine(strong, Offset(0f, frame.cy), Offset(size.width, frame.cy))
                    for (i in listOf(-1, 1)) {
                        val x = frame.cx + i * size.width / 4
                        val y = frame.cy + i * size.height / 4
                        drawLine(faint, Offset(x, 0f), Offset(x, size.height))
                        drawLine(faint, Offset(0f, y), Offset(size.width, y))
                    }
                    drawCircle(strong, frame.r, Offset(frame.cx, frame.cy), style = Stroke(1.dp.toPx()))
                }
            }
            SceneNumber(e.project, (e.level * 100).roundToInt(), 1f)
            if (!e.playing) Icon(Icons.Rounded.Pause, "Paused", Modifier.align(Alignment.TopEnd).padding(14.dp), tint = Color.White.copy(alpha = .7f))
        }
    }
}

@Composable
private fun Transport(e: Editor) {
    var menu by remember { mutableStateOf(false) }
    // Four times a second is enough for a clock, and keeps the row from redrawing with every frame.
    val at by remember { derivedStateOf { (e.time * 4).toInt() / 4f } }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ e.playing = !e.playing }) { Icon(if (e.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (e.playing) "Pause" else "Play") }
        IconButton({ e.time = 0f }) { Icon(Icons.Rounded.Replay, "Play from the start") }
        Text("%.1f s".format(at), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(48.dp))
        Slider(e.level, { e.level = it }, Modifier.weight(1f).semantics { contentDescription = "Battery level in the preview"; stateDescription = "${(e.level * 100).roundToInt()}%" })
        Text("${(e.level * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 8.dp))
        Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Preview options") }
            DropdownMenu(menu, { menu = false }) {
                Column(Modifier.width(280.dp).padding(horizontal = 12.dp)) {
                    val rates = listOf(.1f to "0.1×", .25f to "0.25×", .5f to "0.5×", 1f to "1×", 2f to "2×")
                    Chips("Speed", rates.map { it.second to it.second }, { id -> rates.first { it.second == id }.first == e.rate }) { id -> e.rate = rates.first { it.second == id }.first }
                    Chips("Behind it", listOf("theme" to "Wallpaper", "dark" to "Black", "light" to "Light"), { it == e.behind }) { e.behind = it }
                    Chips("Help", listOf("loop" to "Repeat 6 s", "guides" to "Guides", "snap" to "Snap", "step" to "Next frame"), { it == "loop" && e.loop || it == "guides" && e.guides || it == "snap" && e.snap }) {
                        when (it) {
                            "loop" -> e.loop = !e.loop
                            "guides" -> e.guides = !e.guides
                            "snap" -> e.snap = !e.snap
                            else -> { e.playing = false; e.time += 1 / 30f }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(title: String, options: List<Pair<String, String>>, on: (String) -> Boolean, pick: (String) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { for ((id, name) in options) FilterChip(on(id), { pick(id) }, { Text(name) }, shape = CircleShape) }
}

internal const val FIND = "Find"

@Composable
private fun Panel(e: Editor, palette: Palette, ask: (Ask) -> Unit, add: () -> Unit, borrow: () -> Unit, modifier: Modifier) {
    val toast = LocalToast.current
    val layer = e.layer
    val of = if (layer == null) Studio.scene else Studio.layer
    var layerGroup by remember { mutableStateOf("Shape") }
    var sceneGroup by remember { mutableStateOf("Scene") }
    var query by remember { mutableStateOf("") }
    var every by remember { mutableStateOf(false) }
    val now = if (layer == null) sceneGroup else layerGroup
    Column(modifier) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            item("add") { FilterChip(false, add, { Text("Layer") }, leadingIcon = { Icon(Icons.Rounded.Add, "Add") }, shape = CircleShape) }
            item("scene") { FilterChip(layer == null, { e.select(0) }, { Text("Scene") }, shape = CircleShape) }
            // Front to back, the way layers are stacked.
            items(e.project.layers.reversed(), key = { it.id }) { l ->
                var menu by remember { mutableStateOf(false) }
                val on = l.id == e.selected
                Box {
                    FilterChip(
                        on, { if (on) menu = true else e.select(l.id) }, { Text(l.name, maxLines = 1) }, shape = CircleShape,
                        leadingIcon = if (l.hidden || l.locked) ({ Icon(if (l.hidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Lock, if (l.hidden) "Hidden" else "Locked", Modifier.size(18.dp)) }) else null,
                        trailingIcon = if (on) ({ Icon(Icons.Rounded.MoreVert, "Layer options", Modifier.size(18.dp)) }) else null,
                    )
                    LayerMenu(e, menu, { menu = false }, ask, toast)
                }
            }
            item("borrow") { TextButton(borrow) { Text("Borrow a layer") } }
            if (Editor.clip != null) item("paste") { TextButton({ Editor.clip?.let { if (!e.add(it.name, it.v)) toast(FULL) } }) { Text("Paste layer") } }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            items(of.groups + FIND, key = { it }) { g ->
                val on = g == now
                TextButton({ if (layer == null) sceneGroup = g else layerGroup = g }, Modifier.semantics { selected = on }) {
                    if (g == FIND) Icon(Icons.Rounded.Search, null, Modifier.padding(end = 4.dp).size(18.dp))
                    Text(g, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, style = if (on) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall)
                }
            }
        }
        val list = rememberLazyListState()
        LaunchedEffect(now, e.selected) { list.scrollToItem(0) }
        val v = e.values
        val q = query.trim()
        val controls = of.all.filter { c ->
            if (now == FIND) q.isNotEmpty() && (c.title.contains(q, true) || c.group.contains(q, true) || c.options.any { it.second.contains(q, true) })
            else c.group == now && (every || Studio.matters(c.key, v))
        }
        val left = if (now == FIND) 0 else of.all.count { it.group == now } - controls.size
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (layer?.locked == true) {
                item { InfoRow("This layer is locked", "Unlock it to change it") { TextButton({ e.lock() }) { Text("Unlock") } } }
                return@LazyColumn
            }
            if (now == FIND) item("find") { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text("Find a control") }, singleLine = true) }
            if (layer != null && (now == "Paint" || now == "Colour")) item("looks") { Readies("Ready-made looks", Studio.looks) { e.look(it) } }
            if (layer != null && now == "Move") item("moves") { Readies("Ready-made moves", Studio.moves) { e.move(it); e.time = 0f } }
            items(controls, key = { it.key }) { c -> ControlRow(c, e.values[c.key], { e.set(c.key, it) }, { e.reset(c.key) }, ask) }
            if (now != FIND) item("tools") {
                ContentRow {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ e.randomise(now) }) { Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp)); Text("Shuffle", Modifier.padding(start = 6.dp)) }
                        TextButton({ e.resetGroup(now) }) { Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp)); Text("Reset", Modifier.padding(start = 6.dp)) }
                        if (now == "Colour") TextButton({ e.swapColours() }) { Text("Swap") }
                        if (now == "Place") TextButton({ e.centre() }) { Text("Centre") }
                        if (now == "Place") TextButton({ e.turnBy(90f) }) { Text("+90°") }
                        if (now == "Move") TextButton({ e.reverse() }) { Text("Reverse") }
                    }
                }
            }
            if (left > 0 || every) item("all") { SwitchRow("Show every control", every, if (every) "Some do nothing until another one is on" else "$left more do nothing until another one is on") { every = it } }
        }
    }
}

@Composable
private fun LayerMenu(e: Editor, open: Boolean, close: () -> Unit, ask: (Ask) -> Unit, toast: (String) -> Unit) {
    val l = e.layer ?: return
    val items = listOf<Pair<String, () -> Unit>>(
        "Rename" to { ask(Ask("Name of this layer", l.name) { if (it.isNotBlank()) e.rename(it) }) },
        "Duplicate" to { if (!e.duplicate()) toast(FULL) },
        "Copy" to { Editor.clip = l; toast("Copied. You can paste it into any animation.") },
        (if (l.hidden) "Show" else "Hide") to { e.hide() },
        (if (l.locked) "Unlock" else "Lock") to { e.lock() },
        (if (e.solo) "Show every layer" else "Show only this layer") to { e.solo = !e.solo },
        "Bring forward" to { e.shift(1) },
        "Send backward" to { e.shift(-1) },
        "Bring to front" to { e.shift(99) },
        "Send to back" to { e.shift(-99) },
        "Delete layer" to { e.remove() },
    )
    DropdownMenu(open, close) { for ((name, f) in items) DropdownMenuItem({ Text(name) }, { close(); f() }) }
}

@Composable
private fun Readies(title: String, list: List<Studio.Ready>, pick: (Studio.Ready) -> Unit) = ContentRow {
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(list, key = { it.name }) { FilterChip(false, { pick(it) }, { Text(it.name) }, shape = CircleShape) } }
    }
}

/** How a control's value reads. */
fun Control.show(x: Float): String = when (unit) {
    "%" -> "${(x * 100).roundToInt()}%"
    "l" -> "${x.roundToInt()}%"
    "n" -> "${x.roundToInt()}"
    "°" -> "${x.roundToInt()}°"
    "s" -> "%.2f s".format(x)
    "dp", "sp" -> if (max > 10) "${x.roundToInt()} $unit" else "%.1f %s".format(x, unit)
    else -> "%.2f".format(x) + unit
}

@Composable
internal fun ControlRow(c: Control, x: Any, set: (Any) -> Unit, reset: () -> Unit, ask: (Ask) -> Unit) {
    when {
        x is Boolean -> SwitchRow(c.title, x, c.detail) { set(it) }
        x is Float -> ContentRow {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.title, style = MaterialTheme.typography.bodyLarge)
                        if (c.detail != null) Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (x != c.default) IconButton(reset, Modifier.size(36.dp)) { Icon(Icons.Rounded.RestartAlt, "Reset ${c.title}", Modifier.size(18.dp)) }
                    val by = if (c.unit == "%") 100f else 1f
                    // A long slider can't be set to the last unit by hand.
                    val fine = c.unit == "n" && c.max - c.min > 200
                    if (fine) StepButton(Icons.Rounded.Remove, "${c.title}, one less") { d -> set((x - d).coerceIn(c.min, c.max)) }
                    TextButton({
                        val start = if (c.unit in setOf("%", "n", "l", "°", "dp", "sp")) "${(x * by).roundToInt()}" else "%.2f".format(Locale.US, x)
                        ask(Ask(c.title, start, true, "From ${c.show(c.min)} to ${c.show(c.max)}") { s -> s.replace(',', '.').replace('−', '-').toFloatOrNull()?.let { set((it / by).coerceIn(c.min, c.max)) } })
                    }) { Text(c.show(x)) }
                    if (fine) StepButton(Icons.Rounded.Add, "${c.title}, one more") { d -> set((x + d).coerceIn(c.min, c.max)) }
                }
                Slider(
                    x, { n ->
                        // Two-way sliders rest at zero, which is hard to hit by hand.
                        val rest = if (c.min < 0 && abs(n) < (c.max - c.min) * .012f) 0f else n
                        set(if (c.unit == "n") rest.roundToInt().toFloat() else rest)
                    },
                    valueRange = c.min..c.max, modifier = Modifier.semantics { contentDescription = c.title; stateDescription = c.show(x) },
                )
            }
        }
        c.options === Studio.shapes || c.options === Island.icons -> ShapeRow(c.title, c.options, x as String, set)
        c.options.isEmpty() -> ContentRow { OutlinedTextField(x as String, { set(it) }, Modifier.fillMaxWidth(), label = { Text(c.title) }, supportingText = { c.detail?.let { Text(it) } }, singleLine = true) }
        else -> ChoiceRow(c.title, c.options, x as String, c.detail) { set(it) }
    }
}

/** Steps by one, and by ten once it has been held for a moment. */
@Composable
internal fun StepButton(icon: ImageVector, label: String, step: (Float) -> Unit) {
    val now by rememberUpdatedState(step)
    val touch = remember { MutableInteractionSource() }
    val held by touch.collectIsPressedAsState()
    // Holding moves on by itself; a plain tap is the click below.
    val ran = remember { booleanArrayOf(false) }
    LaunchedEffect(held) {
        if (!held) return@LaunchedEffect
        ran[0] = false
        delay(420)
        ran[0] = true
        var n = 0
        while (true) { now(if (n++ > 14) 10f else 1f); delay(60) }
    }
    IconButton({ if (!ran[0]) now(1f) }, Modifier.size(36.dp), interactionSource = touch) { Icon(icon, label, Modifier.size(20.dp)) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShapeRow(title: String, options: List<Pair<String, String>>, value: String, pick: (String) -> Unit) = ContentRow {
    Column {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(options.first { it.first == value }.second, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((id, name) in options) {
                val on = id == value
                val ink = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable(role = Role.RadioButton) { pick(id) }.semantics { contentDescription = name; selected = on }.padding(11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when (id) {
                        "text" -> Text("Aa", color = ink, style = MaterialTheme.typography.titleMedium)
                        "none" -> Icon(Icons.Rounded.Block, null, tint = ink)
                        "meter" -> Icon(Icons.Rounded.Battery5Bar, null, tint = ink)
                        else -> ShapeIcon(id, ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShapeIcon(id: String, ink: Color) {
    val o = remember(id) { Outlines.make(id, if (id == "gear" || id == "saw") 9 else 5, .5f, 0f) }
    val path = remember(id) { Path() }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2
        path.rewind()
        for (i in 0 until o.n) {
            val x = r + o.x[i] * r
            val y = r + o.y[i] * r
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (o.closed) path.close()
        paint.color = ink.toArgb()
        paint.style = if (o.closed) Paint.Style.FILL else Paint.Style.STROKE
        paint.strokeWidth = 2.dp.toPx()
        drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) }
    }
}

@Composable
internal fun AskDialog(a: Ask, close: () -> Unit) {
    var text by remember(a) { mutableStateOf(a.start) }
    AlertDialog(
        close, title = { Text(a.title) },
        text = { OutlinedTextField(text, { text = it }, singleLine = true, supportingText = { a.detail?.let { Text(it) } }, keyboardOptions = if (a.number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default) },
        confirmButton = { TextButton({ a.done(text); close() }) { Text("OK") } },
        dismissButton = { TextButton(close) { Text("Cancel") } },
    )
}

@Composable
fun PickDialog(title: String, options: List<String>, close: () -> Unit, pick: (Int) -> Unit) = AlertDialog(
    close, title = { Text(title) },
    text = {
        var find by remember { mutableStateOf("") }
        val found = options.indices.filter { options[it].contains(find.trim(), true) }
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            if (options.size > 15) item { OutlinedTextField(find, { find = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text("Search") }, singleLine = true) }
            items(found) { i -> Text(options[i], Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { pick(i) }.padding(12.dp), style = MaterialTheme.typography.bodyLarge) }
        }
    },
    confirmButton = {}, dismissButton = { TextButton(close) { Text("Cancel") } },
)
