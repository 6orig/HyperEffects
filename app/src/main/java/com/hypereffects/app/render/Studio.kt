package com.hypereffects.app.render

/** One thing the editor can change. The screens, the file format and the tests are all built from these. */
class Control(
    val key: String, val title: String, val group: String, val default: Any,
    val min: Float = 0f, val max: Float = 1f, val unit: String = "", val options: List<Pair<String, String>> = emptyList(), val detail: String? = null,
) {
    fun clean(v: Any?): Any = when (default) {
        is Float -> (v as? Number)?.toFloat()?.takeIf { it.isFinite() }?.coerceIn(min, max) ?: default
        is Boolean -> v as? Boolean ?: default
        else -> (v as? String)?.takeIf { s -> options.isEmpty() || options.any { it.first == s } }?.take(60) ?: default
    }
}

/** Values that differ from the default. Never changed in place, so undo is just keeping the old one. */
class Values(val of: Controls, val map: Map<String, Any> = emptyMap()) {
    operator fun get(key: String): Any = map[key] ?: of.byKey.getValue(key).default
    /** Whether this value was set, rather than just standing at its default. */
    fun has(key: String) = key in map
    fun f(key: String) = this[key] as Float
    fun b(key: String) = this[key] as Boolean
    fun s(key: String) = this[key] as String
    fun with(key: String, value: Any): Values {
        val c = of.byKey[key] ?: return this
        val v = c.clean(value)
        return Values(of, if (v == c.default) map - key else map + (key to v))
    }
    fun without(keys: Collection<String>) = Values(of, map - keys.toSet())
}

class Controls(val all: List<Control>) {
    val byKey = all.associateBy { it.key }
    val groups = all.map { it.group }.distinct()
    fun empty() = Values(this)
}

class Layer(val id: Int, val name: String, val v: Values, val hidden: Boolean = false, val locked: Boolean = false) {
    fun copy(id: Int = this.id, name: String = this.name, v: Values = this.v, hidden: Boolean = this.hidden, locked: Boolean = this.locked) = Layer(id, name, v, hidden, locked)
}

class Project(val id: String, val name: String, val about: String, val scene: Values, val layers: List<Layer>) {
    fun copy(id: String = this.id, name: String = this.name, scene: Values = this.scene, layers: List<Layer> = this.layers) = Project(id, name, about, scene, layers)
    fun nextId() = (layers.maxOfOrNull { it.id } ?: 0) + 1
}

object Studio {
    internal fun opts(s: String) = s.split(',').map { it.trim().split('=').let { p -> p[0] to p.getOrElse(1) { p[0].replaceFirstChar(Char::uppercase) } } }

    val shapes = opts(
        "circle,polygon,star,flower,gear,heart,bolt=Lightning bolt,drop,leaf,moon,cross,arrow,butterfly,infinity,squircle,blob,spiral,line,wave,zigzag,square_wave=Square wave,heartbeat," +
            "half=Half circle,pie,diamond,kite,capsule,egg,rose=Rose curve,astroid,cardioid,spirograph,lissajous,sparkle,burst,cloud,flame,battery,plug,shield,crown,fish,bird,rocket,eye,note=Music note,cat,ghost," +
            "snowflake,clover,chevron,trapezoid,slant=Slanted box,hourglass,bow=Bow tie,bubble=Speech bubble,pin=Map pin,bean,ray,helix,coil,stairs,saw=Saw blade,propeller,mountain,wing,crystal,tree,house,umbrella,tulip,planet,gem=Gemstone,boat,plane=Paper plane,lantern,balloon,cup,trophy,cactus,bell,flag,bulb=Light bulb,mushroom,key,magnet,candy,text=Words",
    )
    val patterns = opts("single=Just one,ring,double=Two rings,arc=Half ring,row,column,grid,spiral,sunflower,scatter,nested=One inside another,wave,vee=V shape,square,heart,cross")
    val paths = opts("none=Stay still,circle,eight=Figure eight,sway,bounce,float,rise,fall,left=Drift left,right=Drift right,burst=Fly outwards,gather=Fly inwards,swirl=Swirl outwards,pendulum,wander,zigzag,hop,orbit=Orbit in 3D")
    val colours = opts("c1=Theme 1,c2=Theme 2,c3=Theme 3,own=My colour,rainbow,level=By battery,fire,ice,gold,white,black")

    private fun f(key: String, title: String, group: String, d: Float, a: Float, b: Float, unit: String = "%", detail: String? = null) = Control(key, title, group, d, a, b, unit, detail = detail)
    private fun b(key: String, title: String, group: String, d: Boolean = false, detail: String? = null) = Control(key, title, group, d, detail = detail)
    private fun p(key: String, title: String, group: String, options: List<Pair<String, String>>, d: String = options[0].first, detail: String? = null) = Control(key, title, group, d, options = options, detail = detail)

    val layer = Controls(listOf(
        p("shape", "Shape", "Shape", shapes),
        f("sides", "Points or sides", "Shape", 5f, 2f, 24f, "n", "For stars, flowers, gears and other repeating shapes"),
        f("depth", "Depth", "Shape", .5f, 0f, 1f, detail = "How deep the points or petals cut in"),
        f("round", "Round corners", "Shape", 0f, 0f, 1f),
        f("wide", "Width", "Shape", 1f, .1f, 3f), f("tall", "Height", "Shape", 1f, .1f, 3f),
        f("twist", "Twist", "Shape", 0f, -180f, 180f, "°"), f("skew", "Slant", "Shape", 0f, -1f, 1f),
        f("wobble", "Wobble", "Shape", 0f, 0f, 1f, detail = "Makes the edge flow like liquid"), f("wobble_n", "Wobble waves", "Shape", 4f, 1f, 16f, "n"), f("wobble_v", "Wobble speed", "Shape", 1f, 0f, 5f, "×"),
        f("rough", "Rough edge", "Shape", 0f, 0f, 1f, detail = "Crackles like electricity"),
        f("arc", "Drawn length", "Shape", 1f, .02f, 1f, detail = "Below 100% only part of the outline is drawn"), f("arc_at", "Starts at", "Shape", 0f, 0f, 1f),
        b("arc_level", "Length follows the battery", "Shape"), f("arc_run", "Run along the outline", "Shape", 0f, -3f, 3f, "×"),
        p("mirror", "Mirror", "Shape", opts("off,side=Left and right,up=Up and down,both=Four ways,six=Six ways,eight=Eight ways")),
        Control("words", "Words", "Shape", "{level}%", detail = "{level} becomes the battery level. Choose the Words shape first."),
        p("font", "Font", "Shape", opts("sans,serif,mono,cursive,condensed,light")), b("bold", "Bold", "Shape"), b("italic", "Italic", "Shape"),

        p("style", "Drawn as", "Paint", opts("fill=Solid,line=Line,both=Solid and line,dots,beads=Glowing beads")),
        f("width", "Line thickness", "Paint", .05f, .005f, .4f), p("cap", "Line ends", "Paint", opts("round,flat,square")), p("join", "Line corners", "Paint", opts("round,sharp,cut")),
        f("dash", "Dashes", "Paint", 0f, 0f, 60f, "n", "0 draws one unbroken line"), f("gap", "Gap between dashes", "Paint", .5f, .05f, .95f),
        f("dots", "Dots along the outline", "Paint", 24f, 2f, 90f, "n"), f("dot_size", "Dot size", "Paint", .06f, .01f, .3f),
        f("alpha", "Opacity", "Paint", 1f, .02f, 1f), p("blend", "Mix with what's below", "Paint", opts("normal,add=Add light,screen,lighten,overlay,erase=Cut out")),
        b("neon", "Neon tube", "Paint", detail = "A white-hot centre with coloured haze"), f("glow", "Glow", "Paint", .3f, 0f, 1f), f("glow_size", "Glow size", "Paint", .5f, .1f, 1.5f),
        f("shade", "3D shading", "Paint", 0f, 0f, 1f), f("shine", "Glass shine", "Paint", 0f, 0f, 1f),
        f("shadow", "Shadow", "Paint", 0f, 0f, 1f), f("shadow_x", "Shadow sideways", "Paint", .05f, -.4f, .4f), f("shadow_y", "Shadow down", "Paint", .08f, -.4f, .4f),
        f("echo", "Outlines around it", "Paint", 0f, 0f, 8f, "n"), f("echo_gap", "Outline spacing", "Paint", .18f, .03f, .6f), b("echo_run", "Outlines travel outwards", "Paint"),

        p("colour", "Colour", "Colour", colours), f("hue", "Hue", "Colour", 210f, 0f, 360f, "°", "For My colour"), f("sat", "Colour strength", "Colour", .8f, 0f, 1f), f("bri", "Brightness", "Colour", 1f, .1f, 1f),
        p("grad", "Second colour", "Colour", opts("none=Off,line=Straight blend,round=From the centre,sweep=Around,copies=Across the copies")),
        p("colour2", "Blend to", "Colour", colours, "c2"), f("hue2", "Second hue", "Colour", 300f, 0f, 360f, "°"), f("sat2", "Second colour strength", "Colour", .8f, 0f, 1f), f("bri2", "Second brightness", "Colour", 1f, .1f, 1f),
        f("grad_turn", "Blend direction", "Colour", 90f, 0f, 360f, "°"), f("grad_spin", "Blend turns", "Colour", 0f, -2f, 2f, "×"), f("grad_mid", "Blend balance", "Colour", .5f, .05f, .95f),
        f("cycle", "Cycle through colours", "Colour", 0f, -2f, 2f, "×"), f("hue_step", "Hue change per copy", "Colour", 0f, -60f, 60f, "°"),
        f("flicker", "Flicker", "Colour", 0f, 0f, 1f), f("flicker_v", "Flicker speed", "Colour", 3f, .2f, 20f, "×"), f("heat", "Towards white", "Colour", 0f, 0f, 1f), f("dark", "Towards black", "Colour", 0f, 0f, 1f),

        f("x", "Sideways", "Place", 0f, -1.2f, 1.2f), f("y", "Up and down", "Place", 0f, -1.2f, 1.2f), f("size", "Size", "Place", 1f, .02f, 4f), f("turn", "Turn", "Place", 0f, -180f, 180f, "°"),
        f("lean", "Lean back", "Place", 0f, 0f, 85f, "°", "Tips the layer away like a plate"), f("lean_dir", "Lean direction", "Place", 0f, -90f, 90f, "°"),
        p("anchor", "Measured from", "Place", opts("centre=Battery,top=Top edge,bottom=Bottom edge,left=Left edge,right=Right edge")),

        p("pattern", "Arrange copies", "Copies", patterns), f("count", "How many", "Copies", 8f, 1f, 80f, "n"), f("spread", "Spacing", "Copies", 1.2f, 0f, 4f),
        f("pat_turn", "Turn the arrangement", "Copies", 0f, -180f, 180f, "°"), f("pat_spin", "Spin the arrangement", "Copies", 0f, -3f, 3f, "×"), b("face", "Point outwards", "Copies", true),
        f("step_size", "Each copy's size", "Copies", 1f, .7f, 1.2f), f("step_fade", "Each copy fades", "Copies", 0f, 0f, 1f), f("step_time", "Each copy later", "Copies", 0f, 0f, 1f, "s"), f("step_turn", "Each copy turns", "Copies", 0f, -60f, 60f, "°"),
        f("rnd_place", "Random place", "Copies", 0f, 0f, 1f), f("rnd_size", "Random size", "Copies", 0f, 0f, 1f), f("rnd_turn", "Random turn", "Copies", 0f, 0f, 1f), f("rnd_time", "Random timing", "Copies", 0f, 0f, 1f), f("seed", "Another random mix", "Copies", 1f, 1f, 50f, "n"),

        p("path", "Moves along", "Move", paths), f("path_size", "Distance", "Move", .5f, 0f, 3f), f("path_v", "Speed", "Move", .5f, 0f, 4f, "×"), f("path_flat", "Flatten the path", "Move", 1f, .1f, 2f),
        f("spin", "Spin", "Move", 0f, -4f, 4f, "×"), f("swing", "Swing", "Move", 0f, 0f, 180f, "°"), f("swing_v", "Swing speed", "Move", .5f, .05f, 4f, "×"),
        f("pulse", "Pulse", "Move", 0f, 0f, 1f), f("pulse_v", "Pulse speed", "Move", .8f, .05f, 6f, "×"), p("pulse_as", "Pulse like", "Move", opts("breath,heart=Heartbeat,bounce,snap,tick=Clock tick,random")),
        f("blink", "Fade in and out", "Move", 0f, 0f, 1f), f("blink_v", "Fade speed", "Move", .6f, .05f, 6f, "×"),
        f("flip", "Flip over", "Move", 0f, -3f, 3f, "×"), p("flip_axis", "Flip like", "Move", opts("door=A door,page=A page")),
        f("shake", "Shake", "Move", 0f, 0f, 1f), f("jelly", "Squash and stretch", "Move", 0f, 0f, 1f), f("jelly_v", "Squash speed", "Move", 1f, .1f, 5f, "×"),
        f("phase", "Start point", "Move", 0f, 0f, 1f), f("fps", "Stop motion", "Move", 0f, 0f, 24f, "n", "0 is perfectly smooth, 8 looks hand-drawn"), b("there_back", "There and back", "Move"),
        f("fade_ends", "Fade at both ends", "Move", .5f, 0f, 1f, detail = "For copies that travel"), f("blur", "Motion blur", "Move", .4f, 0f, 1f), f("speed", "Speed of everything", "Move", 1f, 0f, 4f, "×"),

        p("enter", "Appears by", "Timing", opts("none=Just there,fade=Fading in,grow=Growing,shrink=Shrinking,spin=Spinning in,drop=Dropping in,rise=Rising,left=From the left,right=From the right,draw=Drawing itself,flip=Flipping"), "grow"),
        f("enter_s", "Takes", "Timing", .8f, .05f, 5f, "s"), f("enter_at", "Starts after", "Timing", 0f, 0f, 10f, "s"), p("ease", "Settles", "Timing", opts("spring=Like a spring,smooth=Smoothly,bounce=With a bounce,over=Overshooting,even=Evenly,sharp=Sharply")),
        f("copy_s", "Copies arrive over", "Timing", 0f, 0f, 3f, "s"), f("leave_at", "Goes after", "Timing", 0f, 0f, 30f, "s", "0 keeps it until the end"), f("again", "Repeats every", "Timing", 0f, 0f, 15f, "s", "0 plays its entrance once"),

        f("lv_min", "Only above", "Battery", 0f, 0f, 100f, "l"), f("lv_max", "Only below", "Battery", 100f, 0f, 100f, "l"), f("lv_size", "Grows with the battery", "Battery", 0f, -1f, 1f), f("lv_speed", "Faster with the battery", "Battery", 0f, -1f, 1f),
        f("lv_alpha", "Clearer with the battery", "Battery", 0f, 0f, 1f), f("lv_turn", "Turns with the battery", "Battery", 0f, -1f, 1f), f("lv_count", "More copies with the battery", "Battery", 0f, 0f, 1f), b("lv_fill", "Fills like a battery", "Battery", detail = "Liquid rises inside the shape"),
    ))

    val scene = Controls(listOf(
        p("base", "Built-in animation underneath", "Scene", listOf("none" to "None") + Presets.builtIn.map { it.id to it.name }, detail = "Your layers are drawn on top of it"),
        f("speed", "Speed", "Scene", 1f, .1f, 3f, "×"), f("zoom", "Size", "Scene", 1f, .4f, 2f), f("turn", "Turn", "Scene", 0f, -180f, 180f, "°"), f("spin", "Slow spin", "Scene", 0f, -1f, 1f, "×"),
        f("breathe", "Breathing zoom", "Camera", 0f, 0f, 1f), f("breathe_v", "Breathing speed", "Camera", .3f, .05f, 2f, "×"), f("sway", "Handheld sway", "Camera", 0f, 0f, 1f), f("shake", "Shake at the start", "Camera", 0f, 0f, 1f),
        f("fly", "Zoom in at the start", "Camera", 0f, 0f, 1f), f("tip", "Rock from side to side", "Camera", 0f, 0f, 30f, "°"),
        p("back", "Colour behind", "Backdrop", opts("none=See-through,theme=Theme,blend=Two colours,black,own=My colour")), f("back_a", "How solid", "Backdrop", .6f, 0f, 1f), f("back_hue", "Backdrop hue", "Backdrop", 230f, 0f, 360f, "°"),
        f("stars", "Stars", "Backdrop", 0f, 0f, 1f), f("stars_v", "Stars drift", "Backdrop", .3f, 0f, 3f, "×"), f("rays", "Light rays", "Backdrop", 0f, 0f, 1f), f("aura", "Glow behind the battery", "Backdrop", .3f, 0f, 1f), f("aura_size", "Glow width", "Backdrop", 1f, .3f, 3f),
        f("floor", "Light on the floor", "Backdrop", 0f, 0f, 1f), f("edge", "Glow around the screen", "Backdrop", 0f, 0f, 1f), f("vignette", "Darker corners", "Backdrop", 0f, 0f, 1f), f("lines", "Scan lines", "Backdrop", 0f, 0f, 1f),
        b("plate", "Dark disc behind the number", "Number", true), f("plate_size", "Disc size", "Number", .85f, .3f, 1.6f), b("gauge", "Battery ring", "Number", true), f("gauge_size", "Ring size", "Number", .92f, .3f, 1.8f), f("gauge_w", "Ring thickness", "Number", .05f, .01f, .2f),
        b("percent", "Battery percentage", "Number", true), f("percent_x", "Number sideways", "Number", 0f, -1f, 1f), f("percent_y", "Number up and down", "Number", 0f, -1f, 1f), f("percent_size", "Number size", "Number", 1f, .3f, 2.5f),
        p("percent_look", "Number colour", "Number", opts("white,c1=Theme 1,c2=Theme 2,level=By battery,black")),
        p("percent_font", "Number font", "Number", opts("same=As in settings,sans,serif,mono,condensed,cursive,light")), b("clock", "Clock", "Number", true), b("info", "Charging details", "Number", true),
    ))

    /** False for a control that does nothing with the current settings, so the editor can leave it out. */
    fun matters(key: String, v: Values): Boolean = when (key) {
        "sides" -> v.s("shape") in setOf("polygon", "star", "flower", "gear", "spiral", "wave", "zigzag", "square_wave", "rose", "spirograph", "lissajous", "burst", "clover", "helix", "coil", "stairs", "saw", "propeller")
        "words", "font", "bold", "italic" -> v.s("shape") == "text"
        "wobble_n", "wobble_v" -> v.f("wobble") > 0
        "width", "cap", "join" -> v.s("style") in setOf("line", "both") || v.f("echo") > 0
        "gap" -> v.f("dash") > 0
        "dots", "dot_size" -> v.s("style") in setOf("dots", "beads")
        "glow_size" -> v.f("glow") > 0
        "shadow_x", "shadow_y" -> v.f("shadow") > 0
        "echo_gap", "echo_run" -> v.f("echo") > 0
        "hue", "sat", "bri" -> v.s("colour") == "own"
        "colour2", "grad_mid" -> v.s("grad") != "none"
        "grad_turn", "grad_spin" -> v.s("grad") in setOf("line", "sweep")
        "hue2", "sat2", "bri2" -> v.s("grad") != "none" && v.s("colour2") == "own"
        "flicker_v" -> v.f("flicker") > 0
        "lean_dir" -> v.f("lean") > 0
        "count", "step_size", "step_fade", "step_time", "step_turn", "copy_s", "hue_step", "rnd_size", "rnd_turn", "rnd_time", "rnd_place", "seed", "lv_count" -> v.s("pattern") != "single" || v.s("path") in TRAVELS
        "spread", "pat_turn", "pat_spin", "face" -> v.s("pattern") != "single"
        "path_size", "path_v", "path_flat" -> v.s("path") != "none"
        "there_back", "fade_ends" -> v.s("path") in TRAVELS
        "swing_v" -> v.f("swing") > 0
        "pulse_v", "pulse_as" -> v.f("pulse") > 0
        "blink_v" -> v.f("blink") > 0
        "flip_axis" -> v.f("flip") != 0f
        "jelly_v" -> v.f("jelly") > 0
        "enter_s", "ease" -> v.s("enter") != "none"
        "breathe_v" -> v.f("breathe") > 0
        "back_a" -> v.s("back") != "none"
        "back_hue" -> v.s("back") == "own"
        "stars_v" -> v.f("stars") > 0
        "aura_size" -> v.f("aura") > 0
        "plate_size" -> v.b("plate")
        "gauge_size", "gauge_w" -> v.b("gauge")
        "percent_x", "percent_y", "percent_size", "percent_look", "percent_font" -> v.b("percent")
        else -> true
    }

    val TRAVELS = setOf("rise", "fall", "left", "right", "burst", "gather", "swirl")

    /** A named set of values, applied with one tap. */
    class Ready(val name: String, val text: String) { val v by lazy { values(layer, text) } }

    private fun ready(s: String) = s.trim().lines().map { Ready(it.substringBefore('|').trim(), it.substringAfter('|')) }

    /** Ways to paint a layer. */
    val looks = ready("""
Neon tube|style=line;neon=1;width=.03;colour=c1;glow=.5
Glass|style=both;alpha=.45;width=.03;shine=.9;grad=line;colour=c1;colour2=white;glow=.2
Chrome|colour=white;grad=line;colour2=black;grad_mid=.35;shade=.6;shine=.6;glow=.1
Gold|colour=gold;grad=line;colour2=gold;shade=.5;shine=.4;glow=.4
Fire|colour=fire;grad=line;grad_turn=270;colour2=gold;glow=.9;flicker=.3;flicker_v=6
Ice|colour=ice;grad=round;colour2=white;shine=.7;glow=.6
Candy|colour=own;hue=330;sat=.5;grad=line;colour2=own;hue2=30;sat2=.4;shine=.8;shade=.2
Paper cut|colour=c1;glow=0;shadow=.8
Clay|colour=c2;shade=.6;shadow=.5;glow=0
Outline|style=line;width=.03;colour=white;glow=.2
Dashed|style=line;width=.04;dash=20;gap=.45;colour=c1
Stitched|style=line;width=.025;dash=40;gap=.35;colour=white;glow=0;shadow=.5
Beads|style=beads;dots=32;dot_size=.05;colour=c1
Dotted|style=dots;dots=40;dot_size=.035;colour=c2
Echoes|style=line;width=.03;echo=5;echo_gap=.14;echo_run=1;colour=c1
Rainbow line|style=line;width=.05;colour=c1;cycle=.8;neon=1
Rainbow blend|colour=rainbow;grad=line;colour2=rainbow;glow=.4
Hologram|style=both;alpha=.35;width=.015;blend=add;colour=ice;flicker=.35;flicker_v=5;glow=.7
Ghost|alpha=.25;blend=screen;colour=white;glow=.6
Ember|colour=fire;dark=.35;glow=1;glow_size=1.1;flicker=.25
Midnight|colour=c1;dark=.7;style=both;width=.03;glow=.5
Traffic light|colour=level;shade=.4;shine=.4;glow=.6
Battery liquid|lv_fill=1;style=both;width=.04;colour=level;glow=.4
Two tone|colour=c1;grad=line;colour2=c2;glow=.4
Spotlight|colour=white;grad=round;colour2=c1;alpha=.8;blend=add;glow=1;glow_size=1.4
Ink|colour=black;glow=0;alpha=.9
Copper|colour=own;hue=22;sat=.65;bri=.85;grad=line;colour2=own;hue2=30;sat2=.35;shade=.5;shine=.5;glow=.2
Rose gold|colour=own;hue=350;sat=.35;grad=line;colour2=gold;shade=.4;shine=.5;glow=.2
Silver leaf|colour=white;dark=.2;grad=line;colour2=white;shade=.3;shine=.4;glow=.1
Emerald|colour=own;hue=150;sat=.8;bri=.75;shine=.9;shade=.5;glow=.4
Ruby|colour=own;hue=350;sat=.9;bri=.8;shine=.9;shade=.5;glow=.4
Sapphire|colour=own;hue=225;sat=.85;bri=.85;shine=.9;shade=.5;glow=.4
Amethyst|colour=own;hue=280;sat=.6;bri=.9;shine=.9;shade=.4;glow=.4
Pearl|colour=white;grad=round;colour2=own;hue2=310;sat2=.15;shade=.35;shine=.6;glow=.2
Honey|colour=gold;alpha=.8;style=both;width=.03;shine=.8;grad=line;colour2=fire;glow=.3
Mint cream|colour=own;hue=160;sat=.35;shade=.2;shine=.3;glow=.1
Peach fuzz|colour=own;hue=25;sat=.4;grad=round;colour2=own;hue2=350;sat2=.4;glow=.3
Bubblegum|colour=own;hue=325;sat=.55;shade=.3;shine=.7;glow=.2
Ocean depth|colour=own;hue=200;sat=.8;grad=line;colour2=own;hue2=240;bri2=.4;glow=.4
Sunset blend|colour=own;hue=45;sat=.8;grad=line;colour2=own;hue2=325;glow=.5
Aurora blend|colour=own;hue=150;sat=.8;grad=line;colour2=own;hue2=280;glow=.6
Toxic|colour=own;hue=95;sat=.9;glow=1;glow_size=1.1;shade=.3
Lava crust|colour=black;style=both;width=.05;grad=round;colour2=fire;glow=.8
Moon dust|colour=white;dark=.35;shade=.7;glow=.2
Frosted|colour=ice;alpha=.5;shine=.5;style=both;width=.02;glow=.3
X-ray|style=line;width=.02;colour=ice;blend=add;glow=.8;echo=2;echo_gap=.05
Blueprint|style=line;width=.012;colour=white;dash=50;gap=.25;glow=0
Marker pen|style=line;width=.12;colour=c1;alpha=.75;cap=square;glow=0
Fine pen|style=line;width=.008;colour=white;glow=0
Double line|style=line;width=.02;colour=c1;echo=1;echo_gap=.08;glow=.2
Marching dashes|style=line;width=.045;dash=14;gap=.4;colour=c2;cap=flat;glow=.4
String lights|style=beads;dots=20;dot_size=.07;colour=gold;flicker=.3;flicker_v=2;glow=1
Dying bulb|colour=gold;flicker=.8;flicker_v=9;glow=1
Soft shadow|colour=c2;shadow=.7;shadow_y=.14;glow=0
Colour spin|colour=c1;grad=sweep;colour2=c2;grad_spin=.8;glow=.4
Disco|colour=c1;cycle=1.5;shine=.8;glow=.7
""")

    /** Ways to move a layer. */
    val moves = ready("""
Still|path=none
Slow turn|spin=.15
Fast spin|spin=1.6;blur=.8
Turn back and forth|swing=35;swing_v=.3
Heartbeat|pulse=.4;pulse_as=heart;pulse_v=1
Breathe|pulse=.2;pulse_v=.25
Bounce|path=bounce;path_size=.5;path_v=1;jelly=.35;jelly_v=.8
Float|path=float;path_size=.4;path_v=.5;swing=6
Wander|path=wander;path_size=1;path_v=.4
Pendulum|path=pendulum;path_size=.8;path_v=.6
Figure of eight|path=eight;path_size=.9;path_v=.5;blur=.6
Orbit|path=orbit;path_size=1.4;path_v=.6;blur=.5
Round and round|path=circle;path_size=1;path_v=.6;blur=.6
Coin flip|flip=.6
Page flip|flip=.6;flip_axis=page
Jelly|jelly=.7;jelly_v=1.2
Shiver|shake=.35
Blink|blink=1;blink_v=.7
Stop motion|spin=.4;fps=8
Rain|pattern=scatter;count=40;spread=2.8;path=fall;path_size=1.6;path_v=1.1;face=0;blur=.8;rnd_time=1
Rising sparks|pattern=scatter;count=34;spread=2.4;path=rise;path_size=1.5;path_v=.5;rnd_size=.7;face=0
Snowfall|pattern=scatter;count=40;spread=3;path=fall;path_size=1.6;path_v=.2;spin=.3;rnd_size=.7
Explosion|pattern=ring;count=30;spread=.3;path=burst;path_size=1.4;path_v=.7;blur=.6;rnd_time=1
Black hole|pattern=ring;count=30;spread=.3;path=gather;path_size=1.4;path_v=.5;blur=.5;rnd_time=1
Whirlpool|pattern=scatter;count=30;spread=.4;path=swirl;path_size=1.4;path_v=.35;blur=.5
Carousel|pattern=ring;count=10;spread=1.35;pat_spin=.25
Wave of sizes|pattern=ring;count=24;spread=1.3;pulse=.7;step_time=.09
Tunnel|pattern=nested;count=9;spread=.45;step_turn=8;step_fade=.8;spin=.25;step_time=.12
Lazy sway|path=sway;path_size=.2;path_v=.3
Big sway|path=sway;path_size=.8;path_v=.6;blur=.5
Tiny bob|path=float;path_size=.12;path_v=.6
Balloon|path=float;path_size=.3;path_v=.3;swing=10;swing_v=.2
Bell swing|swing=28;swing_v=.8
Tick tock|swing=20;swing_v=.5;fps=4
Wind-up toy|spin=.6;fps=12;shake=.15
Turbine|spin=3;blur=1
Backwards spin|spin=-.5;blur=.4
Double heartbeat|pulse=.6;pulse_as=heart;pulse_v=1.4
Alarm|pulse=.35;pulse_as=tick;pulse_v=3
Pop|pulse=.8;pulse_as=snap;pulse_v=.8
Dance|pulse=.3;pulse_as=bounce;pulse_v=1.5;swing=14;swing_v=1.5
Nervous|shake=.8;pulse=.1;pulse_as=random;pulse_v=3
Beating wings|jelly=1;jelly_v=1.2
Slow squash|jelly=.5;jelly_v=.3
Twinkle|blink=1;blink_v=1.4
Lighthouse|blink=1;blink_v=.25
Hop along|path=hop;path_size=.5;path_v=.8;jelly=.3;jelly_v=1.6
Zigzag|path=zigzag;path_size=1;path_v=.5;blur=.6
Small orbit|path=circle;path_size=.4;path_v=.9
Oval orbit|path=circle;path_size=1.5;path_v=.4;path_flat=.4;blur=.4
Fast lap|path=circle;path_size=1.2;path_v=2;blur=1
Racing eight|path=eight;path_size=1.3;path_v=1.4;blur=1
Butterfly path|path=wander;path_size=.7;path_v=.8;jelly=.8;jelly_v=2
Confetti|pattern=scatter;count=44;spread=2.8;path=fall;path_size=1.6;path_v=.45;flip=1.6;rnd_turn=1;rnd_size=.5
Fountain|pattern=row;count=30;spread=.1;path=rise;path_size=1.6;path_v=.7;there_back=1;rnd_time=1;face=0
River|pattern=scatter;count=30;spread=1.6;path=right;path_size=1.6;path_v=.4;face=0;blur=.6
Clock hand|spin=.4;fps=2
Marquee|pattern=ring;count=24;spread=1.3;blink=1;blink_v=1.2;step_time=.12
""")

    /** What the Add button offers. Each is a small, finished layer. */
    val starts = ready("""
Circle|size=1.3
Ring|shape=circle;style=line;size=1.2;width=.04
Neon ring|shape=circle;style=line;neon=1;size=1.25;width=.025;arc=.7;arc_run=.4
Battery arc|shape=circle;style=line;size=1.25;width=.09;arc_level=1;colour=level
Star|shape=star;size=1.7;spin=.1
Heart|shape=heart;size=1.7;colour=own;hue=345;pulse=.25;pulse_as=heart
Lightning bolt|shape=bolt;size=1.8;colour=gold;glow=.8
Battery that fills|shape=battery;round=.35;size=1.7;lv_fill=1;style=both;colour=level
Words|shape=text;size=.35;y=-.4;glow=.4;colour=white
Sparks|shape=sparkle;size=.12;pattern=scatter;count=30;spread=1.8;blink=1;rnd_size=.6;colour=white
Falling snow|shape=snowflake;size=.14;pattern=scatter;count=40;spread=3;path=fall;path_size=1.6;path_v=.2;spin=.3;rnd_size=.7;colour=ice
Rising bubbles|shape=circle;size=.16;pattern=scatter;count=30;spread=2.4;path=rise;path_size=1.6;path_v=.4;style=both;alpha=.5;width=.05;shine=.8;rnd_size=.7
Explosion|shape=capsule;turn=90;size=.09;pattern=ring;count=36;spread=.4;path=burst;path_size=1.3;path_v=.7;rnd_time=1;blur=.8
Ring of dots|shape=circle;size=.06;pattern=ring;count=36;spread=1.35;pulse=.7;step_time=.07
Sound bars|shape=capsule;turn=90;size=.2;tall=.4;pattern=ring;count=40;spread=1.35;pulse=1;pulse_as=random;pulse_v=1.6;step_time=.23
Flower|shape=flower;sides=8;depth=.8;size=1.2;grad=round;colour=c2;colour2=c1;spin=.06
Wave line|shape=wave;sides=6;depth=.5;style=line;neon=1;width=.014;size=2.2;wobble=.5
Flames|shape=flame;size=.5;pattern=ring;count=20;spread=1.15;wobble=.4;wobble_v=3;colour=fire;grad=line;grad_turn=270;colour2=gold;blend=screen;alpha=.75
Orbiting moon|shape=circle;size=.12;path=orbit;path_size=1.6;path_v=.5;colour=white;shade=.6
Electric ring|shape=circle;style=line;neon=1;rough=.55;width=.014;size=1.2;flicker=.5;flicker_v=8;colour=c1
Loading ring|shape=circle;style=line;size=1.25;width=.06;arc=.25;arc_run=.8;colour=c1;glow=.6
Dashed ring|shape=circle;style=line;size=1.3;width=.04;dash=24;gap=.4;spin=.1;colour=c2
Dial marks|shape=capsule;turn=90;size=.08;tall=.4;pattern=ring;count=60;spread=1.35;colour=white;alpha=.6;glow=0
Lit dots|shape=circle;size=.08;pattern=ring;count=20;spread=1.35;lv_count=1;colour=level;glow=.6
Ten bars|shape=capsule;turn=90;size=.3;tall=.4;pattern=row;count=10;spread=.36;y=.42;face=0;lv_count=1;colour=level
Filling heart|shape=heart;size=1.6;lv_fill=1;style=both;width=.04;colour=own;hue=345;shine=.5
Filling drop|shape=drop;size=1.6;lv_fill=1;style=both;width=.04;colour=ice;shine=.6
Filling cup|shape=cup;size=1.4;round=.12;lv_fill=1;style=both;width=.04;colour=own;hue=28;sat=.5
Filling bulb|shape=bulb;round=.3;size=1.6;lv_fill=1;style=both;width=.04;colour=gold;glow=.6
Gemstone|shape=gem;size=1.5;colour=c1;grad=line;colour2=c2;shine=1;shade=.4
Trophy|shape=trophy;round=.12;size=1.4;colour=gold;grad=line;colour2=fire;shade=.4;shine=.6
Floating balloons|shape=balloon;round=.3;size=.4;pattern=scatter;count=12;spread=2;path=rise;path_size=1.7;path_v=.18;face=0;colour=rainbow;shade=.4
Paper lanterns|shape=lantern;round=.2;size=.28;pattern=scatter;count=12;spread=2;path=rise;path_size=1.7;path_v=.14;face=0;colour=fire;grad=line;colour2=gold;glow=1
Paper plane|shape=plane;size=.45;turn=60;x=.3;y=-.4;path=float;path_size=.3;colour=white;shadow=.5
Sailing boat|shape=boat;size=.6;y=.45;swing=7;swing_v=.2;colour=white;grad=line;colour2=c1
Mushrooms|shape=mushroom;round=.3;size=.4;anchor=bottom;y=-.06;pattern=row;count=7;spread=.9;face=0;rnd_size=.4;colour=own;hue=5;shade=.3
Cactus row|shape=cactus;round=.2;size=.5;anchor=bottom;y=-.08;pattern=row;count=5;spread=1.1;face=0;rnd_size=.4;colour=own;hue=140;dark=.3
Ringing bell|shape=bell;round=.2;size=.4;y=-.42;swing=18;swing_v=.8;colour=gold;shade=.4;shine=.4
Waving flag|shape=flag;size=.45;y=-.42;wobble=.15;wobble_v=2;colour=fire
Falling candy|shape=candy;round=.3;size=.2;pattern=scatter;count=24;spread=2.6;path=fall;path_size=1.6;path_v=.3;colour=rainbow;spin=.4;rnd_turn=1
Spinning key|shape=key;size=.42;y=-.42;flip=.5;colour=gold;shine=.6;shade=.3
Magnet|shape=magnet;size=1.2;colour=fire;pulse=.1;shade=.3;echo=3;echo_run=1
Rainbow arch|shape=half;style=line;arc=.67;size=1;width=.06;pattern=nested;count=6;spread=.3;colour=rainbow;y=-.1
Sun rays|shape=ray;depth=.12;size=1.6;pattern=ring;count=14;spread=.6;colour=gold;alpha=.3;blend=screen;pat_spin=.05;glow=0
Big moon|shape=moon;depth=.5;size=.7;y=-.35;colour=gold;glow=1;swing=5
Night sky|shape=circle;size=.025;pattern=scatter;count=80;spread=3.4;colour=white;blink=1;blink_v=.4;rnd_size=.7
Meteor shower|shape=line;style=line;size=.4;turn=-35;width=.04;pattern=scatter;count=14;spread=2.6;path=fall;path_size=1.6;path_v=.8;face=0;colour=white;blur=.8
Drifting clouds|shape=cloud;size=.5;pattern=scatter;count=6;spread=1.9;path=left;path_size=1.6;path_v=.08;face=0;colour=white;alpha=.7
Mountains|shape=mountain;size=1.8;anchor=bottom;y=-.15;colour=c1;dark=.6;glow=0;enter=rise
Pine forest|shape=tree;size=.6;anchor=bottom;y=-.12;pattern=row;count=9;spread=.6;face=0;rnd_size=.5;colour=own;hue=160;dark=.5;glow=0;enter=rise
City row|shape=squircle;depth=.02;size=.55;tall=2.2;anchor=bottom;y=-.02;pattern=row;count=9;spread=.62;face=0;rnd_size=.6;colour=c1;dark=.7;glow=0;enter=rise
Grass|shape=leaf;wide=.25;size=.35;anchor=bottom;y=-.04;pattern=row;count=40;spread=.16;face=0;rnd_size=.6;swing=10;step_time=.1;colour=own;hue=120;dark=.3;glow=0
Swimming fish|shape=fish;size=.2;turn=180;pattern=scatter;count=9;spread=1.8;path=right;path_size=1.6;path_v=.18;face=0;colour=fire;hue_step=20;swing=6
Butterfly swarm|shape=butterfly;size=.22;pattern=scatter;count=10;spread=1.7;path=float;path_size=.5;jelly=1;jelly_v=1.5;colour=c2;hue_step=20;face=0
Falling petals|shape=leaf;size=.12;pattern=scatter;count=30;spread=2.6;path=fall;path_size=1.6;path_v=.25;colour=own;hue=340;sat=.4;swing=50;rnd_turn=1
Falling leaves|shape=leaf;size=.2;pattern=scatter;count=22;spread=2.6;path=fall;path_size=1.6;path_v=.3;colour=own;hue=28;swing=40;rnd_turn=1
Leaf wreath|shape=leaf;size=.28;pattern=ring;count=24;spread=1.25;turn=45;colour=own;hue=130;sat=.6;shade=.3;copy_s=1.4
Petal ring|shape=leaf;size=.5;pattern=ring;count=12;spread=1;colour=c2;grad=copies;colour2=c1;alpha=.8;copy_s=1
Rain|shape=line;style=line;turn=82;size=.16;width=.05;pattern=scatter;count=55;spread=3;path=fall;path_size=1.6;path_v=1.6;face=0;colour=ice;alpha=.6;blur=.8
Embers|shape=circle;size=.05;pattern=scatter;count=40;spread=2.2;path=rise;path_size=1.6;path_v=.5;colour=fire;flicker=.3;rnd_size=.7;glow=1;face=0
Confetti|shape=slant;size=.09;pattern=scatter;count=44;spread=2.8;path=fall;path_size=1.6;path_v=.45;flip=1.6;colour=rainbow;rnd_turn=1;glow=.1
Floating hearts|shape=heart;size=.16;pattern=scatter;count=20;spread=2.2;path=rise;path_size=1.6;path_v=.3;face=0;colour=own;hue=345;rnd_size=.6
Music notes|shape=note;size=.18;pattern=scatter;count=12;spread=1.6;path=rise;path_size=1.4;path_v=.35;face=0;colour=gold;swing=18
Sonar pings|shape=circle;style=line;size=.9;width=.025;echo=6;echo_gap=.3;echo_run=1;colour=c1;glow=.4
Spiral arms|shape=spiral;sides=3;style=line;neon=1;size=1.6;width=.035;spin=.5;colour=c1
Tunnel|shape=squircle;depth=.1;style=line;neon=1;width=.03;size=.6;pattern=nested;count=8;spread=.6;step_turn=5;step_fade=.6;colour=c1;grad=copies;colour2=c2
Halo|shape=circle;style=line;size=.5;lean=70;y=-.38;width=.1;colour=gold;glow=.9;path=float;path_size=.08
Angel wings|shape=wing;mirror=side;size=1.4;swing=6;swing_v=.35;colour=white;grad=line;grad_turn=90;colour2=c1
Shield|shape=shield;round=.2;size=1.5;style=both;alpha=.6;width=.04;colour=c1;shine=.6
Sketched line of light|shape=lissajous;sides=3;depth=.4;style=line;neon=1;width=.025;size=1.4;arc=.4;arc_run=.3;colour=c2
""")

    /** Reads "key=value;key=value", the short form the ready-made animations are written in. */
    internal fun values(of: Controls, text: String): Values = text.split(';').filter { it.isNotBlank() }.fold(of.empty()) { v, part ->
        val key = part.substringBefore('=').trim()
        val raw = part.substringAfter('=').trim()
        val c = requireNotNull(of.byKey[key]) { "No control called $key" }
        val x: Any = when (c.default) {
            is Float -> raw.toFloat().also { require(it in c.min..c.max) { "$key=$raw is out of range" } }
            is Boolean -> raw == "1"
            else -> raw.also { r -> require(c.options.isEmpty() || c.options.any { it.first == r }) { "$key=$raw isn't an option" } }
        }
        v.with(key, x)
    }

    /** "Name|About|scene|layer|layer..." */
    fun parse(id: String, text: String): Project {
        val p = text.trim().split('|')
        return Project(id, p[0].trim(), p[1].trim(), values(scene, p[2]), p.drop(3).mapIndexed { i, s ->
            val v = values(layer, s)
            Layer(i + 1, shapes.first { it.first == v.s("shape") }.second, v)
        })
    }
}
