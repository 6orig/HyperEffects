package com.hypereffects.app.core

import android.content.Context
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

enum class MediaKind { SOUND, VIDEO, IMAGE, LOTTIE }

data class MediaItem(val id: String, val name: String, val kind: MediaKind, val size: Long, val durationMs: Long) {
    val ref get() = "file:$id"
}

/**
 * Files the user picked. They are copied into app storage so they keep working if the original is
 * moved or deleted, and so they can be read when the phone is locked.
 */
object MediaLibrary {
    private const val MAX_BYTES = 300L * 1024 * 1024
    private lateinit var dir: File
    val items = MutableStateFlow<List<MediaItem>>(emptyList())

    fun init(context: Context) {
        dir = File(context.filesDir, "media").apply { mkdirs() }
        dir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
        items.value = runCatching {
            val a = JSONArray(File(dir, "index.json").readText())
            (0 until a.length()).map { i ->
                a.getJSONObject(i).run { MediaItem(getString("id"), getString("name"), MediaKind.valueOf(getString("kind")), getLong("size"), getLong("dur")) }
            }.filter { File(dir, it.id).exists() }
        }.getOrDefault(emptyList())
    }

    fun file(ref: String): File? = ref.removePrefix("file:").takeIf { ref.startsWith("file:") && '/' !in it }?.let { File(dir, it) }?.takeIf { it.exists() }

    fun item(ref: String): MediaItem? = items.value.firstOrNull { it.ref == ref }

    /** Copies [uri] in and checks that it really plays. Throws [IOException] with a readable message if not. */
    suspend fun import(context: Context, uri: Uri, wantSound: Boolean): MediaItem = withContext(Dispatchers.IO) {
        val cr = context.contentResolver
        val name = runCatching {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        val mime = cr.getType(uri).orEmpty()
        val ext = name.substringAfterLast('.', "").lowercase()

        val part = File(dir, "${UUID.randomUUID()}.part")
        try {
            (cr.openInputStream(uri) ?: throw IOException("Couldn't open $name")).use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw IOException("$name is larger than 300 MB")
                        out.write(buf, 0, n)
                    }
                    if (total == 0L) throw IOException("$name is empty")
                }
            }
            val kind = if (wantSound) MediaKind.SOUND else kindOf(ext, mime)
            val duration = verify(part, kind, name)
            val safeExt = when {
                kind == MediaKind.LOTTIE && ext == "lottie" -> "zip"
                ext.matches(Regex("[a-z0-9]{1,5}")) -> ext
                else -> "bin"
            }
            val id = "${UUID.randomUUID()}.$safeExt"
            if (!part.renameTo(File(dir, id))) throw IOException("Couldn't save $name")
            val item = MediaItem(id, name.substringBeforeLast('.').ifBlank { name }, kind, File(dir, id).length(), duration)
            save(listOf(item) + items.value)
            AppLog.i("library", "Added ${kind.name.lowercase()} \"${item.name}\"")
            item
        } catch (e: SecurityException) {
            throw IOException("No permission to read $name", e)
        } finally {
            part.delete()
        }
    }

    fun kindOf(ext: String, mime: String): MediaKind = when {
        ext in setOf("json", "lottie", "zip", "tgs") || mime == "application/json" -> MediaKind.LOTTIE
        mime.startsWith("image/") || ext in setOf("gif", "webp", "png", "jpg", "jpeg", "heic", "avif", "bmp") -> MediaKind.IMAGE
        else -> MediaKind.VIDEO
    }

    private fun verify(f: File, kind: MediaKind, name: String): Long = when (kind) {
        MediaKind.SOUND, MediaKind.VIDEO -> {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(f.path)
                val key = if (kind == MediaKind.SOUND) MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO else MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO
                if (r.extractMetadata(key) == null) throw IOException("$name has no ${if (kind == MediaKind.SOUND) "sound" else "video"} in it")
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            } catch (e: RuntimeException) {
                throw IOException("This phone can't play $name", e)
            } finally {
                runCatching { r.release() }
            }
        }
        MediaKind.IMAGE -> {
            try {
                ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) { d, info, _ -> d.setTargetSampleSize(maxOf(1, info.size.width / 256)) }
            } catch (e: IOException) {
                throw IOException("This phone can't open $name", e)
            }
            0
        }
        MediaKind.LOTTIE -> {
            val head = f.inputStream().use { s -> ByteArray(2).also { s.read(it) } }
            val zip = head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte()
            val gz = head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte()
            if (!zip && !gz && runCatching { JSONObject(f.readText()).has("layers") }.getOrDefault(false).not()) {
                throw IOException("$name isn't a Lottie animation")
            }
            0
        }
    }

    fun rename(item: MediaItem, name: String) {
        if (name.isNotBlank()) save(items.value.map { if (it.id == item.id) it.copy(name = name.trim()) else it })
    }

    /** Deletes the file and moves anything that used it back to a default. */
    fun delete(item: MediaItem) {
        File(dir, item.id).delete()
        save(items.value.filter { it.id != item.id })
        val ref = item.ref
        if (Prefs.animation == ref) Prefs.animation = "preset:liquid_glass"
        if (Prefs.animationWireless == ref) Prefs.animationWireless = "preset:material_you"
        if (Prefs.soundConnect == ref) Prefs.soundConnect = "builtin:glass"
        if (Prefs.soundDisconnect == ref) Prefs.soundDisconnect = "stock"
        if (Prefs.soundFull == ref) Prefs.soundFull = "silent"
        if (ref in Prefs.favourites) Prefs.favourites = Prefs.favourites - ref
    }

    fun totalSize(): Long = items.value.sumOf { it.size }

    @Synchronized
    private fun save(list: List<MediaItem>) {
        items.value = list
        val tmp = File(dir, "index.tmp")
        tmp.writeText(JSONArray(list.map {
            JSONObject().put("id", it.id).put("name", it.name).put("kind", it.kind.name).put("size", it.size).put("dur", it.durationMs)
        }).toString())
        tmp.renameTo(File(dir, "index.json"))
    }
}

fun formatSize(bytes: Long): String = when {
    bytes < 1024 * 1024 -> "${(bytes / 1024).coerceAtLeast(1)} KB"
    else -> "%.1f MB".format(bytes / 1048576f)
}
