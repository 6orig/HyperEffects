package com.hypereffects.app.core

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hypereffects.app.render.Controls
import com.hypereffects.app.render.Layer
import com.hypereffects.app.render.Preset
import com.hypereffects.app.render.Presets
import com.hypereffects.app.render.Project
import com.hypereffects.app.render.Studio
import com.hypereffects.app.render.Values
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Animations the user made. Their refs start with "mine:". */
object Projects {
    const val MAX_LAYERS = 24
    private const val PREFIX = "mine:"
    private var file: File? = null
    private val writer = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val ready = HashMap<String, Preset>()

    var list by mutableStateOf<List<Project>>(emptyList())
        private set

    fun init(context: Context) {
        val f = File(context.filesDir, "animations.json")
        file = f
        if (!f.exists()) return
        runCatching { list = read(JSONArray(f.readText())) }.onFailure {
            // Keep the unreadable file rather than writing over it.
            f.renameTo(File(f.path + ".bad"))
            AppLog.e("editor", "Couldn't read your animations", it)
        }
    }

    fun ref(p: Project) = PREFIX + p.id
    fun byId(id: String) = list.firstOrNull { it.id == id }

    /** The same object until the project changes, so a running animation isn't restarted. */
    @Synchronized
    fun preset(ref: String): Preset? {
        if (!ref.startsWith(PREFIX)) return null
        val p = byId(ref.removePrefix(PREFIX)) ?: return null
        ready[ref]?.let { if (it.project === p) return it }
        return Preset(p, ref).also { ready[ref] = it }
    }

    fun newId() = UUID.randomUUID().toString()

    fun save(p: Project) {
        list = if (byId(p.id) == null) listOf(p) + list else list.map { if (it.id == p.id) p else it }
        write()
    }

    fun delete(p: Project) {
        list = list.filter { it.id != p.id }
        Prefs.forget(ref(p))
        write()
    }

    /** A copy the editor can open: of the user's own, of a studio animation, or with a built-in one underneath. */
    fun copyOf(preset: Preset): Project {
        val name = "My ${preset.name}".take(40)
        preset.project?.let { return it.copy(id = newId(), name = if (preset.ref.startsWith(PREFIX)) "${it.name} copy".take(40) else name) }
        val scene = Studio.scene.empty().with("base", preset.id).with("plate", false).with("gauge", false).with("aura", 0f)
        return Project(newId(), name, "Based on ${preset.name}", scene, emptyList())
    }

    private fun write() {
        val f = file ?: return
        val now = list
        writer.execute {
            runCatching {
                val tmp = File(f.path + ".tmp")
                tmp.writeText(toJson(now).toString())
                check(tmp.renameTo(f))
            }.onFailure { AppLog.e("editor", "Couldn't save your animations", it) }
        }
    }

    fun toJson(all: List<Project> = list) = JSONArray(all.map(::toJson))

    private fun read(a: JSONArray) = (0 until a.length()).map { fromJson(a.getJSONObject(it)) }

    /** Adds the animations in a backup, replacing those with the same id. */
    fun restore(a: JSONArray) = read(a).reversed().forEach(::save)

    private fun toJson(v: Values) = JSONObject().apply { v.map.forEach { (k, x) -> put(k, if (x is Float) x.toDouble() else x) } }

    fun toJson(p: Project): JSONObject = JSONObject()
        .put("app", "HyperEffects").put("animation", 1)
        .put("id", p.id).put("name", p.name).put("about", p.about).put("scene", toJson(p.scene))
        .put("layers", JSONArray(p.layers.map { JSONObject().put("id", it.id).put("name", it.name).put("hidden", it.hidden).put("locked", it.locked).put("v", toJson(it.v)) }))

    /** Unknown or out-of-range values fall back to something valid, so a file from another version still opens. */
    private fun values(of: Controls, o: JSONObject?): Values {
        var v = of.empty()
        o?.keys()?.forEach { k -> v = v.with(k, o.get(k)) }
        return v
    }

    /** @throws org.json.JSONException or IllegalArgumentException if this isn't one of our animations. */
    fun fromJson(o: JSONObject): Project {
        require(o.optString("app") == "HyperEffects" && o.has("animation")) { "Not a HyperEffects animation" }
        val a = o.getJSONArray("layers")
        val layers = (0 until minOf(a.length(), MAX_LAYERS)).map { i ->
            a.getJSONObject(i).run { Layer(i + 1, optString("name").ifBlank { "Layer ${i + 1}" }.take(40), values(Studio.layer, optJSONObject("v")), optBoolean("hidden"), optBoolean("locked")) }
        }
        return Project(o.optString("id").ifBlank { newId() }, o.optString("name").ifBlank { "Untitled" }.take(40), o.optString("about").take(120), values(Studio.scene, o.optJSONObject("scene")), layers)
    }

    /** Reads a shared animation as a new one of the user's own, or null if [text] isn't one. */
    fun fromText(text: String): Project? = runCatching { fromJson(JSONObject(text.trim())).copy(id = newId()) }.getOrNull()
}
