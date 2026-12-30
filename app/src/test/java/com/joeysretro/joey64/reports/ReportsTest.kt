package com.joeysretro.joey64.reports

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The report as server/reports/src/validate.js takes it, and the play session it's made from. */
class ReportsTest {
    @Test fun onlyFirstConsentIncludesThisVersionsUnansweredLaunches() {
        assertEquals(100L, ReportPrefs.consentFloor(false, 100L, 500L))
        assertEquals(500L, ReportPrefs.consentFloor(true, 100L, 500L))
        assertEquals(500L, ReportPrefs.consentFloor(false, 0L, 500L))
        assertEquals(500L, ReportPrefs.consentFloor(false, 700L, 500L))
    }

    @Test fun sentDayLabelWhenOnlyTheDayIsKnown() {
        val today = java.time.LocalDate.of(2026, 11, 12)
        assertEquals("today", ReportPrefs.sentDayLabel("2026-11-12", today))
        assertEquals("yesterday", ReportPrefs.sentDayLabel("2026-11-11", today))
        assertEquals("Nov 2", ReportPrefs.sentDayLabel("2026-11-02", today))
        assertEquals("Dec 30, 2025", ReportPrefs.sentDayLabel("2025-12-30", today))
        assertNull(ReportPrefs.sentDayLabel(null, today))
        assertNull(ReportPrefs.sentDayLabel("junk", today))
    }

    @get:Rule val tmp = TemporaryFolder()

    private val md5 = "9feee5da895fb2e115bb15d1c4a9f906"

    @Test fun absentExitKeepsTheLastBackgroundObservationWithoutGuessingDuration() {
        val stored = JSONObject().put("md5", md5).put("bgSince", 1000L)
        ReportSender.recordEnd(stored, null, null)
        assertFalse(stored.has("bgSince"))
        assertFalse(ReportJson.session(stored, null)!!.has("log"))
        stored.put("log", "x".repeat(ReportJson.MAX_RAW_LOG) + "state: capture done")
        val sent = ReportJson.session(stored, null)!!
        assertEquals("gone", sent.getString("ended"))
        assertFalse(sent.has("bgSeconds"))
        assertFalse(sent.has("exitMatched"))
        assertFalse(sent.has("lastBackground"))
        val log = ReportJson.unpackLog(sent.getString("log"))
        assertTrue(log.contains("no matching exit, last recorded in background: yes"))
        assertTrue(log.endsWith("state: capture done"))
        assertEquals(ReportJson.MAX_RAW_LOG, log.length)
    }

    @Test fun unclassifiedExitIsDifferentFromMissingHistoryAndKnownExitsAreUnchanged() {
        val stored = JSONObject().put("md5", md5).put("log", "last line")
        ReportSender.recordEnd(stored, "gone", 5000L)
        val log = ReportJson.unpackLog(ReportJson.session(stored, null)!!.getString("log"))
        assertTrue(log.contains("unclassified exit, last recorded in background: no"))
        val known = JSONObject().put("md5", md5).put("log", "last line").put("bgSince", 1000L)
        ReportSender.recordEnd(known, "killed", 65000L)
        val sent = ReportJson.session(known, null)!!
        assertEquals(64L, sent.getLong("bgSeconds"))
        assertEquals("last line", ReportJson.unpackLog(sent.getString("log")))
        assertTrue(ReportJson.endedInBackground(sent))
    }

    @Test fun onByDefaultOnlyInTestingBuilds() {
        assertTrue(ReportPrefs.onByDefault("0.1.0.1"))
        assertTrue(ReportPrefs.onByDefault("0.2.0.3"))
        assertFalse(ReportPrefs.onByDefault("0.1"))
        assertFalse(ReportPrefs.onByDefault("0.2.0"))
    }

    @Test fun reportHasTheFieldsTheServerChecks() {
        val d = ReportJson.Device("AYN", "Thor", "SM8550", "Adreno 740", "Turnip Gen8 V38", 34)
        val r = ReportJson.report("3f2b8c1e-9a4d-4e6f-8b2a-1c3d5e7f9a0b", "0.9.0", "dd 0ac9d17", d, listOf(JSONObject().put("type", "x")))
        assertEquals(1, r.getInt("format"))
        assertEquals("Adreno 740", r.getJSONObject("device").getString("gpu"))
        assertEquals(34, r.getJSONObject("device").getInt("android"))
        assertEquals(1, r.getJSONArray("events").length())
    }

    @Test fun screenGoesWhenAndroidGaveOne() {
        val dev = ReportJson.report("id", "1", null, ReportJson.Device("AYN", "Thor", null, null, null, 34, 1920, 1080, 369), emptyList())
            .getJSONObject("device")
        assertEquals(1920, dev.getInt("screenW")); assertEquals(1080, dev.getInt("screenH")); assertEquals(369, dev.getInt("dpi"))
        val none = ReportJson.report("id", "1", null, ReportJson.Device("AYN", "Thor", null, null, null, 34, 0, null, 5000), emptyList())
            .getJSONObject("device")
        assertFalse(none.has("screenW")); assertFalse(none.has("screenH")); assertFalse(none.has("dpi"))
    }

    @Test fun boardHardwareAndGlNameTheChip() {
        val dev = ReportJson.report("id", "1", null, ReportJson.Device("Anbernic", "RG CubeXX", null, null, null, 29,
            board = "rgsp", hardware = "sun50iw9p1", gl = "Mali-G31", glVersion = "OpenGL ES 3.2 v1.r20p0"), emptyList())
            .getJSONObject("device")
        assertEquals("rgsp", dev.getString("board")); assertEquals("sun50iw9p1", dev.getString("hardware"))
        assertEquals("Mali-G31", dev.getString("gl")); assertEquals("OpenGL ES 3.2 v1.r20p0", dev.getString("glVersion"))
        val none = ReportJson.report("id", "1", null, ReportJson.Device("AYN", "Thor", null, null, null, 34,
            board = "unknown", hardware = "", gl = null), emptyList()).getJSONObject("device")
        assertFalse(none.has("board")); assertFalse(none.has("hardware")); assertFalse(none.has("gl")); assertFalse(none.has("glVersion"))
    }

    @Test fun deviceLeavesOutWhatTheServerWouldRefuse() {
        val d = ReportJson.Device(null, "x".repeat(100), "", null, "a\u0001b", 5)
        val dev = ReportJson.report("id", "1", null, d, emptyList()).getJSONObject("device")
        assertFalse(dev.has("maker")); assertFalse(dev.has("soc")); assertFalse(dev.has("android"))
        assertEquals(64, dev.getString("model").length)
        assertEquals("a b", dev.getString("driver"))
    }

    @Test fun sessionDropsTheSendersOwnFields() {
        val stored = JSONObject().put("md5", md5.uppercase()).put("renderer", "parallel").put("scale", 2)
            .put("settings", JSONObject().put("video.aspect", "16:9")).put("seconds", 600).put("emuFps", 60.0).put("drawnFps", 30.0)
            .put("dupes", 30.0).put("ended", "quit").put("gpu", "Adreno 740").put("driver", "Turnip")
        val s = ReportJson.session(stored, "NSME")!!
        assertEquals(md5, s.getString("md5"))
        assertEquals("NSME", s.getString("header"))
        assertFalse(s.has("gpu")); assertFalse(s.has("driver"))
        assertEquals("16:9", s.getJSONObject("settings").getString("video.aspect"))
        assertEquals("quit", s.getString("ended"))
        assertEquals(2, s.get("scale"))
        assertEquals(1.5, ReportJson.session(JSONObject(stored.toString()).put("scale", 1.5), null)!!.get("scale"))
        for (bad in listOf(0, 17, 1.25)) assertFalse(ReportJson.session(JSONObject(stored.toString()).put("scale", bad), null)!!.has("scale"))
        // the version the play ran on goes with it (not the sender's); a malformed one is left out
        assertEquals("0.2.11", ReportJson.session(JSONObject(stored.toString()).put("appVersion", "0.2.11"), null)!!.getString("appVersion"))
        assertFalse(ReportJson.session(JSONObject(stored.toString()).put("appVersion", "0.2 beta/x"), null)!!.has("appVersion"))
        assertFalse(s.has("appVersion"))
        // how long it had been in the background when Android ended it; a kill a minute or more in is no problem in play
        val bg = ReportJson.session(JSONObject(stored.toString()).put("bgSeconds", 7200).put("ended", "killed"), null)!!
        assertEquals(7200L, bg.getLong("bgSeconds"))
        assertTrue(ReportJson.endedInBackground(bg))
        assertFalse(ReportJson.wantsLog(bg, false))
        assertFalse(ReportJson.endedInBackground(JSONObject(bg.toString()).put("bgSeconds", 5)))
        assertFalse(ReportJson.endedInBackground(JSONObject(bg.toString()).put("ended", "crash")))
    }

    @Test fun sessionWithABadMd5IsDropped() {
        assertNull(ReportJson.session(JSONObject().put("md5", "zz"), null))
    }

    @Test fun headerMustBeAGameCode() {
        assertNull(ReportJson.header("N\u0000ME"))
        assertNull(ReportJson.header("NSM"))
        assertEquals("NSME", ReportJson.header("NSME"))
    }

    @Test fun settingsAreCapped() {
        val o = JSONObject()
        for (i in 0 until 80) o.put("k$i", "v".repeat(100))
        val s = ReportJson.settings(o)
        assertEquals(60, s.length())
        assertEquals(64, s.getString(s.keys().next()).length)
    }

    @Test fun coverEvents() {
        val none = ReportJson.cover(md5, "none", "NSME", "Super Mario 64 (U)", null)!!
        assertEquals("nocover", none.getString("type")); assertFalse(none.has("cover"))
        val replaced = ReportJson.cover(md5, "replaced", null, "SM64", "joey64:$md5")!!
        assertEquals("replaced", replaced.getString("type")); assertEquals("joey64:$md5", replaced.getString("cover"))
        assertNull(ReportJson.cover(md5, "replaced", null, "SM64", null))
    }

    @Test fun crashTextKeepsLinesAndDropsOtherControls() {
        val c = ReportJson.crash(null, "core", "line 1\nline\u00072\t" + "x".repeat(3000))
        val s = c.getString("summary")
        assertTrue(s.startsWith("line 1\nline 2\t"))
        assertEquals(2000, s.length)
        assertFalse(c.has("md5"))
    }

    @Test fun crashTimeIsUtcToTheSecond() {
        // 2026-11-18 14:51:07 UTC, whatever the test machine's zone.
        assertEquals("at 2026-11-18 14:51:07 UTC", ReportSender.crashTime(1_795_013_467_000L))
    }

    @Test fun crashTextLosesPaths() {
        val s = ReportSender.scrub("FileNotFoundException: /storage/emulated/0/ROMs/My Game.z64 and content://com.android.externalstorage/tree/x")
        assertFalse(s.contains("emulated")); assertFalse(s.contains("content://"))
    }

    @Test fun crashTextLosesFolderNamesWithSpacesAndDocumentIds() {
        assertEquals("java.io.FileNotFoundException: <path>: open failed: ENOENT (No such file or directory)",
            ReportSender.scrub("java.io.FileNotFoundException: /storage/emulated/0/ROMs/John Smith/Zelda.z64: open failed: ENOENT (No such file or directory)"))
        val t = ReportSender.scrub("Missing file for primary:ROMs/John Smith/N64 at \"1A2B-3C4D:Games/My Roms\"\n\tat com.x.Y.z(Y.kt:3)")
        assertFalse(t, t.contains("Smith")); assertFalse(t, t.contains("My Roms")); assertFalse(t, t.contains("primary:"))
        assertTrue(t, t.endsWith("\n\tat com.x.Y.z(Y.kt:3)")) // the next line stays
        assertEquals("<path> crashed", ReportSender.scrub("file:///sdcard/My Folder/a.z64\" crashed").replace("\"", ""))
    }

    // ---- the sound's delay (SoundOut.kt) ----

    private fun soundNumbers(vararg set: Pair<Int, Double>) = DoubleArray(32) { -1.0 }.also { v -> set.forEach { (i, x) -> v[i] = x } }

    @Test fun soundNumbersGoOutAndUnknownOnesAreLeftOut() {
        val v = soundNumbers(18 to 60.0, 19 to 60.0, 20 to 40.0, 21 to 45.0, 22 to 0.0, 23 to 0.0, 24 to 2.0, 27 to 10.0, 28 to 20.04, 29 to 0.0, 30 to 1.0, 31 to 0.0)
        val o = JSONObject().put("md5", md5).put("seconds", 60).put("ended", "quit"); SessionTracker.putNative(o, v)
        val s = ReportJson.session(o, null)!!.getJSONObject("sound")
        assertEquals(60, s.getInt("start")); assertEquals(40, s.getInt("low")); assertEquals(45, s.getInt("end")); assertEquals(2, s.getInt("raisedFull"))
        assertEquals(0, s.getInt("raisedNear")) // counted and none: 0
        assertFalse(s.has("device")); assertFalse(s.has("deviceMax")) // not known: missing, not 0
        assertEquals(20.0, s.getDouble("burstMs"), 0.001); assertFalse(s.getBoolean("exclusive")); assertEquals("speaker", s.getString("out"))
    }

    @Test fun noSoundNumbersFromAnOlderHostOrBeforeTheFirstWindow() {
        for (v in listOf(DoubleArray(18), soundNumbers(30 to 1.0))) {
            val o = JSONObject().put("md5", md5).put("seconds", 60); SessionTracker.putNative(o, v)
            assertFalse(ReportJson.session(o, null)!!.has("sound"))
        }
    }

    @Test fun onlyKnownSoundFieldsAreSent() {
        val o = JSONObject().put("md5", md5).put("seconds", 60).put("sound",
            JSONObject().put("start", 40).put("device", 999_999).put("out", "My Headset").put("name", "My Headset"))
        val s = ReportJson.session(o, null)!!.getJSONObject("sound")
        assertEquals(setOf("start", "device"), s.keys().asSequence().toSet()); assertEquals(5000, s.getInt("device"))
    }

    @Test fun outputsAreKinds() {
        assertEquals(SoundOut.Speaker, SoundOut.of(android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertEquals(SoundOut.Wired, SoundOut.of(android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertEquals(SoundOut.Bluetooth, SoundOut.of(android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertEquals(SoundOut.Usb, SoundOut.of(android.media.AudioDeviceInfo.TYPE_USB_HEADSET))
        assertEquals(SoundOut.Other, SoundOut.of(android.media.AudioDeviceInfo.TYPE_HDMI))
        // "What's sent" names four kinds: only those go out, any other output is left out.
        assertEquals(setOf("speaker", "wired", "bluetooth", "usb"), SoundOut.entries.mapNotNull { k -> SoundReport.of(soundNumbers(18 to 40.0, 30 to k.code.toDouble()))!!.optString("out").ifEmpty { null } }.toSet())
        assertFalse(SoundReport.of(soundNumbers(18 to 40.0, 30 to SoundOut.Other.code.toDouble()))!!.has("out"))
        assertEquals(setOf("start"), SoundReport.clean(JSONObject().put("start", 40).put("out", "other"))!!.keys().asSequence().toSet())
    }

    // ---- SessionTracker ----

    private fun tracker(): Triple<SessionTracker, File, File> {
        val open = File(tmp.newFolder("open"), "123.json")
        val pending = tmp.newFolder("pending")
        val base = JSONObject().put("md5", md5).put("renderer", "parallel").put("scale", 1).put("gpu", "G").put("driver", "D")
        return Triple(SessionTracker(open, pending, base), open, pending)
    }

    @Test fun onlyCountingStretchesCount() {
        val (t, _, _) = tracker()
        t.tick(false, 0, 0, 1_000)         // start
        t.tick(true, 600, 300, 11_000)     // 10 s at 60 fps, 30 drawn
        t.tick(false, 900, 450, 21_000)    // 10 s paused / fast-forward: not counted
        t.tick(true, 1500, 750, 31_000)    // 10 s more
        val e = t.event("quit")
        assertEquals(20L, e.getLong("seconds"))
        assertEquals(60.0, e.getDouble("emuFps"), 0.01)
        assertEquals(30.0, e.getDouble("drawnFps"), 0.01)
        assertEquals(30.0, e.getDouble("dupes"), 0.01)
    }

    @Test fun finishMovesTheSessionToPendingAndStopsOpenWrites() {
        val (t, open, pending) = tracker()
        t.tick(false, 0, 0, 0)
        t.tick(true, 1800, 1800, 30_000)
        t.writeOpen()
        assertTrue(open.exists())
        assertEquals("crash", JSONObject(open.readText()).getString("ended"))
        t.finish()
        assertFalse(open.exists())
        val files = pending.listFiles()!!
        assertEquals(1, files.size)
        assertEquals("quit", JSONObject(files[0].readText()).getString("ended"))
        t.writeOpen() // a write queued before the quit: must not bring the open file back
        assertFalse(open.exists())
    }

    @Test fun aShortSessionIsDropped() {
        val (t, _, pending) = tracker()
        t.tick(false, 0, 0, 0)
        t.tick(true, 300, 300, 5_000)
        t.finish()
        assertEquals(0, pending.listFiles()!!.size)
    }

    @Test fun aGameThatDidntBootIsKept() {
        val (t, _, pending) = tracker()
        t.tick(false, 300, 0, 0)
        t.tick(true, 600, 2, 8_000)
        t.finish()
        val files = pending.listFiles()!!
        assertEquals(1, files.size)
        assertEquals(2L, JSONObject(files[0].readText()).getLong("frames"))
        assertTrue(SessionTracker.keep(5, 59)); assertFalse(SessionTracker.keep(4, 0)); assertFalse(SessionTracker.keep(19, 60))
    }

    @Test fun pickWhereToStartClosedSendsNothing() {
        val (t, open, pending) = tracker()
        t.writeOpen()
        t.tick(false, 0, 0, 0)
        t.choosing(true, 200)
        assertFalse(open.exists()) // the process ending now leaves nothing to send
        t.writeOpen()              // the background, a driver note
        assertFalse(open.exists())
        t.tick(true, 0, 0, 178_000)
        assertEquals(0L, t.seconds)
        t.finish()
        assertEquals(0, pending.listFiles()!!.size)
        assertFalse(open.exists())
    }

    @Test fun thePlayCountsFromTheStartPicked() {
        val (t, open, pending) = tracker()
        t.tick(false, 0, 0, 0)
        t.choosing(true, 200)
        t.choosing(false, 60_000)
        assertTrue(open.exists())
        t.tick(true, 1800, 1800, 90_000)
        val e = t.event("quit")
        assertEquals(30L, e.getLong("seconds"))
        assertEquals(60.0, e.getDouble("emuFps"), 0.01)
        t.finish()
        assertEquals(1, pending.listFiles()!!.size)
    }

    @Test fun aPickedStartThatDrawsNothingIsStillKept() {
        val (t, _, pending) = tracker()
        t.tick(false, 0, 0, 0)
        t.choosing(true, 200)
        t.choosing(false, 60_000)
        t.tick(true, 0, 0, 68_000)
        t.finish()
        assertEquals(1, pending.listFiles()!!.size)
    }

    @Test fun hostNumbersGoInTheSessionAndUnknownOnesStayOut() {
        val (t, _, _) = tracker()
        t.tick(false, 0, 0, 0)
        t.tick(true, 1800, 1800, 30_000)
        t.native(doubleArrayOf(3.0, 41.26, 66.0, -1.0, -1.0, 0.0, 1.0, 0.0, 2310.4, 1800.0, 9.0, 14.0, 2.0), 13)
        val e = t.event("quit")
        assertEquals(3L, e.getLong("underruns"))
        assertEquals(41.3, e.getDouble("lagMs"), 0.001)
        assertFalse(e.has("thermalMax")); assertFalse(e.has("headroomMax"))
        assertTrue(e.getBoolean("rdpSync"))
        assertEquals("dynarec", e.getString("cpuCore"))
        assertEquals(2310L, e.getLong("firstFrameMs"))
        assertEquals(14, e.getInt("p99Ms"))
        val sent = ReportJson.session(e.put("md5", md5).put("refreshHz", 120).put("fromState", true).put("cheats", 2), "NSME")!!
        for (k in listOf("underruns", "lagMs", "lagMaxMs", "rdpSync", "cpuCore", "firstFrameMs", "p95Ms", "p99Ms", "slowFrames",
            "framesTimed", "frames", "refreshHz", "fromState", "cheats")) assertTrue(k, sent.has(k))
        assertEquals(120L, sent.getLong("refreshHz"))
    }

    @Test fun closedSendsItsLogUnlessItWasABackgroundKill() {
        val o = JSONObject().put("md5", md5).put("seconds", 67).put("ended", "closed").put("frames", 3000)
        assertTrue(ReportJson.wantsLog(o, false))                                   // swiped away in play
        assertTrue(ReportJson.wantsLog(JSONObject(o.toString()).put("bgSeconds", 4), false))
        assertFalse(ReportJson.wantsLog(JSONObject(o.toString()).put("bgSeconds", 600), false)) // closed long after it left the front
        assertFalse(ReportJson.wantsLog(JSONObject(o.toString()).put("ended", "quit"), false))
        for (e in listOf("frozen", "gpu", "stuck")) assertTrue(e, ReportJson.wantsLog(JSONObject(o.toString()).put("ended", e).put("bgSeconds", 600), false))
        // A suspected freeze sends its log even when it ended as a quit.
        assertTrue(ReportJson.wantsLog(JSONObject(o.toString()).put("ended", "quit").put("stillMaxSeconds", 20), false))
        assertFalse(ReportJson.wantsLog(JSONObject(o.toString()).put("ended", "quit").put("stillMaxSeconds", 19), false))
    }

    @Test fun freezeAndHangNumbersGoInTheSession() {
        val (t, open, _) = tracker()
        t.tick(false, 0, 0, 0)
        t.tick(true, 1800, 1800, 30_000)
        t.native(doubleArrayOf(0.0, -1.0, -1.0, -1.0, -1.0, 0.0, 1.0, 0.0, 900.0, 1800.0, 9.0, 14.0, 0.0, 4.2, 1.0, 0.0, 2.0, 812.0), 18)
        t.live(3400, true, 41_500, 37_200)
        t.writeOpen()
        val o = JSONObject(open.readText())
        // The open file says how the play stands, for an end nobody saw.
        assertEquals(3400L, o.getLong(SessionTracker.OPEN_STUCK_MS))
        assertTrue(o.getBoolean(SessionTracker.OPEN_FROZEN))
        assertFalse(o.has(SessionTracker.OPEN_GPU_LOST))
        val e = t.event("frozen")
        assertEquals(2L, e.getLong("hangs"))
        assertEquals(3400L, e.getLong("hangMaxMs")) // the core seen stuck longer than the monitor's longest
        assertEquals(41L, e.getLong("stillMaxSeconds"))
        assertEquals(37L, e.getLong("frozenSeconds"))
        val sent = ReportJson.session(e, null)!!
        assertEquals("frozen", sent.getString("ended"))
        for (k in listOf("hangs", "hangMaxMs", "stillMaxSeconds", "frozenSeconds")) assertTrue(k, sent.has(k))
        assertFalse(sent.has(SessionTracker.OPEN_STUCK_MS))
        // Later writes only raise the maxima.
        t.live(0, false, 1000, 0)
        val later = t.event("quit")
        assertEquals(41L, later.getLong("stillMaxSeconds"))
        assertEquals(37L, later.getLong("frozenSeconds"))
        t.gpuLost(); t.writeOpen()
        assertTrue(JSONObject(open.readText()).getBoolean(SessionTracker.OPEN_GPU_LOST))
        assertFalse(JSONObject(open.readText()).has(SessionTracker.OPEN_FROZEN))
    }

    @Test fun aStuckCoreTheMonitorMissedStillCountsAsAHang() {
        val (t, _, _) = tracker()
        t.tick(false, 0, 0, 0)
        t.tick(true, 1800, 1800, 30_000)
        t.live(2600, false, 0, 0)
        val e = t.event("stuck")
        assertEquals(1L, e.getLong("hangs"))
        assertEquals(2600L, e.getLong("hangMaxMs"))
        assertFalse(e.has("frozenSeconds"))
    }

    @Test fun sessionNumbersAreKeptInTheServersRange() {
        val stored = JSONObject().put("md5", md5).put("seconds", 60).put("ended", "quit").put("p99Ms", 250).put("underruns", 5e6)
            .put("lagMs", -1).put("cpuCore", "jit").put("thermalMax", 9)
        val s = ReportJson.session(stored, null)!!
        assertEquals(100L, s.getLong("p99Ms"))
        assertEquals(100_000L, s.getLong("underruns"))
        assertEquals(6L, s.getLong("thermalMax"))
        assertFalse(s.has("lagMs")); assertFalse(s.has("cpuCore"))
    }

    @Test fun reportsKeepTheActualDriverAndWhetherAutoMovedOn() {
        for ((id, level, rule) in listOf(
            Triple("joey64", 0, "trial joey64"),
            Triple("turnip", 1, "trial turnip; failed joey64:noload"),
            Triple("system", 1, "trial system; failed joey64:noload,turnip:noload"))) {
            val stored = JSONObject().put("md5", md5).put("driverId", id).put("trialLevel", level)
                .put("driverRule", rule).put("pickedBy", "auto")
            val sent = ReportJson.session(stored, null)!!
            assertEquals(id, sent.getString("driverId"))
            assertEquals(level, sent.getInt("trialLevel"))
            assertEquals(rule, sent.getString("driverRule"))
        }
    }

    @Test fun whyThisDriverAndRendererGoesAsTheServerTakesIt() {
        val stored = JSONObject().put("md5", md5).put("seconds", 60).put("ended", "quit")
            .put("driverRule", "Adreno 6xx-8xx: bundled Turnip").put("rendererRule", "custom driver: parallel-RDP")
            .put("trialLevel", 1).put("pickedBy", "auto")
        val s = ReportJson.session(stored, null)!!
        assertEquals("Adreno 6xx-8xx: bundled Turnip", s.getString("driverRule"))
        assertEquals("custom driver: parallel-RDP", s.getString("rendererRule"))
        assertEquals(1, s.getInt("trialLevel"))
        assertEquals("auto", s.getString("pickedBy"))
        // Too long a rule is cut to 120; a level or picker the server wouldn't take stays out, as does a missing one.
        val odd = ReportJson.session(JSONObject().put("md5", md5).put("driverRule", "x".repeat(200)).put("trialLevel", 3)
            .put("pickedBy", "dev"), null)!!
        assertEquals(120, odd.getString("driverRule").length)
        assertFalse(odd.has("trialLevel")); assertFalse(odd.has("pickedBy")); assertFalse(odd.has("rendererRule"))
    }

    // Code audit 3, M22: a report over the server's 64 KB got 413 every day; the end waits for the next report instead.
    @Test fun reportStaysUnderTheServersSize() {
        val d = ReportJson.Device("AYN", "Thor", "SM8550", "Adreno 740", "Turnip Gen8 V38", 34)
        val empty = ReportJson.report("id", "1", null, d, emptyList()).toString()
        val events = List(200) { n -> JSONObject().put("type", "session").put("n", n).put("pad", "é".repeat(300)) }
        val keep = ReportSender.fitting(empty, events)
        assertTrue(keep in 1 until events.size)
        val body = ReportJson.report("id", "1", null, d, events.take(keep)).toString().toByteArray()
        assertTrue(body.size <= ReportSender.MAX_BODY)
        val oneMore = ReportJson.report("id", "1", null, d, events.take(keep + 1)).toString().toByteArray()
        assertTrue(oneMore.size > ReportSender.MAX_BODY - 1)
        assertEquals(3, ReportSender.fitting(empty, events.take(3)))
        // One event too big even alone still goes (and the 413 drops it), so it can't hold up the rest.
        assertEquals(1, ReportSender.fitting(empty, listOf(JSONObject().put("pad", "x".repeat(70_000)), JSONObject())))
    }

    @Test fun dayLimitIsToldApartFromOtherRefusals() {
        // the server's 429 bodies (server/reports/src/index.js)
        assertTrue(ReportSender.isDayLimit(429, "enough for today"))
        assertTrue(ReportSender.isDayLimit(429, "full for today\n"))
        assertTrue(ReportSender.isDayLimit(429, "enough from this address today"))
        assertFalse(ReportSender.isDayLimit(429, "slow down"))
        assertFalse(ReportSender.isDayLimit(429, null))
        assertFalse(ReportSender.isDayLimit(503, "enough for today"))
        assertFalse(ReportSender.isDayLimit(-1, null))
    }

    @Test fun slowDownIsToldApart() {
        assertTrue(ReportSender.isSlowDown(429, "slow down"))
        assertTrue(ReportSender.isSlowDown(429, "slow down\n"))
        assertFalse(ReportSender.isSlowDown(429, "enough for today"))
        assertFalse(ReportSender.isSlowDown(429, null))
        assertFalse(ReportSender.isSlowDown(503, "slow down"))
    }

    @Test fun importRecordsGoAsTheServerTakesThem() {
        assertEquals("flat", ImportRecords.fzLayout(4, 0))
        assertEquals("pergame", ImportRecords.fzLayout(0, 3))
        assertEquals("mixed", ImportRecords.fzLayout(1, 1))
        assertNull(ImportRecords.fzLayout(0, 0))
        assertEquals("folders", ImportRecords.raLayout(listOf(listOf("saves", "Mupen64Plus-Next", "Kirby.srm"))))
        assertEquals("flat", ImportRecords.raLayout(listOf(listOf("RetroArch", "states", "Kirby.state1"), listOf("Kirby.srm"))))
        assertEquals("mixed", ImportRecords.raLayout(listOf(listOf("saves", "Kirby.srm"), listOf("states", "Mupen64Plus-Next", "Kirby.state"))))
        assertNull(ImportRecords.raLayout(emptyList()))
        for (n in listOf("Kirby 64 (USA).srm", "Kirby 64 (USA).state", "Kirby 64 (USA).state7", "Kirby 64 (USA).state.auto"))
            assertEquals(n, "Kirby 64 (USA)", ImportRecords.raGame(n))

        val r = ImportRecords.record("fz", "flat", ImportRecords.Counts(9, 8, 8, 13, savesCopied = 8, statesCopied = 13, unmatched = 1))
        val sent = ReportJson.importEvent(JSONObject(r.toString()).put("folder", "GameData").put("failed", -2))!!
        assertEquals("import", sent.getString("type"))
        assertEquals("flat", sent.getString("layout"))
        assertEquals(8, sent.getInt("inLibrary"))
        assertFalse(sent.has("folder"))     // never a name
        assertFalse(sent.has("failed"))     // out of range: left out
        assertEquals(setOf("type", "source", "layout") + ReportJson.IMPORT_COUNTS.toSet() - "failed", sent.keys().asSequence().toSet())
        assertNull(ReportJson.importEvent(JSONObject().put("source", "dolphin")))
        assertFalse(ReportJson.importEvent(JSONObject(r.toString()).put("layout", "GameData"))!!.has("layout"))

        // Why files failed (report 784, 2026-12-05): counted, no names, sent as up to 8 lines.
        val why = ImportRecords.reasons(listOf("state: state not readable", "save: write failed", "state: state not readable"))
        assertEquals(listOf("state: state not readable x2", "save: write failed"), why)
        val withWhy = ImportRecords.record("fz", "flat", ImportRecords.Counts(9, 8, 8, 13, failed = 3, failedWhy = why))
        assertEquals(why, ReportJson.importEvent(JSONObject(withWhy.toString()))!!.getJSONArray("failedWhy").let { a -> (0 until a.length()).map { a.getString(it) } })
        assertFalse(ReportJson.importEvent(JSONObject(r.toString()))!!.has("failedWhy"))
        assertEquals(8, ImportRecords.reasons((1..12).map { "state: r$it" }).size)
    }

    /** The library scan (2026-11-30): counts, and what it left out as one JSON text the server checks again. */
    @Test fun libraryRecordAsSent() {
        val result = com.joeysretro.joey64.launcher.library.LibraryScanner.Result(folders = 1, foldersSkipped = 0, files = 3, read = 0,
            notRoms = 0, unchanged = 3, gone = 0, threads = 6, failed = 0, games = 2, listMillis = 1, readMillis = 1)
        val many = (1..40).map { "f%02d.txt".format(it) }
        val r = LibraryRecords.record(result, many + "Zelda OoT.rar", listOf("GBA"), listOf("Ocarina.z64"), emptyList())
        val sent = ReportJson.libraryEvent(r)!!
        assertEquals(setOf("type", "names") + ReportJson.LIBRARY_COUNTS.toSet(), sent.keys().asSequence().toSet())
        assertEquals(1, sent.getInt("notRoms")); assertEquals(41, sent.getInt("otherFiles")); assertEquals(2, sent.getInt("games"))
        // No names (2026-12-01): kinds only, counted; subfolders not at all
        val names = JSONObject(sent.getString("names"))
        assertEquals(listOf(".rar", ".txt x40"), (0 until 2).map { names.getJSONArray("other").getString(it) })
        assertEquals(".z64", names.getJSONArray("notRom").getString(0))
        assertEquals(0, names.getJSONArray("dirs").length())
        assertEquals(0, sent.getInt("bios"))
        // 64DD IPL dumps (2026-12-09): listed by kind with the not-ROMs, counted as BIOS files
        val withBios = ReportJson.libraryEvent(LibraryRecords.record(result, emptyList(), emptyList(),
            listOf("[64DD BIOS, 4.0 MB] N64DD IPL (J).n64", "[bytes 00 00 00 00, 1 KB] a.n64"), emptyList(), bios = 1))!!
        assertEquals(1, withBios.getInt("notRoms")); assertEquals(1, withBios.getInt("bios"))
        assertEquals("[64DD BIOS, 4.0 MB] .n64", JSONObject(withBios.getString("names")).getJSONArray("notRom").getString(0))
        assertFalse(sent.getString("names").contains("Zelda") || sent.getString("names").contains("GBA") || sent.getString("names").contains("f01"))
        assertNull(ReportJson.libraryEvent(JSONObject().put("type", "import")))
        // a tagged file keeps its tag; a record kept by an older build loses its names when sent, counts kept
        assertEquals("[zip, 25.3 MB] .z64", LibraryRecords.kindOnly("[zip, 25.3 MB] The Legend of Zelda Ocarina of Time (USA).z64"))
        assertEquals("(none)", LibraryRecords.kindOnly("README"))
        // a zip's failure kind holds no names and is kept (report 3310: three zips came in only as "unreadable")
        assertEquals("[zip: method 9] .zip", LibraryRecords.kindOnly("[zip: method 9] Mario (USA).zip"))
        assertEquals("[zip: encrypted] .zip", LibraryRecords.kindOnly("[zip: encrypted] Mario (USA).zip"))
        assertEquals("[zip: cut off] .zip", LibraryRecords.kindOnly("[zip: cut off] Mario (USA).zip"))
        assertEquals("[zip: unreadable] .zip", LibraryRecords.kindOnly("[zip: method 9 in Mario.z64] Mario (USA).zip"))
        val old = JSONObject(r.toString()).put("names", JSONObject().put("other", org.json.JSONArray(listOf("Taxes 2025.pdf", "a.rar")))
            .put("dirs", org.json.JSONArray(listOf("Private"))).put("notRom", org.json.JSONArray(listOf("[zip, 6.0 MB] Ocarina zipped.z64")))
            .put("failed", org.json.JSONArray()))
        val oldSent = ReportJson.libraryEvent(old)!!.getString("names")
        assertEquals("""{"other":[".pdf",".rar"],"dirs":[],"notRom":["[zip, 6.0 MB] .z64"],"failed":[]}""", oldSent)
        // sending a nameless record again changes nothing
        assertEquals(sent.getString("names"), ReportJson.libraryEvent(JSONObject(r.toString()))!!.getString("names"))
    }
    /** How the scan went (2026-12-07, a Retroid Pocket 2S's scan that ran out of memory and never finished). */
    @Test fun libraryRecordDiscardsBracketedNamesAndFreeFormArchiveErrors() {
        val other = listOf("[Private Group] Personal.txt", "[zip, 2 KB] Another.txt")
        val invalid = listOf("[Private Label] Game.n64", "[bytes 00 01 ff 02, 3 KB] Other.n64")
        val failed = listOf("[zip: Private Archive Entry] Game.zip", "[read: Private Label] Other.z64")
        val safe = LibraryRecords.nameless(other, invalid, failed)
        val old = JSONObject().put("type", "library").put("names", JSONObject()
            .put("other", org.json.JSONArray(other)).put("notRom", org.json.JSONArray(invalid))
            .put("failed", org.json.JSONArray(failed)))
        val sent = ReportJson.libraryEvent(old)!!.getString("names")
        assertEquals(safe.toString(), sent)
        assertEquals(sent, LibraryRecords.nameless(safe).toString())
        assertFalse(sent.contains("Private"))
        assertEquals(".txt x2", safe.getJSONArray("other").getString(0))
        assertTrue(sent.contains("[zip: unreadable]"))
        assertTrue(sent.contains("[bytes 00 01 ff 02, 3 KB]"))
    }

    @Test fun scanReadErrorKeepsOnlyKnownCodes() {
        val tag = LibraryRecords.readFailTag(java.io.IOException("open failed: EXAMPLE.z64"))
        assertEquals("[read: IOException] ", tag)
        assertEquals("[read: IOException EACCES] ",
            LibraryRecords.readFailTag(java.io.IOException("open failed: EACCES (denied)")))
    }

    @Test fun queuedProviderTokensCannotReachTheLibraryEvent() {
        val names = JSONObject().put("failed", org.json.JSONArray(listOf(
            "[read: IOException EXAMPLE] .z64 x2",
            "[read: IOException ENOENT] .z64",
            "[read: IOException] Example.z64")))
        val old = JSONObject().put("type", "library").put("names", names)
        val event = ReportJson.libraryEvent(JSONObject(old.toString()))!!
        val sent = JSONObject(event.getString("names"))
        assertFalse(sent.toString().contains("EXAMPLE"))
        assertTrue(sent.toString().contains("[read: IOException ENOENT] .z64"))
        assertTrue(sent.toString().contains("[read: IOException] .z64 x3"))
        assertEquals(sent.toString(), LibraryRecords.nameless(sent).toString())
    }

    @Test fun suffixNamesCannotReachCurrentOrQueuedLibraryReports() {
        val files = listOf("backup.Alice", "draft.山田太郎", "log.12345678", "game.ZIP", "game.7z", "README")
        val fresh = LibraryRecords.nameless(files, listOf("[zip, 1 KB] backup.Alice"),
            listOf("[read: IOException] draft.山田太郎"))
        val legacy = JSONObject().put("other", org.json.JSONArray(files))
            .put("notRom", org.json.JSONArray(listOf("[zip, 1 KB] backup.Alice")))
            .put("failed", org.json.JSONArray(listOf("[read: IOException] draft.山田太郎")))
        for (names in listOf(fresh, legacy)) {
            val event = ReportJson.libraryEvent(JSONObject().put("type", "library").put("names", names))!!
            val wire = event.getString("names")
            assertFalse(wire.contains("alice", ignoreCase = true))
            assertFalse(wire.contains("山田太郎") || wire.contains("12345678"))
            val safe = JSONObject(wire)
            assertEquals(setOf("(other) x3", "(none)", ".zip", ".7z"),
                safe.getJSONArray("other").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() })
            assertEquals("[zip, 1 KB] (other)", safe.getJSONArray("notRom").getString(0))
            assertEquals("[read: IOException] (other)", safe.getJSONArray("failed").getString(0))
            assertEquals(wire, LibraryRecords.nameless(safe).toString())
        }
    }

    @Test fun rawNameSuffixesNeverBecomeReportCounts() {
        val raw = listOf("private x1234567", "sample.zip x7654321")
        val fresh = LibraryRecords.nameless(raw + listOf(".txt x9999999"), raw, raw)
        val old = JSONObject().put("other", org.json.JSONArray(raw + listOf(".txt x9999999")))
            .put("failed", org.json.JSONArray(listOf("[read: IOException] game.z64 x6543210")))
        for (names in listOf(fresh, old)) {
            val stored = JSONObject().put("type", "library").put("names", names)
                .put("otherFiles", 3).put("failed", 2).put("notRoms", 2)
            val sent = ReportJson.libraryEvent(stored)!!.getString("names")
            for (digits in listOf("1234567", "7654321", "9999999", "6543210"))
                assertFalse(sent.contains(digits))
        }
        assertFalse(fresh.toString().contains("1234567"))
        val ambiguous = JSONObject().put("other", org.json.JSONArray(listOf(
            "private.zip x7", ".txt x9", "(none) x2", ".pdf x3")))
        val oldReport = JSONObject().put("type", "library").put("names", ambiguous).put("otherFiles", 7)
        val kinds = JSONObject(ReportJson.libraryEvent(oldReport)!!.getString("names")).getJSONArray("other")
        assertEquals(setOf(".zip", ".txt", "(none) x2", ".pdf x3"),
            (0 until kinds.length()).map { kinds.getString(it) }.toSet())
        val counted = LibraryRecords.nameless(List(57) { "same.zip" }, emptyList(), emptyList())
        val report = JSONObject().put("type", "library").put("names", counted).put("otherFiles", 57)
        assertEquals(".zip x57", JSONObject(ReportJson.libraryEvent(report)!!.getString("names"))
            .getJSONArray("other").getString(0))
    }

    @Test fun libraryKindBudgetKeepsAllThreeFullBucketsWithinWireLimit() {
        // Populate all three buckets with distinct recognized extensions.
        val ext = ("xdelta3 xdelta vcdiff patch state json html jpeg webp zip rar bz2 zst tar rom bin " +
            "z64 n64 v64 ndd d64 iso chd cue m3u ips bps ups sav eep").split(" ")
        assertEquals(LibraryRecords.MAX_NAMES, ext.size)
        val names = JSONObject()
            .put("other", org.json.JSONArray(ext.map { "sample.$it x9999999" }))
            .put("notRom", org.json.JSONArray(ext.map { "[bytes 00 01 02 03, 1234567890123456.0 MB] .$it x9999999" }))
            .put("failed", org.json.JSONArray(ext.map { "[read: IllegalArgumentException E12345678901234] .$it x9999999" }))
        val event = ReportJson.libraryEvent(JSONObject().put("type", "library").put("names", names))!!
        val encoded = event.getString("names")
        assertTrue(encoded.length <= 8000)
        val sent = JSONObject(encoded)
        for (key in listOf("other", "notRom", "failed")) assertEquals(LibraryRecords.MAX_NAMES, sent.getJSONArray(key).length())
        assertTrue(encoded.contains("IllegalArgumentException"))
        assertFalse(encoded.contains("sample"))
    }

    @Test fun scanFailureNeverIncludesProviderTextEvenFromOlderRecords() {
        val message = "Private Folder/Personal Copy.z64 open failed: EACCES (denied)"
        val why = LibraryRecords.errorText(java.io.IOException(message))
        assertEquals("IOException: EACCES", why)
        val old = JSONObject().put("type", "library").put("error", "IOException: $message")
        assertEquals(why, ReportJson.libraryEvent(old)!!.getString("error"))
        assertEquals(why, LibraryRecords.safeScanError(why))
        assertEquals("ScanError", LibraryRecords.safeScanError(message))
        assertEquals("OutOfMemoryError: Failed to allocate a 12 byte allocation",
            LibraryRecords.safeScanError("OutOfMemoryError: Failed to allocate a 12 byte allocation in $message"))
        assertEquals("IOException", LibraryRecords.safeScanError("IOException: /storage/Some Card/private/file"))
    }

    @Test fun libraryScanTimeAsSent() {
        val oom = java.util.concurrent.ExecutionException(OutOfMemoryError("Failed to allocate a 33554448 byte allocation with 725440 free bytes"))
        val why = LibraryRecords.errorText(oom)
        assertEquals("OutOfMemoryError: Failed to allocate a 33554448 byte allocation with 725440 free bytes", why)
        val r = LibraryRecords.partial(1, 0, 1356, 40, 0, 0, LibraryRecords.ScanTime("failed", 40, 41, 1356, 61_000, 1356, why))
        val sent = ReportJson.libraryEvent(JSONObject(r.toString()))!!
        assertEquals("failed", sent.getString("outcome"))
        assertEquals(41, sent.getInt("done")); assertEquals(1356, sent.getInt("total")); assertEquals(61_000L, sent.getLong("readMs"))
        assertEquals(1356, sent.getInt("sevenZ")); assertTrue(sent.getLong("heapMb") > 0); assertEquals(why, sent.getString("error"))
        // no names or paths in an error
        val io = java.io.IOException("can't open \"Zelda (USA).7z\" at content://com.android.externalstorage.documents/tree/x and /storage/emulated/0/ROMs")
        val clean = LibraryRecords.errorText(RuntimeException(io))
        assertEquals("IOException", clean)
        // an outcome the server doesn't know isn't sent
        assertFalse(ReportJson.libraryEvent(JSONObject(r.toString()).put("outcome", "stuck"))!!.has("outcome"))
        // a finished scan that read nothing sends no time, so a quiet scan's record stays the same and isn't sent again
        val result = com.joeysretro.joey64.launcher.library.LibraryScanner.Result(folders = 1, foldersSkipped = 0, files = 3, read = 0,
            notRoms = 0, unchanged = 3, gone = 0, threads = 6, failed = 0, games = 2, listMillis = 1, readMillis = 1)
        assertFalse(ReportJson.libraryEvent(LibraryRecords.record(result, emptyList(), emptyList(), emptyList(), emptyList()))!!.has("outcome"))
    }
}
