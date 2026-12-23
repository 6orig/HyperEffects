package com.hypereffects.app.render

import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Projects

/** An animation that is drawn, not played from a file. [project] is set when the editor can open it as it is. */
class Preset(val id: String, val name: String, val description: String, val project: Project? = null, val ref: String = "preset:$id", val create: () -> Renderer) {
    constructor(p: Project, ref: String = "preset:${p.id}") : this(p.id, p.name, p.about, p, ref, { StudioRenderer(p) })
}

object Presets {
    val builtIn = listOf(
        Preset("liquid_glass", "Liquid Glass", "A glass drop that fills with glowing liquid") { LiquidGlass() },
        Preset("material_you", "Material You", "Morphing shapes and a wavy ring in your wallpaper colours") { MaterialYou() },
        Preset("black_hole", "Black Hole", "Light bending around a spinning disc") { BlackHole() },
        Preset("liquid_metal", "Liquid Metal", "Chrome drops that merge and split") { LiquidMetal() },
        Preset("ripple", "Ripple Bloom", "Rings of light with flying sparks") { RippleBloom() },
        Preset("lightning", "Lightning", "Forked bolts that strike and cool") { Lightning() },
        Preset("aurora", "Aurora", "Curtains of northern lights") { Aurora() },
        Preset("nebula", "Nebula", "Swirling star clouds") { Nebula() },
        Preset("inferno", "Inferno", "A ring of fire throwing embers") { Inferno() },
        Preset("vortex", "Particle Vortex", "Light spiralling into the battery") { Vortex() },
        Preset("galaxy", "Galaxy", "A spinning spiral of stars") { Galaxy() },
        Preset("tide", "Rising Tide", "The screen fills with water up to your battery level") { Tide() },
        Preset("ring", "Hyper Ring", "A precise gauge with racing light") { HyperRing() },
        Preset("reactor", "Reactor", "An energy core powering up") { Reactor() },
        Preset("comet", "Comet Ring", "Two comets chasing each other") { CometRing() },
        Preset("warp", "Warp Drive", "Stars streaking past at light speed") { Warp() },
        Preset("tunnel", "Hyper Tunnel", "Flying through neon gates") { HyperTunnel() },
        Preset("plasma", "Plasma Orb", "Arcs dancing inside a glowing ball") { Plasma() },
        Preset("hologram", "Hologram", "A globe projected from the charging port") { Hologram() },
        Preset("circuit", "Circuit", "Current racing along copper into the chip") { Circuit() },
        Preset("hex", "Hex Shield", "Energy tiles lighting up in waves") { HexShield() },
        Preset("dna", "DNA", "A double helix wound into a ring") { Dna() },
        Preset("sound_ring", "Sound Ring", "Bars dancing around the battery") { SoundRing() },
        Preset("neon_waves", "Neon Waves", "Glowing ribbons flowing across the screen") { NeonWaves() },
        Preset("jellyfish", "Jellyfish", "A drifting jellyfish with trailing arms") { Jellyfish() },
        Preset("butterflies", "Butterflies", "Glowing wings circling the light") { Butterflies() },
        Preset("blossom", "Blossom", "An opening flower and falling petals") { Blossom() },
        Preset("fireflies", "Fireflies", "Warm lights above swaying grass") { Fireflies() },
        Preset("bubbles", "Soap Bubbles", "Shimmering bubbles that rise and pop") { SoapBubbles() },
        Preset("frost", "Frost", "Ice crystals growing in falling snow") { Frost() },
        Preset("rain", "Data Rain", "Falling columns of glyphs") { DataRain() },
        Preset("pulse", "Pulse", "A heartbeat with shock waves") { Pulse() },
        Preset("orbit", "Orbit", "Planets circling on tilted paths") { Orbit() },
        Preset("fireworks", "Fireworks", "Rockets and glittering bursts") { Fireworks() },
        Preset("stream", "Power Stream", "Current flowing up from the charging port") { PowerStream() },
        Preset("minimal", "Minimal", "One line of light and your percentage") { Minimal() },
    )

    val all by lazy { builtIn + StudioGallery.all.map { Preset(it) } }
    private val refs by lazy { all.associateBy { it.ref } }

    fun byRef(ref: String): Preset? = refs[ref] ?: Projects.preset(ref)
    fun exists(ref: String) = byRef(ref) != null || MediaLibrary.file(ref) != null
    fun nameOf(ref: String) = byRef(ref)?.name ?: MediaLibrary.item(ref)?.name ?: "Missing animation"
}
