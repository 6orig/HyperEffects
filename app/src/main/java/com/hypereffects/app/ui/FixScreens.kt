package com.hypereffects.app.ui

import androidx.compose.runtime.saveable.rememberSaveable
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hypereffects.app.core.AppLog
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.Check
import com.hypereffects.app.core.Diagnostics
import com.hypereffects.app.core.Health
import com.hypereffects.app.core.History
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
fun FixScreen(back: () -> Unit, open: (Page) -> Unit) {
    val context = LocalContext.current
    val toast = LocalToast.current
    val scope = rememberCoroutineScope()
    var checks by remember { mutableStateOf<List<Check>?>(null) }
    var round by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var all by rememberSaveable { mutableStateOf(false) }

    // Re-check on return, since most fixes happen in Android's own settings.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { round++ }
    LaunchedEffect(round) { if (round > 0) checks = Diagnostics.run(context) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) scope.launch {
            val text = Diagnostics.report(context)
            val r = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } } }
            toast(if (r.isSuccess) "Report saved" else "Couldn't save the report")
        }
    }

    /** Runs [work] with root, one job at a time. */
    fun withRoot(work: suspend () -> Unit) {
        scope.launch {
            if (!Root.granted && !Root.request()) {
                toast("This needs root. Allow HyperEffects in your root manager.")
                return@launch
            }
            busy = true
            try {
                work()
            } finally {
                busy = false
            }
        }
    }

    val list = checks
    val problems = list.orEmpty().filter { it.health == Health.FAIL || it.health == Health.WARN }
    PageList("Fix problems", if (list == null) "Checking" else if (problems.isEmpty()) "Everything looks good" else "${problems.size} to look at", back) {
        val auto = problems.filter { it.auto && it.fix != null }
        if (auto.isNotEmpty()) item {
            Button(
                {
                    scope.launch {
                        auto.forEach { it.fix?.invoke(context) }
                        checks = Diagnostics.run(context)
                        toast("Fixed what could be fixed automatically")
                    }
                },
                Modifier.fillMaxWidth(),
            ) { Text(if (auto.size == 1) "Fix 1 problem" else "Fix ${auto.size} problems") }
        }
        item {
            if (list == null) CircularProgressIndicator(Modifier.padding(16.dp))
            else Group("Checks") {
                val passed = list.count { it.health == Health.OK }
                list.filter { it.health != Health.OK }.sortedByDescending { it.health.ordinal }.plus(if (all) list.filter { it.health == Health.OK } else emptyList()).forEach { c ->
                    CheckRow(c) {
                        scope.launch {
                            c.fix?.invoke(context)?.let(toast)
                            checks = Diagnostics.run(context)
                        }
                    }
                }
                if (passed > 0) FoldRow("$passed passed", if (all) "Hide them again" else "Show what was checked", null, all) { all = !all }
            }
        }
        item {
            Group("Test") {
                ActionRow("Show the effect", "Plays the animation and sound here", "Run", !busy) { ChargeHandler.preview(context) }
                ActionRow("Pretend to plug in", "Unplugs and replugs the charger in software to test the real path. Needs root and takes 8 seconds.", if (busy) "Running" else "Run", !busy) {
                    withRoot {
                        toast(Diagnostics.realPlugTest())
                        checks = Diagnostics.run(context)
                    }
                }
                ActionRow("Restart SystemUI", "Reloads the hook after you change something. Needs root.", "Restart", !busy) {
                    withRoot {
                        val r = Root.sh("killall com.android.systemui || pkill -f com.android.systemui")
                        toast(if (r.ok) "SystemUI is restarting" else "Couldn't restart it: ${r.out}")
                    }
                }
            }
        }
        item {
            Group("Report") {
                NavRow("Activity log", "Everything the app and hooks have done") { open(Page.LOG) }
                ActionRow("LSPosed log", "Copies this module's lines from LSPosed's own log. Needs root.", "Copy", !busy) {
                    withRoot {
                        val out = Root.sh("cat /data/adb/lspd/log/*.log 2>/dev/null | grep -i hypereffects | tail -n 200").out
                        if (out.isBlank()) toast("LSPosed hasn't logged anything about this module")
                        else {
                            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LSPosed log", out))
                            toast("Copied ${out.lines().size} lines")
                        }
                    }
                }
                ContentRow {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button({
                            scope.launch {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_SUBJECT, "HyperEffects report")
                                    .putExtra(Intent.EXTRA_TEXT, Diagnostics.report(context).takeLast(90_000))
                                context.startActivity(Intent.createChooser(send, "Share report"))
                            }
                        }, Modifier.weight(1f)) { Text("Share report") }
                        OutlinedButton({ save.launch("hypereffects-report.txt") }, Modifier.weight(1f)) { Text("Save report") }
                    }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(c: Check, onFix: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (icon, tint) = when (c.health) {
        Health.OK -> Icons.Rounded.CheckCircle to scheme.primary
        Health.INFO -> Icons.Rounded.Info to scheme.onSurfaceVariant
        Health.WARN -> Icons.Rounded.Warning to scheme.tertiary
        Health.FAIL -> Icons.Rounded.Error to scheme.error
    }
    val spoken = when (c.health) { Health.OK -> "Good"; Health.INFO -> "Note"; Health.WARN -> "Warning"; Health.FAIL -> "Problem" }
    ContentRow {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, spoken, Modifier.size(24.dp), tint = tint)
            Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp)) {
                Text(c.title, style = MaterialTheme.typography.bodyLarge)
                Text(c.detail, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
            if (c.fixLabel != null && c.health != Health.OK) FilledTonalButton(onFix) { Text(c.fixLabel) }
        }
    }
}

@Composable
private fun ActionRow(title: String, detail: String, action: String, enabled: Boolean, onClick: () -> Unit) =
    InfoRow(title, detail) { FilledTonalButton(onClick, enabled = enabled) { Text(action) } }

@Composable
fun LogScreen(back: () -> Unit) {
    val lines by AppLog.lines.collectAsState()
    var onlyProblems by remember { mutableStateOf(false) }
    val shown = lines.asReversed().filter { !onlyProblems || it.level != 'I' }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.MEDIUM) }
    PageList("Activity log", "Newest first", back) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(onlyProblems, { onlyProblems = !onlyProblems }, { Text("Only problems") })
                TextButton({ AppLog.clear() }, enabled = lines.isNotEmpty()) { Text("Clear") }
            }
        }
        if (shown.isEmpty()) item { Text("Nothing here yet", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(shown.size) { i ->
            val l = shown[i]
            Column(Modifier.padding(horizontal = 8.dp)) {
                Text(
                    "${format.format(Date(l.time))}  ${l.source}",
                    style = MaterialTheme.typography.labelMedium, fontFamily = FontFamily.Monospace,
                    color = when (l.level) {
                        'E' -> MaterialTheme.colorScheme.error
                        'W' -> MaterialTheme.colorScheme.tertiary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Text(l.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
fun HistoryScreen(back: () -> Unit) {
    val sessions by History.sessions.collectAsState()
    val done = sessions.filter { it.end > 0 }
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    PageList("Charging history", if (sessions.isEmpty()) null else "Last ${sessions.size} times you plugged in", back) {
        if (sessions.isEmpty()) item { Text("Your charging sessions will show up here after you plug in.", Modifier.padding(8.dp)) }
        if (done.isNotEmpty()) item {
            Group("Average") {
                InfoRow(
                    "${done.map { it.durationMin }.average().toInt()} min per charge",
                    "Plugged in at ${done.map { it.startLevel }.average().toInt()}%, unplugged at ${done.map { it.endLevel }.average().toInt()}%. Hottest: ${"%.1f".format(done.maxOf { it.maxTemp })} °C",
                )
            }
        }
        if (sessions.isNotEmpty()) {
            item {
                Group("Sessions") {
                    sessions.take(60).forEach { s ->
                        val range = if (s.end > 0) "${s.startLevel}% to ${s.endLevel}%, ${s.durationMin} min" else "From ${s.startLevel}%"
                        InfoRow(range, "${format.format(Date(s.start))}, ${s.type}\n${s.outcome}")
                    }
                }
            }
            item { TextButton({ History.clear() }) { Text("Clear history") } }
        }
    }
}
