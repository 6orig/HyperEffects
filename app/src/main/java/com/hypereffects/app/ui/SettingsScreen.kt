package com.hypereffects.app.ui

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.hypereffects.app.BuildConfig
import com.hypereffects.app.core.Engine
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private fun clock(min: Int) = "%02d:%02d".format(min / 60, min % 60)

@Composable
fun SettingsScreen(open: (Page) -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    val media by MediaLibrary.items.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Prefs.export().toString(2).toByteArray()) } }
            }
            toast(if (r.isSuccess) "Settings backed up" else "Couldn't write the backup")
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val r = runCatching {
                val text = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                Prefs.importFrom(JSONObject(text))
            }
            toast(if (r.isSuccess) "Settings restored" else "That file isn't a HyperEffects backup")
        }
    }
    fun pickTime(current: Int, set: (Int) -> Unit) = TimePickerDialog(context, { _, h, m -> set(h * 60 + m) }, current / 60, current % 60, true).show()

    PageList("Settings") {
        item {
            Group("When you plug in") {
                SwitchRow("Show an animation", Prefs.animationsEnabled) { Prefs.animationsEnabled = it }
                ChoiceRow("On the lock screen", listOf("full" to "Full screen", "none" to "Nothing"), Prefs.lockedMode) { Prefs.lockedMode = it }
                ChoiceRow("While using the phone", listOf("full" to "Full screen", "pill" to "Island", "none" to "Nothing"), Prefs.unlockedMode, "The island floats on top without interrupting you") {
                    Prefs.unlockedMode = it
                    if (it == "pill") Prefs.islandEnabled = true
                    com.hypereffects.app.island.IslandService.sync(context)
                }
                if (Prefs.unlockedMode == "pill") NavRow("Edit the island", "Place, look, music and touch") { open(Page.ISLAND) }
                SwitchRow("Wake the screen", Prefs.wakeScreen) { Prefs.wakeScreen = it }
                SwitchRow("Turn the screen off afterwards", Prefs.sleepAfter, "If it was off before. Needs root.") { Prefs.sleepAfter = it }
                SwitchRow("Hide the phone's own animation", Prefs.hideStockAnimation, "Needs LSPosed") { Prefs.hideStockAnimation = it }
            }
        }
        item {
            Group("Only when") {
                IntSliderRow("Battery is at least", Prefs.minLevel, 0..100, 5, { "$it%" }) { Prefs.minLevel = it.coerceAtMost(Prefs.maxLevel) }
                IntSliderRow("Battery is at most", Prefs.maxLevel, 0..100, 5, { "$it%" }) { Prefs.maxLevel = it.coerceAtLeast(Prefs.minLevel) }
                IntSliderRow("Wait between effects", Prefs.cooldownSec, 0..300, 10, { if (it == 0) "Off" else "$it s" }, "Stops a loose cable setting it off again and again") { Prefs.cooldownSec = it }
                SwitchRow("Not during calls", Prefs.skipInCall) { Prefs.skipInCall = it }
                SwitchRow("Not in battery saver", Prefs.skipBatterySaver) { Prefs.skipBatterySaver = it }
                SwitchRow("No animation in landscape", Prefs.skipLandscape, "Keeps games and videos clear") { Prefs.skipLandscape = it }
            }
        }
        item {
            Group("Quiet hours") {
                SwitchRow("Quiet hours", Prefs.quietHours, "${clock(Prefs.quietStart)} to ${clock(Prefs.quietEnd)}") { Prefs.quietHours = it }
                if (Prefs.quietHours) {
                    NavRow("Starts", clock(Prefs.quietStart)) { pickTime(Prefs.quietStart) { Prefs.quietStart = it } }
                    NavRow("Ends", clock(Prefs.quietEnd)) { pickTime(Prefs.quietEnd) { Prefs.quietEnd = it } }
                    SwitchRow("Still show the animation", Prefs.quietSoundOnly) { Prefs.quietSoundOnly = it }
                }
            }
        }
        item {
            Group("Battery alerts") {
                SwitchRow("Tell me at a charge limit", Prefs.limitAlert, "Unplugging early is easier on the battery") { Prefs.limitAlert = it }
                if (Prefs.limitAlert) IntSliderRow("Limit", Prefs.limitLevel, 50..100, 5, { "$it%" }) { Prefs.limitLevel = it }
                SwitchRow("Tell me if it gets hot", Prefs.heatAlert) { Prefs.heatAlert = it }
                if (Prefs.heatAlert) IntSliderRow("Too hot", Prefs.heatLimit, 35..50, label = { "$it °C" }) { Prefs.heatLimit = it }
                SwitchRow("Tell me if it charges slowly", Prefs.slowAlert, "Checked a minute after plugging in") { Prefs.slowAlert = it }
            }
        }
        item {
            Group("App look") {
                ChoiceRow("Design", UiStyle.entries.map { it.id to it.label }, Prefs.uiStyle, "How the app looks. Colour choices below apply to the app only in Material You.") { Prefs.uiStyle = it }
                ChoiceRow("Light or dark", listOf("system" to "System", "light" to "Light", "dark" to "Dark"), Prefs.themeMode) { Prefs.themeMode = it }
                SwitchRow("Pure black", Prefs.pureBlack, "In dark theme") { Prefs.pureBlack = it }
                SwitchRow("Motion blur in the app", Prefs.appMotionBlur, "Pages and cards smear as they move. Needs Android 12.") { Prefs.appMotionBlur = it }
                ColourRows()
            }
        }
        item {
            Group("How it runs") {
                ChoiceRow("Detect the charger with", listOf("auto" to "Automatic", "lsposed" to "LSPosed only", "service" to "Background service"), Prefs.engine, "Automatic uses LSPosed and falls back to the service") { Prefs.engine = it }
                NavRow("Fix problems", "Checks, tests and logs", Icons.Rounded.Build) { open(Page.FIX) }
                NavRow("Hook finder", "Block a charging animation HyperEffects doesn't know", Icons.Rounded.TravelExplore) { open(Page.FINDER) }
                NavRow("System tweaks", "Gestures, refresh rate, animation speed and density, through root", Icons.Rounded.Tune) { open(Page.TWEAKS) }
            }
        }
        item {
            Group("Your data") {
                NavRow("Back up settings", "Imported files aren't included", Icons.Rounded.Upload) { save.launch("hypereffects-backup.json") }
                NavRow("Restore settings", null, Icons.Rounded.Download) { load.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
                NavRow("Reset all settings", "Keeps your imported files", Icons.Rounded.RestartAlt) { confirmReset = true }
                InfoRow("Imported files", "${media.size} files, ${formatSize(MediaLibrary.totalSize())}")
            }
        }
        item {
            Group("About") {
                InfoRow("HyperEffects ${BuildConfig.VERSION_NAME}")
                NavRow("Source code", "github.com/6orig/HyperEffects", Icons.Rounded.Code) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/6orig/HyperEffects"))) }.onFailure { toast("No browser found") }
                }
            }
        }
    }
    if (confirmReset) AlertDialog(
        { confirmReset = false },
        title = { Text("Reset all settings?") },
        text = { Text("Everything goes back to how it was when you installed the app.") },
        confirmButton = { TextButton({ Prefs.reset(); confirmReset = false; toast("Settings reset") }) { Text("Reset") } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Cancel") } },
    )
}

/** For phones with an unknown stock animation: list likely SystemUI methods and block the right one. */
@Composable
fun HookFinderScreen(back: () -> Unit) {
    val context = LocalContext.current
    val found = Engine.scan.value
    val connected = Engine.SYSTEM_UI in Engine.reports
    LaunchedEffect(connected) {
        Engine.scan.value = null
        if (connected) context.sendBroadcast(Intent(Engine.ACTION_SCAN))
    }
    PageList("Hook finder", "If the phone's own animation still shows, turn on one of these at a time and plug in again", back) {
        if (Prefs.blockedHooks.isNotEmpty()) item {
            Group("Blocked now") { Prefs.blockedHooks.sorted().forEach { HookRow(it) } }
        }
        item {
            when {
                !connected -> Group { InfoRow("SystemUI hook isn't answering", "Turn on HyperEffects for SystemUI in LSPosed and reboot first") }
                found == null -> Group { InfoRow("Looking through SystemUI", "This can take up to a minute") }
                found.isEmpty() -> Group { InfoRow("Nothing found", "SystemUI on this phone has no obvious charging animation") }
                else -> Group("Found in SystemUI") { found.filter { it !in Prefs.blockedHooks }.forEach { HookRow(it) } }
            }
        }
    }
}

@Composable
private fun HookRow(entry: String) {
    val cls = entry.substringBefore('#')
    SwitchRow("${cls.substringAfterLast('.')}.${entry.substringAfter('#')}", entry in Prefs.blockedHooks, cls.substringBeforeLast('.')) {
        Prefs.blockedHooks = if (it) Prefs.blockedHooks + entry else Prefs.blockedHooks - entry
    }
}
