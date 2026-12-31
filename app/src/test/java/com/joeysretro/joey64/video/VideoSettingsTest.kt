package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VideoSettingsTest {
    @Test fun removedDriverReadsAsAutoGloballyAndForOneGameIncludingRestoredFiles() {
        val dir = tmp.newFolder()
        val video = VideoStore(dir)
        val driver = VideoKey.Driver
        val old = mapOf(driver to "panvk", VideoKey.Renderer to "parallel")
        video.saveAll(old)
        assertEquals("auto", video.forGame("Game")[driver])
        video.saveAll(mapOf(driver to "system"))
        video.saveGame("Game", old)
        assertEquals("auto", video.forGame("Game")[driver])
        assertEquals("system", video.forGame("Other")[driver])

        fun restore(file: String) {
            val data = VideoSettings.toJson(old).toString().byteInputStream()
            com.joeysretro.joey64.saves.AppBackup.restoreSetting(java.io.File(dir, file), data)
            assertTrue(HdrUpgrade.restored(dir))
        }
        video.removeGame("Game")
        restore("games/Game.json")
        assertEquals("auto", video.game("Game")?.get(driver))
        assertEquals("parallel", video.forGame("Game")[VideoKey.Renderer])
        assertEquals("system", video.forGame("Other")[driver])
        restore("all.json")
        assertEquals("auto", video.forGame("Other")[driver])
    }

    @Test fun nativeTextureDetailUpgradesAndResetsWithoutRewritingSavedChoices() {
        val key = VideoKey.NativeTexLod
        val dir = tmp.newFolder()
        val store = VideoStore(dir)
        fun applied(): String? {
            val settings = VideoSettings.resolve(store.all(), store.game("game"))
            return VideoApply.of(settings, true).coreOptions["mupen64plus-parallel-rdp-native-texture-lod"]
        }
        assertEquals("Auto", applied())
        val file = java.io.File(dir, "all.json")
        file.writeText("""{"version":1,"native_tex_rect":"on"}""")
        assertEquals("Auto", applied())
        for ((saved, option) in mapOf("on" to "True", "off" to "False")) {
            file.writeText("""{"version":1,"native_tex_lod":"$saved"}""")
            assertEquals(option, applied())
            store.saveGame("game", mapOf(key to if (saved == "off") "on" else "off"))
            assertEquals(if (saved == "off") "True" else "False", applied())
            store.saveGame("game", emptyMap())
            assertEquals(option, applied())
            store.saveAll(emptyMap())
            assertEquals("Auto", applied())
        }
    }

    @Test fun nativeTextureDetailKeepsExplicitOverrides() {
        val key = VideoKey.NativeTexLod
        val option = "mupen64plus-parallel-rdp-native-texture-lod"
        assertEquals(listOf("auto", "off", "on"), VideoChoices.of(key).map { it.value })
        for ((saved, expected) in mapOf("auto" to "Auto", "on" to "True", "off" to "False")) {
            val v = VideoSettings.resolve(mapOf(key to "auto"), mapOf(key to saved))
            assertEquals(expected, VideoApply.of(v, true).coreOptions[option])
            assertNull(VideoApply.of(v, false).coreOptions[option])
        }
    }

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
        assertEquals(ResStep.NATIVE, v.step)
        assertEquals("auto", v.look)
        val a = VideoApply.of(v, parallel = true)
        // Default Auto uses Sharp even at native resolution.
        assertEquals("1x", a.coreOptions["mupen64plus-parallel-rdp-upscaling"])
        assertEquals("False", a.coreOptions["mupen64plus-parallel-rdp-vi-aa"])
        assertEquals("False", a.coreOptions["mupen64plus-parallel-rdp-vi-bilinear"])
        assertEquals("True", a.coreOptions["mupen64plus-parallel-rdp-native-tex-rect"])
        assertEquals("disable", a.coreOptions["mupen64plus-parallel-rdp-downscaling"])
        assertEquals("Weave", a.coreOptions["mupen64plus-parallel-rdp-deinterlace-method"]) // ours, not the core's (Bob)
        assertTrue(a.env.isEmpty())
        assertEquals(4 to 3, VideoApply.aspect(v, widescreen = null))
    }

    @Test fun integerScalingKeepsWhatOnWas() {
        fun mode(v: String) = VideoSettings.resolve(mapOf(VideoKey.Integer to v), null).integerMode
        assertEquals(listOf(0, 1, 2, 3, 0), listOf("off", "on", "fill", "smart", "later").map(::mode))
        assertEquals(listOf("off", "on", "fill", "smart"), VideoChoices.of(VideoKey.Integer).map { it.value })
        assertEquals(com.joeysretro.joey64.R.string.video_choice_integer_fit, VideoChoices.integer.first { it.value == "on" }.label)
    }

    @Test fun gameKeysOverAllGames() {
        val all = mapOf(VideoKey.Resolution to "2", VideoKey.Aspect to "4:3")
        val game = mapOf(VideoKey.Resolution to "4")
        val v = VideoSettings.resolve(all, game)
        assertEquals("4x", v.step.option)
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

    @Test fun autoMatchesSharpAtEveryResolution() {
        for (res in listOf("1", "2", "4", "8")) {
            val base = mapOf(VideoKey.Resolution to res)
            fun options(preset: String) = VideoApply.of(VideoSettings(base + VideoSettings.LOOKS.getValue(preset)), true).coreOptions
            assertEquals(options("sharp"), VideoApply.of(VideoSettings(base), true).coreOptions)
            assertEquals(options("sharp"), options("auto"))
            assertEquals("True", options("original")["mupen64plus-parallel-rdp-vi-aa"])
            assertEquals("True", options("original")["mupen64plus-parallel-rdp-vi-bilinear"])
        }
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

    @Test fun gammaSavedInTenthsBecomesHundredths() {
        fun read(v: String) = VideoSettings.fromJson(org.json.JSONObject("""{"version":1,"gamma":"$v"}"""))[VideoKey.Gamma]
        assertEquals("50", read("5")); assertEquals("100", read("10")); assertEquals("200", read("20"))
        for (n in VideoSettings.COLOUR_RANGE.getValue(VideoKey.Gamma)) assertEquals("$n", read("$n"))
        assertEquals("1.00", VideoSettings.colourLabel(VideoKey.Gamma, VideoSettings.DEFAULTS.int(VideoKey.Gamma)))
        assertEquals("1.05", VideoSettings.colourLabel(VideoKey.Gamma, 105))
        assertEquals("0.50", VideoSettings.colourLabel(VideoKey.Gamma, 50))
    }

    @Test fun cropEdges() {
        // Off by default; named amounts, any other even amount up to 32 is Exact.
        assertEquals(0, VideoSettings.DEFAULTS.int(VideoKey.Crop))
        assertEquals("Off", VideoChoices.label(com.joeysretro.joey64.TestWords, VideoKey.Crop, "0"))
        assertEquals("Normal", VideoChoices.label(com.joeysretro.joey64.TestWords, VideoKey.Crop, "8"))
        assertEquals("Crop · 4%", VideoChoices.label(com.joeysretro.joey64.TestWords, VideoKey.Crop, "10"))
        assertEquals("Crop · 8%", VideoChoices.label(com.joeysretro.joey64.TestWords, VideoKey.Crop, "8%"))
        assertEquals(0..15, VideoChoices.CROP_RANGE)
        assertEquals(70..150, VideoChoices.ZOOM_RANGE)
        assertEquals("crop", VideoSettings.DEFAULTS[VideoKey.CropHow]); assertEquals(100, VideoSettings.DEFAULTS.int(VideoKey.Zoom))
        // It changes while the game runs, so it isn't a start-only row.
        assertFalse(VideoKey.Crop in VideoKey.AT_START)
    }

    @Test fun driverListFollowsTheGpuFamily() {
        val adreno = VideoChoices.driversFor("adreno").map { it.value }
        val mali = VideoChoices.driversFor("mali").map { it.value }
        assertEquals(listOf("auto", "bundled", "turnip", "joey64", "system"), adreno)
        assertEquals(listOf("auto", "malisx2", "system"), mali)
        assertEquals((adreno + mali).toSet(), VideoChoices.driversFor(null).map { it.value }.toSet())
    }

    @Test fun perGameCustomLookKeepsExplicitRowsWhenResolutionChanges() {
        for (res in listOf("1", "4", "1")) {
            val v = VideoSettings.resolve(VideoSettings.LOOKS.getValue("auto"),
                mapOf(VideoKey.Resolution to res, VideoKey.ViAa to "on"))
            assertEquals("custom", v.look)
            assertTrue(v.filterOn(VideoKey.ViAa))
            assertFalse(v.filterOn(VideoKey.ViBilinear))
            assertTrue(v.filterOn(VideoKey.DitherFilter))
        }
    }

    @Test fun parallelTakesResolutionAndItsRowsBetweenFrames() {
        val live = VideoKey.live(parallel = true, fixed = false)
        assertEquals(setOf(VideoKey.Resolution, VideoKey.Supersample, VideoKey.NativeTexLod, VideoKey.NativeTexRect), live)
        // Each is a start row otherwise, and what needs a restart everywhere stays one.
        assertTrue(VideoKey.AT_START.containsAll(live))
        for (k in listOf(VideoKey.Renderer, VideoKey.Driver, VideoKey.Pacing, VideoKey.Widescreen)) assertFalse(k in live)
    }

    @Test fun gliden64AndPlaysAtAFixedScaleStillAskForARestart() {
        assertTrue(VideoKey.live(parallel = false, fixed = false).isEmpty())
        assertTrue(VideoKey.live(parallel = true, fixed = true).isEmpty())
    }

    /** Use Global on a game's Screen orientation takes the game's own away and leaves Global's Which way and Use it for. */
    @Test fun useGlobalOnAGameLeavesGlobal() {
        assertEquals(setOf(VideoKey.Orientation), VideoKey.resetOnGame(listOf(VideoKey.Orientation, VideoKey.OrientationUse)))
        assertEquals(setOf(VideoKey.Sharpen, VideoKey.SharpenStrength), VideoKey.resetOnGame(listOf(VideoKey.Sharpen, VideoKey.SharpenStrength)))
        // A row that is only every game's goes back to its default.
        assertEquals(setOf(VideoKey.SwapScreens), VideoKey.resetOnGame(listOf(VideoKey.SwapScreens)))
        // Every other row is all the game's or all Global's.
        val mixed = com.joeysretro.joey64.launcher.screens.VIDEO_ROW_KEYS.filterValues { k -> k.any { it in VideoKey.ALL_GAMES } && k.any { it !in VideoKey.ALL_GAMES } }.keys
        assertEquals(setOf("ori"), mixed)
    }

    /** A row offers its reset only when it isn't at its default; one saved at its default has nothing to put back. */
    @Test fun aRowDiffersOnlyFromItsDefault() {
        val row = listOf(VideoKey.Bfi)
        val default = VideoSettings.DEFAULTS[VideoKey.Bfi]
        fun differs(all: Map<VideoKey, String>) = com.joeysretro.joey64.launcher.screens.differs(VideoSettings.resolve(all, null), row)
        assertFalse(differs(emptyMap()))
        assertFalse(differs(mapOf(VideoKey.Bfi to default)))
        assertTrue(differs(mapOf(VideoKey.Bfi to if (default == "on") "off" else "on")))
        assertFalse(com.joeysretro.joey64.launcher.screens.differs(VideoSettings.DEFAULTS, emptyList()))
    }
}
