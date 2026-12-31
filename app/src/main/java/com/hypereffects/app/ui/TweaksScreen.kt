package com.hypereffects.app.ui

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Root
import com.hypereffects.app.core.Tweaks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val NEEDS_ROOT = "Needs root. Allow HyperEffects in your root manager."

/** System tweaks. Every change runs as root and can be undone; unsupported ones say why. */
@Composable
fun TweaksScreen(back: () -> Unit) {
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var caps by remember { mutableStateOf<Tweaks.Caps?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var dpiInput by remember { mutableStateOf("") }
    var askDpi by remember { mutableStateOf(false) }
    var dpiActive by remember { mutableStateOf(false) }
    var dpiLeft by remember { mutableIntStateOf(Tweaks.REVERT_SECONDS) }
    var askApp by remember { mutableStateOf(false) }
    var appPkg by remember { mutableStateOf("") }
    var appHz by remember { mutableIntStateOf(60) }
    var confirmRestore by remember { mutableStateOf(false) }

    val rootOk = Root.state.value == Root.State.GRANTED

    // Re-check on return, since the ROM and root state can change while the app is away.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { round++ }
    LaunchedEffect(round, rootOk) {
        caps = if (rootOk) withContext(Dispatchers.IO) { Tweaks.probe() } else Tweaks.caps
    }

    // Runs one change off the main thread and reports a failure with the reason.
    fun act(block: () -> String?) = scope.launch {
        val err = withContext(Dispatchers.IO) { block() }
        if (err != null) toast(err)
        round++
    }

    // The 15-second countdown after a DPI change. Reaching zero puts the density back.
    LaunchedEffect(dpiActive) {
        if (!dpiActive) return@LaunchedEffect
        dpiLeft = Tweaks.REVERT_SECONDS
        while (dpiLeft > 0) {
            delay(1_000)
            dpiLeft--
        }
        withContext(Dispatchers.IO) { Tweaks.revertDpi() }
        dpiActive = false
        toast("Density put back. Not confirmed in time.")
        round++
    }

    fun gate(reason: String?): String? = if (!rootOk) NEEDS_ROOT else reason

    // Shows a switch when the feature works here, otherwise the reason it doesn't.
    @Composable
    fun FeatureSwitch(title: String, on: Boolean, reason: String?, detail: String, onChange: (Boolean) -> Unit) {
        val why = gate(reason)
        if (why != null) InfoRow(title, why) else SwitchRow(title, on, detail, onChange)
    }

    PageList("System tweaks", "Each change runs as root and can be undone", onBack = back) {
        item(key = "device") {
            Group("Your phone") {
                InfoRow(
                    caps?.rom ?: "Checking…",
                    "Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}",
                )
                if (!rootOk) InfoRow(
                    "Root is needed",
                    "Every tweak below is off until root is allowed. Nothing is changed without it.",
                    trailing = {
                        FilledTonalButton({
                            scope.launch {
                                val granted = withContext(Dispatchers.IO) { Root.request() }
                                toast(if (granted) "Root granted" else "No root access. Check your root manager.")
                                round++
                            }
                        }) { Text("Ask for root") }
                    },
                )
            }
        }

        item(key = "nav") {
            Group("Navigation") {
                FeatureSwitch(
                    "Force gesture navigation", Prefs.tweakGesture, null,
                    "Turns on gesture navigation in launchers, including HyperOS and MIUI. Back and recents keep working. Re-applied after reboot and launcher changes.",
                ) { v -> act { Tweaks.setGesture(v) } }
                FeatureSwitch(
                    "Hide gesture pill", Prefs.tweakPill, caps?.pill,
                    "Hides the bar at the bottom. Gestures still work.",
                ) { v -> act { Tweaks.setPill(v) } }
            }
        }

        item(key = "display") {
            val rates = caps?.rates.orEmpty()
            val rateReason = caps?.refresh
            Group("Refresh rate") {
                FeatureSwitch(
                    "Set refresh rate", Prefs.tweakRefresh, rateReason,
                    "Locks the screen to the chosen rate, or to a per-app rate. Only rates your panel reports are offered.",
                ) { v -> act { Tweaks.setRefresh(v) } }
                if (rateReason == null && rates.isNotEmpty() && gate(null) == null) {
                    ChoiceRow(
                        "Default rate",
                        rates.map { it.toString() to "$it Hz" },
                        (Prefs.tweakRefreshHz.takeIf { it > 0 } ?: rates.max()).toString(),
                        "Used when no app has its own rate",
                    ) { v -> act { Tweaks.setRefreshHz(v.toInt()) } }
                    NavRow(
                        "Per-app rate",
                        if (Tweaks.appRates().isEmpty()) "None set. Add an app to give it its own rate."
                        else "${Tweaks.appRates().size} set. Tap one to remove it.",
                    ) {
                        appPkg = ""
                        appHz = Prefs.tweakRefreshHz.takeIf { it > 0 } ?: rates.max()
                        askApp = true
                    }
                    for ((pkg, hz) in Tweaks.appRates()) {
                        NavRow(pkg, "$hz Hz · tap to remove") { act { Tweaks.setAppRate(pkg, null); null } }
                    }
                }
            }
        }

        item(key = "anim") {
            Group("Animations") {
                FeatureSwitch(
                    "Animation speed", Prefs.tweakAnim, null,
                    "Changes the speed of window, transition and animator animations.",
                ) { v -> act { Tweaks.setAnim(v) } }
                if (gate(null) == null) ChoiceRow(
                    "Speed",
                    Tweaks.ANIM_VALUES.zip(Tweaks.ANIM_LABELS),
                    Prefs.tweakAnimScale,
                    "Off removes animations entirely",
                ) { v -> act { Tweaks.setAnimScale(v); null } }
            }
        }

        item(key = "dpi") {
            Group("Screen density") {
                val dpiWhy = gate(caps?.dpi)
                if (dpiWhy != null) InfoRow("Change DPI", dpiWhy)
                else NavRow(
                    "Change DPI",
                    "Currently ${caps?.physDpi ?: "unknown"} dpi. The new density reverts in ${Tweaks.REVERT_SECONDS} seconds unless you keep it.",
                ) {
                    dpiInput = (caps?.physDpi ?: 420).toString()
                    askDpi = true
                }
            }
        }

        item(key = "quick") {
            Group("Quick Settings") {
                InfoRow(
                    "Quick Settings tiles",
                    "Add Gesture navigation, Hide gesture pill, Refresh rate and Animation speed from your Quick Settings editor. A tile shows Needs root when root is off.",
                )
            }
        }

        item(key = "restore") {
            Group("Restore") {
                NavRow(
                    "Restore defaults",
                    "Puts back every value HyperEffects changed, turns the tweaks off and resets the density.",
                    icon = Icons.Rounded.RestartAlt,
                ) { confirmRestore = true }
            }
        }
    }

    if (askDpi) AlertDialog(
        onDismissRequest = { askDpi = false },
        title = { Text("Change DPI") },
        text = {
            Column {
                Text("Allowed range is 120 to 960. Sizes change right away, and you have ${Tweaks.REVERT_SECONDS} seconds to keep them.")
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    dpiInput, { dpiInput = it.filter(Char::isDigit).take(4) },
                    Modifier.fillMaxWidth(), label = { Text("DPI") }, singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton({
                val value = dpiInput.toIntOrNull()
                askDpi = false
                if (value == null) toast("Enter a number from 120 to 960")
                else scope.launch {
                    val err = withContext(Dispatchers.IO) { Tweaks.applyDpi(value) }
                    if (err != null) toast(err) else dpiActive = true
                    round++
                }
            }) { Text("Apply") }
        },
        dismissButton = { TextButton({ askDpi = false }) { Text("Cancel") } },
    )

    if (dpiActive) AlertDialog(
        onDismissRequest = {
            // Closing the dialog without confirming counts as not keeping it.
            dpiActive = false
            scope.launch { withContext(Dispatchers.IO) { Tweaks.revertDpi() }; toast("Density put back"); round++ }
        },
        title = { Text("Keep this density?") },
        text = { Text("It goes back in $dpiLeft seconds unless you keep it.") },
        confirmButton = {
            TextButton({
                dpiActive = false
                scope.launch { withContext(Dispatchers.IO) { Tweaks.confirmDpi() }; toast("Density kept"); round++ }
            }) { Text("Keep") }
        },
        dismissButton = {
            TextButton({
                dpiActive = false
                scope.launch { withContext(Dispatchers.IO) { Tweaks.revertDpi() }; toast("Density put back"); round++ }
            }) { Text("Revert now") }
        },
    )

    if (askApp) AlertDialog(
        onDismissRequest = { askApp = false },
        title = { Text("Per-app refresh rate") },
        text = {
            Column {
                OutlinedTextField(
                    appPkg, { appPkg = it.trim() }, Modifier.fillMaxWidth(),
                    label = { Text("App package, e.g. com.example.game") }, singleLine = true,
                )
                TextButton(
                    onClick = { appPkg = Prefs.tweakLastApp },
                    enabled = Prefs.tweakLastApp.isNotEmpty(),
                ) { Text(if (Prefs.tweakLastApp.isEmpty()) "Use last app (open an app first)" else "Use last app: ${Prefs.tweakLastApp}") }
                Spacer(Modifier.height(8.dp))
                Row {
                    for (hz in caps?.rates.orEmpty()) FilterChip(
                        selected = appHz == hz,
                        onClick = { appHz = hz },
                        label = { Text("$hz Hz") },
                    )
                }
            }
        },
        confirmButton = {
            TextButton({
                val pkg = appPkg
                askApp = false
                if (pkg.isNotEmpty()) act { Tweaks.setAppRate(pkg, appHz); null }
            }) { Text("Save") }
        },
        dismissButton = { TextButton({ askApp = false }) { Text("Cancel") } },
    )

    if (confirmRestore) AlertDialog(
        onDismissRequest = { confirmRestore = false },
        title = { Text("Restore defaults?") },
        text = { Text("Every value HyperEffects changed goes back to what it was before, and the tweaks turn off.") },
        confirmButton = {
            TextButton({
                confirmRestore = false
                scope.launch {
                    val err = withContext(Dispatchers.IO) { Tweaks.restoreDefaults() }
                    toast(err ?: "Defaults restored")
                    round++
                }
            }) { Text("Restore") }
        },
        dismissButton = { TextButton({ confirmRestore = false }) { Text("Cancel") } },
    )
}
