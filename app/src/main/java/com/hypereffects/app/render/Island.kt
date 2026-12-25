package com.hypereffects.app.render

import kotlin.math.roundToInt

/** What the island can say, as plain values, so previews and tests can make their own. */
class IslandData(
    val level: Int = 64, val status: String = "Fast charging", val watts: Float = 18.4f, val amps: Float = 4.3f, val volts: Float = 4.28f, val temp: Float = 31.5f,
    val eta: String = "42 min", val plug: String = "Wall charger", val clock: String = "18:30", val date: String = "Wed 23 Dec",
    /** The last minute or two of charging power, oldest first. */
    val powerLog: List<Float> = emptyList(),
    /** The same stretch of time for the other readings, so the graphs can show them too. */
    val ampsLog: List<Float> = emptyList(),
    val voltsLog: List<Float> = emptyList(),
    val tempsLog: List<Float> = emptyList(),
    val levelsLog: List<Float> = emptyList(),
)

/** Every setting of the island. The screen, the file format, the tests and the drawing are all built from this list. */
object Island {
    private fun o(s: String) = Studio.opts(s)
    private fun f(key: String, title: String, group: String, d: Float, a: Float, b: Float, unit: String = "%", detail: String? = null) = Control(key, title, group, d, a, b, unit, detail = detail)
    private fun b(key: String, title: String, group: String, d: Boolean = false, detail: String? = null) = Control(key, title, group, d, detail = detail)
    private fun p(key: String, title: String, group: String, options: List<Pair<String, String>>, d: String = options[0].first, detail: String? = null) = Control(key, title, group, d, options = options, detail = detail)

    private val colours = o("theme=Theme 1,theme2=Theme 2,own=My colour,level=By battery,rainbow,white,black")
    private val says = o("status=Charging speed,percent=Battery level,watts=Power,amps=Current,volts=Voltage,temp=Temperature,eta=Time until full,plug=Charger type,clock=Time,date,words=My words,none=Nothing")
    private val moves = o("drop=From above,rise=From below,left=From the left,right=From the right,grow,pop,fade,unfold,flip,spin,stretch")
    private val actions = o("card=Open the card,hide=Hide it,bead=Shrink it,full=Full-screen animation,app=Open HyperEffects,none=Nothing")
    val icons = o("bolt=Lightning bolt,meter=Battery that fills,battery,plug,heart,star,flower,moon,drop,flame,leaf,crown,gem=Gemstone,rocket,sparkle,cat,ghost,shield,snowflake,clover,none=No icon")

    const val X = "x"
    const val Y = "y"

    val controls = Controls(listOf(
        f(X, "X, left to right", "Place", 0f, -500f, 500f, "n", "-500 is the left edge, 0 the middle, 500 the right edge"),
        f(Y, "Y, top to bottom", "Place", -500f, -500f, 500f, "n", "-500 is the top, 0 the middle, 500 the bottom"),
        f("edge", "Space to the edge", "Place", 8f, 0f, 60f, "dp"),
        b("below_bar", "Stay below the status bar", "Place", true, "Turn it off to put the island around the camera"),
        b("hang", "Let it hang over the edge", "Place", false, "At 500 half of it is off the screen"),
        p("landscape", "In landscape", "Place", o("same=Same place,top=At the top,hide=Hide it")),

        f("width", "Width", "Shape", 268f, 90f, 420f, "dp"),
        f("height", "Height", "Shape", 56f, 24f, 110f, "dp"),
        f("size", "Size of everything", "Shape", 1f, .4f, 2f),
        b("fit", "Fit to the words", "Shape", false, "Only as wide as it needs to be, up to the width above"),
        p("shape", "Shape", "Shape", o("round,smooth=Smooth corners,cut=Cut corners,scoop=Scooped corners,leaf,ticket,notch,arrow=Pointed ends")),
        f("corner", "Corners", "Shape", 1f, 0f, 1f),
        f("tilt", "Tilt", "Shape", 0f, -45f, 45f, "°"),
        f("pad", "Space inside", "Shape", 16f, 4f, 40f, "dp"),
        f("gap", "Space between things", "Shape", 12f, 0f, 32f, "dp"),

        p("back", "Background", "Back", o("theme,black,white,own=My colour,blend=Two colours,rainbow,glass=See-through,none")),
        f("back_hue", "Hue", "Back", 220f, 0f, 360f, "°"),
        f("back_hue2", "Second hue", "Back", 300f, 0f, 360f, "°"),
        f("back_sat", "Colour strength", "Back", .7f, 0f, 1f),
        f("back_light", "Brightness", "Back", .3f, .05f, 1f),
        f("back_turn", "Direction of the colours", "Back", 0f, 0f, 360f, "°"),
        f("back_run", "Colours move", "Back", 0f, 0f, 2f, "×"),
        f("opacity", "Opacity of everything", "Back", 1f, .2f, 1f),
        f("gloss", "Shine on top", "Back", 0f, 0f, 1f),
        b("sweep", "Passing light", "Back", true),
        f("sweep_every", "Light passes every", "Back", 2.4f, .8f, 10f, "s"),
        f("sweep_power", "Strength of the light", "Back", .25f, .05f, 1f),
        f("dim", "Darken the screen behind", "Back", 0f, 0f, .9f),
        f("blur_behind", "Blur the screen behind", "Back", 0f, 0f, 1f, detail = "Needs Android 12 and a phone that can blur windows"),

        p("line", "Outline", "Edge", o("solid,level=Shows the level,run=Running light,dash=Dashes,double,pulse,none")),
        p("line_colour", "Outline colour", "Edge", colours),
        f("line_hue", "Outline hue", "Edge", 200f, 0f, 360f, "°"),
        f("line_width", "Outline width", "Edge", 1.5f, .5f, 8f, "dp"),
        f("line_alpha", "Outline opacity", "Edge", .55f, .05f, 1f),
        f("line_speed", "Outline speed", "Edge", 1f, 0f, 4f, "×"),
        f("line_gap", "Outline distance", "Edge", 0f, -8f, 10f, "dp"),
        f("glow", "Glow", "Edge", 0f, 0f, 1f),
        p("glow_colour", "Glow colour", "Edge", colours),
        f("glow_hue", "Glow hue", "Edge", 200f, 0f, 360f, "°"),
        f("glow_size", "Glow size", "Edge", 14f, 4f, 26f, "dp"),
        b("glow_beat", "Glow beats", "Edge", true),
        f("shadow", "Shadow", "Edge", 0f, 0f, 1f),

        p("fill", "Level inside", "Level", o("liquid,flat,charge=Charge flowing in,segments,stripes,dots,line=Thin bar,none")),
        p("fill_colour", "Level colour", "Level", colours),
        f("fill_hue", "Level hue", "Level", 140f, 0f, 360f, "°"),
        f("fill_alpha", "Level opacity", "Level", 1f, .1f, 1f),
        b("fill_blend", "Fade between two shades", "Level", true),
        p("fill_from", "Fills from", "Level", o("left,right,middle,down=The bottom,up=The top")),
        f("fill_time", "Time to fill up", "Level", 1.2f, .1f, 5f, "s"),
        f("wave_size", "Wave height", "Level", .35f, 0f, 1f),
        f("wave_speed", "Speed", "Level", 1f, 0f, 4f, "×"),
        f("wave_count", "Waves", "Level", 1f, .5f, 4f, "×"),
        f("bubbles", "Bubbles", "Level", 0f, 0f, 24f, "n"),
        f("segments", "Segments", "Level", 10f, 3f, 25f, "n"),
        f("bar", "Bar thickness", "Level", 4f, 1f, 14f, "dp"),
        f("low_at", "Low below", "Level", .2f, .05f, .5f),
        f("low_hue", "Hue when low", "Level", 5f, 0f, 360f, "°", "For anything coloured By battery"),
        f("mid_hue", "Hue when half full", "Level", 48f, 0f, 360f, "°"),
        f("full_hue", "Hue when full", "Level", 140f, 0f, 360f, "°"),

        p("icon", "Icon", "Icon", icons),
        p("icon_side", "Side", "Icon", o("left,right")),
        f("icon_size", "Icon size", "Icon", 24f, 8f, 60f, "dp"),
        p("icon_colour", "Icon colour", "Icon", colours),
        f("icon_hue", "Icon hue", "Icon", 48f, 0f, 360f, "°"),
        p("icon_move", "Icon movement", "Icon", o("beat,spin,swing,bounce,flip,blink,shake,still")),
        f("icon_speed", "Icon speed", "Icon", 1f, .1f, 4f, "×"),
        f("icon_glow", "Icon glow", "Icon", .55f, 0f, 1f),
        p("plate", "Disc behind the icon", "Icon", o("none,soft,solid")),
        b("ring", "Level ring around the icon", "Icon"),
        f("ring_width", "Ring width", "Icon", 2.5f, 1f, 7f, "dp"),

        p("say_left", "On the left", "Words", says),
        p("say_right", "On the right", "Words", says, "percent"),
        p("say_under", "Second line", "Words", says, "none"),
        Control("own_words", "My words", "Words", "Charging up", detail = "{level}, {watts} and {time} become the real values"),
        b("turns", "The right side takes turns", "Words", false, "Shows other readings one after another"),
        p("turn_a", "Second reading", "Words", says, "watts"),
        p("turn_b", "Third reading", "Words", says, "eta"),
        f("turn_every", "Change every", "Words", 2.5f, 1f, 10f, "s"),
        p("font", "Font", "Words", o("medium=Sans,light,condensed,serif,mono,cursive")),
        b("bold", "Bold", "Words"),
        b("caps", "Capitals", "Words"),
        f("text_size", "Text size", "Words", 16f, 8f, 32f, "sp"),
        f("right_size", "Size on the right", "Words", 1f, .6f, 2f),
        f("under_size", "Size of the second line", "Words", .75f, .5f, 1f),
        f("spacing", "Letter spacing", "Words", 0f, -.05f, .3f),
        p("text_colour", "Text colour", "Words", o("auto=Automatic") + colours, detail = "Automatic stays readable on the background"),
        f("text_hue", "Text hue", "Words", 48f, 0f, 360f, "°"),
        f("text_shadow", "Text shadow", "Words", 0f, 0f, 1f),
        p("long_text", "If the words don't fit", "Words", o("shrink=Make them smaller,scroll,cut=Cut them off")),
        b("count_up", "Count up to the level", "Words", true),
        b("sign", "Percent sign", "Words", true),
        f("decimals", "Decimals", "Words", 1f, 0f, 2f, "n"),
        b("fahrenheit", "Fahrenheit", "Words"),

        p("enter", "How it opens", "Motion", moves),
        p("leave", "How it closes", "Motion", moves),
        b("bead_first", "Opens from a bead", "Motion", true, "A round drop first, then it springs open"),
        f("enter_speed", "Opening speed", "Motion", 1f, .3f, 3f, "×"),
        f("leave_speed", "Closing speed", "Motion", 1f, .3f, 3f, "×"),
        f("bounce", "Bounce", "Motion", .5f, 0f, 1f),
        f("motion_blur", "Motion blur", "Motion", .5f, 0f, 1f),
        p("reveal", "How the words appear", "Motion", o("slide,fade,type=Typed,pop,rise")),
        p("idle", "While it's open", "Motion", o("still=Stays still,float,breathe,sway,jelly,shake,circle=Small circles")),
        f("idle_size", "Amount of movement", "Motion", .5f, .05f, 1f),
        f("idle_speed", "Speed of movement", "Motion", 1f, .1f, 4f, "×"),

        p("sparks", "Effect", "Effects", o("none,sparks,embers,bubbles,stars,orbit,hearts,confetti,snow=Snow inside,rain=Rain inside")),
        f("spark_count", "How many", "Effects", 16f, 3f, 48f, "n"),
        f("spark_size", "Their size", "Effects", 1f, .4f, 3f, "×"),
        f("spark_speed", "Their speed", "Effects", 1f, .1f, 3f, "×"),
        p("spark_colour", "Their colour", "Effects", colours),
        f("spark_hue", "Their hue", "Effects", 48f, 0f, 360f, "°"),
        f("rings", "Rings as it opens", "Effects", 0f, 0f, 5f, "n"),

        f("card_width", "Card width", "Card", 320f, 180f, 420f, "dp"),
        f("card_corner", "Card corners", "Card", 28f, 0f, 48f, "dp"),
        f("card_columns", "Columns", "Card", 3f, 1f, 4f, "n"),
        b("card_bar", "Level bar", "Card", true),
        b("card_watts", "Power", "Card", true),
        b("card_amps", "Current", "Card", true),
        b("card_volts", "Voltage", "Card", true),
        b("card_temp", "Temperature", "Card", true),
        b("card_eta", "Time until full", "Card", true),
        b("card_plug", "Charger type", "Card", true),
        b("card_clock", "Time", "Card"),
        b("card_graph", "Power graph", "Card", true),
        b("card_buttons", "Buttons", "Card", true, "Hide, full-screen animation and HyperEffects"),
        b("card_first", "Open as the card", "Card", false, "Starts big instead of small"),
        f("card_close", "Closes again after", "Card", 8f, 2f, 60f, "s"),

        f("stay", "Stays for", "When", 15f, 1f, 60f, "s"),
        b("keep", "Stay until unplugged", "When"),
        b("shrink", "Then shrink to a bead", "When", false, "Instead of closing, it becomes a small round drop"),
        p("bead_show", "The bead shows", "When", o("icon,percent=Battery level,ring=Icon with a level ring")),
        f("bead_size", "Bead size", "When", .8f, .4f, 1.4f),
        f("wait", "Wait before opening", "When", 0f, 0f, 10f, "s"),
        f("every", "Update readings every", "When", 2f, 1f, 30f, "s"),
        b("on_unplug", "Show when unplugged", "When", false, "A short goodbye with the battery level"),
        b("on_full", "Show when full", "When"),
        p("on_step", "Show as it charges", "When", o("never,5=Every 5%,10=Every 10%,25=Every 25%")),
        b("after_full", "Show after the full-screen animation", "When", false, "If the phone is unlocked by then"),
        b("go_full", "Hide once full", "When"),
        b("go_dark", "Hide when the screen turns off", "When", true),

        p("tap", "Tap", "Touch", actions),
        p("double", "Double tap", "Touch", actions, "none"),
        p("hold", "Touch and hold", "Touch", actions, "hide"),
        b("swipe", "Swipe up to hide", "Touch", true),
        b("drag", "Drag to move it", "Touch", true),
        b("snap", "Snap to the middle", "Touch", true, "When dragged close to it"),
        b("buzz", "Vibrate when touched", "Touch", true),
        b("through", "Let touches through", "Touch", false, "You can use the app below it. Android 12 and newer make the island slightly see-through for this."),

        // ---- Expanding: tap the island and it opens into a panel
        p("expand", "When it opens", "Expand", o("panel=Expanded panel,card=Big card,wide=Wide panel,sheet=At the bottom,bubble=Small bubble,none=Don't expand")),
        p("expand_style", "How it opens", "Expand", o("spring=Gently springs,pop=Pops out,unfold=Unfolds,slide=Slides out,fade=Fades in,grow=Grows,flip=Flips open,spin=Spins,stretch=Stretches,zoom=Zooms")),
        p("expand_dir", "Which way it opens", "Expand", o("away=Away from the edge,up=Upwards,down=Downwards,left=To the left,right=To the right,centre=Around the island")),
        f("expand_w", "Panel width", "Expand", 320f, 180f, 460f, "dp"),
        f("expand_h", "Panel height", "Expand", 380f, 140f, 760f, "dp"),
        f("expand_corner", "Panel corners", "Expand", 30f, 0f, 60f, "dp"),
        f("expand_gap", "Gap from the island", "Expand", 12f, 0f, 90f, "dp"),
        f("expand_speed", "Opening speed", "Expand", 1f, .3f, 3f, "×"),
        f("expand_bounce", "Bounce", "Expand", .55f, 0f, 1f),
        b("expand_auto", "Open as soon as it shows", "Expand"),
        b("expand_hold", "Stay open while held", "Expand"),
        b("expand_tap_out", "Tap outside to close", "Expand", true),
        b("expand_swipe", "Swipe up to close", "Expand", true),
        b("expand_tap_again", "Tap the island to close", "Expand", true),
        b("expand_lock", "Stay open until closed", "Expand", false, "A tap on the island then does nothing"),
        b("expand_open_from_bead", "The bead opens it too", "Expand", true),
        f("expand_close_after", "Closes again after", "Expand", 10f, 0f, 90f, "s", "0 means it stays until you close it"),
        b("expand_island_away", "Hide the island while open", "Expand"),
        f("expand_island_scale", "Island size while open", "Expand", .8f, .2f, 1.2f),
        b("expand_mirror", "Same colours as the island", "Expand", true, "Uses the island's outline and level colours in the panel"),
        p("expand_back", "Panel background", "Expand", o("theme,black,white,own=My colour,blend=Two colours,glass=See-through,none")),
        f("expand_back_hue", "Panel hue", "Expand", 220f, 0f, 360f, "°"),
        f("expand_back_hue2", "Second hue", "Expand", 300f, 0f, 360f, "°"),
        f("expand_back_light", "Panel brightness", "Expand", .12f, .03f, 1f),
        f("expand_alpha", "Panel opacity", "Expand", 1f, .3f, 1f),
        f("expand_blur", "Blur what is behind", "Expand", .5f, 0f, 1f, detail = "Needs Android 12 and a phone that can blur windows"),
        f("expand_dim", "Darken what is behind", "Expand", 0f, 0f, .9f),
        b("expand_shadow", "Shadow", "Expand", true),
        b("expand_border", "Outline", "Expand", true),
        p("expand_border_colour", "Outline colour", "Expand", colours),
        f("expand_border_width", "Outline width", "Expand", 1.5f, .5f, 8f, "dp"),
        f("expand_glow", "Glow", "Expand", .35f, 0f, 1f),
        b("expand_header", "Title row", "Expand", true, "An icon, a title and a second line"),
        Control("expand_title", "Title", "Expand", "Charging", detail = "Leave it empty for the charging speed"),
        Control("expand_sub", "Second line", "Expand", "", detail = "Leave it empty for the charger type"),
        p("expand_header_colour", "Title colour", "Expand", colours),
        p("expand_icon", "Title icon", "Expand", icons),
        b("expand_haptics", "Vibrate as it opens", "Expand", true),
        f("expand_pages", "Pages", "Expand", 1f, 1f, 4f, "n"),
        p("expand_page_by", "Change page by", "Expand", o("swipe=Swiping,tap=Tapping,buttons=Buttons,time=On its own")),
        p("expand_page_effect", "Page change", "Expand", o("slide,fade,flip,none=Straight away")),
        f("expand_page_time", "Every", "Expand", 4f, 1f, 20f, "s", "When pages change on their own"),
        b("expand_dots", "Page dots", "Expand", true),
        p("expand_dots_style", "Dots", "Expand", o("dots,pills,numbers")),

        // ---- The graphs in the panel
        p("graph_style", "Graph style", "Graphs", o("line,area,bars,dots,steps,ring,spark,wave,gauge,twin=Takes two readings")),
        p("graph_1", "First graph", "Graphs", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time,none=Nothing"), "power"),
        p("graph_2", "Second graph", "Graphs", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time,none=Nothing"), "none"),
        p("graph_3", "Third graph", "Graphs", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time,none=Nothing"), "none"),
        p("graph_4", "Fourth graph", "Graphs", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time,none=Nothing"), "none"),
        b("graph_show_1", "Show the first", "Graphs", true),
        b("graph_show_2", "Show the second", "Graphs"),
        b("graph_show_3", "Show the third", "Graphs"),
        b("graph_show_4", "Show the fourth", "Graphs"),
        f("graph_h", "Graph height", "Graphs", 58f, 24f, 180f, "dp"),
        f("graph_points", "Points shown", "Graphs", 24f, 4f, 60f, "n"),
        f("graph_time", "How long it remembers", "Graphs", 30f, 5f, 180f, "s"),
        b("graph_fill", "Fill under the line", "Graphs", true),
        p("graph_fill_style", "Fill", "Graphs", o("solid,fade,none")),
        b("graph_dots", "Dots on the line", "Graphs", true),
        p("graph_dots_style", "Dots", "Graphs", o("dot,ring,square")),
        b("graph_smooth", "Smooth curves", "Graphs", true),
        b("graph_grid", "Grid", "Graphs", true),
        p("graph_grid_colour", "Grid colour", "Graphs", colours),
        b("graph_axis", "Axis", "Graphs", true),
        p("graph_axis_colour", "Axis colour", "Graphs", colours),
        b("graph_label", "Title above it", "Graphs", true),
        f("graph_label_size", "Title size", "Graphs", 1f, .6f, 1.8f),
        b("graph_unit", "Unit", "Graphs", true),
        b("graph_live", "Big live value", "Graphs", true),
        f("graph_live_size", "Live value size", "Graphs", 1.4f, .6f, 2.4f),
        b("graph_average", "Average", "Graphs"),
        b("graph_peak", "Peak", "Graphs", true),
        f("graph_min", "Zoom in from below", "Graphs", 0f, 0f, .9f),
        f("graph_max", "Zoom out at the top", "Graphs", .2f, 0f, 3f),
        p("graph_colour_1", "First colour", "Graphs", colours),
        p("graph_colour_2", "Second colour", "Graphs", colours),
        p("graph_colour_3", "Third colour", "Graphs", colours),
        p("graph_colour_4", "Fourth colour", "Graphs", colours),
        f("graph_hue_1", "First hue", "Graphs", 190f, 0f, 360f, "°"),
        f("graph_hue_2", "Second hue", "Graphs", 320f, 0f, 360f, "°"),
        f("graph_hue_3", "Third hue", "Graphs", 45f, 0f, 360f, "°"),
        f("graph_hue_4", "Fourth hue", "Graphs", 150f, 0f, 360f, "°"),
        b("graph_swap", "Swap the two colours", "Graphs"),
        b("graph_on_card", "Also on the small card", "Graphs", false),
        p("graph_peak_style", "Peak", "Graphs", o("line,dot,none")),

        // ---- What you can do inside the panel
        p("int_tap", "Tap a graph", "Inside", o("page=Next page,collapse=Close it,refresh=Read again,none=Nothing"), "none"),
        p("int_tap_reading", "Tap a reading", "Inside", o("page=Next page,collapse=Close it,none=Nothing"), "none"),
        b("int_swipe", "Swipe for the next page", "Inside", true),
        b("int_pull", "Pull down to read again", "Inside", true),
        b("int_buttons", "Buttons", "Inside", true),
        p("int_button_1", "First button", "Inside", o("page1=Page 1,page2=Page 2,page3=Page 3,page4=Page 4,next=Next page,hide=Hide the island,close=Close the panel,full=Full-screen animation,app=Open HyperEffects,refresh=Read again,sound=Play the sound,preview=Preview the animation"), "close"),
        p("int_button_2", "Second button", "Inside", o("page1=Page 1,page2=Page 2,page3=Page 3,page4=Page 4,next=Next page,hide=Hide the island,close=Close the panel,full=Full-screen animation,app=Open HyperEffects,refresh=Read again,sound=Play the sound,preview=Preview the animation"), "full"),
        p("int_button_3", "Third button", "Inside", o("page1=Page 1,page2=Page 2,page3=Page 3,page4=Page 4,next=Next page,hide=Hide the island,close=Close the panel,full=Full-screen animation,app=Open HyperEffects,refresh=Read again,sound=Play the sound,preview=Preview the animation"), "app"),
        p("int_button_4", "Fourth button", "Inside", o("page1=Page 1,page2=Page 2,page3=Page 3,page4=Page 4,next=Next page,hide=Hide the island,close=Close the panel,full=Full-screen animation,app=Open HyperEffects,refresh=Read again,sound=Play the sound,preview=Preview the animation"), "next"),
        Control("int_button_1_words", "Words on the first", "Inside", "Close"),
        Control("int_button_2_words", "Words on the second", "Inside", "Animation"),
        Control("int_button_3_words", "Words on the third", "Inside", "HyperEffects"),
        Control("int_button_4_words", "Words on the fourth", "Inside", "Next"),
        p("int_button_style", "Button shape", "Inside", o("pill,round,square")),
        f("int_rows", "Readings shown", "Inside", 3f, 0f, 6f, "n"),
        p("int_row_1", "First reading", "Inside", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time"), "power"),
        p("int_row_2", "Second reading", "Inside", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time"), "amps"),
        p("int_row_3", "Third reading", "Inside", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time"), "temp"),
        p("int_row_4", "Fourth reading", "Inside", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time"), "volts"),
        p("int_row_5", "Fifth reading", "Inside", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time"), "level"),
        p("int_row_6", "Sixth reading", "Inside", o("power=Power,amps=Current,volts=Voltage,temp=Temperature,level=Battery level,eta=Time until full,clock=Time"), "eta"),
        p("int_row_style", "Reading shape", "Inside", o("text,pill,big")),
        b("int_live", "Readings update live", "Inside", true),
        b("int_count", "Numbers count up", "Inside", true),
        b("int_buzz", "Vibrate when touched", "Inside", true),
        b("int_read_aloud", "Say the level out loud", "Inside"),
        b("int_float", "Panel floats gently", "Inside", true),
        b("int_breathe", "Panel breathes", "Inside"),
        b("int_clock", "Big clock", "Inside", true),
        f("int_clock_size", "Clock size", "Inside", 1.6f, .6f, 2.6f),
        b("int_clock_date", "Date under the clock", "Inside", true),
        b("int_clock_blink", "Blinking colon", "Inside", true),
        f("int_text_size", "Text size", "Inside", 1f, .7f, 1.6f),
        p("int_text_colour", "Text colour", "Inside", o("auto=Automatic,white,black,own=My colour")),
        f("int_text_hue", "Text hue", "Inside", 48f, 0f, 360f, "°"),
        p("int_accent", "Accent colour", "Inside", colours),
        f("int_accent_hue", "Accent hue", "Inside", 200f, 0f, 360f, "°"),
        b("int_status", "Status line", "Inside", true),
        Control("int_status_own", "Status words", "Inside", ""),
        b("int_close_on_unplug", "Close when the charger comes out", "Inside", true),
        b("int_keep_open", "Never close by itself", "Inside"),

        // ---- What each page shows
        p("page_1", "Page 1", "Pages", o("both=Graphs and readings,graphs=Graphs,readings=Readings,clock=Clock,summary=Everything"), "both"),
        p("page_2", "Page 2", "Pages", o("both=Graphs and readings,graphs=Graphs,readings=Readings,clock=Clock,summary=Everything"), "summary"),
        p("page_3", "Page 3", "Pages", o("both=Graphs and readings,graphs=Graphs,readings=Readings,clock=Clock,summary=Everything"), "clock"),
        p("page_4", "Page 4", "Pages", o("both=Graphs and readings,graphs=Graphs,readings=Readings,clock=Clock,summary=Everything"), "graphs"),
    ))

    /** Settings that do nothing until another one is on. */
    private val needs: Map<String, (Values) -> Boolean> = HashMap<String, (Values) -> Boolean>().apply {
        fun on(keys: String, test: (Values) -> Boolean) = keys.split(' ').forEach { put(it, test) }
        on("back_hue") { it.s("back") in setOf("own", "blend", "glass") }
        on("back_hue2") { it.s("back") == "blend" }
        on("back_sat back_light") { it.s("back") in setOf("own", "blend", "rainbow", "glass") }
        on("back_turn back_run") { it.s("back") in setOf("blend", "rainbow") }
        on("sweep_every sweep_power") { it.b("sweep") }
        on("line_colour line_width line_alpha line_gap") { it.s("line") != "none" }
        on("line_hue") { it.s("line") != "none" && it.s("line_colour") == "own" }
        on("line_speed") { it.s("line") in setOf("run", "dash", "pulse") }
        on("glow_colour glow_size glow_beat") { it.f("glow") > 0 }
        on("glow_hue") { it.f("glow") > 0 && it.s("glow_colour") == "own" }
        on("fill_colour fill_alpha fill_blend fill_from fill_time") { it.s("fill") != "none" }
        on("fill_hue") { it.s("fill") != "none" && it.s("fill_colour") == "own" }
        on("wave_size wave_count") { it.s("fill") == "liquid" }
        on("wave_speed") { it.s("fill") in setOf("liquid", "charge", "stripes", "dots") }
        on("bubbles") { it.s("fill") in setOf("liquid", "flat", "charge", "stripes") }
        on("segments") { it.s("fill") == "segments" }
        on("bar") { it.s("fill") == "line" }
        on("low_at low_hue mid_hue full_hue") { v -> listOf("line_colour", "glow_colour", "fill_colour", "icon_colour", "text_colour", "spark_colour").any { v.s(it) == "level" } }
        on("icon_side icon_size icon_colour icon_move icon_glow plate ring") { it.s("icon") != "none" }
        on("icon_hue") { it.s("icon") != "none" && it.s("icon_colour") == "own" }
        on("icon_speed") { it.s("icon") != "none" && it.s("icon_move") != "still" }
        on("ring_width") { it.s("icon") != "none" && (it.b("ring") || it.b("shrink") && it.s("bead_show") == "ring") }
        on("own_words") { v -> listOf("say_left", "say_right", "say_under", "turn_a", "turn_b").any { v.s(it) == "words" } }
        on("turn_a turn_b turn_every") { it.b("turns") }
        on("under_size") { it.s("say_under") != "none" }
        on("text_hue") { it.s("text_colour") == "own" }
        on("idle_size idle_speed") { it.s("idle") != "still" }
        on("spark_count spark_size spark_speed spark_colour") { it.s("sparks") != "none" }
        on("spark_hue") { it.s("sparks") != "none" && it.s("spark_colour") == "own" }
        on("stay") { !it.b("keep") || it.b("shrink") }
        on("bead_show bead_size") { v -> v.b("shrink") || listOf("tap", "double", "hold").any { v.s(it) == "bead" } }
        on("snap") { it.b("drag") && !it.b("through") }
        on("tap double hold swipe drag buzz") { !it.b("through") }
        on("expand_style expand_dir expand_w expand_h expand_corner expand_gap expand_speed expand_bounce expand_auto expand_hold expand_tap_out expand_swipe expand_tap_again expand_lock expand_open_from_bead expand_close_after expand_island_away expand_island_scale expand_mirror expand_back expand_alpha expand_blur expand_dim expand_shadow expand_glow expand_pages expand_page_by expand_page_effect expand_dots expand_haptics") { it.s("expand") != "none" }
        on("expand_back_hue expand_back_light") { it.s("expand") != "none" && it.s("expand_back") in setOf("own", "blend", "white", "glass") }
        on("expand_back_hue2") { it.s("expand") != "none" && it.s("expand_back") == "blend" }
        on("expand_border_colour expand_border_width") { it.s("expand") != "none" && it.b("expand_border") }
        on("expand_title expand_sub expand_icon expand_header_colour") { it.s("expand") != "none" && it.b("expand_header") }
        on("expand_page_time") { it.s("expand") != "none" && it.f("expand_pages") > 1 && it.s("expand_page_by") == "time" }
        on("expand_page_effect") { it.s("expand") != "none" && it.f("expand_pages") > 1 && it.s("expand_page_by") != "time" }
        on("expand_dots_style") { it.s("expand") != "none" && it.f("expand_pages") > 1 && it.b("expand_dots") }
        on("page_2") { it.s("expand") != "none" && it.f("expand_pages") > 1 }
        on("page_3") { it.s("expand") != "none" && it.f("expand_pages") > 2 }
        on("page_4") { it.s("expand") != "none" && it.f("expand_pages") > 3 }
        on("graph_style graph_1 graph_2 graph_3 graph_4 graph_points graph_time graph_h graph_fill graph_dots graph_smooth graph_grid graph_axis graph_label graph_unit graph_live graph_average graph_peak graph_min graph_max graph_swap graph_on_card") { v -> v.s("expand") != "none" && (1..4).any { v.b("graph_show_$it") && v.s("graph_$it") != "none" } }
        on("graph_fill_style") { v -> v.s("expand") != "none" && v.b("graph_fill") }
        on("graph_dots_style") { v -> v.s("expand") != "none" && v.b("graph_dots") }
        on("graph_grid_colour") { v -> v.s("expand") != "none" && v.b("graph_grid") }
        on("graph_axis_colour") { v -> v.s("expand") != "none" && v.b("graph_axis") }
        on("graph_label_size") { v -> v.s("expand") != "none" && v.b("graph_label") }
        on("graph_live_size") { v -> v.s("expand") != "none" && v.b("graph_live") }
        on("graph_peak_style") { v -> v.s("expand") != "none" && v.b("graph_peak") }
        on("graph_colour_1") { v -> v.s("expand") != "none" && v.b("graph_show_1") && v.s("graph_1") != "none" }
        on("graph_colour_2") { v -> v.s("expand") != "none" && v.b("graph_show_2") && v.s("graph_2") != "none" }
        on("graph_colour_3") { v -> v.s("expand") != "none" && v.b("graph_show_3") && v.s("graph_3") != "none" }
        on("graph_colour_4") { v -> v.s("expand") != "none" && v.b("graph_show_4") && v.s("graph_4") != "none" }
        on("graph_hue_1") { v -> v.s("graph_colour_1") == "own" }
        on("graph_hue_2") { v -> v.s("graph_colour_2") == "own" }
        on("graph_hue_3") { v -> v.s("graph_colour_3") == "own" }
        on("graph_hue_4") { v -> v.s("graph_colour_4") == "own" }
        on("int_tap int_tap_reading int_swipe int_pull int_rows int_live int_count int_buzz int_read_aloud int_float int_breathe int_text_size int_text_colour int_accent int_status int_close_on_unplug int_keep_open int_clock int_button_style") { it.s("expand") != "none" }
        on("int_button_1 int_button_2 int_button_3 int_button_4 int_button_1_words int_button_2_words int_button_3_words int_button_4_words") { v -> v.s("expand") != "none" && v.b("int_buttons") }
        on("int_row_1") { v -> v.s("expand") != "none" && v.f("int_rows") > 0 }
        on("int_row_2") { v -> v.s("expand") != "none" && v.f("int_rows") > 1 }
        on("int_row_3") { v -> v.s("expand") != "none" && v.f("int_rows") > 2 }
        on("int_row_4") { v -> v.s("expand") != "none" && v.f("int_rows") > 3 }
        on("int_row_5") { v -> v.s("expand") != "none" && v.f("int_rows") > 4 }
        on("int_row_6") { v -> v.s("expand") != "none" && v.f("int_rows") > 5 }
        on("int_row_style") { v -> v.s("expand") != "none" && v.f("int_rows") > 0 }
        on("int_text_hue") { v -> v.s("expand") != "none" && v.s("int_text_colour") == "own" }
        on("int_accent_hue") { v -> v.s("expand") != "none" && v.s("int_accent") == "own" }
        on("int_clock_size int_clock_date int_clock_blink") { v -> v.s("expand") != "none" && v.b("int_clock") }
        on("int_status_own") { v -> v.s("expand") != "none" && v.b("int_status") }
    }

    fun useful(c: Control, v: Values) = needs[c.key]?.invoke(v) ?: true

    /** The groups a ready-made island changes; where it is and what it does stay as the user set them. */
    val lookGroups = setOf("Shape", "Back", "Edge", "Level", "Icon", "Words", "Motion", "Effects")
    private val lookKeys = controls.all.filter { it.group in lookGroups }.map { it.key }.toSet()

    class Ready(val name: String, val v: Values)

    private fun list(text: String) = text.trim().lines().map { Ready(it.substringBefore('|').trim(), Studio.values(controls, it.substringAfter('|'))) }

    fun wear(now: Values, look: Ready) = Values(controls, now.map - lookKeys + look.v.map.filterKeys { it in lookKeys })
    fun wears(now: Values, look: Ready) = now.map.filterKeys { it in lookKeys } == look.v.map

    val looks = list(
        """
Material You|
Classic black|back=black;fill=none;line=none;fit=1;width=240;height=38;icon_size=17;pad=12;text_size=14;sweep=0;icon=meter;icon_colour=level;icon_glow=0;say_left=none;gap=16;text_colour=white
Neon tube|back=black;fill=none;line=run;line_colour=own;line_hue=190;line_width=3;line_alpha=1;glow=.8;glow_colour=own;glow_hue=190;icon_colour=own;icon_hue=190;icon_glow=1;sweep=0;text_colour=white;enter=grow
Liquid glass|back=glass;back_hue=210;back_sat=.25;back_light=.75;gloss=.8;fill=liquid;fill_colour=white;fill_alpha=.35;line_colour=white;line_alpha=.7;wave_size=.6;bubbles=8;text_colour=white;text_shadow=.5;icon_colour=white;idle=jelly;idle_size=.3
Battery cell|shape=round;corner=.45;fill=segments;fill_colour=level;fill_alpha=.9;back=black;line_colour=white;line_width=2;line_alpha=.8;line_gap=3;icon=none;say_left=percent;say_right=watts;sweep=0;text_shadow=.8;text_colour=white
Aurora|back=blend;back_hue=150;back_hue2=280;back_light=.4;back_run=.5;fill=flat;fill_colour=white;fill_alpha=.14;line=none;glow=.5;glow_colour=own;glow_hue=160;sweep_power=.35;icon_colour=white;text_colour=white
Sunset|back=blend;back_hue=20;back_hue2=320;back_light=.8;back_sat=.75;fill=liquid;fill_colour=white;fill_alpha=.25;line=none;shadow=.5;text_colour=white;icon_colour=white;icon_move=swing
Ember|back=own;back_hue=8;back_sat=.8;back_light=.14;fill=charge;fill_colour=own;fill_hue=14;fill_alpha=.75;line_colour=own;line_hue=24;sparks=embers;spark_colour=own;spark_hue=28;icon=flame;icon_colour=own;icon_hue=38;text_colour=white
Ice|back=own;back_hue=200;back_sat=.55;back_light=.3;fill=flat;fill_colour=own;fill_hue=195;fill_alpha=.6;shape=cut;corner=.6;line_colour=white;line_alpha=.8;sparks=snow;spark_colour=white;icon=snowflake;icon_colour=white;icon_move=spin;icon_speed=.4;gloss=.5;text_colour=white
Traffic light|back=black;fill=line;fill_colour=level;bar=5;line=none;icon_colour=level;text_colour=white;say_under=eta;height=60;sweep=0
Rainbow road|back=black;fill=stripes;fill_colour=rainbow;fill_alpha=.75;line=run;line_colour=rainbow;line_alpha=1;line_width=2.5;icon_colour=white;text_colour=white;text_shadow=.6
Paper|back=white;fill=flat;fill_colour=own;fill_hue=215;fill_alpha=.18;fill_blend=0;line=none;shadow=.7;sweep=0;icon_colour=black;icon_glow=0;text_colour=black;icon_move=still
Terminal|back=black;corner=.15;font=mono;text_colour=own;text_hue=130;line_colour=own;line_hue=130;line_alpha=.8;fill=dots;fill_colour=own;fill_hue=130;fill_alpha=.45;icon=none;reveal=type;caps=1;text_size=13;say_under=watts;sweep=0
Ticket|shape=ticket;corner=.35;back=own;back_hue=42;back_sat=.55;back_light=.95;fill=none;line=dash;line_colour=black;line_alpha=.35;line_gap=-5;line_speed=0;icon_colour=black;icon_glow=0;text_colour=black;font=condensed;caps=1;bold=1;spacing=.06;shadow=.4;sweep=0
Notch|shape=notch;corner=.8;back=black;fill=line;fill_from=middle;line=none;sweep=0;bead_first=0;text_colour=white;width=230;height=44;text_size=14;icon_size=19;bar=3
Love|back=own;back_hue=340;back_sat=.6;back_light=.35;fill_colour=own;fill_hue=345;icon=heart;icon_colour=white;sparks=hearts;spark_colour=own;spark_hue=345;line=none;font=cursive;text_size=18;text_colour=white
Orbit|back=own;back_hue=235;back_light=.16;fill=none;sparks=orbit;spark_count=6;line_alpha=.25;line_gap=6;icon=star;icon_colour=own;icon_move=spin;icon_speed=.5;text_colour=white;ring=1;sweep=0
Party|back=blend;back_hue=280;back_hue2=190;back_light=.5;back_run=1;sparks=confetti;spark_count=36;spark_colour=rainbow;rings=3;icon=sparkle;icon_colour=white;icon_move=bounce;text_colour=white;fill=flat;fill_colour=white;fill_alpha=.18;line=none;idle=breathe;enter=pop
Sci-fi|shape=cut;corner=.55;back=own;back_hue=190;back_sat=.8;back_light=.12;line=double;line_colour=own;line_hue=185;line_alpha=.9;fill=segments;segments=20;fill_colour=own;fill_hue=185;fill_alpha=.35;font=condensed;caps=1;spacing=.12;text_size=14;icon_colour=own;icon_hue=185;text_colour=white;enter=stretch
Arrow|shape=arrow;fill=charge;fill_colour=theme2;line_colour=theme2;icon_move=shake;pad=26
Only a number|fit=1;icon=none;say_left=none;right_size=1.5;bold=1;pad=22;fill_from=down;wave_size=.6
Two lines|height=66;say_under=eta;ring=1;icon_size=20;right_size=1.3;fill=none;gloss=.25;pad=22
Everything in turn|turns=1;turn_b=temp;fill=line;plate=soft;icon_size=20
Tiny|height=28;width=120;icon_size=14;text_size=12;pad=8;gap=6;fit=1;say_left=none;line=level;line_alpha=1;line_width=2;fill=none;line_colour=level
""",
    )

    /** Quick places: name, X and Y. */
    val spots = listOf(
        Triple("Top", 0f, -500f), Triple("Top left", -500f, -500f), Triple("Top right", 500f, -500f), Triple("Middle", 0f, 0f),
        Triple("Left", -500f, 0f), Triple("Right", 500f, 0f), Triple("Bottom", 0f, 500f), Triple("Bottom left", -500f, 500f), Triple("Bottom right", 500f, 500f),
    )

    /** The middle of something [size] long between [from] and [to]: -500 is one end, 0 the middle and 500 the other end. */
    fun spot(at: Float, size: Float, from: Float, to: Float, hang: Boolean): Float {
        val a = if (hang) from else from + size / 2
        val b = if (hang) to else to - size / 2
        return if (b <= a) (from + to) / 2 else lerp(a, b, (at.coerceIn(-500f, 500f) + 500) / 1000)
    }

    /** The other way round: which setting puts the middle at [middle]. */
    fun setting(middle: Float, size: Float, from: Float, to: Float, hang: Boolean): Float {
        val a = if (hang) from else from + size / 2
        val b = if (hang) to else to - size / 2
        return if (b <= a) 0f else ((middle - a) / (b - a) * 1000 - 500).coerceIn(-500f, 500f)
    }

    private fun digits(x: Float, n: Int) = "%.${n}f".format(x)

    fun say(what: String, d: IslandData, v: Values, level: Int = d.level, up: Float = 1f): String {
        val n = v.f("decimals").toInt()
        val s = when (what) {
            "status" -> d.status
            "percent" -> if (v.b("sign")) "$level%" else "$level"
            "watts" -> "${digits(d.watts, n)} W"
            "amps" -> "${digits(d.amps, n)} A"
            "volts" -> "${digits(d.volts, n)} V"
            "temp" -> if (v.b("fahrenheit")) "${digits((d.temp * up) * 1.8f + 32, n)} °F" else "${digits(d.temp * up, n)} °C"
            "eta" -> d.eta
            "plug" -> d.plug
            "clock" -> d.clock
            "date" -> d.date
            "words" -> v.s("own_words").replace("{level}", "${d.level}").replace("{watts}", digits(d.watts, n)).replace("{time}", d.clock)
            else -> ""
        }
        return if (v.b("caps")) s.uppercase() else s
    }

    private val cells = listOf("watts" to "Power", "amps" to "Current", "volts" to "Voltage", "temp" to "Temperature", "eta" to "Until full", "plug" to "Charger", "clock" to "Time")

    /** Title and value of each reading on the card, leaving out what the phone doesn't know. */
    fun cells(d: IslandData, v: Values) = cells.filter { v.b("card_${it.first}") }.map { it.second to say(it.first, d, v) }.filter { it.second.isNotBlank() }

    /** The readings a graph or a row can show. */
    val sources = listOf("power", "amps", "volts", "temp", "level", "eta", "clock")

    fun series(what: String, d: IslandData): List<Float> = when (what) {
        "power" -> d.powerLog.ifEmpty { listOf(d.watts) }
        "amps" -> d.ampsLog.ifEmpty { listOf(d.amps) }
        "volts" -> d.voltsLog.ifEmpty { listOf(d.volts) }
        "temp" -> d.tempsLog.ifEmpty { listOf(d.temp) }
        "level" -> d.levelsLog.ifEmpty { listOf(d.level.toFloat()) }
        else -> emptyList()
    }

    /** The newest reading of a kind, for the big live number. */
    fun live(what: String, d: IslandData): Float = when (what) {
        "power" -> d.watts
        "amps" -> d.amps
        "volts" -> d.volts
        "temp" -> d.temp
        "level" -> d.level.toFloat()
        else -> 0f
    }

    /** The words under a reading. */
    fun sourceName(what: String): String = when (what) {
        "power" -> "Power"
        "amps" -> "Current"
        "volts" -> "Voltage"
        "temp" -> "Temperature"
        "level" -> "Battery level"
        "eta" -> "Until full"
        "clock" -> "Time"
        else -> ""
    }

    /** What a page of the panel shows. */
    fun pageKind(v: Values, page: Int) = v.s("page_${(page + 1).coerceIn(1, 4)}")
    fun pageGraphs(v: Values, page: Int) = pageKind(v, page) in setOf("both", "graphs")
    fun pageReadings(v: Values, page: Int) = pageKind(v, page) in setOf("both", "readings")

    fun graphShown(v: Values, i: Int) = v.b("graph_show_$i") && v.s("graph_$i") != "none"
    fun graphCount(v: Values) = (1..4).count { graphShown(v, it) }
    fun graphSource(v: Values, i: Int) = v.s("graph_$i")
    fun graphHue(v: Values, i: Int) = v.f("graph_hue_$i")

    /** The graphs a page shows, in order. */
    fun graphsOn(v: Values, page: Int): List<Int> = (1..4).filter { graphShown(v, it) && (pageGraphs(v, page) || pageKind(v, page) == "summary" && v.b("graph_on_card")) }

    /** The rows a page shows. */
    fun rowsOn(v: Values, page: Int): List<Int> = if (pageReadings(v, page)) (1..6).filter { v.s("int_row_$it") != "none" }.take(v.f("int_rows").toInt()) else emptyList()

    /** The value of a reading as it is written on the panel. */
    fun reading(what: String, d: IslandData, v: Values, up: Float = 1f): String = when (what) {
        "eta", "clock" -> say(what, d, v)
        "level" -> if (v.b("sign")) "${(d.level * up).roundToInt()}%" else "${(d.level * up).roundToInt()}"
        "temp" -> say("temp", d, v, d.level, up)
        else -> "${digits(live(what, d) * up, v.f("decimals").toInt())} ${if (what == "power") "W" else if (what == "amps") "A" else "V"}"
    }

    /** How the panel's colours are chosen. */
    fun panelDark(v: Values): Boolean = when (v.s("expand_back")) {
        "white" -> false
        "own", "blend" -> v.f("expand_back_light") < .68f
        else -> true
    }
}
