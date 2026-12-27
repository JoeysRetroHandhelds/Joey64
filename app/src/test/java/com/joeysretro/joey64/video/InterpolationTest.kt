package com.joeysretro.joey64.video

import com.joeysretro.joey64.R
import com.joeysretro.joey64.video.FrameGeneration.Engine
import com.joeysretro.joey64.video.Interpolation.No120
import com.joeysretro.joey64.video.Interpolation.Off
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class InterpolationTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun of(pick: String = "off", to: String = "60", more: Map<VideoKey, String> = emptyMap(), parallel: Boolean = true, room: Boolean = false,
                   runAhead: Boolean = false, frameSkip: Boolean = false, fps: Boolean = false, pal: Boolean = false, lsRuns: Boolean = true,
                   lsFile: Boolean = true, screen120: Boolean = true, at120: Boolean = true, bfi: Boolean = true, notHere: Set<String> = emptySet()) =
        Interpolation.of(VideoSettings.resolve(mapOf(VideoKey.Interp to pick, VideoKey.InterpTo to to) + more, null),
            parallel, room, runAhead, frameSkip, fps, pal, lsRuns, lsFile, notHere, screen120, at120, bfi)

    @Test fun offUntilPicked() {
        val v = VideoSettings.resolve(emptyMap(), null)
        assertEquals("off", v[VideoKey.Interp]); assertEquals("60", v[VideoKey.InterpTo])
        assertEquals(Engine.OFF, of().engine); assertNull(of().off)
        assertTrue(Interpolation.env(Engine.OFF, 120).isEmpty())
    }

    @Test fun oneEngineAtATime() {
        for ((pick, engine) in listOf("own" to Engine.P2, "ls" to Engine.LS)) for (to in listOf("60", "120")) {
            val s = of(pick, to)
            assertEquals(engine, s.engine); assertEquals(to.toInt(), s.target)
            val env = Interpolation.env(s.engine, s.target)
            assertEquals(1, listOf("N64_LS_ACTIVE", "N64_INTERP").count { env[it] == "1" })
            assertEquals(to, env["N64_INTERP_TARGET"])
            assertEquals("1", env["N64_INTERP_AUTOOFF"])
        }
    }

    @Test fun whatTurnsItOff() {
        for (pick in listOf("own", "ls")) for (to in listOf("60", "120")) {
            assertEquals(Off.Renderer, of(pick, to, parallel = false).off)
            assertEquals(Off.Room, of(pick, to, room = true).off)
            assertEquals(Off.Bfi, of(pick, to, more = mapOf(VideoKey.Bfi to "on")).off)
            assertEquals(Off.RunAhead, of(pick, to, runAhead = true).off)
            assertEquals(Off.FrameSkip, of(pick, to, frameSkip = true).off)
            assertEquals(Engine.OFF, of(pick, to, runAhead = true).engine)
        }
        // Saved from another screen: black frames do nothing on this one.
        assertNull(of("own", more = mapOf(VideoKey.Bfi to "on"), bfi = false).off)
    }

    @Test fun runsWhereTheGameTurnsRunAheadOff() {
        for ((pick, engine) in listOf("own" to Engine.P2, "ls" to Engine.LS)) {
            val s = Interpolation.start(true) { of(pick, runAhead = it) }
            assertEquals(Off.RunAhead, s.now.off); assertEquals(Engine.OFF, s.now.engine)
            assertEquals(s.now, s.loaded(true))   // a game that keeps run-ahead
            assertNull(s.loaded(false).off); assertEquals(engine, s.loaded(false).engine)
        }
        // Something else keeps it off too, or run-ahead was never on.
        assertEquals(Off.FrameSkip, Interpolation.start(true) { of("own", runAhead = it, frameSkip = true) }.loaded(false).off)
        assertEquals(Off.Room, Interpolation.start(true) { of("own", runAhead = it, room = true) }.loaded(false).off)
        val plain = Interpolation.start(false) { of("own", runAhead = it) }
        assertNull(plain.without); assertEquals(Engine.P2, plain.loaded(false).engine)
    }

    @Test fun whichGamesRunWithoutRunAhead() {
        fun runs(disk: Boolean = false, code: String? = "NSME", takesPak: Boolean = false, gameBoy: Boolean = false) =
            Interpolation.runAheadRuns(disk, code, takesPak, gameBoy)
        assertTrue(runs()); assertTrue(runs(code = null)); assertTrue(runs(code = "")); assertTrue(runs(takesPak = true)); assertTrue(runs(gameBoy = true))
        assertFalse(runs(disk = true, code = null)); assertFalse(runs(takesPak = true, gameBoy = true))
        for (c in listOf("NPGE", "NPGJ", "ND6J")) assertFalse(c, runs(code = c))
    }

    @Test fun beside60FpsAnEngineRunsAt120Only() {
        assertEquals(Off.Fps, of(fps = true).off)
        for ((pick, engine) in listOf("own" to Engine.P2, "ls" to Engine.LS)) {
            assertEquals(Off.Fps, of(pick, "60", fps = true).off); assertEquals(Engine.OFF, of(pick, "60", fps = true).engine)
            val s = of(pick, "120", fps = true)
            assertNull(s.off); assertEquals(engine, s.engine); assertEquals(120, s.target); assertFalse(s.fps120)
            assertEquals(Off.Fps, of(pick, "120", fps = true, at120 = false).off)
        }
    }

    @Test fun tooHeavyBeside60FpsGoesOffNot60() {
        for (to in listOf(60, 120)) { assertEquals("1500", Interpolation.env(Engine.P2, to)["N64_P2_HINT_US"]); assertNull(Interpolation.env(Engine.LS, to)["N64_P2_HINT_US"]) }
        assertEquals("1", Interpolation.env(Engine.P2, 120, true)["N64_INTERP_ONLY120"]); assertEquals("1", Interpolation.env(Engine.LS, 120, true)["N64_INTERP_ONLY120"])
        assertNull(Interpolation.env(Engine.P2, 120)["N64_INTERP_ONLY120"]); assertTrue(Interpolation.env(Engine.OFF, 60, true).isEmpty())
        val r = InterpRun("own", 120); r.sample(256, 1)
        assertEquals(InterpRun.Off.Behind, r.sample(256 or 2, 20))
        assertEquals("behind", r.report()["interp.off"]); assertEquals(120, r.report()["interp.rate"]); assertFalse("interp.to60" in r.report())
    }

    @Test fun lowSoundKeepsItsPacing() {
        for (engine in listOf(Engine.P2, Engine.LS)) for (to in listOf(60, 120)) for (fps in listOf(false, true)) {
            fun interval(low: Boolean, high: Boolean) = Interpolation.env(engine, to, fps, low, high)["N64_SWAP_INTERVAL"]
            assertEquals("3", interval(low = true, high = true))
            assertEquals("2", interval(low = false, high = true)); assertEquals("2", interval(low = true, high = false)); assertEquals("2", interval(low = false, high = false))
        }
        // the same as this game gets without interpolation, with the pacing left on Auto
        val was = VideoKey.highRefresh
        try {
            VideoKey.highRefresh = true
            for (low in listOf(false, true)) assertEquals(VideoApply.of(VideoSettings(emptyMap()), true, low).env["N64_SWAP_INTERVAL"], Interpolation.env(Engine.P2, 60, audioLow = low)["N64_SWAP_INTERVAL"])
        } finally { VideoKey.highRefresh = was }
    }

    @Test fun beside60FpsTheRowsStayOpenFor120() {
        for (pick in listOf("off", "own", "ls")) assertTrue(of(pick, "60", fps = true).fps120)
        assertFalse(of("own", "120", fps = true).fps120)
        // Nothing to go up to, or a row that is greyed for another reason too.
        assertFalse(of("ls", "60", fps = true, at120 = false).fps120); assertFalse(of("own", "60", fps = true, screen120 = false, at120 = false).fps120)
        assertFalse(of("own", "60", fps = true, pal = true).fps120); assertFalse(of("ls", "60", fps = true, runAhead = true).fps120)
        assertFalse(of("own", "60").fps120)
    }

    @Test fun aGameListedAt120KeepsOur60() {
        val only60 = setOf("own120")
        assertEquals(No120.Game, of("own", "120", notHere = only60).no120); assertEquals(60, of("own", "120", notHere = only60).target)
        assertEquals(Engine.P2, of("own", "120", notHere = only60).engine)
        assertEquals(120, of("ls", "120", notHere = only60).target); assertNull(of("ls", "120", notHere = only60).no120)
        assertEquals(Engine.OFF, of("own", "120", notHere = only60, fps = true).engine)
    }

    @Test fun why120Cant() {
        assertEquals(No120.Screen, of("own", "120", screen120 = false, at120 = false).no120)
        assertEquals(No120.SetLower, of("own", "120", at120 = false).no120)
        assertEquals(No120.Pal, of("own", "120", pal = true).no120)
        assertNull(of("own", "120").no120)
        assertEquals(60, of("own", "120", pal = true).target)
        assertEquals(Engine.P2, of("own", "120", at120 = false).engine)
    }

    @Test fun losslessNeedsItsFileAndDriver() {
        assertEquals(Engine.OFF, of("ls", lsFile = false).engine)
        assertEquals(Engine.OFF, of("ls", lsRuns = false).engine)
        assertEquals(Engine.P2, of("own", lsFile = false, lsRuns = false).engine)
        assertTrue(Interpolation.lsRuns("1.3", 1024)); assertTrue(Interpolation.lsRuns("1.4", 2048))
        assertFalse(Interpolation.lsRuns("1.3", 512)); assertFalse(Interpolation.lsRuns("1.1", 1024))
        assertTrue(Interpolation.lsRuns("", 0)); assertTrue(Interpolation.lsRuns("1.3", 0))
    }

    @Test fun theDriverIsKnownForItsOwnPickOnly() {
        val kept = InterpGpu.write("auto", "5045|1.3|1|128|Mali-G57|x", 512)
        assertEquals("1.3|512|auto", kept)
        assertFalse(InterpGpu.read(kept, "auto")); assertTrue(InterpGpu.read(kept, "system")); assertTrue(InterpGpu.read(null, "auto"))
        assertNull(InterpGpu.write("auto", "", 0))
        assertTrue(InterpGpu.read("junk", "auto"))
    }

    @Test fun startRowsAreAtStart() = assertTrue(VideoKey.AT_START.containsAll(listOf(VideoKey.Interp, VideoKey.InterpTo)))

    @Test fun aWrongFileNeverReplacesAGoodOne() {
        val dir = File(tmp.root, "lossless")
        val f = LosslessFile(dir) { it.readText() == "good" }
        assertFalse(f.add("bad".byteInputStream())); assertFalse(f.added)
        assertTrue(f.add("good".byteInputStream())); assertTrue(f.added); assertTrue(f.addedAt > 0)
        assertFalse(f.add("bad".byteInputStream())); assertTrue(f.added)
        assertEquals(listOf("Lossless.dll"), dir.list()!!.toList())
        assertTrue(f.remove()); assertFalse(f.added); assertFalse(dir.exists()); assertEquals(0L, f.addedAt)
    }

    @Test fun aFileOverTheCapIsRefused() {
        val f = LosslessFile(File(tmp.root, "lossless")) { true }
        val endless = object : java.io.InputStream() {
            override fun read() = 0
            override fun read(b: ByteArray, off: Int, len: Int) = len
        }
        assertFalse(f.add(endless)); assertFalse(f.added)
    }

    /** A pick whose bytes come in two halves, with [between] run after the first. */
    private fun halves(text: String, between: () -> Unit) = object : java.io.InputStream() {
        private var at = 0
        override fun read() = throw UnsupportedOperationException()
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (at == 2) return -1
            if (at == 1) between()
            val half = if (at++ == 0) text.take(text.length / 2) else text.drop(text.length / 2)
            half.toByteArray().copyInto(b, off); return half.length
        }
    }

    @Test fun twoPicksAtOnceKeepTheirOwnBytes() {
        val dir = File(tmp.root, "lossless"); val seen = mutableListOf<String>()
        val f = LosslessFile(dir) { seen += it.readText(); true }
        assertTrue(f.add(halves("first") { assertTrue(LosslessFile(dir) { seen += it.readText(); true }.add("second".byteInputStream())) }))
        assertEquals(listOf("second", "first"), seen)
        assertEquals("first", File(dir, "Lossless.dll").readText()); assertEquals(listOf("Lossless.dll"), dir.list()!!.toList())
    }

    @Test fun aRemoveWhileAPickIsCopyingWins() {
        val dir = File(tmp.root, "lossless"); val f = LosslessFile(dir) { true }
        assertFalse(f.add(halves("good") { f.remove() })); assertFalse(f.added)
        assertFalse(File(dir, "Lossless.dll").exists())
        dir.mkdirs(); File(dir, "new9.part").writeText("left by a process that ended")
        assertTrue(f.add("good".byteInputStream())); assertEquals(listOf("Lossless.dll"), dir.list()!!.toList())
    }

    @Test fun aReadThatGivesNothingEnds() {
        val stuck = object : java.io.InputStream() { override fun read() = 0; override fun read(b: ByteArray, off: Int, len: Int) = 0 }
        assertFalse(LosslessFile(File(tmp.root, "lossless")) { true }.add(stuck))
    }

    @Test fun removePutsLosslessBackToOff() {
        val store = VideoStore(File(tmp.root, "video"))
        store.saveAll(mapOf(VideoKey.Interp to "ls", VideoKey.InterpTo to "120"))
        store.saveGame("a", mapOf(VideoKey.Interp to "ls", VideoKey.Resolution to "2"))
        store.saveGame("b", mapOf(VideoKey.Interp to "own"))
        LosslessFile.turnOff(store)
        assertEquals(mapOf(VideoKey.InterpTo to "120"), store.all())
        assertEquals("off", store.forGame("a")[VideoKey.Interp]); assertEquals("2", store.forGame("a")[VideoKey.Resolution])
        assertEquals("own", store.forGame("b")[VideoKey.Interp])
    }

    @Test fun neitherFileIsInABackup() {
        // no_backup is outside files/, and nothing named for it is a settings folder.
        assertFalse(com.joeysretro.joey64.saves.AppBackup.settingsFile("lossless/Lossless.dll"))
        assertFalse(com.joeysretro.joey64.saves.AppBackup.settingsFile("no_backup/lossless/Lossless.dll"))
    }

    @Test fun reasonsHaveTheirOwnWords() {
        assertEquals(Off.entries.size, Off.entries.map { it.value }.toSet().size)
        assertEquals(R.string.video_bfi_needs, No120.Screen.text)
    }

    @Test fun aListedGameLosesThatEngineOnly() {
        assertEquals(Engine.OFF, of("own", notHere = setOf("own")).engine); assertNull(of("own", notHere = setOf("own")).off)
        assertEquals(Engine.LS, of("ls", notHere = setOf("own")).engine)
        assertEquals(Engine.OFF, of("ls", notHere = setOf("ls")).engine)
    }

    @Test fun theListIsByMd5AndEngine() {
        val a = "0123456789abcdef0123456789abcdef"; val b = "f".repeat(32)
        val m = InterpList.parse("# note\n${a.uppercase()}\town\tA\n$a\tls\tA\r\n$b\town\nshort\town\tC\n$b\tother\tD\n$b\n")
        assertEquals(mapOf(a to setOf("own", "ls"), b to setOf("own")), m)
        assertTrue(InterpList.parse("<html>404</html>").isEmpty())
        val ours = File("src/main/assets/" + InterpList.ASSET).readText()
        assertTrue(InterpList.isList(ours)); assertTrue(!InterpList.isList("<html>")); assertTrue(!InterpList.isList(""))
        assertEquals(ours.lines().count { it.isNotBlank() && !it.startsWith("#") }, InterpList.parse(ours).size)
        assertTrue(InterpList.parse(ours).values.all { it == setOf("own") || it == setOf("own120") })
    }

    @Test fun aPlayThatStaysOn() {
        val r = InterpRun("own", 120)
        assertNull(r.sample(0, 1)); assertNull(r.sample(256, 2))
        assertEquals(mapOf<String, Any>("interp.engine" to "own", "interp.asked" to 120, "interp.rate" to 120, "interp.off" to "no"), r.report())
        assertEquals(60, InterpRun("own", 120).report()["interp.rate"]) // never ran at 120
    }

    @Test fun theStepTo60IsNotTurningOff() {
        val r = InterpRun("own", 120)
        r.sample(256, 1); assertNull(r.sample(256 or (1 shl 4), 7))
        assertEquals("waits", r.report()["interp.to60"]); assertEquals(7L, r.report()["interp.to60At"])
        assertEquals(60, r.report()["interp.rate"]); assertEquals("no", r.report()["interp.off"])
        assertEquals(InterpRun.Off.Behind, r.sample(256 or (1 shl 4) or 2, 30))
        assertEquals("waits", r.report()["interp.to60"]); assertEquals("behind", r.report()["interp.off"]); assertEquals(30L, r.report()["interp.offAt"])
        // 120 tried again and kept: the rate is 120, and why it was at 60 for a while stays in the report.
        val back = InterpRun("own", 120).also { it.sample(256, 1); it.sample(256 or (3 shl 4), 10); it.sample(256, 53) }.report()
        assertEquals(120, back["interp.rate"]); assertEquals("notFilled", back["interp.to60"]); assertEquals(10L, back["interp.to60At"])
        assertEquals("behind", InterpRun("ls", 120).also { it.sample(2 shl 4, 5) }.report()["interp.to60"])
    }

    @Test fun offIsSaidOnceAndTheRetryIsKept() {
        val r = InterpRun("own", 60)
        assertEquals(InterpRun.Off.NotFilled, r.sample(1, 12)); assertNull(r.sample(1, 13)); assertEquals("none", r.report()["interp.retry"])
        r.sample(0, 72); assertEquals("stayed", r.report()["interp.retry"])
        assertNull(r.sample(1, 82)); assertEquals("offAgain", r.report()["interp.retry"]); assertEquals(12L, r.report()["interp.offAt"])
        // A third try: still the first turn-off and the first time back.
        assertNull(r.sample(0, 200)); assertNull(r.sample(1, 212)); assertEquals(72L, r.report()["interp.backAt"])
        assertFalse("interp.backAt" in InterpRun("own", 60).also { it.sample(1, 12) }.report())
    }

    @Test fun aSlowDeviceNeverReadsAsTheGame() {
        assertEquals("behind", InterpRun("own", 60).also { it.sample(2, 9) }.report()["interp.off"])
        assertEquals("deviceBusy", InterpRun("own", 60).also { it.sample(1 or 512, 9) }.report()["interp.off"])
        assertEquals("gpu", InterpRun("ls", 60).also { it.sample(3, 9) }.report()["interp.off"])
        assertEquals(InterpRun.Off.entries.size, InterpRun.Off.entries.map { it.report }.toSet().size)
    }

    @Test fun theReportFitsTheServersLimits() {
        val r = InterpRun("own", 120).also { it.sample(256 or 32 or 512 or 1, 40); it.sample(0, 100) }
        assertEquals(9, r.report().size)
        for ((k, v) in r.report()) { assertTrue(k.length <= 48); assertTrue(v is Number || v.toString().length <= 64) }
        val kept = com.joeysretro.joey64.reports.ReportJson.settings(org.json.JSONObject(r.report()))
        assertEquals(r.report().keys, kept.keys().asSequence().toSet())
        // The server's own limits (server/reports/src/validate.js, settings()).
        val js = File("../server/reports/src/validate.js").readText()
        assertTrue("keys.length > 60" in js); assertTrue("str(k, \"setting name\", 48)" in js)
    }
}
