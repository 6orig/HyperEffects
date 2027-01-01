package com.hypereffects.app

import com.hypereffects.app.ui.ColorSets
import com.hypereffects.app.core.Behind
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.ChargeHandler
import com.hypereffects.app.core.Haptics
import com.hypereffects.app.core.IslandStore
import com.hypereffects.app.core.MediaKind
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Projects
import com.hypereffects.app.core.Rules
import com.hypereffects.app.core.Situation
import com.hypereffects.app.core.Synth
import com.hypereffects.app.core.TempDesigns
import com.hypereffects.app.core.TempMode
import com.hypereffects.app.core.TempWatch
import com.hypereffects.app.core.Visual
import com.hypereffects.app.island.ChargeFx
import com.hypereffects.app.island.IslandEvent
import com.hypereffects.app.island.IslandQueue
import com.hypereffects.app.island.IslandStyles
import com.hypereffects.app.island.Kind
import com.hypereffects.app.island.Spring
import com.hypereffects.app.island.Weather
import com.hypereffects.app.island.clockText
import com.hypereffects.app.island.dominantColour
import com.hypereffects.app.render.Island
import com.hypereffects.app.render.Presets
import com.hypereffects.app.render.Studio
import com.hypereffects.app.render.StudioGallery
import com.hypereffects.app.render.vivid
import com.hypereffects.app.ui.Editor
import com.hypereffects.app.xposed.StockSoundFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class LogicTest {
    @Before fun reset() = Prefs.reset()

    @Test fun `stock charging sounds are recognised across phone makers`() {
        listOf(
            "file:///product/media/audio/ui/ChargingStarted.ogg",
            "/system/media/audio/ui/charging.ogg",
            "/system/media/audio/ui/ChargingStarted_Fast.ogg",
            "/product/media/audio/ui/WirelessChargingStarted.ogg",
            "/system/media/audio/ui/charge_wireless.ogg",
            "/my_product/media/audio/ui/charger_connection.ogg",
            "/system/media/audio/ui/PowerConnect.ogg",
            "res:/charging_start",
        ).forEach { assertTrue(it, StockSoundFilter.matches(it)) }
    }

    @Test fun `other sounds keep their volume`() {
        listOf(
            null, "", "/system/media/audio/ui/Lock.ogg", "/product/media/audio/ui/camera_click.ogg",
            "/product/media/audio/ui/LowBattery.ogg", "/product/media/audio/ringtones/Orion.ogg",
            "/storage/emulated/0/Music/Recharge.mp3", "content://media/external/audio/media/42",
            "/data/user/0/com.hypereffects.app/files/media/charging.mp3",
        ).forEach { assertFalse(it.toString(), StockSoundFilter.matches(it)) }
    }

    @Test fun `extra keywords match anywhere`() {
        assertTrue(StockSoundFilter.matches("/system/media/audio/ui/SpecialZap.ogg", listOf("specialzap")))
    }

    @Test fun `plays everything by default`() {
        val d = Rules.decide(Situation())
        assertTrue(d.sound)
        assertEquals(Visual.FULL, d.visual)
        assertTrue(d.notes.isEmpty())
    }

    @Test fun `off means off`() {
        Prefs.enabled = false
        val d = Rules.decide(Situation())
        assertFalse(d.sound)
        assertEquals(Visual.NONE, d.visual)
    }

    @Test fun `quiet hours wrap past midnight`() {
        assertTrue(Rules.inQuietHours(23 * 60 + 30, 23 * 60, 7 * 60))
        assertTrue(Rules.inQuietHours(3 * 60, 23 * 60, 7 * 60))
        assertFalse(Rules.inQuietHours(7 * 60, 23 * 60, 7 * 60))
        assertFalse(Rules.inQuietHours(12 * 60, 23 * 60, 7 * 60))
        assertTrue(Rules.inQuietHours(13 * 60, 12 * 60, 14 * 60))
    }

    @Test fun `quiet hours silence sound but can keep the animation`() {
        Prefs.quietHours = true
        val night = Situation(minuteOfDay = 60)
        assertEquals(Visual.FULL, Rules.decide(night).visual)
        assertFalse(Rules.decide(night).sound)
        Prefs.quietSoundOnly = false
        assertEquals(Visual.NONE, Rules.decide(night).visual)
    }

    @Test fun `unlocked and locked follow their own settings`() {
        Prefs.unlockedMode = "pill"
        assertEquals(Visual.PILL, Rules.decide(Situation(locked = false)).visual)
        assertEquals(Visual.FULL, Rules.decide(Situation(locked = true)).visual)
        Prefs.lockedMode = "none"
        val d = Rules.decide(Situation(locked = true))
        assertEquals(Visual.NONE, d.visual)
        assertTrue("the sound still plays", d.sound)
    }

    @Test fun `every blocking rule explains itself`() {
        Prefs.minLevel = 20
        Prefs.cooldownSec = 60
        Prefs.skipBatterySaver = true
        listOf(Situation(level = 10), Situation(secondsSinceLast = 5), Situation(inCall = true), Situation(batterySaver = true)).forEach {
            val d = Rules.decide(it)
            assertFalse(d.sound)
            assertEquals(1, d.notes.size)
        }
    }

    @Test fun `screen stays off when waking is disabled`() {
        Prefs.wakeScreen = false
        assertEquals(Visual.NONE, Rules.decide(Situation(screenOn = false)).visual)
    }

    @Test fun `stock sound is muted only when it is being replaced`() {
        assertTrue(Prefs.shouldMuteStock)
        Prefs.soundConnect = "stock"
        assertFalse(Prefs.shouldMuteStock)
        Prefs.soundConnect = "silent"
        assertTrue(Prefs.shouldMuteStock)
        Prefs.muteStock = false
        assertFalse(Prefs.shouldMuteStock)
    }

    @Test fun `backup restores every setting and rejects other files`() {
        Prefs.speed = 2f
        Prefs.message = "Hello"
        Prefs.favourites = setOf("preset:ring", "preset:tide")
        Prefs.quietStart = 100
        val json = org.json.JSONObject(Prefs.export().toString())
        Prefs.reset()
        assertEquals(1f, Prefs.speed)
        Prefs.importFrom(json)
        assertEquals(2f, Prefs.speed)
        assertEquals("Hello", Prefs.message)
        assertEquals(setOf("preset:ring", "preset:tide"), Prefs.favourites)
        assertEquals(100, Prefs.quietStart)
        assertTrue(runCatching { Prefs.importFrom(org.json.JSONObject("{}")) }.isFailure)
    }

    @Test fun `built-in sounds are audible and finite`() {
        Synth.sounds.forEach { s ->
            val x = Synth.render(s.id)
            assertTrue(s.id, x.all { it.isFinite() })
            assertTrue(s.id, x.maxOf { kotlin.math.abs(it) } > .2f)
        }
        assertEquals(Synth.sounds.size, Synth.sounds.map { it.id }.toSet().size)
    }

    @Test fun `current is read correctly whichever unit the phone reports`() {
        assertEquals(1.5f, BatteryInfo.ampsFrom(1_500_000), .001f)
        assertEquals(1.5f, BatteryInfo.ampsFrom(-1_500_000), .001f)
        assertEquals(1.5f, BatteryInfo.ampsFrom(1500), .001f)
        assertEquals(0f, BatteryInfo.ampsFrom(Int.MIN_VALUE), 0f)
    }

    @Test fun `picked files are sorted into the right kind`() {
        assertEquals(MediaKind.VIDEO, MediaLibrary.kindOf("mp4", "video/mp4"))
        assertEquals(MediaKind.IMAGE, MediaLibrary.kindOf("gif", "image/gif"))
        assertEquals(MediaKind.LOTTIE, MediaLibrary.kindOf("json", "application/json"))
        assertEquals(MediaKind.LOTTIE, MediaLibrary.kindOf("lottie", "application/octet-stream"))
    }

    @Test fun `a screen picture is read, shrunk and blurred`() {
        // 32 by 16, left half red and right half blue, with the 16-byte header Android writes
        val raw = java.nio.ByteBuffer.allocate(16 + 32 * 16 * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        raw.putInt(32).putInt(16).putInt(1).putInt(0)
        repeat(16) { repeat(32) { x -> raw.putInt(if (x < 16) 0xFF0000FF.toInt() else 0xFFFF0000.toInt()) } }
        val p = Behind.shrink(raw, 2)!!
        assertEquals(16, p.w)
        assertEquals(8, p.h)
        assertEquals(0xFFFF0000.toInt(), p.pixels[0])
        assertEquals(0xFF0000FF.toInt(), p.pixels[15])
        Behind.blur(p, 2)
        val middle = p.pixels[8]
        assertTrue((middle shr 16 and 255) in 40..215 && (middle and 255) in 40..215)
        assertEquals(null, Behind.shrink(java.nio.ByteBuffer.allocate(40), 8))
    }

    @Test fun `the background is see-through and blurred unless changed`() {
        assertEquals("glass", Prefs.backdrop)
        assertTrue(Behind.wanted)
        assertTrue(Prefs.glassDim < .5f)
    }

    @Test fun `vivid colours keep their hue and stay in range`() {
        val c = 0xFFAAC7FF.toInt()
        assertEquals(c, c.vivid(0f))
        val v = c.vivid(1f)
        assertEquals(255, v and 255)
        assertTrue((v shr 16 and 255) < (c shr 16 and 255))
        assertEquals(0xFF808080.toInt(), 0xFF808080.toInt().vivid(1f))
    }

    @Test fun `all ninety-eight presets have three designs`() {
        assertEquals(36, Presets.builtIn.size)
        assertEquals(98, Presets.families.size)
        Presets.families.forEach { f -> assertEquals(listOf(f[0].id, f[0].id + "_2", f[0].id + "_3"), f.map { it.id }) }
        assertEquals(294, Presets.all.map { it.id }.toSet().size)
        assertEquals(294, Presets.all.map { it.name }.toSet().size)
    }

    @Test fun `the designs of a preset are drawn with different shapes`() {
        Presets.families.forEach { f ->
            val drawn = f.mapNotNull { p -> p.project?.layers?.map { l -> l.v.map.filterKeys { it !in setOf("colour", "colour2", "hue", "hue2", "sat", "sat2", "bri", "bri2") } } }
            assertEquals(f[0].id, drawn.size, drawn.toSet().size)
        }
    }

    @Test fun `every preset can be found by mood`() {
        val ids = Presets.families.map { it[0].id }.toSet()
        Presets.topics.forEach { assertTrue(it.id, ids.containsAll(it.ids)) }
        assertEquals(emptySet<String>(), ids.filter { id -> Presets.topics.none { id in it.ids } }.toSet())
    }

    @Test fun `every ready-made look, move and layer is valid`() {
        assertTrue(Studio.looks.all { r -> r.v.map.keys.all { Studio.layer.byKey.getValue(it).group in setOf("Paint", "Colour", "Battery") } })
        assertTrue(Studio.moves.all { r -> r.name == "Still" || r.v.map.isNotEmpty() })
        assertTrue(Studio.starts.all { it.v.map.isNotEmpty() })
        listOf(Studio.looks, Studio.moves, Studio.starts).forEach { l -> assertEquals(l.size, l.map { it.name }.toSet().size) }
    }

    @Test fun `there are over a hundred editor controls and over five hundred things to choose`() {
        val controls = Studio.layer.all + Studio.scene.all
        assertEquals(Studio.layer.all.size, Studio.layer.byKey.size)
        assertEquals(Studio.scene.all.size, Studio.scene.byKey.size)
        assertTrue("${controls.size} controls", controls.size >= 150)
        // A list that is used twice counts once, and "off" choices aren't counted.
        val options = controls.filter { it.key !in setOf("base", "percent_look", "percent_font") }.map { it.options }.distinct().flatten().filter { it.first !in setOf("none", "off", "normal", "single") }
        val added = listOf(controls.size, options.size, Presets.all.size - 36, Studio.looks.size, Studio.moves.size, Studio.starts.size, Synth.sounds.size - 12, Haptics.patterns.size - 6)
        assertTrue("$added = ${added.sum()}", added.sum() >= 500)
    }

    @Test fun `version 4 added over five hundred things to choose`() {
        // What 3.0 had is taken off each list.
        val added = listOf(Presets.all.size - 98, Studio.shapes.size - 73, Studio.looks.size - 26, Studio.moves.size - 28, Studio.starts.size - 20, Synth.sounds.size - 50, Haptics.patterns.size - 18, ColorSets.size - 16)
        assertTrue("$added = ${added.sum()}", added.sum() >= 500)
        assertEquals(ColorSets.size, ColorSets.map { it.id }.toSet().size)
    }

    @Test fun `the island has over a hundred features and every one is well formed`() {
        val all = Island.controls.all
        assertTrue("${all.size} settings", all.size >= 100)
        assertEquals(all.size, Island.controls.byKey.size)
        for (c in all) {
            assertEquals(c.key, c.default, c.clean(c.default))
            if (c.default is Float) assertTrue(c.key, c.min < c.max && c.default as Float in c.min..c.max)
            assertEquals(c.key, c.options.size, c.options.map { it.first }.toSet().size)
        }
        assertEquals(24, Island.looks.size)
        assertEquals(24, Island.looks.map { it.name }.toSet().size)
        assertEquals(24, Island.looks.map { it.v.map }.toSet().size)
    }

    @Test fun `the island moves from -500 to 500 on both axes and stays on the screen`() {
        for (key in listOf(Island.X, Island.Y)) {
            val c = Island.controls.byKey.getValue(key)
            assertEquals(-500f, c.min)
            assertEquals(500f, c.max)
        }
        assertEquals(60f, Island.spot(-500f, 100f, 10f, 1070f, false), .01f)
        assertEquals(540f, Island.spot(0f, 100f, 10f, 1070f, false), .01f)
        assertEquals(1020f, Island.spot(500f, 100f, 10f, 1070f, false), .01f)
        // Dragging works it out backwards.
        for (at in listOf(-500f, -123f, 0f, 77f, 500f)) for (hang in listOf(true, false))
            assertEquals(at, Island.setting(Island.spot(at, 180f, 10f, 1070f, hang), 180f, 10f, 1070f, hang), .5f)
    }

    @Test fun `the island survives being saved, shared, backed up and damaged`() {
        val v = Island.wear(Island.controls.empty(), Island.looks[3]).with(Island.X, -321f).with(Island.Y, 500f)
        IslandStore.values = v
        assertEquals(v.map, IslandStore.values.map)
        assertEquals(v.map, IslandStore.shared(IslandStore.share(v))!!.map)
        val backup = org.json.JSONObject(Prefs.export().toString())
        Prefs.reset()
        assertTrue(IslandStore.values.map.isEmpty())
        Prefs.importFrom(backup)
        assertEquals(-321f, IslandStore.values.f(Island.X))
        IslandStore.keep(listOf(Island.Ready("Mine", v)))
        assertEquals("Mine", IslandStore.saved.single().name)
        Prefs.island = "{\"x\":99999,\"y\":\"far\",\"shape\":\"none such\",\"nonsense\":1}"
        assertEquals(500f, IslandStore.values.f(Island.X))
        assertEquals(-500f, IslandStore.values.f(Island.Y))
        Prefs.island = "not json"
        assertTrue(IslandStore.values.map.isEmpty())
        assertEquals(null, IslandStore.shared("hello"))
    }

    @Test fun `the animation moves over the whole screen and keeps its old place`() {
        assertEquals(.5f, Prefs.centerX)
        assertEquals(.46f, Prefs.centerY)
        Prefs.animX = -500f
        Prefs.animY = 500f
        assertEquals(0f, Prefs.centerX, .001f)
        assertEquals(1f, Prefs.centerY, .001f)
        // A backup from version 4, which only had a height.
        val old = org.json.JSONObject(Prefs.export().toString())
        old.getJSONObject("settings").apply { remove("anim_y"); put("center_y", .3) }
        Prefs.importFrom(old)
        assertEquals(.3f, Prefs.centerY, .001f)
    }

    @Test fun `an animation survives being saved and read back`() {
        for (p in StudioGallery.all) {
            val back = Projects.fromJson(org.json.JSONObject(Projects.toJson(p).toString()))
            assertEquals(p.id, p.scene.map, back.scene.map)
            assertEquals(p.id, p.layers.map { it.v.map }, back.layers.map { it.v.map })
            assertEquals(p.name, back.name)
        }
    }

    @Test fun `damaged animations open with safe values`() {
        val p = Projects.fromJson(org.json.JSONObject("""{"app":"HyperEffects","animation":1,"scene":{"zoom":99,"nope":1},"layers":[{"v":{"shape":"rubbish","size":-5,"count":"many","neon":true,"hue":null}}]}"""))
        assertEquals(2f, p.scene.f("zoom"))
        val v = p.layers.single().v
        assertEquals("circle", v.s("shape"))
        assertEquals(.02f, v.f("size"))
        assertEquals(8f, v.f("count"))
        assertTrue(v.b("neon"))
        assertEquals(null, Projects.fromText("hello"))
        assertEquals(null, Projects.fromText("""{"layers":[]}"""))
    }

    @Test fun `the editor undoes one drag at a time`() {
        val e = Editor(Editor.blank())
        val before = e.project
        repeat(20) { e.set("size", 1f + it * .05f) }
        assertEquals(1.95f, e.values.f("size"), .001f)
        e.set("neon", false)
        e.undo()
        assertEquals(1.95f, e.values.f("size"), .001f)
        e.undo()
        assertTrue(e.project === before)
        assertFalse(e.canUndo)
        e.redo()
        assertEquals(1.95f, e.values.f("size"), .001f)
    }

    @Test fun `the editor adds, moves, locks and removes layers`() {
        val e = Editor(Editor.blank())
        assertTrue(e.add("Star", Studio.starts.first { it.name == "Star" }.v))
        assertEquals(listOf("Neon ring", "Star"), e.project.layers.map { it.name })
        e.shift(-1)
        assertEquals(listOf("Star", "Neon ring"), e.project.layers.map { it.name })
        e.lock()
        e.set("size", 3f)
        assertEquals(1.7f, e.values.f("size"))
        e.remove()
        assertEquals(listOf("Neon ring"), e.project.layers.map { it.name })
        e.remove()
        assertEquals(0, e.selected)
        e.set("zoom", 1.5f)
        assertEquals(1.5f, e.project.scene.f("zoom"))
        repeat(40) { e.add("More", Studio.layer.empty()) }
        assertEquals(Projects.MAX_LAYERS, e.project.layers.size)
    }

    @Test fun `random animations stay within every limit`() {
        repeat(200) { n ->
            val e = Editor(Editor.mix(r = kotlin.random.Random(n)))
            for (g in Studio.layer.groups) e.randomise(g, kotlin.random.Random(n))
            for (l in e.project.layers) for ((k, x) in l.v.map) assertEquals(k, x, Studio.layer.byKey.getValue(k).clean(x))
        }
    }

    @Test fun `any preset can be turned into your own`() {
        val glass = Projects.copyOf(Presets.byRef("preset:liquid_glass")!!)
        assertEquals("liquid_glass", glass.scene.s("base"))
        val solar = Projects.copyOf(Presets.byRef("preset:solar")!!)
        assertEquals(2, solar.layers.size)
        Projects.save(solar)
        val ref = Projects.ref(solar)
        assertTrue(Presets.byRef(ref) === Presets.byRef(ref))
        Prefs.animation = ref
        Prefs.animationNight = ref
        Projects.delete(solar)
        assertEquals("preset:liquid_glass", Prefs.animation)
        assertEquals("", Prefs.animationNight)
    }

    @Test fun `low battery and night can have their own animation`() {
        Prefs.animationLow = "preset:pulse"
        Prefs.animationNight = "preset:minimal"
        assertEquals("preset:pulse", ChargeHandler.pickAnimation(false, 12, 12))
        assertEquals("preset:minimal", ChargeHandler.pickAnimation(false, 60, 23))
        assertEquals("preset:minimal", ChargeHandler.pickAnimation(false, 60, 3))
        assertEquals("preset:liquid_glass", ChargeHandler.pickAnimation(false, 60, 12))
        assertEquals("preset:liquid_glass", ChargeHandler.pickAnimation(false))
    }

    @Test fun `vibration patterns are well formed`() {
        val (times, amps) = Haptics.beats(255, "30:9 70 30:5")
        assertEquals(listOf(0L, 30L, 70L, 30L), times.toList())
        assertEquals(listOf(0, 255, 0, 141), amps.toList())
        assertEquals(48, Haptics.patterns.map { it.first }.toSet().size)
    }

    @Test fun `there are more than fifty settings`() = assertTrue(Prefs.settingCount >= 50)

    @Test fun `there are at least 50 temperature designs with their own ids`() {
        val all = TempDesigns.presets
        assertTrue(all.size >= 50)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.name }.toSet().size)
        assertEquals(all, TempDesigns.custom(TempDesigns.encode(all)))
    }

    @Test fun `temperature plays once each time it leaves the range`() {
        val w = TempWatch()
        assertEquals(null, w.check(25f, 10, 42, 0, 0))
        assertEquals(TempMode.HOT, w.check(43f, 10, 42, 1, 0))
        assertEquals(null, w.check(44f, 10, 42, 2, 0))
        assertEquals(null, w.check(41f, 10, 42, 3, 0))
        assertEquals(null, w.check(43f, 10, 42, 4, 0))
        assertEquals(null, w.check(30f, 10, 42, 5, 0))
        assertEquals(TempMode.HOT, w.check(43f, 10, 42, 6, 0))
        assertEquals(TempMode.COLD, w.check(5f, 10, 42, 7, 0))
        assertEquals(null, w.check(5f, null, null, 8, 0))
    }

    @Test fun `there are over 100 island styles and charging presets`() {
        assertTrue(IslandStyles.all.size >= 100)
        assertEquals(IslandStyles.all.size, IslandStyles.all.map { it.id }.toSet().size)
        assertTrue(ChargeFx.presets.size >= 100)
        assertEquals(ChargeFx.presets.size, ChargeFx.presets.map { it.id }.toSet().size)
    }

    @Test fun `the island shows the most important thing and then what was there before`() {
        val q = IslandQueue()
        q.post(IslandEvent(Kind.MUSIC, "song", ongoing = true), 0, 4000)
        assertEquals(Kind.MUSIC, q.top(1)?.kind)
        q.post(IslandEvent(Kind.VOLUME, "volume"), 10, 4000)
        assertEquals("a short event shows over an ongoing one", Kind.VOLUME, q.top(11)?.kind)
        q.post(IslandEvent(Kind.CHARGING, "charging"), 20, 4000)
        assertEquals(Kind.CHARGING, q.top(21)?.kind)
        q.cycle(22)
        assertEquals(Kind.VOLUME, q.top(23)?.kind)
        assertEquals(Kind.MUSIC, q.top(5000)?.kind)
        q.remove("music")
        assertEquals(null, q.top(5001))
    }

    @Test fun `the spring overshoots and comes to rest`() {
        val s = Spring(0f, 420f, .6f)
        s.target = 100f
        var high = 0f
        repeat(300) { s.step(.016f); high = maxOf(high, s.value) }
        assertTrue(high > 101f)
        assertTrue(s.settled)
        assertEquals(100f, s.value, .01f)
    }

    @Test fun `the main colour ignores black, white and grey`() {
        val red = 0xFFE02030.toInt()
        val pixels = IntArray(100) { if (it < 70) 0xFF000000.toInt() else if (it < 80) -1 else red }
        assertEquals(red, dominantColour(pixels, 0))
        assertEquals(7, dominantColour(IntArray(10) { -1 }, 7))
    }

    @Test fun `rain within two hours is found`() {
        val dry = """{"minutely_15":{"time":[900,1800,2700],"precipitation":[0,0,0]}}"""
        val wet = """{"minutely_15":{"time":[900,1800,2700],"precipitation":[0,0.3,2.5]}}"""
        assertEquals(null, Weather.parse(dry, 900_000))
        val rain = Weather.parse(wet, 900_000)!!
        assertEquals(1_800_000L, rain.startsAt)
        assertEquals("Heavy", rain.strength)
    }

    @Test fun `clock text`() {
        assertEquals("5:00", clockText(300_000))
        assertEquals("1:00:01", clockText(3_601_000))
    }

    @Test
    fun ringGrowsWhileHeldAndSettlesAfter() {
        val m = com.hypereffects.app.render.RingMotion()
        assertEquals(1f, m.radius(0), .001f)
        m.down(1000)
        assertEquals(com.hypereffects.app.render.RingMotion.MAX_RADIUS, m.radius(2000), .001f)
        m.up(2000)
        assertTrue(m.finished(2300))
        assertEquals(1f, m.radius(2300), .001f)
    }

    @Test
    fun aQuickTapStillPlaysTheWholeGrowth() {
        val m = com.hypereffects.app.render.RingMotion()
        m.down(1000)
        m.up(1020)
        assertEquals(com.hypereffects.app.render.RingMotion.MAX_RADIUS, m.radius(1283), .001f)
        assertTrue(!m.finished(1283))
    }

    @Test
    fun ringStyleSurvivesTheTripToTheHook() {
        val s = com.hypereffects.app.render.RingStyle().with("color", "ice").with("size", "80").with("fake", "true")
        assertEquals(s, com.hypereffects.app.render.RingStyle.decode(s.encode()))
        assertEquals(com.hypereffects.app.render.RingStyle(), com.hypereffects.app.render.RingStyle.decode("junk;size=9999;color=nope"))
    }

    @Test
    fun ringDefaultsFitTheirSettings() {
        val options = com.hypereffects.app.render.RING_OPTIONS
        assertEquals(options.size, options.map { it.key }.toSet().size)
        for (o in options) when {
            o.isSlider -> assertTrue(o.key, o.default.toInt() in o.min..o.max)
            o.choices.isNotEmpty() -> assertTrue(o.key, o.choices.any { it.first == o.default })
        }
    }
}
