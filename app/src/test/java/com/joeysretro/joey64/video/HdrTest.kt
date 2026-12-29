package com.joeysretro.joey64.video

import com.joeysretro.joey64.reports.ReportJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class HdrTest {
    private fun screen(peak: Float = 425f, ratio: Boolean = false, id: String = "A|Built-in|") = HdrScreen(id, peak, 400f, 0.0005f, listOf(2, 3), ratio)

    @Test fun tvRouteCannotBorrowTheHandheldOrAnOldConnection() {
        val local = screen()
        assertEquals(local, Hdr.target(local, null))
        val sdr = TvHdr(null)
        assertNull(Hdr.target(local, sdr))
        assertFalse(sdr.accepts(sdr))
        val tv = TvHdr(Hdr.external(local, "HDMI", "SNY 123", SessionPick()))
        assertTrue(tv.accepts(tv))
        assertFalse(tv.accepts(TvHdr(tv.screen)))
        assertFalse(tv.accepts(null))
        assertEquals(tv.screen, Hdr.target(null, tv))
        assertEquals(tv.screen, Hdr.target(local, tv))
    }

    @Test fun tvNumbersAreSeparateAndUnknownDisplaysKeepThemOnlyWhileConnected() {
        val dir = Files.createTempDirectory("hdr-tv").toFile()
        try {
            val file = File(dir, "hdr.json")
            val store = HdrStore(file)
            val local = screen()
            val session = SessionPick()
            fun tv() = Hdr.external(local, "HDMI", "SNY 123", SessionPick())
            fun generic(key: SessionPick) = Hdr.external(local, "External display", "", key)
            store.save(local, HdrPick(peak = 400))
            store.save(tv(), HdrPick(peak = 800, white = 0.5f, done = true))
            val bytes = file.readText()
            store.save(generic(session), HdrPick(peak = 900))
            assertEquals(bytes, file.readText())
            assertEquals(900, store.of(generic(session)).peak)
            assertEquals(0, store.of(generic(SessionPick())).peak)
            assertEquals(800, HdrStore(file).of(tv()).peak)
            store.resetNumbers(tv())
            assertEquals(400, store.of(local).peak)
            assertEquals(0, store.of(tv()).peak)
        } finally { dir.deleteRecursively() }
    }

    @Test fun tvImeNeedsLocalProofOfPlacementAndReturnsOnlyOnFailure() {
        val ime = com.joeysretro.joey64.TvIme()
        val wait = com.joeysretro.joey64.TvIme.Action.Wait
        val fallback = com.joeysretro.joey64.TvIme.Action.Return
        assertEquals(wait, ime.check(false, false, false, false))
        assertEquals(fallback, ime.check(false, true, false, false))
        assertEquals(fallback, ime.check(false, false, true, false))
        assertEquals(wait, ime.check(false, false, true, true))
        assertEquals(wait, ime.check(true, false, true, false))
        assertEquals(com.joeysretro.joey64.TvIme.Action.Close, ime.check(false, false, true, false))
    }

    @Test fun offByDefault() {
        assertEquals("off", VideoKey.Hdr.default)
        assertFalse(VideoSettings.DEFAULTS.on(VideoKey.Hdr))
    }

    @Test fun reportedPeakIsOnTheSlidersSteps() {
        assertEquals(420, Hdr.reported(screen(425f)))
        assertEquals(100, Hdr.reported(screen(60f)))
        assertEquals(2000, Hdr.reported(screen(5000f)))
        for (none in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) assertEquals(400, Hdr.reported(screen(none)))
    }

    @Test fun normalWhiteMovesWithTheBrightnessSetting() {
        val s = screen()
        assertEquals(210, Hdr.white(s, HdrPick(), 0.5f))
        val picked = Hdr.withWhite(s, HdrPick(), 0.5f, 120)
        // Left as it was: no factor from the rounding.
        for (b in listOf(1 / 255f, 0.02f, 0.3f)) assertEquals(1f, Hdr.withWhite(s, HdrPick(), b, Hdr.white(s, HdrPick(), b)).white, 0f)
        assertEquals(120, Hdr.white(s, picked, 0.5f))
        assertEquals(240, Hdr.white(s, picked, 1f))
        // Never over the peak, never none at all.
        assertEquals(300, Hdr.white(s, HdrPick(peak = 300), 1f))
        assertEquals(1, Hdr.white(s, picked, 0f))
        // Picked at the lowest brightness, it stays usable at the others.
        val low = HdrStore.fromJson(HdrStore.toJson(Hdr.withWhite(s, HdrPick(), 1 / 255f, 100)))
        assertTrue(Hdr.white(s, low, 0.5f) in 1..Hdr.reported(s))
    }

    @Test fun aPickKeepsItsPlaceWhenTheBrightnessMoves() {
        val s = screen()
        // Not stepped yet: what the setting gives, whatever the old peak was.
        assertEquals(Hdr.white(s, HdrPick(), 0.25f), Hdr.follow(s, HdrPick(peak = 300), 0.25f))
        // 200 nits picked at half brightness: half of it at a quarter, and back again after any number of moves.
        val p = Hdr.withWhite(s, HdrPick(), 0.5f, 200)
        assertEquals(100, Hdr.follow(s, p, 0.25f))
        for (b in 1..255) Hdr.follow(s, p, b / 255f)
        assertEquals(200, Hdr.follow(s, p, 0.5f))
        // Saved at the brightness it is at then, it is the same pick.
        assertEquals(p.white, Hdr.withWhite(s, HdrPick(), 0.25f, Hdr.follow(s, p, 0.25f)).white, 0.01f)
    }

    private fun kept(p: HdrPick) = HdrStore.fromJson(HdrStore.toJson(p))

    @Test fun theWhiteOnScreenIsTheOneSaved() {
        val s = screen(800f)
        // 300 nits at half brightness on a peak of 300; at full brightness the old peak holds it at 300, the new one wouldn't.
        val old = Hdr.withWhite(s, HdrPick(peak = 300), 0.5f, 300)
        val shown = Hdr.white(s, old, 1f)
        assertEquals(300, shown)
        for (peak in listOf(0, 300, 400, 600, 800)) assertEquals("peak $peak", 300, Hdr.white(s, kept(Hdr.calibrated(s, old, 1f, peak, shown)), 1f))
        // Nothing changed, nothing rounded.
        assertEquals(old, Hdr.calibrated(s, old, 0.5f, 300, 300))
        assertEquals(1f, Hdr.calibrated(s, HdrPick(), 0.02f, 500, Hdr.white(s, HdrPick(), 0.02f)).white, 0f)
        // Every old peak, new peak and brightness.
        for (from in 100..800 step 100) for (to in 100..800 step 100) for (b in listOf(1, 10, 128, 255)) for (white in 5..to step 45) {
            val p = Hdr.calibrated(s, old.copy(peak = from), b / 255f, to, white)
            assertEquals("$from to $to, $white at $b", white, Hdr.white(s, kept(p), b / 255f))
        }
    }

    @Test fun everyWhiteComesBackFromTheFile() {
        for (nits in listOf(60f, 100f, 425f, 800f, 2000f)) for (ratio in listOf(false, true)) {
            val s = screen(nits, ratio)
            for (b in listOf(1, 2, 3, 5, 25, 128, 255)) for (white in listOf(1) + (5..Hdr.reported(s) step 5))
                assertEquals("$white of $nits at $b", white, Hdr.white(s, kept(Hdr.withWhite(s, HdrPick(), b / 255f, white)), b / 255f))
        }
        val dim = screen(100f, true)
        assertEquals(2000, Hdr.white(dim, kept(Hdr.calibrated(dim, HdrPick(), 1 / 255f, 2000, 2000)), 1 / 255f))
    }

    @Test fun stepsStayInRange() {
        assertEquals(125, Hdr.whiteStep(123, 1, 1, 400)); assertEquals(120, Hdr.whiteStep(123, -1, 1, 400))
        assertEquals(400, Hdr.whiteStep(398, 1, 5, 400)); assertEquals(5, Hdr.whiteStep(10, -1, 5, 400))
        assertEquals(100, Hdr.peakStep(110, -1, 5)); assertEquals(2000, Hdr.peakStep(1990, 1, 5))
        for (l in listOf(Hdr.PEAKS, Hdr.whites(420), Hdr.whites(100))) assertEquals(l.distinct().sorted(), l)
        assertTrue(Hdr.whites(420).all { it <= 420 })
    }

    @Test fun hdrHotkeyRequiresTheCurrentScreenAndRenderer() {
        assertTrue(Hdr.available(screen(), true, false))
        assertFalse(Hdr.available(Hdr.target(screen(), TvHdr(null)), true, false))
        assertFalse(Hdr.available(screen(), false, false))
        assertFalse(Hdr.available(screen(), true, true))
    }

    @Test fun calibrationUsesTheScreenAsItsReference() {
        for (s in listOf(screen(), screen(ratio = true), screen(id = "TV|HDMI|", peak = 805f))) {
            val top = Hdr.reported(s)
            assertEquals(top, Hdr.reference(s, HdrPick()))
            assertEquals(top, Hdr.reference(s, HdrPick(1600)))
            assertEquals(300, Hdr.reference(s, HdrPick(300)))
            assertEquals(top, Hdr.peakStep(top - 10, 1, 5, top))
            assertEquals(top - 10, Hdr.peakStep(top, -1, 1, top))
        }
        val setting = 133f / 255
        assertEquals(219, Hdr.white(screen(), HdrPick(), setting))
        assertEquals(Hdr.menuDim(screen(), 219), Hdr.controls(screen(), setting), 0f)
        assertEquals(1f, Hdr.controls(screen(ratio = true), setting), 0f)
    }

    @Test fun menusAreDimmedOnlyOnARaisedWindow() {
        assertEquals(1f, Hdr.menuDim(screen(ratio = true), 100), 0f)
        assertEquals(1f, Hdr.menuDim(screen(), 420), 0f)
        assertTrue(Hdr.menuDim(screen(), 100) < 1f)
    }

    @Test fun updateResetsOnlyHdrOnceAndOldRestoresCannotUndoIt() {
        val files = Files.createTempDirectory("hdr").toFile()
        try {
            val dir = File(files, "video")
            val done = File(files, "done")
            HdrUpgrade.start(dir, done)
            assertFalse(dir.exists())
            assertFalse(done.exists())
            val games = File(dir, "games").also { it.mkdirs() }
            val all = File(dir, "all.json")
            val game = File(games, "a.json")
            val only = File(games, "b.json")
            val other = File(games, "c.json")
            val calibration = File(dir, "hdr.json")
            val local = screen()
            val tv = screen(id = "TV|HDMI|SNY 1")
            val old = HdrPick(1600, 1.005f, true, "right", asked = true, done = true)
            fun oldFiles() {
                all.writeText("""{"version":1,"hdr":"on","resolution":"2","future":17}""")
                game.writeText("""{"version":1,"hdr":"on","resolution":"4"}""")
                only.writeText("""{"version":1,"hdr":"on"}""")
                calibration.writeText(JSONObject().put(local.id, HdrStore.toJson(old))
                    .put(tv.id, HdrStore.toJson(old.copy(peak = 350))).toString())
            }
            val store = HdrStore(calibration)
            val video = VideoStore(dir)
            oldFiles()
            val untouched = """{"version":1,  "resolution":"3"}"""
            other.writeText(untouched)
            HdrUpgrade.start(dir, done)
            assertTrue(done.exists())
            assertFalse(calibration.exists())
            assertFalse(only.exists())
            assertFalse(video.forGame(null).on(VideoKey.Hdr))
            assertFalse(video.forGame("a").on(VideoKey.Hdr))
            assertEquals(17, JSONObject(all.readText()).getInt("future"))
            assertEquals("4", video.game("a")?.get(VideoKey.Resolution))
            assertEquals(untouched, other.readText())
            assertEquals(HdrPick(), store.of(local))
            assertEquals(HdrPick(), store.of(tv))

            val fresh = HdrPick(420, 0.75f, done = true)
            store.save(local, fresh)
            video.saveAll(mapOf(VideoKey.Hdr to "on"))
            video.saveGame("a", mapOf(VideoKey.Hdr to "on"))
            HdrUpgrade.start(dir, done)
            assertTrue(HdrUpgrade.restored(dir))
            assertEquals(fresh, store.of(local))
            assertTrue(video.forGame(null).on(VideoKey.Hdr))
            assertEquals("on", video.game("a")?.get(VideoKey.Hdr))

            oldFiles()
            // A single old file must be safe even without the backup hook.
            assertFalse(video.forGame("a").on(VideoKey.Hdr))
            assertEquals(HdrPick(), store.of(local))
            assertTrue(HdrUpgrade.restored(dir))
            assertFalse(calibration.exists())
            assertFalse(only.exists())
            assertFalse(JSONObject(all.readText()).has("hdr"))
            assertFalse(JSONObject(game.readText()).has("hdr"))
        } finally { files.deleteRecursively() }
    }

    @Test fun eachScreenKeepsItsOwn() {
        val dir = Files.createTempDirectory("hdr").toFile()
        try {
            val f = File(dir, "video/hdr.json")
            val tv = screen(id = "A|HDMI|GSM 1")
            val p = HdrPick(480, 0.5f, true, "right", asked = true, done = true)
            HdrStore(f).save(screen(), p)
            HdrStore(f).save(tv, HdrPick(gone = false, done = true, failed = true))
            assertEquals(p, HdrStore(f).of(screen()))
            assertEquals(HdrPick(gone = false, done = true, failed = true), HdrStore(f).of(tv))
            assertEquals(HdrPick(), HdrStore(f).of(screen(id = "other")))
            // Reset: the two numbers of this screen only, its calibration stays done.
            HdrStore(f).resetNumbers(screen())
            assertEquals(p.copy(peak = 0, white = 1f), HdrStore(f).of(screen()))
            assertEquals(HdrPick(gone = false, done = true, failed = true), HdrStore(f).of(tv))
            f.writeText("not json")
            assertEquals(HdrPick(), HdrStore(f).of(screen()))
        } finally { dir.deleteRecursively() }
    }

    @Test fun badValuesFallBack() {
        val p = HdrStore.fromJson(JSONObject("""{"peak":99999,"white":-3,"answer":"nice"}"""))
        assertEquals(2000, p.peak); assertEquals(1f, p.white, 0f); assertEquals("", p.answer); assertNull(p.gone)
    }

    @Test fun thePreviewHasTheGamesSums() {
        val game = File("src/main/cpp/shaders/post_hdr.comp").readText().replace("\r\n", "\n")
        val numbers = Regex("""\d+\.\d+""")
        fun part(s: String, from: String, to: String) = numbers.findAll(s.substringAfter(from).substringBefore(to)).map { it.value.toDouble() }.toList()
        assertEquals(part(game, "vec3 toPq", "}"), part(HdrPreview.FRAGMENT, "vec3 toPq", "}"))
        assertEquals(part(game, "bool inSun", "}\n"), part(HdrPreview.FRAGMENT, "bool inSun", "}\n"))
        for (n in listOf("0.6274", "0.0691", "0.0164", "0.3293", "0.9195", "0.0880", "0.0433", "0.0114", "0.8956", "0.42", "0.22", "0.16"))
            assertTrue(n, n in game && n in HdrPreview.FRAGMENT)
    }

    @Test fun theReportHasTheScreenAndOnlyPickedNumbers() {
        val none = ReportJson.hdr(screen(), HdrPick(), false, 0.5f)
        assertEquals(425.0, none.getDouble("screenPeak"), 0.001); assertEquals(false, none.getBoolean("on"))
        for (k in listOf("peak", "white", "gone", "answer", "failed")) assertFalse(k, none.has(k))
        val o = ReportJson.hdr(screen(), Hdr.withWhite(screen(), HdrPick(480, 1f, true, "washed", true, true, true), 0.5f, 120), true, 0.5f)
        assertEquals(480, o.getInt("peak")); assertEquals(120, o.getInt("white")); assertTrue(o.getBoolean("gone"))
        assertEquals("washed", o.getString("answer")); assertTrue(o.getBoolean("failed")); assertEquals("[2,3]", o.getJSONArray("types").toString())
        assertFalse(ReportJson.hdr(screen(Float.NaN), HdrPick(), false, 1f).has("screenPeak"))
    }
}
