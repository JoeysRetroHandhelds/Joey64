package com.joeysretro.joey64.reports

import com.joeysretro.joey64.LogFiles
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.GZIPInputStream

class ProblemReportsTest {
    // Off until the reports server takes a problem: no build type has the pause menu's row, and nothing else names it.
    @Test fun aReleaseHasNoReportAProblem() {
        assertFalse(ProblemReports.OFFERED)
        assertFalse("a game that could be reported", ProblemReports.canReport(true, "9feee5da895fb2e115bb15d1c4a9f906"))
        val main = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.associateWith { it.readText() }
        assertTrue(main.size > 100)
        // The row, its pop-up and the answer after Send are reached through the row alone; Always shown asks OFFERED itself.
        assertEquals(setOf("PauseScreens.kt", "ReportProblem.kt", "MainActivity.kt", "OnScreenTab.kt"),
            main.filter { "R.string.pause_report" in it.value }.keys.map { it.name }.toSet())
        val pause = main.entries.first { it.key.name == "PauseScreens.kt" }.value
        assertTrue(Regex("""if \(androidx\.compose\.runtime\.remember\(screen\) \{ actions\.canReport }\)\s+JoeyOption\(stringResource\(R\.string\.pause_report\)""").containsMatchIn(pause))
        assertTrue("if (com.joeysretro.joey64.reports.ProblemReports.OFFERED) w(R.string.pause_report" in main.entries.first { it.key.name == "OnScreenTab.kt" }.value)
        // Neither Settings search nor What's sent says it.
        assertFalse("pause_report" in main.entries.first { it.key.name == "SettingsSearch.kt" }.value)
        for (d in listOf("values", "values-zh-rCN", "values-zh-rTW")) {
            val lines = File("src/main/res/$d/strings.xml").readLines()
            val name = lines.first { "name=\"pause_report\"" in it }.substringAfter('>').substringBefore('<')
            val sent = lines.filter { "name=\"reports_" in it }
            assertTrue(d, sent.size > 5); assertFalse(d, sent.any { name in it })
        }
    }

    // A day's report has none of a problem's own fields.
    @Test fun aNormalReportHasNoProblemFields() {
        val src = File("src/main/java/com/joeysretro/joey64/reports/ReportSender.kt").readText()
        assertFalse("ProblemReports" in src)
        assertFalse("/v1/problem" in src)
    }

    @get:Rule val tmp = TemporaryFolder()
    private val md5 = "9feee5da895fb2e115bb15d1c4a9f906"
    private val device = ReportJson.Device("AYN", "Thor", "SM8650", "Adreno 750", "x", 34, board = "pineapple", hardware = "qcom")
    private fun games(keep: List<String>, hide: List<String>) = ProblemReports.GameNames(keep, hide)

    @Test fun `the facts are what the server takes, and no more`() {
        val o = ProblemReports.facts(ProblemReports.What.Slow, "0.2.19", "main a457ebbb", device, md5.uppercase(), "NMQE", "Paper\nMario (USA)", "parallel", 1.5, "system",
            JSONObject().put("video.resolution", "1.5"))!!
        assertEquals(setOf("format", "id", "what", "app", "core", "device", "md5", "header", "title", "renderer", "scale", "driverId", "settings"), o.keys().asSequence().toSet())
        assertEquals("slow", o.getString("what")); assertEquals(md5, o.getString("md5")); assertEquals("Paper Mario (USA)", o.getString("title"))
        assertEquals(1.5, o.getDouble("scale"), 0.0); assertTrue(o.getString("id").matches(Regex("[0-9a-f]{32}")))
        assertNull(ProblemReports.facts(ProblemReports.What.Slow, "1", null, device, null, null, null, null, 1, null, JSONObject()))
    }

    @Test fun `the player's own names stay out of the settings and the log`() {
        val o = ReportJson.settings(JSONObject().put("video.shader", "slang:Some One/Other Title/retro.slangp").put("video.sides_ra", "raov:Some One/frame.cfg")
            .put("video.sides_ra_other", "blur").put("video.overlay_image", "holiday.png").put("video.sides_image", "")
            .put("video.resolution", "ntsc+crt_heavy").put("audio.volume", 80))
        assertEquals("slang:own", o.getString("video.shader")); assertEquals("raov:own", o.getString("video.sides_ra")); assertEquals("own", o.getString("video.overlay_image"))
        assertEquals("blur", o.getString("video.sides_ra_other")); assertEquals("ntsc+crt_heavy", o.getString("video.resolution")); assertEquals(80, o.getInt("audio.volume"))
        assertEquals("preset:own", ReportJson.kind("video.shader", "preset:My look")); assertEquals("match:own", ReportJson.kind("video.sides_ra", "match:Some One"))
        val pack = "slang:RetroArch pack 1234abcd/crt/crt-geom.slangp"
        assertEquals(pack, ReportJson.kind("video.shader", pack))
        val v = tmp.newFolder("video")
        for (f in listOf("slang/Some One/Other Title/retro glow.slangp", "slang/Some One/shader.slangp", "slang/RetroArch pack 1/crt-geom.slangp", "overlays/Bezels of mine/frame.cfg")) File(v, f).apply { parentFile!!.mkdirs(); writeText("x") }
        assertEquals("shader: slang:own takes the source size", ProblemReports.ownValues("shader: slang:Lee/a b.slangp takes the source size"))
        assertEquals("shader: slang:own takes the source size", ProblemReports.ownValues("shader: slang:retro.cfg/Lee/a.slangp takes the source size"))
        assertEquals("shader: slang:own takes the source size", ProblemReports.ownValues("shader: slang:retro.cfg/Lee.SLANGP takes the source size"))
        assertEquals("shader: $pack on", ProblemReports.ownValues("shader: $pack on"))
        assertEquals("next shader hotkey: preset:own", ProblemReports.ownValues("next shader hotkey: preset:Lee's for this play"))
        assertEquals("I x: RetroArch overlay own: own, game at the middle", ProblemReports.ownValues("I x: RetroArch overlay Lee: Lee.png, game at the middle"))
        val g = games(emptyList(), ProblemReports.ownFiles(v))
        assertEquals("shader: slang:<another game>/<another game>/<another game>.slangp", g.clean("shader: slang:Some One/Other Title/retro glow.slangp"))
        assertEquals("RetroArch overlay frame from <another game>, crt-geom", g.clean("RetroArch overlay frame from bezels of mine, crt-geom"))
    }

    @Test fun `a file error keeps the problem, and it isn't sent twice`() {
        val item = tmp.newFolder("item"); val f = File(item, "item.json")
        f.writeText(JSONObject().put("facts", JSONObject()).put("tries", 0).put("next", 0L).toString())
        var posts = 0
        assertEquals(ProblemReports.Outcome.Later, ProblemReports.send(item, dueOnly = true) { posts++; 503 to 86_400L })
        assertNull("not due again", ProblemReports.send(item, dueOnly = true) { posts++; 204 to null })
        assertEquals(1, posts)
        assertTrue(f.delete() && f.mkdir()) // there, and can't be read
        assertEquals(ProblemReports.Outcome.Later, ProblemReports.send(item) { posts++; 204 to null })
        assertTrue(item.isDirectory); assertEquals(1, posts)
        assertTrue(f.delete()); f.writeText("{}")
        assertEquals(ProblemReports.Outcome.Sent, ProblemReports.send(item) { 409 to null }); assertFalse(item.exists())
        assertEquals("the other one sent it", ProblemReports.Outcome.Sent, ProblemReports.send(item) { error("no") })
    }

    @Test fun `a server without the route yet keeps it, however many tries`() {
        val item = tmp.newFolder("early"); val f = File(item, "item.json")
        f.writeText(JSONObject().put("facts", JSONObject()).put("tries", 0).put("next", 0L).toString())
        repeat(40) {
            assertEquals(ProblemReports.Outcome.Later, ProblemReports.send(item) { 404 to null })
            assertEquals(ProblemReports.Outcome.Offline, ProblemReports.send(item) { -1 to null })
        }
        assertEquals(80, JSONObject(f.readText()).getInt("tries"))
        assertTrue("waits a day at most", JSONObject(f.readText()).getLong("next") - System.currentTimeMillis() <= 86_400_000L)
        assertEquals(ProblemReports.Outcome.Refused, ProblemReports.send(item) { 400 to null }); assertFalse(item.exists())
    }

    @Test fun `other games go from a line, this one stays`() {
        val g = games(listOf("Mario Kart 64 (USA)"), listOf("Mario Kart 64 (USA) Hooting Time", "Paper Mario (USA)", "F-1"))
        assertEquals("cover: <another game> and mario kart 64 (usa).srm", g.clean("cover: paper mario (USA) and mario kart 64 (usa).srm"))
        assertEquals("run <another game>.z64 F-1", g.clean("run Mario Kart 64 (USA) Hooting Time.z64 F-1"))
        assertEquals("xPaper Mario (USA)", g.clean("xPaper Mario (USA)"))
        assertEquals("", g.clean(""))
        assertEquals("\u0130 <another game>", g.clean("\u0130 Paper Mario (USA)"))
    }

    private fun write(app: String, header: Int, from: Int, sys: String = "", sysFrom: Int = 0): String {
        val a = File(tmp.root, "a.log").apply { writeText(app) }
        val s = File(tmp.root, "s.log").apply { writeText(sys) }
        val out = File(tmp.root, "log.gz")
        ProblemReports.writeLog(LogFiles.Play(a, header.toLong(), from.toLong(), s, sysFrom.toLong()), out, listOf("joeyplayer"), games(listOf("This Game"), listOf("That Game")))
        assertTrue(out.length() <= ProblemReports.MAX_LOG)
        return GZIPInputStream(out.inputStream()).bufferedReader().readText()
    }

    @Test fun `the log is the header and this play, cleaned`() {
        val head = "device: Thor\n"; val before = "played Secret Game before\n"
        val t = write(head + before + "This Game started by joeyplayer from /storage/emulated/0/x/This Game.z64\nThat Game waits\n", head.length, head.length + before.length, "old\nnew\n", 4)
        assertTrue(t, t.startsWith("device: Thor\nThis Game started by <player> from <path>"))
        assertTrue(t.contains("<another game> waits")); assertTrue(t.contains("new"))
        for (no in listOf("Secret", "That Game", "joeyplayer", "/storage", "old")) assertFalse(no, t.contains(no))
    }

    @Test fun `a log too big to send keeps its start and end`() {
        val r = java.util.Random(1)
        val sb = StringBuilder("first line\n")
        while (sb.length < 24 shl 20) { for (i in 0 until 8) sb.append(java.lang.Long.toString(r.nextLong(), 36)); sb.append('\n') }
        sb.append("last line\n")
        val t = write(sb.toString(), 0, 0)
        assertTrue(t.startsWith("first line")); assertTrue(t.contains("last line")); assertTrue(t.contains("left out here"))
        val whole = sb.lines().toHashSet()
        assertEquals("no line is cut in two", emptyList<String>(), t.lines().filter { it.isNotEmpty() && !it.startsWith("=====") && !it.contains("left out here") && it !in whole })
    }

    @Test fun `the outbox keeps the newest five, a month at most`() {
        val now = 100L * 86_400_000L
        fun item(at: Long, name: String = "$at-id") = File(tmp.root, name).apply { mkdirs(); File(this, "item.json").writeText("{}") }
        val old = item(now - 31L * 86_400_000L)
        val kept = (1..6).map { item(now - it) }
        val half = item(0, "${now - 7_200_000L}-id.part"); val making = item(0, "${now - 1000}-id.part")
        ProblemReports.tidy(tmp.root, now)
        assertFalse(old.exists()); assertFalse(half.exists()); assertTrue(making.exists())
        assertEquals(listOf(true, true, true, true, true, false), kept.map { it.exists() })
    }
}
