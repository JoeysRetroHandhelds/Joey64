package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VideoSettingsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun pacingGoesByTheRateTheGameRunsAt() {
        assertEquals(120f, ScreenRefresh.gameRate(listOf(60f, 120f), 120f))
        assertEquals(60f, ScreenRefresh.gameRate(listOf(60f, 144f), 144f)) // 60/144 Hz phone: the game runs at 60
        assertEquals(120f, ScreenRefresh.gameRate(listOf(60f, 90f, 120f, 165f), 165f))
        assertEquals(59.94f, ScreenRefresh.gameRate(listOf(59.94f), 59.94f))
        assertEquals(144f, ScreenRefresh.gameRate(listOf(144f), 144f)) // no 60 Hz multiple: the window stays as it is
        assertEquals(0f, ScreenRefresh.gameRate(emptyList(), 0f))
    }

    @Test fun defaultsAreTodaysPicture() {
        val v = VideoSettings.DEFAULTS
        assertEquals(1, v.int(VideoKey.Resolution))
        assertEquals("auto", v.look)
        val a = VideoApply.of(v, parallel = true)
        // The core's own defaults, so a user who never opens Video plays as before; deinterlace is ours (Weave, 2026-11-10).
        assertEquals("1x", a.coreOptions["mupen64plus-parallel-rdp-upscaling"])
        assertEquals("True", a.coreOptions["mupen64plus-parallel-rdp-vi-aa"])
        assertEquals("True", a.coreOptions["mupen64plus-parallel-rdp-native-tex-rect"])
        assertEquals("disable", a.coreOptions["mupen64plus-parallel-rdp-downscaling"])
        assertEquals("Weave", a.coreOptions["mupen64plus-parallel-rdp-deinterlace-method"]) // ours, not the core's (Bob)
        assertTrue(a.env.isEmpty())
        assertEquals(4 to 3, VideoApply.aspect(v, widescreen = null))
    }

    @Test fun gameKeysOverAllGames() {
        val all = mapOf(VideoKey.Resolution to "2", VideoKey.Aspect to "4:3")
        val game = mapOf(VideoKey.Resolution to "4")
        val v = VideoSettings.resolve(all, game)
        assertEquals(4, v.int(VideoKey.Resolution))
        assertEquals("4:3", v[VideoKey.Aspect])
        assertEquals("off", v[VideoKey.Integer])
    }

    @Test fun lookPresetsMatchTheDevSwitches() {
        val sharp = VideoSettings(VideoSettings.LOOKS.getValue("sharp"))
        assertEquals("sharp", sharp.look)
        val a = VideoApply.of(sharp, parallel = true)
        assertEquals("False", a.coreOptions["mupen64plus-parallel-rdp-vi-aa"])
        assertEquals("False", a.coreOptions["mupen64plus-parallel-rdp-vi-bilinear"])
        assertEquals("True", a.coreOptions["mupen64plus-parallel-rdp-dither-filter"])
        val sharper = VideoSettings(VideoSettings.LOOKS.getValue("sharper"))
        assertEquals("False", VideoApply.of(sharper, true).coreOptions["mupen64plus-parallel-rdp-dither-filter"])
        assertEquals("custom", VideoSettings(mapOf(VideoKey.Divot to "off")).look)
    }

    @Test fun lookAutoIsSharpWhenUpscaled() {
        // Look Auto (2026-11-17): Sharp at 2x and up, Original at Native; a picked Look keeps its rows.
        for ((res, tf) in listOf("1" to "True", "2" to "False", "4" to "False", "8" to "False")) {
            val o = VideoApply.of(VideoSettings(mapOf(VideoKey.Resolution to res)), true).coreOptions
            assertEquals(res, tf, o["mupen64plus-parallel-rdp-vi-aa"])
            assertEquals(res, tf, o["mupen64plus-parallel-rdp-vi-bilinear"])
            assertEquals(res, "True", o["mupen64plus-parallel-rdp-dither-filter"])
        }
        // A netplay room plays at 1x whatever is asked: Original there.
        assertEquals("True", VideoApply.of(VideoSettings(mapOf(VideoKey.Resolution to "4")), true, scale = 1).coreOptions["mupen64plus-parallel-rdp-vi-aa"])
        val original = VideoSettings(mapOf(VideoKey.Resolution to "4") + VideoSettings.LOOKS.getValue("original"))
        assertEquals("original", original.look)
        assertEquals("True", VideoApply.of(original, true).coreOptions["mupen64plus-parallel-rdp-vi-aa"])
        assertEquals("sharp", VideoSettings(mapOf(VideoKey.Resolution to "2")).autoLook())
        assertEquals("original", VideoSettings.DEFAULTS.autoLook())
        // One row changed away from Auto is Custom.
        assertEquals("custom", VideoSettings(mapOf(VideoKey.ViAa to "on")).look)
    }

    @Test fun glidenGetsItsResolutionFactorOnly() {
        val a = VideoApply.of(VideoSettings(mapOf(VideoKey.Resolution to "2")), parallel = false)
        assertEquals(mapOf("mupen64plus-EnableNativeResFactor" to "2"), a.coreOptions)
    }

    @Test fun pacingGoesToTheEnvironment() {
        assertEquals("1", VideoApply.of(VideoSettings(mapOf(VideoKey.Pacing to "steady")), true).env["N64_SWAP_INTERVAL"])
        assertEquals("2", VideoApply.of(VideoSettings(mapOf(VideoKey.Pacing to "timed")), true).env["N64_SWAP_INTERVAL"])
        // 120 Hz screens default to Steady, less lag (timed, 2; 2026-11-25); Steady is auto pacing there (3,
        // 2026-11-17); a value someone set still wins
        VideoKey.highRefresh = true
        try {
            assertEquals("2", VideoApply.of(VideoSettings.DEFAULTS, true).env["N64_SWAP_INTERVAL"])
            assertEquals("3", VideoApply.of(VideoSettings(mapOf(VideoKey.Pacing to "steady")), true).env["N64_SWAP_INTERVAL"])
            assertEquals(null, VideoApply.of(VideoSettings(mapOf(VideoKey.Pacing to "lowest")), true).env["N64_SWAP_INTERVAL"])
        } finally {
            VideoKey.highRefresh = false
        }
        assertEquals(null, VideoApply.of(VideoSettings.DEFAULTS, true).env["N64_SWAP_INTERVAL"])
    }

    // Queue 5l: Auto is the default and first, resolved at game start; its line names what it picks on this screen.
    @Test fun pacingAuto() {
        assertEquals("auto", VideoKey.Pacing.default)
        assertEquals("auto", VideoChoices.pacing.first().value)
        VideoKey.highRefresh = true; VideoKey.refreshHz = 120
        try {
            assertEquals("Steady, less lag on this 120 Hz screen", VideoChoices.pacing.first().detail(com.joeysretro.joey64.TestWords))
            assertEquals("2", VideoApply.of(VideoSettings(mapOf(VideoKey.Pacing to "auto")), true).env["N64_SWAP_INTERVAL"])
        } finally { VideoKey.highRefresh = false; VideoKey.refreshHz = 60 }
        assertEquals("Lowest lag on this 60 Hz screen", VideoChoices.pacing.first().detail(com.joeysretro.joey64.TestWords))
        assertEquals(null, VideoApply.of(VideoSettings(mapOf(VideoKey.Pacing to "auto")), true).env["N64_SWAP_INTERVAL"])
    }

    // 2026-11-29: Black frame insertion greyed only on a screen with no 120 Hz mode. refreshHz is the
    // fastest mode the screen has, so a 60/120 Hz switch set to 60 still counts as 120.
    @Test fun bfiRate() {
        for (hz in listOf(60f, 61f, 90f, 100f, 144f, 165f)) assertEquals("$hz Hz", false, VideoKey.bfiRate(hz))
        for (hz in listOf(120.00001f, 119.88f, 180f, 240f)) assertEquals("$hz Hz", true, VideoKey.bfiRate(hz))
    }

    @Test fun aspectChoices() {
        fun asp(s: String, ws: Pair<Int, Int>? = null) = VideoApply.aspect(VideoSettings(mapOf(VideoKey.Aspect to s)), ws)
        assertEquals(16 to 9, asp("auto", ws = 16 to 9))
        assertEquals(21 to 9, asp("auto", ws = 21 to 9))
        assertEquals(4 to 3, asp("auto"))
        assertEquals(16 to 9, asp("16:9"))
        assertEquals(4 to 3, asp("4:3", ws = 16 to 9))
        assertEquals(0 to 0, asp("stretch"))
    }

    @Test fun storeKeepsOnlyAGamesOwnKeys() {
        val store = VideoStore(tmp.root)
        store.saveAll(mapOf(VideoKey.Resolution to "2"))
        store.saveGame("Mario Kart 64 (USA)", mapOf(VideoKey.Aspect to "16:9"))
        assertEquals(listOf("Mario Kart 64 (USA)"), store.gamesWithOwn())
        val v = store.forGame("Mario Kart 64 (USA)")
        assertEquals(2, v.int(VideoKey.Resolution))
        assertEquals("16:9", v[VideoKey.Aspect])
        assertEquals(1, store.game("Mario Kart 64 (USA)")!!.size)
        // Using All games for the last changed key leaves nothing of the game's own.
        store.saveGame("Mario Kart 64 (USA)", emptyMap())
        assertNull(store.game("Mario Kart 64 (USA)"))
        assertTrue(store.gamesWithOwn().isEmpty())
        assertEquals(2, store.forGame(null).int(VideoKey.Resolution))
    }

    @Test fun unknownKeysAreIgnored() {
        val o = org.json.JSONObject("""{"version":1,"resolution":"4","nope":"x"}""")
        assertEquals(mapOf(VideoKey.Resolution to "4"), VideoSettings.fromJson(o))
    }

    @Test fun cropEdges() {
        // Off by default; named amounts, any other even amount up to 32 is Exact.
        assertEquals(0, VideoSettings.DEFAULTS.int(VideoKey.Crop))
        assertEquals("Off", VideoChoices.label(com.joeysretro.joey64.TestWords, VideoKey.Crop, "0"))
        assertEquals("Normal", VideoChoices.label(com.joeysretro.joey64.TestWords, VideoKey.Crop, "8"))
        assertEquals("Crop · 4%", VideoChoices.label(com.joeysretro.joey64.TestWords, VideoKey.Crop, "10"))
        assertEquals("Crop · 8%", VideoChoices.label(com.joeysretro.joey64.TestWords, VideoKey.Crop, "8%"))
        assertEquals(listOf(0, 1, 2), VideoChoices.CROP_STEPS.take(3))
        assertEquals(15, VideoChoices.CROP_STEPS.last())
        assertEquals(70 to 150, VideoChoices.ZOOM_STEPS.first() to VideoChoices.ZOOM_STEPS.last())
        assertEquals("crop", VideoSettings.DEFAULTS[VideoKey.CropHow]); assertEquals(100, VideoSettings.DEFAULTS.int(VideoKey.Zoom))
        // It changes while the game runs, so it isn't a start-only row.
        assertFalse(VideoKey.Crop in VideoKey.AT_START)
    }

    @Test fun driverListFollowsTheGpuFamily() {
        val adreno = VideoChoices.driversFor("adreno").map { it.value }
        val mali = VideoChoices.driversFor("mali").map { it.value }
        assertEquals(listOf("auto", "bundled", "turnip", "joey64", "system"), adreno)
        assertEquals(listOf("auto", "malisx2", "panvk", "system"), mali)
        assertEquals(7, VideoChoices.driversFor(null).size)
    }

    // Settings audit 2026-12-10: the Upscale hotkeys send Look Auto's filters for the new resolution, and nothing for a pick.
    @Test fun lookFollowsTheHotkeyScaleOnlyForAuto() {
        val auto = VideoSettings.DEFAULTS
        assertEquals(mapOf("mupen64plus-parallel-rdp-vi-aa" to "False", "mupen64plus-parallel-rdp-vi-bilinear" to "False"),
            VideoApply.lookChanged(auto, 1, 4))
        assertEquals(mapOf("mupen64plus-parallel-rdp-vi-aa" to "True", "mupen64plus-parallel-rdp-vi-bilinear" to "True"),
            VideoApply.lookChanged(auto, 4, 1))
        assertTrue(VideoApply.lookChanged(auto, 2, 4).isEmpty())
        assertTrue(VideoApply.lookChanged(auto, 4, 4).isEmpty())
        val original = VideoSettings(VideoSettings.LOOKS.getValue("original"))
        assertTrue(VideoApply.lookChanged(original, 1, 4).isEmpty())
    }
}
