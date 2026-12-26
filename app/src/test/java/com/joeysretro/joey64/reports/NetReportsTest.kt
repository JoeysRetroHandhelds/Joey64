package com.joeysretro.joey64.reports

import com.joeysretro.joey64.netplay.NetInfo
import com.joeysretro.joey64.netplay.NetPlayer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reports' netplay figures, session endings and log excerpts (2026-11-14). */
class NetReportsTest {
    private fun room(waitingFor: Int = 0, pausedBy: Int = 0, out: Boolean = false, left: Int = 0, delay: Int = 4) =
        NetInfo(true, false, 0b11, out, left, pausedBy, waitingFor, me = 2, delay = delay)

    @Test fun hostAloneOnlyWhileNoOneElseJoined() {
        val s = NetStats()
        assertFalse(s.hostAlone)
        val host = NetInfo(true, true, 0b01, false, 0, 0, 0, me = 1, delay = 2)
        s.sample(host, listOf(NetPlayer(1, "Me", 0)), 1000)
        assertTrue(s.hostAlone)
        s.sample(host.copy(joined = 0b11), listOf(NetPlayer(1, "Me", 0), NetPlayer(2, "Player", 7)), 1250)
        assertFalse(s.hostAlone)
        val join = NetStats()
        join.sample(room(), listOf(NetPlayer(2, "Me", 0)), 1000)
        assertFalse(join.hostAlone)
    }

    @Test fun netStatsCountsWaitsPingsAndEnds() {
        val s = NetStats()
        assertNull(s.json())
        s.sample(NetInfo.OFF, emptyList(), 0)
        assertNull(s.json())
        val players = listOf(NetPlayer(1, "Player", 40), NetPlayer(2, "Me", 0))
        var t = 1000L
        s.sample(room(), players, t)
        repeat(8) { t += 250; s.sample(room(waitingFor = 1), players, t) } // one wait of 2 s
        t += 250; s.sample(room(delay = 7), listOf(NetPlayer(1, "Player", 120)), t)
        t += 250; s.sample(room(waitingFor = 1, out = true), players, t) // a second wait, out of step once
        t += 250; s.sample(room(out = true, left = 1), players, t)
        s.end = NetStats.endOf(8)
        val j = s.json()!!
        assertEquals("join", j.getString("role"))
        assertEquals(2, j.getInt("me"))
        assertEquals(2, j.getInt("players"))
        assertEquals(7, j.getInt("delayMax"))
        assertEquals(120, j.getInt("pingMax"))
        assertEquals(2, j.getInt("waits"))
        assertEquals(2.3, j.getDouble("waitSeconds"), 0.01)
        assertEquals(1, j.getInt("outOfStep"))
        assertEquals(1, j.getInt("left"))
        assertEquals("hostclosed", j.getString("end"))
        // Its own ping and names never go in.
        assertFalse(j.toString().contains("Player"))
        assertEquals(46, j.getInt("pingAvg")) // player 1: 40 eleven times and 120 once
    }

    @Test fun sessionCarriesEndingsNetplayAndLog() {
        val base = JSONObject().put("md5", "9feee5da895fb2e115bb15d1c4a9f906").put("seconds", 100)
        for (e in ReportJson.ENDED) assertEquals(e, ReportJson.session(JSONObject(base.toString()).put("ended", e), null)!!.getString("ended"))
        assertEquals("quit", ReportJson.session(JSONObject(base.toString()).put("ended", "exploded"), null)!!.getString("ended"))
        val o = JSONObject(base.toString()).put("ended", "crash")
            .put("netplay", JSONObject().put("role", "host").put("waits", 3).put("waitSeconds", 1.25).put("name", "Player").put("end", "boom"))
            .put("maskNames", org.json.JSONArray(listOf("Player"))).put("log", "a\r\n\u0001b")
        val s = ReportJson.session(o, null)!!
        val n = s.getJSONObject("netplay")
        assertEquals("host", n.getString("role"))
        assertEquals(3, n.getInt("waits"))
        assertFalse(n.has("name"))
        assertFalse(n.has("end"))
        assertFalse(s.has("maskNames"))
        assertTrue(s.getString("log").startsWith(ReportJson.PACKED))
        assertEquals("a\n b", ReportJson.unpackLog(s.getString("log")))
        assertNull(ReportJson.session(JSONObject(base.toString()).put("netplay", JSONObject().put("role", "x")), null)!!.optJSONObject("netplay"))
    }

    @Test fun excerptKeepsTheRoomLinesAndHidesNames() {
        val lines = (1..600).map { if (it == 10) "I playtogether: Player One (Odin2) joined as player 2" else if (it == 20) "I netplay: connected to 8.8.8.8" else "line $it" } +
            "E core: crash in /storage/emulated/0/ROMs/Player One/mk.z64"
        val x = ReportSender.excerpt(lines, listOf("Player One"))
        assertTrue(x.startsWith("I playtogether: <player> (Odin2) joined as player 2\nI netplay: connected to <public address>\n...\nline 202"))
        assertFalse(x.contains("Player One"))
        assertFalse(x.contains("8.8.8.8"))
        assertTrue(x.endsWith("E core: crash in <path>"))
        assertTrue(x.length <= ReportJson.MAX_RAW_LOG)
    }

    @Test fun excerptKeepsTheLongestFreezeOfEarlierDips() {
        val freeze = "I joey64host: longest freeze: 350 ms at 123 s, graphics chip: processor 28, graphics chip 298, slots 12, code 0, shaders 0, " +
            "picture 4, saving 0, sound 0, other 8 ms; loop 360, frame 349, 3 sound gaps; starting"
        val lines = (1..600).map { i ->
            when (i) {
                40 -> "I joey64host: stats: 59.0 emu fps, run 30.1 ms"
                41 -> "I joey64host: slow frames: 12.0 s 45.0 ms"
                42 -> "I joey64host: clocks: cpu 1843/3187, gpu 401/680"
                44 -> freeze
                // One without a slow frames line before it.
                90 -> freeze.replace("350 ms at 123 s", "41 ms at 128 s")
                else -> "line $i"
            }
        }
        val x = ReportSender.excerpt(lines, listOf("Player One"))
        assertTrue(x.startsWith("I joey64host: stats: 59.0 emu fps, run 30.1 ms\nI joey64host: slow frames: 12.0 s 45.0 ms\n" +
            "I joey64host: clocks: cpu 1843/3187, gpu 401/680\n$freeze\n" + freeze.replace("350 ms at 123 s", "41 ms at 128 s") + "\n...\nline 201"))
        assertTrue(x.length <= ReportJson.MAX_RAW_LOG)
    }

    @Test fun excerptKeepsEarlierDipsAndFitsWithThemFirst() {
        // 600 long lines: the tail alone is far over 16,000 characters, so the head must survive the cut.
        val pad = "x".repeat(120)
        val lines = (1..600).map { i ->
            when (i) {
                40 -> "I joey64host: stats: 59.0 emu fps, run 30.1 ms"
                41 -> "I joey64host: hitch: 1 stutters"
                42 -> "I joey64host: slow frames: 12.0 s 45.0 ms"
                43 -> "I joey64host: clocks: cpu 1843/3187, gpu 401/680"
                else -> "line $i $pad"
            }
        }
        val x = ReportSender.excerpt(lines, emptyList())
        assertTrue(x.startsWith("I joey64host: stats: 59.0 emu fps, run 30.1 ms\nI joey64host: slow frames: 12.0 s 45.0 ms\nI joey64host: clocks: cpu 1843/3187, gpu 401/680\n...\nline "))
        assertFalse(x.contains("hitch: 1 stutters"))
        assertTrue(x.endsWith("line 600 $pad"))
        assertTrue(x.length <= ReportJson.MAX_RAW_LOG)
        // The tail is cut at a line start.
        assertTrue(x.substringAfter("...\n").startsWith("line "))
    }

    @Test fun packedLogsFitAndComeBack() {
        // A real-looking excerpt at the raw limit packs to well under the server's 16,000, and unpacks to the same text.
        val lines = (1..400).map { "11-18 17:44:${it % 60} 29163 29202 I joey64host: stats: ${59 + it % 2}.${it % 10} emu fps, run ${it % 7}.${it % 13} ms, wait 0.00 ms, fill 46/30 ms, $it underruns" }
        val raw = ReportJson.logText(lines.joinToString("\n"))
        val packed = ReportJson.packLog(raw)
        assertTrue(packed.startsWith(ReportJson.PACKED))
        assertTrue("packed ${packed.length}", packed.length < ReportJson.MAX_LOG / 3)
        assertEquals(raw, ReportJson.unpackLog(packed))
        assertFalse(Regex("[\\u0000-\\u0008\\u000b-\\u001f\\u007f]").containsMatchIn(packed))
        // Text that doesn't pack (random) loses lines from the front until it fits.
        val rnd = java.util.Random(1)
        val noise = (1..2000).joinToString("\n") { (1..20).map { ('!' + rnd.nextInt(90)) }.joinToString("") }
        val p2 = ReportJson.packLog(noise)
        assertTrue(p2.length <= ReportJson.MAX_LOG)
        assertTrue(noise.endsWith(ReportJson.unpackLog(p2)))
        // A plain log from an older app reads as it is.
        assertEquals("plain", ReportJson.unpackLog("plain"))
    }

    @Test fun whichSessionsSendTheirLog() {
        val quit = JSONObject().put("ended", "quit")
        assertFalse(ReportJson.wantsLog(quit, testing = false))
        assertTrue(ReportJson.wantsLog(quit, testing = true))
        assertTrue(ReportJson.wantsLog(JSONObject().put("ended", "crash"), testing = false))
        assertTrue(ReportJson.wantsLog(JSONObject(quit.toString()).put("netplay", JSONObject()), testing = false))
        assertFalse(ReportJson.wantsLog(JSONObject(quit.toString()).put("slowFrames", 9), testing = false))
        assertTrue(ReportJson.wantsLog(JSONObject(quit.toString()).put("slowFrames", 10), testing = false))
        // Report 185: a game that didn't boot (kept for its few frames) sends its log; a played one doesn't.
        assertTrue(ReportJson.wantsLog(JSONObject(quit.toString()).put("seconds", 10).put("frames", 12), testing = false))
        assertFalse(ReportJson.wantsLog(JSONObject(quit.toString()).put("seconds", 30).put("frames", 1700), testing = false))
    }

    @Test fun whatsSentSaysEveryGameOnlyInTestBuilds() {
        val pub = com.joeysretro.joey64.launcher.screens.whatsSent(com.joeysretro.joey64.TestWords, "0.2.5")
        val test = com.joeysretro.joey64.launcher.screens.whatsSent(com.joeysretro.joey64.TestWords, "0.2.5.1")
        assertFalse(pub.contains("every game"))
        assertTrue(test.contains("This test build sends that log for every game"))
    }

    @Test fun excerptHidesWholeNamesOnly() {
        val x = ReportSender.excerpt(listOf("I Player64: Player joined", "I room: Player's turn, player64x"), listOf("Player"))
        assertEquals("I Player64: <player> joined\nI room: <player>'s turn, player64x", x)
    }

    @Test fun excerptHidesNamesInAnyCase() {
        // A RetroAchievements display name can differ from the sign-in name's case (release audit 0.2.8).
        val x = ReportSender.excerpt(listOf("I signing in as rauser (kept account)", "I RAUser logged in successfully"), listOf("RAUser"))
        assertEquals("I signing in as <player> (kept account)\nI <player> logged in successfully", x)
    }

    @Test fun androidReasonsToEndings() {
        assertEquals("crash", ReportSender.endedOf(android.app.ApplicationExitInfo.REASON_CRASH_NATIVE))
        assertEquals("anr", ReportSender.endedOf(android.app.ApplicationExitInfo.REASON_ANR))
        assertEquals("killed", ReportSender.endedOf(android.app.ApplicationExitInfo.REASON_LOW_MEMORY))
        assertEquals("closed", ReportSender.endedOf(android.app.ApplicationExitInfo.REASON_USER_REQUESTED))
        assertEquals("signal", ReportSender.endedOf(android.app.ApplicationExitInfo.REASON_SIGNALED))
        assertEquals("gone", ReportSender.endedOf(android.app.ApplicationExitInfo.REASON_UNKNOWN))
        // 2026-12-09: REASON_PACKAGE_UPDATED read gone
        assertEquals("closed", ReportSender.endedOf(16))
        for (e in listOf("crash", "anr", "killed", "closed", "signal", "gone", "frozen", "gpu")) assertTrue(e in ReportJson.ENDED)
    }

    @Test fun anEndNobodySawKeepsWhatTheLastOpenWriteSaid() {
        // A crash or ANR is what Android recorded, whatever the play said.
        assertEquals("crash", ReportSender.sweptEnded("crash", 5000, true, true))
        assertEquals("anr", ReportSender.sweptEnded("anr", 0, true, false))
        // Swiped away (closed) or killed while the GPU was lost, the core stuck or the game frozen: that, not the swipe.
        assertEquals("gpu", ReportSender.sweptEnded("closed", 5000, true, true))
        assertEquals("stuck", ReportSender.sweptEnded("closed", 2500, true, false))
        assertEquals("frozen", ReportSender.sweptEnded("closed", 0, true, false))
        assertEquals("frozen", ReportSender.sweptEnded("gone", 0, true, false))
        // Stuck only past 2 s (a slow frame isn't stuck).
        assertEquals("killed", ReportSender.sweptEnded("killed", 1500, false, false))
        assertEquals("gone", ReportSender.sweptEnded("gone", 0, false, false))
        // The sweep: Android's ending first, then the live fields decide and never leave the device.
        val o = org.json.JSONObject().put(SessionTracker.OPEN_STUCK_MS, 0).put(SessionTracker.OPEN_FROZEN, true).put("diagnostics", org.json.JSONObject())
        CrashEvidence.resolve(o, null); ReportSender.sweptLive(o)
        assertEquals("frozen", o.getString("ended"))
        for (k in listOf(SessionTracker.OPEN_STUCK_MS, SessionTracker.OPEN_FROZEN, SessionTracker.OPEN_GPU_LOST)) assertFalse(o.has(k))
    }

    @Test fun otherReasonsAreToldApartByTheirDescription() {
        val other = android.app.ApplicationExitInfo.REASON_OTHER
        for (d in listOf("SwipeUpClean", "[FORCE STOP] stop com.joeysretro.joey64 due to SwipeUpClean")) {
            assertEquals("closed", ReportSender.endedOf(other, d)); assertEquals("closed", ReportSender.category(other, d))
        }
        // A user's swipe on some ColorOS devices, the system stopping the app on others.
        for (d in listOf("too many empty procs", "too many empty", "empty for too long", "empty for 1800s")) assertEquals("killed", ReportSender.endedOf(other, d))
        for (d in listOf("[UNKNOWN] stop com.joeysretro.joey64 due to o-stop(40)", "SwipeUpCleaner", "", null)) {
            assertEquals("gone", ReportSender.endedOf(other, d)); assertEquals("unknown", ReportSender.category(other, d))
        }
        // A known reason keeps its ending whatever the description says.
        for (r in 0..16) if (r != other) assertEquals(ReportSender.endedOf(r), ReportSender.endedOf(r, "SwipeUpClean"))
    }

    @Test fun exitDetailIsShortAndHasNothingPersonal() {
        val app = "com.joeysretro.joey64"
        fun said(d: String?, names: List<String> = emptyList()) = ReportSender.exitDetail(13, d, app, names)
        assertEquals("reason 13: [UNKNOWN] stop com.joeysretro.joey64 due to o-stop(40)", said("[UNKNOWN] stop $app due to o-stop(40)"))
        assertEquals("reason 13", said(null)); assertEquals("reason 13", said(" \n "))
        assertEquals("reason 13: stop <removed> from <removed>", said("stop com.bank.app from user@mail.example"))
        assertEquals("reason 13: <player> reading <path>", said("RAUser reading /storage/emulated/0/John Smith/Zelda.z64\nsecond line", listOf("RAUser")))
        assertEquals("reason 13: open <removed>", said("open roms/Zelda.z64"))
        assertTrue(said("x".repeat(900)).length <= 111)
    }

    @Test fun exitDetailTravelsInTheExcerptOnly() {
        val md5 = "9feee5da895fb2e115bb15d1c4a9f906"
        fun sent(log: String?, ended: String, detail: String?) = org.json.JSONObject().put("md5", md5).also { o ->
            log?.let { o.put("log", it) }; ReportSender.recordEnd(o, ended, 5000L, detail) }.let { ReportJson.session(it, null)!! }
        val x = sent("last line", "gone", "reason 13: o-stop(40)")
        assertFalse(x.has("exitDetail"))
        assertEquals("[Android exit history: unclassified exit, last recorded in background: no]\n[Android's exit record: reason 13: o-stop(40)]\nlast line",
            ReportJson.unpackLog(x.getString("log")))
        assertTrue(ReportJson.unpackLog(sent(null, "gone", "reason 13: o-stop(40)").getString("log")).contains("o-stop(40)"))
        assertFalse(sent(null, "gone", null).has("log"))
        assertFalse(sent(null, "closed", null).has("log"))
        assertEquals(ReportJson.MAX_RAW_LOG, ReportJson.unpackLog(sent("x".repeat(ReportJson.MAX_RAW_LOG), "gone", "reason 13: y").getString("log")).length)
    }
}
