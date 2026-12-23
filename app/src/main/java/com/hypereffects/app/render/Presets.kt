package com.hypereffects.app.render

import com.hypereffects.app.core.MediaLibrary

/** [textInside] is false when the readout should sit below the artwork rather than in its centre. */
class Preset(val id: String, val name: String, val description: String, val textInside: Boolean = true, val create: () -> Renderer) {
    val ref get() = "preset:$id"
}

object Presets {
    val all = listOf(
        Preset("liquid_glass", "Liquid Glass", "A glass drop that bends the light behind it and fills with charge") { LiquidGlass() },
        Preset("material_you", "Material You", "Soft shapes and a wavy ring in your wallpaper colours") { MaterialYou() },
        Preset("ripple", "Ripple Bloom", "Rings that spread from the centre, with sparkles") { RippleBloom() },
        Preset("lightning", "Lightning", "Branching arcs around a bright core") { Lightning() },
        Preset("aurora", "Aurora", "Northern lights drifting over stars") { Aurora() },
        Preset("vortex", "Particle Vortex", "Dust spiralling into the battery") { Vortex() },
        Preset("tide", "Rising Tide", "The screen fills with liquid up to your battery level") { Tide() },
        Preset("ring", "Hyper Ring", "A precise segmented gauge") { HyperRing() },
        Preset("warp", "Warp Drive", "Stars streaking past") { Warp() },
        Preset("plasma", "Plasma Orb", "A ball of living energy") { Plasma() },
        Preset("rain", "Data Rain", "Falling columns of glyphs") { DataRain() },
        Preset("pulse", "Pulse", "A heartbeat line in time with the charge") { Pulse() },
        Preset("orbit", "Orbit", "Planets circling on tilted paths") { Orbit() },
        Preset("fireworks", "Fireworks", "Bursts across the whole screen") { Fireworks() },
        Preset("stream", "Power Stream", "Current flowing up from the charging port") { PowerStream() },
        Preset("minimal", "Minimal", "One thin line and your percentage") { Minimal() },
    )

    fun byRef(ref: String) = all.firstOrNull { it.ref == ref }
    fun exists(ref: String) = byRef(ref) != null || MediaLibrary.file(ref) != null
    fun nameOf(ref: String) = byRef(ref)?.name ?: MediaLibrary.item(ref)?.name ?: "Missing animation"
}
