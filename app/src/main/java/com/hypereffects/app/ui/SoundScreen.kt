package com.hypereffects.app.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hypereffects.app.core.Haptics
import com.hypereffects.app.core.MediaItem
import com.hypereffects.app.core.MediaKind
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Root
import com.hypereffects.app.core.SoundPlayer
import com.hypereffects.app.core.Synth
import com.hypereffects.app.core.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

@Composable
fun SoundScreen(open: (Page) -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val media by MediaLibrary.items.collectAsState()
    val mine = media.filter { it.kind == MediaKind.SOUND }
    var slot by rememberSaveable { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var every by rememberSaveable { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf("classic") }
    var query by rememberSaveable { mutableStateOf("") }

    val selected = when (slot) { 0 -> Prefs.soundConnect; 1 -> Prefs.soundDisconnect; else -> Prefs.soundFull }
    fun set(ref: String) {
        when (slot) {
            0 -> { Prefs.soundConnect = ref; Prefs.shuffleSound = false }
            1 -> Prefs.soundDisconnect = ref
            else -> Prefs.soundFull = ref
        }
        if (ref == "stock" || ref == "silent") SoundPlayer.stop() else SoundPlayer.play(context, ref, preview = true)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            try {
                val item = MediaLibrary.import(context, uri, wantSound = true)
                set(item.ref)
                toast("${item.name} will play ${listOf("when you plug in", "when you unplug", "when the battery is full")[slot]}")
            } catch (e: IOException) {
                toast(e.message ?: "Couldn't add that file")
            } finally {
                busy = false
            }
        }
    }

    PageList("Sound", "Your sound plays and the phone's own is muted") {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Plug in", "Unplug", "Full").forEachIndexed { i, label ->
                    SegmentedButton(slot == i, { slot = i }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                }
            }
        }
        item {
            Button({ picker.launch(arrayOf("audio/*", "application/ogg", "video/*")) }, Modifier.fillMaxWidth(), enabled = !busy, contentPadding = PaddingValues(18.dp)) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) else Icon(Icons.Rounded.FolderOpen, null)
                Text(if (busy) "Adding" else "Choose sound", Modifier.padding(start = 10.dp))
            }
        }
        if (mine.isNotEmpty()) item {
            Group("Yours") { mine.forEach { SoundRow(it.ref, it.name, "${duration(it.durationMs)}, ${formatSize(it.size)}", selected == it.ref, it) { set(it.ref) } } }
        }
        item {
            Group("Built in") {
                if (slot != 2) SoundRow("stock", "Phone's own sound", "Leave it as it is", selected == "stock") { set("stock") }
                SoundRow("silent", "No sound", if (slot == 0) "Mute the phone's sound and play nothing" else null, selected == "silent") { set("silent") }
                SwitchRow("Show all ${Synth.sounds.size} sounds", every) { every = it }
                if (every) ContentRow {
                    Column {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Search sounds") }, singleLine = true)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for ((id, name) in Synth.groups + ("" to "All")) FilterChip(kind == id, { kind = id }, { Text(name) }, shape = CircleShape)
                        }
                    }
                }
                Synth.sounds.filterIndexed { i, s -> s.ref == selected || if (every) (kind.isEmpty() || Synth.group(s.id) == kind) && s.name.contains(query.trim(), true) else i < 12 }.forEach { SoundRow(it.ref, it.name, it.description, selected == it.ref) { set(it.ref) } }
            }
        }
        item {
            Group("Phone's own sound") {
                SwitchRow("Mute it", Prefs.muteStock, "Turns its volume to zero so only yours is heard") { Prefs.muteStock = it }
                SwitchRow("Skip its vibration too", Prefs.muteStockVibration, "Needs LSPosed") { Prefs.muteStockVibration = it }
                NavRow("Find it on this phone", "Listen to it, or teach HyperEffects to recognise it", Icons.Rounded.Search) { open(Page.STOCK) }
            }
        }
        item { PlaybackGroup() }
        item {
            Group("Voice and vibration") {
                SwitchRow("Say the battery level", Prefs.speakLevel) { Prefs.speakLevel = it }
                ChoiceRow("Vibration", Haptics.patterns, Prefs.haptic) { Prefs.haptic = it; Haptics.play(context, it) }
                if (Prefs.haptic != "off") SliderRow("Vibration strength", Prefs.hapticStrength, .1f..1f, { "${(it * 100).toInt()}%" }) { Prefs.hapticStrength = it; Haptics.play(context) }
            }
        }
    }
}

@Composable
private fun PlaybackGroup() = Group("Playback") {
    SliderRow("Volume", Prefs.volume, 0f..1f, { "${(it * 100).toInt()}%" }) { Prefs.volume = it }
    ChoiceRow("Play as", listOf("media" to "Media", "notification" to "Notification", "system" to "System", "alarm" to "Alarm"), Prefs.stream, "Decides which volume slider controls it") { Prefs.stream = it }
    SwitchRow("Always play at a set volume", Prefs.forceVolume, "Puts the phone's volume back afterwards") { Prefs.forceVolume = it }
    if (Prefs.forceVolume) SliderRow("Set volume", Prefs.forceLevel, .05f..1f, { "${(it * 100).toInt()}%" }) { Prefs.forceLevel = it }
    SwitchRow("Shuffle", Prefs.shuffleSound, "A different sound every time you plug in") { Prefs.shuffleSound = it }
    SwitchRow("Loop", Prefs.loopSound, "Repeats until the animation ends") { Prefs.loopSound = it }
    SwitchRow("Quieten other audio", Prefs.duckOthers, "Lowers music while your sound plays") { Prefs.duckOthers = it }
    SwitchRow("Respect silent mode", Prefs.respectSilent) { Prefs.respectSilent = it }
    IntSliderRow("Wait before playing", Prefs.soundDelayMs, 0..3000, 100, { if (it == 0) "None" else "$it ms" }) { Prefs.soundDelayMs = it }
    IntSliderRow("Fade in", Prefs.fadeInMs, 0..3000, 100, { if (it == 0) "None" else "$it ms" }) { Prefs.fadeInMs = it }
    IntSliderRow("Skip the first", Prefs.startAtSec, 0..60, label = { if (it == 0) "Nothing" else "$it s" }, detail = "Start a song at its chorus") { Prefs.startAtSec = it }
    IntSliderRow("Stop after", Prefs.maxSoundSec, 0..60, label = { if (it == 0) "Whole sound" else "$it s" }) { Prefs.maxSoundSec = it }
}

private fun duration(ms: Long) = when {
    ms <= 0 -> "Unknown length"
    ms < 60_000 -> "%.1f s".format(ms / 1000f)
    else -> "%d:%02d".format(ms / 60_000, ms / 1000 % 60)
}

@Composable
private fun SoundRow(ref: String, name: String, detail: String?, selected: Boolean, item: MediaItem? = null, onSelect: () -> Unit) {
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    val playing = SoundPlayer.playing.value == ref
    val scheme = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), RoundedCornerShape(6.dp), color = if (selected) scheme.secondaryContainer else scheme.surfaceContainer) {
        Row(Modifier.selectable(selected, role = Role.RadioButton, onClick = onSelect).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected, null, Modifier.padding(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (detail != null) Text(detail, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (item != null) IconButton({ editing = true }) { Icon(Icons.Rounded.Edit, "Edit $name") }
            if (ref != "stock" && ref != "silent") IconButton({ if (playing) SoundPlayer.stop() else SoundPlayer.play(context, ref, preview = true) }) {
                Icon(if (playing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, if (playing) "Stop $name" else "Play $name")
            }
        }
    }
    if (editing && item != null) EditMediaDialog(item) { editing = false }
}

/** Plays a file from the system image, through root when the app itself can't read it. Returns an error or null. */
private suspend fun playSystemFile(context: Context, path: String): String? = withContext(Dispatchers.IO) {
    val copy = File(context.cacheDir, "stock.${path.substringAfterLast('.')}")
    val copied = runCatching { File(path).copyTo(copy, overwrite = true) }.isSuccess ||
        (Root.granted && Root.run("cat '$path'  > '${copy.path}' && chmod 666 '${copy.path}'").ok)
    if (!copied) return@withContext "This file needs root to read"
    runCatching {
        MediaPlayer().apply {
            setDataSource(copy.path)
            setOnCompletionListener { it.release() }
            prepare()
            start()
        }
    }.exceptionOrNull()?.let { "Couldn't play it" }
}

/** Finds the charging sounds that ship with this phone, and lets the user name others to mute. */
@Composable
fun StockSoundsScreen(back: () -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf<List<String>?>(null) }
    var current by remember { mutableStateOf("") }

    LaunchedEffect(Root.state.value) {
        files = null
        withContext(Dispatchers.IO) {
            fun shell(cmd: String) = if (Root.granted) Root.run(cmd) else Root.exec(listOf("sh", "-c", cmd))
            current = Settings.Global.getString(context.contentResolver, "charging_started_sound").orEmpty()
            files = shell("find /system/ /system_ext/ /product/ /vendor/ /odm/ /my_product/ -iname '*charg*' 2>/dev/null").out.lines()
                .filter { it.substringAfterLast('.').lowercase() in setOf("ogg", "mp3", "wav", "m4a") }.distinct()
        }
    }

    PageList("Phone's own sound", "Charging sounds found in the system files", back) {
        item {
            val list = files
            when {
                list == null -> CircularProgressIndicator(Modifier.padding(16.dp))
                list.isEmpty() -> Group { InfoRow("No charging sound files found", if (Root.granted) "This phone may keep it inside an app. Try the hook finder in Settings." else "Granting root lets HyperEffects look in more places.") }
                else -> Group {
                    list.forEach { path ->
                        val name = path.substringAfterLast('/')
                        InfoRow(name, path + if (path == current) "\nThis is the one Android uses" else "") {
                            IconButton({ scope.launch { playSystemFile(context, path)?.let(toast) } }) { Icon(Icons.Rounded.PlayArrow, "Play $name") }
                        }
                    }
                }
            }
        }
        item {
            Group("Still hear it?") {
                ContentRow {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Type part of its file name and LSPosed will mute anything that matches. Separate several with commas.", style = MaterialTheme.typography.bodyMedium)
                        OutlinedTextField(Prefs.extraKeywords, { Prefs.extraKeywords = it }, label = { Text("File name contains") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    }
                }
                InfoRow("Sound settings", "Some phones have their own charging sound switch there") {
                    FilledTonalButton({ context.startActivity(Intent(Settings.ACTION_SOUND_SETTINGS)) }) { Text("Open") }
                }
            }
        }
    }
}
