package com.joeysretro.joey64.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioSettingsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun defaultsAreTodaysSound() {
        val a = AudioSettings.DEFAULTS
        assertEquals(100, a.volume)
        assertFalse(a.on(AudioKey.Mute))
        assertFalse(a.on(AudioKey.Mono))
        assertEquals(0, a.ffMode)      // fast-forward muted, as before
        assertFalse(a.on(AudioKey.KeepPitch)) // its pitch follows the speed, as before
        assertEquals(0, a.latencyMode) // Auto: today's adaptive target
    }

    @Test fun aGameKeepsOnlyVolumeAndLatency() {
        val all = mapOf(AudioKey.Volume to "80", AudioKey.Mono to "on")
        val game = mapOf(AudioKey.Volume to "50", AudioKey.Mono to "off", AudioKey.Latency to "safe")
        val a = AudioSettings.resolve(all, game)
        assertEquals(50, a.volume)
        assertEquals(2, a.latencyMode)
        assertTrue(a.on(AudioKey.Mono)) // the game's Mono is ignored: same for every game
    }

    @Test fun storeDropsKeysAGameCantHave() {
        val store = AudioStore(tmp.root)
        store.saveGame("Mario Kart 64 (USA)", mapOf(AudioKey.Volume to "70", AudioKey.Mute to "on"))
        assertEquals(mapOf(AudioKey.Volume to "70"), store.game("Mario Kart 64 (USA)"))
        assertEquals(listOf("Mario Kart 64 (USA)"), store.gamesWithOwn())
        store.saveGame("Mario Kart 64 (USA)", mapOf(AudioKey.Mute to "on"))
        assertNull(store.game("Mario Kart 64 (USA)"))
        assertTrue(store.gamesWithOwn().isEmpty())
    }

    @Test fun allGamesRoundTrips() {
        val store = AudioStore(tmp.root)
        val m = mapOf(AudioKey.Volume to "35", AudioKey.FfSound to "quieter", AudioKey.Apps to "on")
        store.saveAll(m)
        assertEquals(m, store.all())
        val a = store.forGame(null)
        assertEquals(35, a.volume)
        assertEquals(1, a.ffMode)
        assertTrue(a.on(AudioKey.Apps))
    }

    @Test fun volumeGoesTo200InStepsOf5() {
        assertEquals(0..200, AudioChoices.volumeRange)
        for (n in AudioChoices.volumeRange) assertEquals(n, AudioSettings.resolve(AudioSettings.fromJson(AudioSettings.toJson(mapOf(AudioKey.Volume to "$n"))), null).volume)
        assertEquals(150, AudioSettings(mapOf(AudioKey.Volume to "150")).volume)
        assertEquals(200, AudioSettings(mapOf(AudioKey.Volume to "250")).volume)
    }

    @Test fun volumeHotkeyHeldStopsAt100() {
        assertEquals(95 to true, AudioSettings.volumeStep(90, up = true))
        assertEquals(100 to false, AudioSettings.volumeStep(95, up = true)) // held, it stops here
        assertEquals(105 to true, AudioSettings.volumeStep(100, up = true)) // the next press goes past
        assertEquals(200, AudioSettings.volumeStep(200, up = true).first)
        assertEquals(100 to true, AudioSettings.volumeStep(105, up = false)) // down goes on
        assertEquals(0, AudioSettings.volumeStep(0, up = false).first)
        assertEquals(75, AudioSettings.volumeStep(73, up = true).first)
        assertEquals(70, AudioSettings.volumeStep(73, up = false).first)
    }

    @Test fun labels() {
        assertEquals("100%", AudioChoices.label(com.joeysretro.joey64.TestWords, AudioKey.Volume, "100"))
        assertEquals("Quieter", AudioChoices.label(com.joeysretro.joey64.TestWords, AudioKey.FfSound, "quieter"))
        assertEquals("Safe", AudioChoices.label(com.joeysretro.joey64.TestWords, AudioKey.Latency, "safe"))
    }
}
