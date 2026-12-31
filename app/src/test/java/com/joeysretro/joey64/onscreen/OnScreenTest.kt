package com.joeysretro.joey64.onscreen

import com.joeysretro.joey64.launcher.ingame.InGamePopup.Kind as K
import com.joeysretro.joey64.achievements.PopupSpot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnScreenTest {
    @get:Rule val tmp = TemporaryFolder()

    private val sample = StatsSample(fps = 20.0, vps = 60.0, speed = 100.0, frameMs = 16.62, slowestMs = 30.08, cpu = 38, gpu = 52,
        battery = 78, heatC = 36.2, ramUsedGb = 2.14, ramTotalGb = 11.6, device = "AYN Thor · SM8550 · Adreno 740",
        driver = "Turnip Gen8 V38", renderer = "parallel-RDP 2x", app = "Joey64 0.1 (c7b494b)")

    @Test fun defaultsAsDrawn() {
        val o = OnScreen()
        assertEquals(StatsMode.Off, o.stats)
        assertEquals(StatsCorner.TopRight, o.corner)
        assertEquals(StatsSize.Medium, o.size)
        assertEquals(10, o.custom.size)
        assertTrue(StatsLine.TexPack in o.custom)
        assertTrue(StatsLine.Game in o.custom)
        assertEquals(StatsBackground.Dimmed, o.background)
        assertEquals(StatsGraph.Line, o.graph)
        assertFalse(StatsLine.Ram in o.custom); assertFalse(StatsLine.Driver in o.custom)
        assertTrue(o.popStates && o.popScreenshots && o.popReset)
        assertTrue(o.lines.isEmpty())
    }

    @Test fun simpleIsOneLine() {
        val rows = StatsText.rows(com.joeysretro.joey64.TestWords, sample, OnScreen(stats = StatsMode.Simple).lines)
        assertEquals(listOf(StatsRow("20 FPS · 60 VPS · 100%")), rows)
        // Under 100% (and FPS under 10) the number is padded with figure spaces, so the line keeps its length.
        val slow = StatsText.rows(com.joeysretro.joey64.TestWords, sample.copy(fps = 8.0, speed = 99.0), OnScreen(stats = StatsMode.Simple).lines)
        assertEquals("\u20078 FPS · 60 VPS · \u200799%", slow.single().text)
        assertEquals(rows.single().text.length, slow.single().text.length)
    }

    @Test fun fullAsTheMockup() {
        val rows = StatsText.rows(com.joeysretro.joey64.TestWords, sample, StatsLine.entries.toSet())
        assertEquals(listOf("20 FPS · 60 VPS · 100%", "Frame 16.6 ms · slowest 30.1", "", "CPU 38% · GPU 52%", "Battery 78% · 36°C",
            "RAM 2.1 of 12 GB", "AYN Thor · SM8550 · Adreno 740", "Turnip Gen8 V38 · parallel-RDP 2x", "Joey64 0.1 (c7b494b)"), rows.map { it.text })
        assertTrue(rows[2].graph)
    }

    private val game = listOf(GameSetting(GameSetting.RESOLUTION, "2x"), GameSetting("Run-ahead", "2"), GameSetting("Overclock", "2x"))

    @Test fun liveVideoModesFollowTheOutputAndTheCurrentPlay() {
        val w = com.joeysretro.joey64.TestWords
        fun live(hdr: Boolean, state: Int, running: Boolean, mode: Int) =
            StatsText.videoSettings(w, hdr, state, running, mode)
        assertTrue(live(false, 0, false, 0).isEmpty())
        assertTrue(live(false, 1, false, 120).isEmpty()) // toggled off and no interpolation this play
        assertTrue(live(true, 2, true, 0).isEmpty()) // SDR fallback and interpolation stopped
        assertTrue(live(true, 0, false, 0).isEmpty()) // no swapchain yet, no spare refresh
        val lines = setOf(StatsLine.Game)
        for ((mode, label, value) in listOf(Triple(120, "Interpolation", "120"),
            Triple(60, "Interpolation", "60"), Triple(-1, "Black frames", "on"))) {
            val current = sample.copy(game = live(true, 1, mode > 0, mode))
            assertEquals(listOf("HDR" to "on", label to value),
                StatsText.sideRows(w, current, lines).filter { it.value != null }.map { it.text to it.value })
            assertEquals("HDR on · $label $value", StatsText.rows(w, current, lines).single().text)
            assertTrue(StatsText.sideRows(w, current, emptySet()).isEmpty())
            assertTrue(StatsText.rows(w, current, emptySet()).isEmpty())
        }
    }

    @Test fun cornerFoldsTheGameSettingsIntoOneLine() {
        // Resolution is left out: the renderer line already says 2x (mockup 2 screen 3).
        val rows = StatsText.rows(com.joeysretro.joey64.TestWords, sample.copy(game = game), StatsLine.entries.toSet())
        assertEquals("Run-ahead 2 · Overclock 2x", rows[6].text)
        assertEquals("AYN Thor · SM8550 · Adreno 740", rows[7].text)
        val noRenderer = StatsText.rows(com.joeysretro.joey64.TestWords, sample.copy(game = game), StatsLine.entries.toSet() - StatsLine.Renderer)
        assertTrue(noRenderer.any { it.text == "Resolution 2x · Run-ahead 2 · Overclock 2x" })
        // Nothing changed: no line.
        assertEquals(StatsText.rows(com.joeysretro.joey64.TestWords, sample, StatsLine.entries.toSet() - StatsLine.Game), StatsText.rows(com.joeysretro.joey64.TestWords, sample, StatsLine.entries.toSet()))
    }

    @Test fun downTheSideAsMockup2() {
        val rows = StatsText.sideRows(com.joeysretro.joey64.TestWords, sample.copy(game = game), StatsLine.entries.toSet())
        assertEquals(listOf("FPS" to "20", "VPS" to "60", "Speed" to "100%", "Frame" to "16.6 ms", "Slowest" to "30.1"),
            rows.take(5).map { it.text to it.value })
        assertTrue(rows[5].graph)
        assertEquals(listOf("CPU" to "38%", "GPU" to "52%", "Battery" to "78%", "Heat" to "36°C", "RAM" to "2.1/12 GB"),
            rows.subList(6, 11).map { it.text to it.value })
        assertTrue(rows[11].gap); assertTrue(rows[12].heading); assertEquals("THIS GAME", rows[12].text)
        assertEquals(listOf("Resolution" to "2x", "Run-ahead" to "2", "Overclock" to "2x"), rows.subList(13, 16).map { it.text to it.value })
        assertTrue(rows[16].gap)
        // Device one a line, the renderer without the 2x THIS GAME already shows, the version without the build.
        assertEquals(listOf("AYN Thor", "SM8550", "Adreno 740", "Turnip Gen8 V38", "parallel-RDP", "Joey64 0.1"), rows.drop(17).map { it.text })
        assertTrue(rows.drop(17).all { it.dim })
        // No game settings changed: no THIS GAME, and the renderer keeps its 2x.
        val plain = StatsText.sideRows(com.joeysretro.joey64.TestWords, sample, StatsLine.entries.toSet())
        assertFalse(plain.any { it.heading })
        assertTrue(plain.any { it.text == "parallel-RDP 2x" })
        assertEquals(listOf("FPS" to "20", "VPS" to "60", "Speed" to "100%"), StatsText.sideRows(com.joeysretro.joey64.TestWords, sample, OnScreen(stats = StatsMode.Simple).lines).map { it.text to it.value })
    }

    @Test fun batteryTimeAndClock() {
        val s = sample.copy(minutesLeft = 190, clock = "9:12 PM")
        val on = setOf(StatsLine.Battery, StatsLine.Clock)
        assertEquals(listOf("Battery" to "78%", "Time left" to "3 h 10 min", "Heat" to "36°C", "Clock" to "9:12 PM"),
            StatsText.sideRows(com.joeysretro.joey64.TestWords, s, on).map { it.text to it.value })
        assertEquals(listOf("Battery 78% · 3 h 10 min left · 36°C", "9:12 PM"), StatsText.rows(com.joeysretro.joey64.TestWords, s, on).map { it.text })
        assertEquals(listOf("Battery" to "78% · charging", "Heat" to "36°C"),
            StatsText.sideRows(com.joeysretro.joey64.TestWords, s.copy(charging = true), setOf(StatsLine.Battery)).map { it.text to it.value })
        // Full has the time left, not the clock; a Custom saved before has no clock either.
        assertFalse(StatsLine.Clock in OnScreen(stats = StatsMode.Full).lines)
        assertFalse(StatsLine.Clock in OnScreen().custom)
    }

    @Test fun unknownValuesLeaveTheirPartOut() {
        val rows = StatsText.rows(com.joeysretro.joey64.TestWords, sample.copy(gpu = null, heatC = null, ramUsedGb = null), StatsLine.entries.toSet())
        assertTrue(rows.any { it.text == "CPU 38%" })
        assertTrue(rows.any { it.text == "Battery 78%" })
        assertFalse(rows.any { it.text.startsWith("RAM") })
    }

    @Test fun hotkeyStepsThroughTheModes() {
        assertEquals(listOf(StatsMode.Simple, StatsMode.Full, StatsMode.Custom, StatsMode.Off), StatsMode.entries.map { it.next })
    }

    @Test fun popupsMoveOutOfTheStatsCorner() {
        assertEquals(PopupSpot.TopRight, OnScreen(stats = StatsMode.Simple, corner = StatsCorner.TopLeft).popupSpot(PopupSpot.TopLeft))
        assertEquals(PopupSpot.BottomLeft, OnScreen(stats = StatsMode.Full, corner = StatsCorner.BottomRight).popupSpot(PopupSpot.BottomRight))
        assertEquals(PopupSpot.TopLeft, OnScreen(stats = StatsMode.Full).popupSpot(PopupSpot.TopLeft))           // stats top right
        assertEquals(PopupSpot.TopLeft, OnScreen(corner = StatsCorner.TopLeft).popupSpot(PopupSpot.TopLeft))    // stats off
        assertEquals(PopupSpot.TopMiddle, OnScreen(stats = StatsMode.Full, corner = StatsCorner.TopLeft).popupSpot(PopupSpot.TopMiddle))
    }

    @Test fun texturePackLine() {
        val w = com.joeysretro.joey64.TestWords
        val on = sample.copy(game = game, texPack = 112 to 131)
        val side = StatsText.sideRows(w, on, StatsLine.entries.toSet()).dropWhile { !it.heading }.drop(1)
        assertEquals(listOf("Resolution" to "2x", "Texture pack" to "112 of 131", "Run-ahead" to "2"), side.take(3).map { it.text to it.value })
        assertTrue(StatsText.rows(w, on, StatsLine.entries.toSet()).any { it.text == "Texture pack 112 of 131" })
        // The only line of THIS GAME.
        val alone = StatsText.sideRows(w, sample.copy(texPack = 0 to 40), StatsLine.entries.toSet()).dropWhile { !it.heading }
        assertEquals("Texture pack" to "0 of 40", alone[1].text to alone[1].value)
        // No pack on, or the line ticked off.
        assertFalse(StatsText.sideRows(w, sample.copy(game = game), StatsLine.entries.toSet()).any { it.text == "Texture pack" })
        assertFalse(StatsText.rows(w, on, StatsLine.entries.toSet() - StatsLine.TexPack).any { "Texture pack" in it.text })
    }

    @Test fun texturePackLineIsOnInChoicesSavedBeforeIt() {
        val before = OnScreen.fromJson(org.json.JSONObject("""{"version":1,"custom":["Fps","Ram"]}"""))
        assertEquals(setOf(StatsLine.Fps, StatsLine.Ram, StatsLine.TexPack), before.custom)
        val off = OnScreen(custom = setOf(StatsLine.Fps))
        assertEquals(off, OnScreen.fromJson(off.toJson()))
    }

    @Test fun savedAndReadBack() {
        val store = OnScreenStore(tmp.root)
        assertEquals(OnScreen(), store.read())
        val o = OnScreen(StatsMode.Custom, StatsCorner.BottomLeft, StatsSize.Large, StatsBackground.Black, StatsGraph.Bars,
            setOf(StatsLine.Fps, StatsLine.Ram), popStates = false, popScreenshots = false, popReset = false)
        store.save(o)
        assertEquals(o, OnScreenStore(tmp.root).read())
        assertEquals(StatsMode.Off, store.update { it.copy(stats = it.stats.next) }.stats)
        assertEquals(StatsMode.Off, store.read().stats)
    }

    @Test fun statsHotkeyIsHotkeyPlusXUnlessXIsTaken() {
        val old = org.json.JSONObject("""{"version":3,"button":109,"keys":{"Save":103}}""")
        assertEquals(android.view.KeyEvent.KEYCODE_BUTTON_X, com.joeysretro.joey64.controls.Hotkeys.fromJson(old).keys[com.joeysretro.joey64.controls.HotkeyAction.Stats])
        val taken = org.json.JSONObject("""{"version":3,"button":109,"keys":{"Save":99}}""") // X (99) already saves
        assertNull(com.joeysretro.joey64.controls.Hotkeys.fromJson(taken).keys[com.joeysretro.joey64.controls.HotkeyAction.Stats])
    }

    @Test fun cpuAndGpuReadings() {
        val a = StatsText.parseCpuLine("cpu  100 0 100 800 0 0 0 0 0 0")!!
        val b = StatsText.parseCpuLine("cpu  200 0 200 1400 0 0 0 0 0 0")!!
        assertEquals(25, StatsText.cpuBusy(a, b))
        assertNull(StatsText.parseCpuLine("cpu0 1 2 3 4"))
        assertEquals(5, StatsText.parsePercent("5 %"))
        assertEquals(52, StatsText.parsePercent("52\n"))
        assertNull(StatsText.parsePercent("n/a"))
    }

    @Test fun frameTimes() {
        val (mean, slowest) = StatsText.frameSummary(floatArrayOf(16f, 17f, 30f), 3)!!
        assertEquals(21.0, mean, 1e-6); assertEquals(30.0, slowest, 1e-6)
        assertTrue(StatsText.slow(30f)); assertFalse(StatsText.slow(17.5f))
        assertNull(StatsText.frameSummary(FloatArray(0), 0))
    }

    // Queue 5m: every pop-up kind is on a switch or on the Always shown list (PopSwitch.of has no else), as drawn.
    @Test fun everyPopupKindHasASwitch() {
        val always = PopSwitch.always.toSet()
        assertEquals(15, always.size)
        assertEquals(setOf(K.Problem, K.Paused, K.Held, K.NetWait, K.NetBlocked, K.Hardcore, K.HardcoreOff, K.Account,
            K.AchievementsOff, K.NoAchievements, K.TexPackNote, K.GpuNote, K.InterpOff, K.MicOff, K.Disk), always)
        // Not listed while Report a problem isn't offered; still never on a switch.
        assertEquals(PopSwitch.Always, PopSwitch.of(K.Reported))
        assertEquals(PopSwitch.Hotkeys, PopSwitch.of(K.Hdr))
        assertEquals(PopSwitch.Hotkeys, PopSwitch.of(K.DPadSwap))
        assertEquals(PopSwitch.Speed, PopSwitch.of(K.Rewind))
        assertEquals(PopSwitch.Gpu, PopSwitch.of(K.GpuBack))
        assertEquals(PopSwitch.StartUp, PopSwitch.of(K.TexPack))
    }

    @Test fun switchesOffHideTheirsButNotTheAnswers() {
        fun p(k: com.joeysretro.joey64.launcher.ingame.InGamePopup.Kind, name: String = "x", warn: Boolean = false, answer: Boolean = false) =
            com.joeysretro.joey64.launcher.ingame.InGamePopup("k", k, "", name, "", warn = warn, answer = answer)
        val off = OnScreen(popStates = false, popScreenshots = false, popReset = false, popHotkeys = false, popSpeed = false,
            popPads = false, popStartup = false, popGpu = false)
        for (k in K.entries) if (PopSwitch.of(k) in setOf(PopSwitch.Always, PopSwitch.RetroAchievements)) assertTrue(off.shows(p(k)))
        else { assertFalse(k.name, off.shows(p(k))); assertTrue(OnScreen().shows(p(k))) }
        assertTrue(off.shows(p(K.Undo, "Nothing to undo", answer = true)))
        assertTrue(off.shows(p(K.Turbo, "No turbo buttons", answer = true)))
        assertTrue(off.shows(p(K.DPadSwap, "The D-pad is the N64 D-pad", answer = true)))
        // By the flag, not the words (issue #10: translated names): the same name without it is hidden.
        assertFalse(off.shows(p(K.Undo, "Nothing to undo")))
        assertTrue(off.shows(p(K.Rewind, "Can't go further back", warn = true)))
        val back = OnScreen.fromJson(off.toJson())
        assertEquals(off, back)
    }

    /** 2026-12-14: Full is Custom's default lines, Simple FPS, VPS and Speed. */
    @Test fun fullIsCustomsDefault() {
        assertEquals(StatsLine.CUSTOM_DEFAULT, OnScreen(stats = StatsMode.Full).lines)
        assertEquals(setOf(StatsLine.Fps, StatsLine.Vps, StatsLine.Speed), OnScreen(stats = StatsMode.Simple).lines)
        assertFalse(StatsLine.Ram in OnScreen(stats = StatsMode.Full).lines || StatsLine.Driver in OnScreen(stats = StatsMode.Full).lines)
    }

    /** 2026-12-14: the hotkey skips Custom while its lines are the default (the same as Full). */
    @Test fun hotkeySkipsUnchangedCustom() {
        val plain = OnScreen()
        assertEquals(listOf(StatsMode.Simple, StatsMode.Full, StatsMode.Off, StatsMode.Off),
            StatsMode.entries.map { plain.copy(stats = it).nextStats })
        val own = OnScreen(custom = setOf(StatsLine.Fps, StatsLine.Ram))
        assertEquals(listOf(StatsMode.Simple, StatsMode.Full, StatsMode.Custom, StatsMode.Off),
            StatsMode.entries.map { own.copy(stats = it).nextStats })
    }
}
