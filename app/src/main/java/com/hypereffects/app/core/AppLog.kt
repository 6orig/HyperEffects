package com.hypereffects.app.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

data class LogLine(val time: Long, val level: Char, val source: String, val text: String) {
    fun format(): String =
        SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(Date(time)) + " $level/$source: $text"
}

/** A small persistent log that both the app and the hooks write to. */
object AppLog {
    private const val MAX = 400
    private val io = Executors.newSingleThreadExecutor()
    private val state = MutableStateFlow<List<LogLine>>(emptyList())
    private var file: File? = null
    val lines: StateFlow<List<LogLine>> = state

    fun init(context: Context) {
        val f = File(context.filesDir, "log.tsv")
        file = f
        state.value = runCatching {
            f.readLines().takeLast(MAX).mapNotNull { row ->
                val p = row.split('\t', limit = 4)
                if (p.size == 4) LogLine(p[0].toLong(), p[1].first(), p[2], p[3]) else null
            }
        }.getOrDefault(emptyList())
    }

    fun i(source: String, text: String) = add('I', source, text)
    fun w(source: String, text: String) = add('W', source, text)
    fun e(source: String, text: String, t: Throwable? = null) =
        add('E', source, if (t == null) text else "$text: ${t.javaClass.simpleName}: ${t.message}")

    @Synchronized
    fun add(level: Char, source: String, text: String) {
        Log.println(if (level == 'E') Log.ERROR else if (level == 'W') Log.WARN else Log.INFO, "HyperEffects", "$source: $text")
        val line = LogLine(System.currentTimeMillis(), level, source.take(24), text.replace(Regex("[\t\r\n]+"), " ").take(600))
        val next = (state.value + line).takeLast(MAX)
        state.value = next
        io.execute { save(next) }
    }

    fun clear() {
        state.value = emptyList()
        io.execute { save(emptyList()) }
    }

    /** Writes synchronously; the process is about to die. */
    fun crash(t: Throwable) {
        val frames = generateSequence(t) { it.cause }.last()
        val where = frames.stackTrace.firstOrNull { it.className.startsWith("com.hypereffects") } ?: frames.stackTrace.firstOrNull()
        val line = LogLine(System.currentTimeMillis(), 'E', "crash", "${frames.javaClass.simpleName}: ${frames.message} at $where".replace('\t', ' ').replace('\n', ' '))
        state.value = (state.value + line).takeLast(MAX)
        save(state.value)
    }

    private fun save(list: List<LogLine>) {
        runCatching { file?.writeText(list.joinToString("\n") { "${it.time}\t${it.level}\t${it.source}\t${it.text}" }) }
    }
}
