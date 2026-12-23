package com.hypereffects.app

import com.hypereffects.app.core.Behind
import com.hypereffects.app.core.BatteryInfo
import com.hypereffects.app.core.MediaKind
import com.hypereffects.app.core.MediaLibrary
import com.hypereffects.app.core.Prefs
import com.hypereffects.app.core.Rules
import com.hypereffects.app.core.Situation
import com.hypereffects.app.core.Synth
import com.hypereffects.app.core.Visual
import com.hypereffects.app.render.Presets
import com.hypereffects.app.render.vivid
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

    @Test fun `there are thirty-six presets with unique ids`() {
        assertEquals(36, Presets.all.size)
        assertEquals(Presets.all.size, Presets.all.map { it.id }.toSet().size)
    }

    @Test fun `there are more than fifty settings`() = assertTrue(Prefs.settingCount >= 50)
}
