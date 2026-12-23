package com.hypereffects.app.core

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

data class ShellResult(val code: Int, val out: String) {
    val ok get() = code == 0
}

/** Runs commands through `su`. Never call [run] on the main thread. */
object Root {
    enum class State { UNKNOWN, GRANTED, DENIED }

    val state = mutableStateOf(State.UNKNOWN)
    val granted get() = state.value == State.GRANTED

    fun run(cmd: String, timeoutSec: Long = 20): ShellResult = exec(listOf("su", "-c", cmd), timeoutSec)

    fun exec(argv: List<String>, timeoutSec: Long = 20): ShellResult = try {
        val p = ProcessBuilder(argv).redirectErrorStream(true).start()
        val sb = StringBuilder()
        val reader = thread { runCatching { p.inputStream.bufferedReader().forEachLine { synchronized(sb) { sb.appendLine(it) } } } }
        if (p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
            reader.join(1000)
            ShellResult(p.exitValue(), synchronized(sb) { sb.toString().trim() })
        } else {
            p.destroyForcibly()
            ShellResult(-2, "Timed out after ${timeoutSec}s")
        }
    } catch (e: Exception) {
        ShellResult(-1, e.message ?: "su not found")
    }

    /** Asks for root. The root manager may show a prompt, hence the long timeout. */
    fun requestBlocking(): Boolean {
        val r = run("id", 45)
        val ok = r.ok && r.out.contains("uid=0")
        state.value = if (ok) State.GRANTED else State.DENIED
        Prefs.rootGranted = ok
        AppLog.add(if (ok) 'I' else 'W', "root", if (ok) "Root access granted" else "No root access: ${r.out.ifBlank { "denied" }}")
        return ok
    }

    suspend fun request(): Boolean = withContext(Dispatchers.IO) { requestBlocking() }

    suspend fun sh(cmd: String, timeoutSec: Long = 20): ShellResult = withContext(Dispatchers.IO) { run(cmd, timeoutSec) }

    /** Grants everything the app needs in one go. */
    fun grantAll(context: Context): ShellResult {
        val p = context.packageName
        return run(
            """
            pm grant $p android.permission.POST_NOTIFICATIONS 2>/dev/null
            appops set $p SYSTEM_ALERT_WINDOW allow
            appops set $p RUN_ANY_IN_BACKGROUND allow 2>/dev/null
            appops set $p 10020 allow 2>/dev/null
            appops set $p 10021 allow 2>/dev/null
            appops set $p 10008 allow 2>/dev/null
            dumpsys deviceidle whitelist +$p >/dev/null
            appops get $p SYSTEM_ALERT_WINDOW
            """.trimIndent(),
        )
    }
}
