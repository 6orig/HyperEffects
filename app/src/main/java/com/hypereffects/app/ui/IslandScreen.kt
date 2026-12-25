package com.hypereffects.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.IslandOverlay
import com.hypereffects.app.core.IslandStore
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Root
import com.hypereffects.app.core.rememberBattery
import com.hypereffects.app.render.Control
import com.hypereffects.app.render.Island
import com.hypereffects.app.render.IslandData
import com.hypereffects.app.render.IslandLife
import com.hypereffects.app.render.IslandPainter
import com.hypereffects.app.render.Values
import com.hypereffects.app.render.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import kotlin.random.Random

private const val LOOKS = "Looks"

/** The page's own state: what to undo, and the preview's clock. */
private class IslandDesk {
    val past = mutableStateListOf<String>()
    private var lastKey = ""
    private var lastAt = 0L
    var time by mutableFloatStateOf(0f)
    var level by mutableFloatStateOf(-1f)
    val life = IslandLife(.1f)

    /** Remembers the settings as they are, once per run of changes to the same thing. */
    fun mark(key: String) {
        val t = System.currentTimeMillis()
        if (key != lastKey || t - lastAt > 1500) { past += Prefs.island; if (past.size > 60) past.removeAt(0) }
        lastKey = key
        lastAt = t
    }

    fun undo() { if (past.isNotEmpty()) { Prefs.island = past.removeAt(past.size - 1); lastKey = "" } }

    fun change(key: String, v: Values) {
        mark(key)
        IslandStore.values = v
        when (key) {
            "enter", "bead_first", "enter_speed", "bounce", "motion_blur", "reveal", "rings", "fill_time", "count_up", "look" -> replay()
            "leave", "leave_speed" -> { life.leavingAt = time; replayAt = time + .8f }
        }
        val card = Island.controls.byKey[key]?.group in setOf("Card", "Expand", "Graphs", "Inside", "Pages")
        val bead = key in setOf("bead_show", "bead_size", "shrink")
        life.card.go(if (card) 1f else 0f, time)
        life.bead.go(if (bead) 1f else 0f, time)
        if (card || bead) restAt = time + 5
    }

    var replayAt = -1f
    var restAt = -1f

    fun replay() {
        life.leavingAt = -1f
        life.card.go(0f, time)
        life.bead.go(0f, time)
        life.shownAt = time + .15f
        replayAt = -1f
    }

    fun step(dt: Float) {
        time += dt
        if (replayAt >= 0 && time > replayAt) replay()
        if (restAt >= 0 && time > restAt) { life.card.go(0f, time); life.bead.go(0f, time); restAt = -1f }
    }
}

private fun allow(context: Context) = context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

@Composable
fun IslandScreen() {
    val context = LocalContext.current
    val toast = LocalToast.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val battery by rememberBattery()
    val desk = remember { IslandDesk() }
    var group by rememberSaveable { mutableStateOf(LOOKS) }
    var query by rememberSaveable { mutableStateOf("") }
    var every by rememberSaveable { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var allowed by remember { mutableStateOf(IslandOverlay.allowed(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = IslandOverlay.allowed(context) }
    val v = IslandStore.values

    /** With root the permission is granted at once; without it, Android's own page opens. */
    fun permit(then: () -> Unit) {
        scope.launch {
            if (Root.granted) withContext(Dispatchers.IO) { Root.grantAll(context) }
            allowed = IslandOverlay.allowed(context)
            if (allowed) then() else runCatching { allow(context) }.onFailure { toast("Allow Display over other apps in Android's settings first") }
        }
    }

    fun set(c: Control, x: Any) {
        desk.change(c.key, v.with(c.key, x))
        if (c.group == "Place") IslandOverlay.glimpse(context, battery)
    }

    fun act(what: String) {
        when (what) {
            "Save this look" -> ask = Ask("Name of this look", "My island") { name ->
                if (name.isNotBlank()) {
                    val n = name.trim().take(30)
                    IslandStore.keep(IslandStore.saved.filter { it.name != n } + Island.Ready(n, Island.wear(Island.controls.empty(), Island.Ready(n, v))))
                    group = LOOKS
                    toast("Saved under Yours")
                }
            }
            "Surprise me" -> desk.change("look", surprise(v))
            "Share" -> runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, IslandStore.share(v)), "Share this island")) }
            "Copy as text" -> { clipboard.setText(AnnotatedString(IslandStore.share(v))); toast("Copied. Paste it into HyperEffects on another phone.") }
            "Paste" -> clipboard.getText()?.text?.let(IslandStore::shared).let { if (it == null) toast("There's no island on the clipboard") else desk.change("look", it) }
            "Reset everything" -> { desk.change("look", Island.controls.empty()); toast("Undo brings it back") }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Island", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
                Text("${Island.controls.all.size} settings, ${Island.looks.size} looks", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton({ desk.undo() }, enabled = desk.past.isNotEmpty()) { Icon(Icons.AutoMirrored.Rounded.Undo, "Undo") }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(menu, { menu = false }) {
                    for (item in listOf("Save this look", "Surprise me", "Share", "Copy as text", "Paste", "Reset everything")) DropdownMenuItem({ Text(item) }, { menu = false; act(item) })
                }
            }
        }
        Stage(desk, v, battery) { permit { IslandOverlay.show(context, battery, IslandOverlay.Why.TRIAL) } }
        Groups(group) { group = it }

        val list = rememberLazyListState()
        LaunchedEffect(group) { list.scrollToItem(0) }
        val found = when {
            group == FIND -> Island.controls.all.filter { query.isNotBlank() && (it.title.contains(query.trim(), true) || it.group.contains(query.trim(), true) || it.options.any { o -> o.second.contains(query.trim(), true) }) }
            else -> Island.controls.all.filter { it.group == group }
        }
        val hidden = if (group == FIND || every) 0 else found.count { !Island.useful(it, v) }
        LazyColumn(Modifier.weight(1f), list, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = BarSpace + 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (group == LOOKS) looks(v, allowed, desk, { permit {} }) { desk.change("look", it) }
            if (group == "Place") item("map") {
                ContentRow {
                    PlacePicker(v.f(Island.X), v.f(Island.Y), "island", { x, y ->
                        desk.change("map", IslandStore.values.with(Island.X, x).with(Island.Y, y))
                        IslandOverlay.glimpse(context, battery)
                    }) { MiniIsland(v, battery) }
                }
            }
            if (group == FIND) item("find") { ContentRow { OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search ${Island.controls.all.size} settings") }, leadingIcon = { Icon(Icons.Rounded.Search, null) }, singleLine = true) } }
            items(found.filter { group == FIND || every || Island.useful(it, v) }, key = { it.key }) { c -> ControlRow(c, v[c.key], { set(c, it) }, { set(c, c.default) }) { ask = it } }
            if (group == FIND && query.isNotBlank() && found.isEmpty()) item("nothing") { InfoRow("Nothing found", "Try a shorter word") }
            if (group != FIND && group != LOOKS) item("tools") {
                ContentRow {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (group in Island.lookGroups) TextButton({ desk.change("look", found.fold(v) { a, c -> a.with(c.key, any(c)) }) }) { Icon(Icons.Rounded.Shuffle, null, Modifier.size(18.dp)); Text("Shuffle", Modifier.padding(start = 6.dp)) }
                        TextButton({ desk.change("look", v.without(found.map { it.key })) }, enabled = found.any { v[it.key] != it.default }) { Icon(Icons.Rounded.RestartAlt, null, Modifier.size(18.dp)); Text("Reset", Modifier.padding(start = 6.dp)) }
                    }
                }
            }
            if (group != FIND && (hidden > 0 || every)) item("all") { SwitchRow("Show every setting", every, if (every) "Some do nothing until another one is on" else "$hidden more do nothing until another one is on") { every = it } }
        }
    }
    ask?.let { a -> AskDialog(a) { ask = null } }
}

/** A random value that still looks reasonable. */
private fun any(c: Control): Any = when (c.default) {
    is Boolean -> Random.nextInt(3) == 0
    is Float -> if (Random.nextInt(3) > 0) c.default else lerp(c.default, lerp(c.min, c.max, Random.nextFloat()), .6f).let { if (c.unit == "n") it.roundToInt().toFloat() else it }
    else -> if (c.options.isEmpty()) c.default else c.options.random().first
}

/** Mixes parts of the ready-made looks, which fit together better than plain chance. */
private fun surprise(now: Values): Values {
    var v = Island.wear(now, Island.looks.random())
    for (g in listOf("Icon", "Effects", "Motion", "Edge").shuffled().take(2)) {
        val keys = Island.controls.all.filter { it.group == g }.map { it.key }.toSet()
        val from = Island.looks.random().v
        v = Values(Island.controls, v.map - keys + from.map.filterKeys { it in keys })
    }
    if (v.s("back") in setOf("own", "blend")) v = v.with("back_hue", Random.nextInt(360).toFloat())
    return v
}

@Composable
private fun Groups(now: String, pick: (String) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(listOf(LOOKS) + Island.controls.groups + FIND) { g ->
            FilterChip(g == now, { pick(g) }, { Text(if (g == "Back") "Background" else g) }, shape = CircleShape, leadingIcon = if (g == FIND) ({ Icon(Icons.Rounded.Search, null, Modifier.size(18.dp)) }) else null)
        }
    }
}

/** The island as it will look, live. Tapping it opens the card. */
@Composable
private fun Stage(desk: IslandDesk, v: Values, battery: BatteryInfo, show: () -> Unit) {
    val density = LocalContext.current.resources.displayMetrics.density
    val level = if (desk.level < 0) battery.level else (desk.level * 100).roundToInt()
    val data = remember(level, battery) { if (battery.connected && desk.level < 0) IslandStore.data(battery) else IslandStore.sample(level) }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) withFrameNanos { now ->
            if (last != 0L) desk.step(((now - last) / 1e9f).coerceAtMost(.1f))
            last = now
        }
    }
    val painter = remember { IslandPainter() }
    HyperTheme(dark = true) {
        val palette = rememberPalette()
        Box(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().height(170.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.colorScheme.surface).previewBackdrop()
                .pointerInput(Unit) { detectTapGestures { desk.life.bead.go(0f, desk.time); desk.life.card.go(1 - desk.life.card.to, desk.time); desk.restAt = desk.time + 8 } }
                .semantics { contentDescription = "Preview of the island. Tap to open the card." },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                painter.measure(v, data, density)
                val open = desk.life.card.value(desk.time, 0f).coerceIn(0f, 1f)
                // Big islands and the card are shown smaller, so all of them fits.
                fun fit(w: Float, h: Float) = minOf(1f, size.width / (w + 28 * density), size.height / (h + 28 * density))
                val k = lerp(fit(painter.restW, painter.restH), fit(painter.cardW, painter.cardH), open)
                drawIntoCanvas { c ->
                    c.nativeCanvas.save()
                    c.nativeCanvas.scale(k, k, size.width / 2, size.height / 2)
                    painter.draw(c.nativeCanvas, v, palette, data, desk.life, desk.time, density) { _, _ -> size.width / 2 to size.height / 2 }
                    c.nativeCanvas.restore()
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ desk.replay() }) { Icon(Icons.Rounded.Replay, "Open it again") }
        Slider(level / 100f, { desk.level = it }, Modifier.weight(1f).semantics { contentDescription = "Battery level in the preview"; stateDescription = "$level%" })
        Text("$level%", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 8.dp).width(34.dp))
        FilledTonalButton(show, contentPadding = PaddingValues(start = 12.dp, end = 16.dp)) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp)); Text("On screen", Modifier.padding(start = 4.dp)) }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.looks(v: Values, allowed: Boolean, desk: IslandDesk, permit: () -> Unit, wear: (Values) -> Unit) {
    item("use") {
        Group {
            SwitchRow("Use the island", Prefs.unlockedMode == "pill", "When you plug in while using the phone. The lock screen keeps the full-screen animation.") {
                Prefs.unlockedMode = if (it) "pill" else "full"
                if (it && !allowed) permit()
            }
            if (!allowed) InfoRow("Display over other apps", "Android needs your permission to show the island") { FilledTonalButton(permit) { Text("Allow") } }
        }
    }
    val saved = IslandStore.saved
    fun rows(title: String, all: List<Island.Ready>, mine: Boolean) {
        item("t$title") { Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 6.dp).semantics { heading() }) }
        items(all.chunked(2), key = { "$title${it[0].name}" }) { pair ->
            Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (r in pair) LookCard(r, Island.wears(v, r), if (mine) ({ IslandStore.keep(IslandStore.saved.filter { it.name != r.name }) }) else null) { wear(Island.wear(v, r)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
    if (saved.isNotEmpty()) rows("Yours", saved, true)
    rows("Ready-made", Island.looks, false)
}

@Composable
private fun RowScope.LookCard(r: Island.Ready, on: Boolean, delete: (() -> Unit)?, pick: () -> Unit) {
    val density = LocalContext.current.resources.displayMetrics.density
    val scheme = MaterialTheme.colorScheme
    val data = remember { IslandStore.sample(64) }
    val painter = remember { IslandPainter() }
    val life = remember { IslandLife(0f) }
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(22.dp)).background(if (on) scheme.primaryContainer else scheme.surfaceContainer)
            .clickable(role = Role.RadioButton, onClick = pick).semantics { selected = on },
    ) {
        HyperTheme(dark = true) {
            val palette = rememberPalette()
            Canvas(Modifier.padding(6.dp).fillMaxWidth().height(82.dp).clip(RoundedCornerShape(17.dp)).background(MaterialTheme.colorScheme.surface).previewBackdrop()) {
                painter.measure(r.v, data, density)
                val k = minOf(.9f, size.width / (painter.restW + 24 * density), size.height / (painter.restH + 30 * density))
                drawIntoCanvas { c ->
                    c.nativeCanvas.save()
                    c.nativeCanvas.scale(k, k, size.width / 2, size.height / 2)
                    // One still moment: twenty-four moving ones would only distract.
                    painter.draw(c.nativeCanvas, r.v, palette, data, life, if (r.v.s("sparks") == "confetti") .7f else 2.4f, density) { _, _ -> size.width / 2 to size.height / 2 }
                    c.nativeCanvas.restore()
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp).height(36.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(r.name, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = if (on) scheme.onPrimaryContainer else scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (delete != null) IconButton(delete, Modifier.size(34.dp)) { Icon(Icons.Rounded.Close, "Delete ${r.name}", Modifier.size(18.dp)) }
        }
    }
}

/** The island at its place on the small phone of a [PlacePicker]. */
@Composable
private fun MiniIsland(v: Values, battery: BatteryInfo) {
    val painter = remember { IslandPainter() }
    val life = remember { IslandLife(0f) }
    val palette = rememberPalette()
    val data = remember(battery) { if (battery.connected) IslandStore.data(battery) else IslandStore.sample(battery.level) }
    val screen = LocalConfiguration.current.screenWidthDp.toFloat()
    Canvas(Modifier.fillMaxSize().clipToBounds()) {
        val d = size.width / screen
        val edge = v.f("edge") * d
        val top = (if (v.b("below_bar")) 28 * d else 0f) + if (v.s("shape") == "notch") 0f else edge
        drawIntoCanvas {
            painter.draw(it.nativeCanvas, v, palette, data, life, 2.4f, d) { w, h ->
                Island.spot(v.f(Island.X), w, edge, size.width - edge, v.b("hang")) to Island.spot(v.f(Island.Y), h, top, size.height - edge, v.b("hang"))
            }
        }
    }
}

/** A small phone to drag something around on, with the usual places next to it. X and Y run from -500 to 500. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlacePicker(x: Float, y: Float, what: String, move: (Float, Float) -> Unit, content: @Composable () -> Unit) {
    val config = LocalConfiguration.current
    val now by rememberUpdatedState(x to y)
    val go by rememberUpdatedState(move)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        HyperTheme(dark = true) {
            Box(
                Modifier.height(236.dp).aspectRatio((config.screenWidthDp / config.screenHeightDp.toFloat()).coerceIn(.4f, .75f), matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface).previewBackdrop().border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(20.dp))
                    .pointerInput(Unit) {
                        var ax = 0f
                        var ay = 0f
                        detectDragGestures(onDragStart = { ax = now.first; ay = now.second }) { change, by ->
                            change.consume()
                            ax = (ax + by.x / size.width * 1000).coerceIn(-500f, 500f)
                            ay = (ay + by.y / size.height * 1000).coerceIn(-500f, 500f)
                            fun rest(a: Float) = if (kotlin.math.abs(a) < 18) 0f else a.roundToInt().toFloat()
                            go(rest(ax), rest(ay))
                        }
                    }
                    .semantics { contentDescription = "Drag to move the $what"; stateDescription = "X ${x.roundToInt()}, Y ${y.roundToInt()}" },
            ) { content() }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Drag it, or pick a place", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((name, px, py) in Island.spots) FilterChip(x == px && y == py, { move(px, py) }, { Text(name) }, shape = CircleShape)
            }
        }
    }
}

/** One axis of a place, from -500 to 500, with a button for each single step. */
@Composable
fun PlaceRow(title: String, value: Float, set: (Float) -> Unit) = ContentRow {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            StepButton(Icons.Rounded.Remove, "$title, one less") { set((value - it).coerceIn(-500f, 500f)) }
            TextButton({ set(0f) }) { Text("${value.roundToInt()}") }
            StepButton(Icons.Rounded.Add, "$title, one more") { set((value + it).coerceIn(-500f, 500f)) }
        }
        Slider(value, { set(it.roundToInt().toFloat()) }, valueRange = -500f..500f, modifier = Modifier.semantics { contentDescription = title; stateDescription = "${value.roundToInt()}" })
    }
}
