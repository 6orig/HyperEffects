package com.hypereffects.app.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.hypereffects.app.core.Projects
import com.hypereffects.app.render.Control
import com.hypereffects.app.render.Layer
import com.hypereffects.app.render.Project
import com.hypereffects.app.render.Studio
import com.hypereffects.app.render.Presets
import com.hypereffects.app.render.Values
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/** What the editor screen is working on, and every change it can make. */
class Editor(private val original: Project) {
    var project by mutableStateOf(original)
        private set
    private var past by mutableStateOf<List<Project>>(emptyList())
    private var future by mutableStateOf<List<Project>>(emptyList())
    private var tag: String? = null
    private var changedAt = 0L

    /** Id of the layer being changed, or 0 for the scene. */
    var selected by mutableIntStateOf(original.layers.lastOrNull()?.id ?: 0)
        private set

    // How the preview plays. None of this is saved.
    var time by mutableFloatStateOf(0f)
    var playing by mutableStateOf(true)
    var rate by mutableFloatStateOf(1f)
    var loop by mutableStateOf(false)
    var level by mutableFloatStateOf(.64f)
    var solo by mutableStateOf(false)
    var guides by mutableStateOf(false)
    var snap by mutableStateOf(true)
    var behind by mutableStateOf("theme") // theme | dark | light

    val layer get() = project.layers.firstOrNull { it.id == selected }
    val values: Values get() = layer?.v ?: project.scene
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    /** The project as the preview should draw it. */
    val shown: Project by derivedStateOf {
        if (solo && layer != null) project.copy(layers = project.layers.filter { it.id == selected }) else project
    }

    /** Changes with the same [tag] in quick succession, like one drag of a slider, undo together. */
    fun change(next: Project, tag: String? = null) {
        if (next === project) return
        val now = System.nanoTime()
        if (tag == null || tag != this.tag || now - changedAt > 900_000_000L) past = (past + project).takeLast(100)
        this.tag = tag
        changedAt = now
        future = emptyList()
        project = next
        if (selected != 0 && layer == null) selected = 0
    }

    fun undo() {
        val last = past.lastOrNull() ?: return
        future = future + project
        past = past.dropLast(1)
        jump(last)
    }

    fun redo() {
        val next = future.lastOrNull() ?: return
        past = past + project
        future = future.dropLast(1)
        jump(next)
    }

    private fun jump(p: Project) {
        project = p
        tag = null
        raw = null
        if (selected != 0 && layer == null) selected = p.layers.lastOrNull()?.id ?: 0
    }

    private fun edit(tag: String? = null, f: (Layer) -> Layer) {
        change(project.copy(layers = project.layers.map { if (it.id == selected) f(it) else it }), tag)
    }

    fun setAll(v: Values, tag: String? = null) {
        if (selected == 0) change(project.copy(scene = v), tag) else if (layer?.locked == false) edit(tag) { it.copy(v = v) }
    }

    fun set(key: String, value: Any) = setAll(values.with(key, value), "$selected.$key")
    fun reset(key: String) = setAll(values.without(listOf(key)))
    fun resetGroup(group: String) = setAll(values.without(keys(group)))
    private fun keys(vararg groups: String) = values.of.all.filter { it.group in groups }.map { it.key }

    /** Puts on a ready-made look, replacing the paint and colours. */
    fun look(r: Studio.Ready) = setAll(merge(values.without(keys("Paint", "Colour")), r.v))

    /** Puts on a ready-made movement. Copies are only rearranged by the ones that need copies. */
    fun move(r: Studio.Ready) = setAll(merge(values.without(if ("pattern" in r.v.map) keys("Move", "Copies") else keys("Move")), r.v))

    private fun merge(a: Values, b: Values) = b.map.entries.fold(a) { v, (k, x) -> v.with(k, x) }

    /** Random settings for one group, kept within reach so the result still looks like something. */
    fun randomise(group: String, r: Random = Random.Default) {
        var v = values.without(keys(group))
        for (c in v.of.all) if (c.group == group && c.key !in setOf("alpha", "base", "words", "arc") && r.nextFloat() < .4f) v = v.with(c.key, random(c, r))
        setAll(v)
    }

    private fun random(c: Control, r: Random): Any = when (val d = c.default) {
        is Float -> d + (c.min + r.nextFloat() * (c.max - c.min) - d) * .45f
        is Boolean -> r.nextBoolean()
        else -> c.options.random(r).first
    }

    fun select(id: Int) {
        selected = id
        tag = null
        raw = null
    }

    fun add(name: String, v: Values): Boolean {
        if (project.layers.size >= Projects.MAX_LAYERS) return false
        val l = Layer(project.nextId(), name, v)
        val at = project.layers.indexOfFirst { it.id == selected } + 1
        val into = if (at == 0) project.layers.size else at
        change(project.copy(layers = project.layers.take(into) + l + project.layers.drop(into)))
        select(l.id)
        return true
    }

    fun duplicate() = layer?.let { add("${it.name} copy".take(40), it.v) } ?: false
    fun rename(name: String) = edit { it.copy(name = name.trim().take(40)) }
    fun hide() = edit { it.copy(hidden = !it.hidden) }
    fun lock() = edit { it.copy(locked = !it.locked) }

    fun remove() {
        val i = project.layers.indexOfFirst { it.id == selected }
        if (i < 0) return
        val left = project.layers.filter { it.id != selected }
        change(project.copy(layers = left))
        select((left.getOrNull(i) ?: left.lastOrNull())?.id ?: 0)
    }

    /** Moves the layer by [by] places, positive towards the front. */
    fun shift(by: Int) {
        val i = project.layers.indexOfFirst { it.id == selected }
        if (i < 0) return
        val to = (i + by).coerceIn(0, project.layers.lastIndex)
        if (to == i) return
        val l = project.layers.toMutableList()
        l.add(to, l.removeAt(i))
        change(project.copy(layers = l))
    }

    fun title(name: String) = change(project.copy(name = name.trim().take(40)))
    fun startOver() = change(original)

    fun swapColours() {
        val v = values
        setAll(listOf("colour" to "colour2", "hue" to "hue2", "sat" to "sat2", "bri" to "bri2").fold(v) { a, (x, y) -> a.with(x, v[y]).with(y, v[x]) })
    }

    fun centre() = setAll(values.without(listOf("x", "y", "anchor")))
    fun turnBy(deg: Float) = setAll(values.with("turn", wrap(values.f("turn") + deg)))

    /** The other way round, everything that spins or runs. */
    fun reverse() = setAll(listOf("spin", "pat_spin", "arc_run", "grad_spin", "cycle").fold(values) { v, k -> v.with(k, -v.f(k)) })

    // Where the fingers have put the layer, before snapping.
    private var raw: FloatArray? = null
    private var rawAt = 0L

    /** Moves, resizes and turns by what the fingers did. [dx] and [dy] are shares of half the preview. */
    fun gesture(dx: Float, dy: Float, zoom: Float, turn: Float) {
        val now = System.nanoTime()
        val v = values
        val scene = selected == 0
        val size = if (scene) "zoom" else "size"
        val r = raw?.takeIf { now - rawAt < 400_000_000L } ?: floatArrayOf(if (scene) 0f else v.f("x"), if (scene) 0f else v.f("y"), v.f(size), v.f("turn"))
        r[0] += dx
        r[1] += dy
        r[2] = (r[2] * zoom).coerceIn(.02f, 4f)
        r[3] = wrap(r[3] + turn)
        raw = r
        rawAt = now
        fun near(x: Float, step: Float, reach: Float): Float {
            val s = (x / step).roundToInt() * step
            return if (snap && abs(x - s) < reach) s else x
        }
        var n = v.with(size, r[2]).with("turn", near(r[3], 45f, 4f))
        if (!scene) n = n.with("x", near(r[0], .5f, .035f)).with("y", near(r[1], .5f, .025f))
        setAll(n, "$selected.gesture")
    }

    private fun wrap(a: Float) = ((a + 540) % 360 + 360) % 360 - 180

    /** One layer each from a few finished animations, in one new combination. */
    fun surprise(r: Random = Random.Default) = change(mix(project.id, project.name, r))

    companion object {
        /** The last layer copied, kept while the app runs so it can go into another animation. */
        var clip by mutableStateOf<Layer?>(null)

        fun blank() = Project(Projects.newId(), "My animation", "Made in the editor", Studio.scene.empty(), listOf(Layer(1, "Neon ring", Studio.starts.first { it.name == "Neon ring" }.v)))

        fun mix(id: String = Projects.newId(), name: String = "Surprise", r: Random = Random.Default): Project {
            val from = Presets.all.mapNotNull { it.project }.shuffled(r).take(3)
            val layers = from.map { it.layers.random(r) }.sortedByDescending { it.v.f("size") }.mapIndexed { i, l ->
                val v = if (l.v.s("colour") in setOf("c1", "c2", "c3", "own", "white")) l.v.with("colour", listOf("c1", "c2", "c3").random(r)) else l.v
                l.copy(id = i + 1, v = v, hidden = false, locked = false)
            }
            return Project(id, name, "A mix of ${from.joinToString(", ") { it.name }}", from[0].scene, layers)
        }
    }
}
