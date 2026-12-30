package com.joeysretro.joey64.reports

import android.app.ApplicationExitInfo
import com.joeysretro.joey64.reports.CrashEvidence.Exit
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CrashEvidenceTest {
    @get:Rule val tmp = TemporaryFolder()
    private val game = "a".repeat(32)
    private val log = "20261216-102030-72"
    private val exit = Exit(72, "app", 1300, "crash", "crash", "java", summary = "java.lang.Error")
    private fun session() = JSONObject().put("pid", 72).put("process", "app").put("logName", log)
        .put("md5", game).put("eventId", "c".repeat(32)).put("startedAt", 1000L).put("observedAt", 1200L)

    @Test fun minifiedFrameKeepsItsRetraceLineButNotPrivateText() {
        val trace = """
            java.lang.IllegalArgumentException: secret save name
                at s4.y1.c(Unknown Source:86)
                at a.b.c(Unknown Source)
                at x.y.z(SourceFile:12)
                at x.y.z(Unknown Source:/private/game)
                at x.y.z(Unknown Source:12 extra)
        """.trimIndent()
        assertEquals(
            "java.lang.IllegalArgumentException\nat s4.y1.c(Unknown Source:86)\nat a.b.c(Unknown Source)\nat x.y.z(SourceFile:12)",
            CrashEvidence.javaStack(trace)
        )
    }

    @Test fun boundedUniqueExitOnly() {
        val o = session()
        val wrong = listOf(exit.copy(pid = 99), exit.copy(process = "app:restart"), exit.copy(at = 1199),
            exit.copy(at = 1501), exit.copy(logName = "different"))
        assertNull(CrashEvidence.match(o, wrong, 1500))
        assertEquals(exit, CrashEvidence.match(o, wrong + exit, 1500))
        assertNull(CrashEvidence.match(o, listOf(exit, exit.copy(at = 1400)), 1500))
        assertNull(CrashEvidence.match(o, listOf(exit), 1299))
        o.remove("startedAt")
        assertNull(CrashEvidence.match(o, listOf(exit), 1500))
    }

    @Test fun exactLogOnlyEvenIfPidWasReused() {
        val old = tmp.newFile("$log-app.log")
        tmp.newFile("20261217-102030-72-app.log")
        assertEquals(old, CrashEvidence.logFile(tmp.root, 72, log))
        assertNull(CrashEvidence.logFile(tmp.root, 72, log, "system"))
        assertNull(CrashEvidence.logFile(tmp.root, 71, log))
        assertNull(CrashEvidence.logFile(tmp.root, 72, "../$log"))
        old.delete()
        assertNull(CrashEvidence.logFile(tmp.root, 72, log))
    }

    @Test fun distinctReasonsAndNoFalseCrash() {
        for ((reason, category) in listOf(ApplicationExitInfo.REASON_EXIT_SELF to "self",
            ApplicationExitInfo.REASON_SIGNALED to "signal", ApplicationExitInfo.REASON_LOW_MEMORY to "memory",
            ApplicationExitInfo.REASON_USER_REQUESTED to "closed", ApplicationExitInfo.REASON_ANR to "anr", 999 to "unknown")) {
            assertEquals(category, ReportSender.category(reason))
            val o = session().put("bgSince", 1200L)
            CrashEvidence.resolve(o, Exit(72, "app", 64000, ReportSender.endedOf(reason), category))
            assertEquals(62L, o.getLong("bgSeconds"))
            assertNotEquals("crash", o.getString("ended"))
        }
    }

    @Test fun shortRestartIsKeptWithDriverAndReasonButRealHangWins() {
        for (kind in listOf("swapWatch", "trial", "settings")) for (hung in listOf(false, true)) {
            val dir = tmp.newFolder()
            val file = File(dir, "open")
            val pending = File(dir, "pending")
            val t = SessionTracker(file, pending, session().put("driverId", "turnip"))
            t.action("driver")
            assertTrue(file.exists())
            t.planned(kind, "swapchain")
            t.finish(if (hung) "stuck" else "next")
            t.writeOpen()
            assertFalse(file.exists())
            val o = CrashEvidence.pending(pending).single().second
            val sent = ReportJson.session(o, null)!!
            val d = sent.getJSONObject("diagnostics")
            assertEquals(kind, d.getString("restart"))
            assertEquals("swapchain", d.getString("reason"))
            assertEquals(if (hung) "stuck" else "planned", d.getString("exit"))
            assertEquals("turnip", sent.getString("driverId"))
            assertEquals(hung, ReportJson.wantsLog(o, false))
        }
    }

    @Test fun boundedContextAndWirePrivacy() {
        val t = SessionTracker(tmp.newFile(), tmp.newFolder(), session())
        t.pressure(15)
        t.background(1000)
        t.native(DoubleArray(14) { it.toDouble() }, 14)
        repeat(10) { t.sample(it.toDouble(), 450) }
        val o = t.event("crash")
        CrashEvidence.resolve(o, exit)
        val wire = ReportJson.session(o, null)!!
        val d = wire.getJSONObject("diagnostics")
        assertTrue(d.getBoolean("background"))
        assertEquals(6, d.getJSONArray("history").length())
        val row = d.getJSONArray("history").getJSONObject(0)
        assertEquals(4, row.getInt("frameMs"))
        assertEquals(13, row.getInt("gpuMs"))
        assertEquals(15, row.getInt("trim"))
        val crash = CrashEvidence.crash(CrashEvidence.eventId("install", exit), exit, o)
        assertEquals(wire.getString("eventId"), crash.getString("sessionId"))
        assertEquals(game, crash.getString("md5"))
        for (k in listOf("pid", "process", "startedAt", "logName", "observedAt", "bgSince")) {
            assertFalse(crash.has(k)); assertFalse(wire.has(k))
        }
    }

    @Test fun upgradeJavaStackWithoutPersonalText() {
        val f = tmp.newFile("java-crash-72.txt")
        f.writeText("thread Alice\njava.lang.IllegalStateException: content://secret/me MyGame.z64\n" +
            "  at app.Game.render(Game.kt:123)\nCaused by: java.io.IOException: /data/user/private")
        val o = CrashEvidence.stacks(tmp.root, 0).single().second
        assertEquals("java.lang.IllegalStateException\nat app.Game.render(Game.kt:123)\nCaused by: java.io.IOException", o.getString("stack"))
        assertTrue(CrashEvidence.near(o, 72, f.lastModified() + 500))
        assertFalse(CrashEvidence.near(o, 72, f.lastModified() + 61000))
        assertTrue(CrashEvidence.stacks(tmp.root, f.lastModified()).isEmpty())
        assertTrue(f.isFile)
    }

    @Test fun offlinePartialAckAndRepeatedDiscovery() {
        val dir = tmp.newFolder()
        val events = (1..4).map { n ->
            val x = exit.copy(at = 1300L + n)
            CrashEvidence.crash(CrashEvidence.eventId("install", x), x, session())
        }
        repeat(2) { events.forEach { CrashEvidence.stage(dir, it) } }
        val batch = CrashEvidence.pending(dir)
        assertEquals(4, batch.size)
        for (code in listOf(-1, 400, 413, 429, 500)) {
            CrashEvidence.acknowledge(batch, 2, code)
            assertEquals(4, CrashEvidence.pending(dir).size)
        }
        CrashEvidence.acknowledge(batch, 2, 204)
        val retry = CrashEvidence.pending(dir)
        assertEquals(batch.drop(2).map { it.first }.toSet(), retry.map { it.first }.toSet())
        assertTrue(retry.all { it.second.getString("summary") == "java.lang.Error" })
        CrashEvidence.acknowledge(retry, 2, 204)
        assertTrue(CrashEvidence.pending(dir).isEmpty())
    }

    @Test fun revokedConsentStopsQueuedWrites() {
        val file = File(tmp.root, "open")
        val dir = tmp.newFolder()
        val t = SessionTracker(file, dir, session()) { false }
        t.action("shader")
        t.finish("stuck")
        assertFalse(file.exists())
        assertTrue(CrashEvidence.pending(dir).isEmpty())
    }

    @Test fun upgradeRetryKeepsIdAndDelayedExitStaysVisible() {
        val f = tmp.newFile()
        val legacy = session().apply { remove("eventId") }
        CrashEvidence.identify(f, legacy)
        val retry = JSONObject(f.readText())
        CrashEvidence.identify(f, retry)
        assertEquals(legacy.getString("eventId"), retry.getString("eventId"))
        val file = File(tmp.root, "seen.json")
        val first = CrashEvidence.Seen(file, 20)
        val floor = first.mark((1..140).map { Exit(42, "app", it * 100L, "crash", "crash", "native") })
        val next = CrashEvidence.Seen(file, floor)
        assertFalse(next.fresh(42, 14000, "native"))
        assertTrue(next.fresh(42, 13999, "native"))
        assertFalse(next.fresh(42, 100, "native"))
        assertFalse(next.fresh(77, 20, "java"))
        assertFalse(next.fresh(42, 15000, null))
    }

    @Test fun logWindowStopsAtFailedStartAndDropsOversizeLines() {
        val lines = (1..20000).asSequence().map { "old " + it } +
            sequenceOf("x".repeat(65537) + "/data/local/tmp/private", "12-12 10:15:02 before", "12-12 10:15:03 after")
        val kept = ReportSender.recentLines(lines, "12-12 10:15:02")
        assertEquals(16000, kept.size)
        assertEquals("[oversize line]", kept[kept.lastIndex - 1])
        assertTrue(kept.last().endsWith("before"))
        assertFalse(ReportSender.scrub("/data/local/tmp/private").contains("private"))
    }

    @Test fun anrKeepsOnlyMatchingMainThreadAndNoPrivateTraceHeaders() {
        val trace = """
            ----- pid 91 at 2026-12-16 -----
            Cmd line: app:restart
            "main" prio=5 tid=1
              at app.Other.privateMethod(Other.kt:1)
            ----- end 91 -----
            ----- pid 72 at 2026-12-16 -----
            Cmd line: app
            Subject: /storage/emulated/0/private.z64
            "main" prio=5 tid=1 Waiting
              | sysTid=72
              at app.Game.render(Native Method)
              at app.Game.load(Game.kt:123)
              at app.Bad.leak(/data/user/private.kt:32)
            "Player Name" prio=5 tid=2
              at app.Other.privateMethod(Other.kt:1)
        """.trimIndent()
        assertEquals("at app.Game.render(Native Method)\nat app.Game.load(Game.kt:123)",
            CrashEvidence.anrStack(trace, 72, "app"))
        assertNull(CrashEvidence.anrStack(trace, 72, "app:restart"))
        assertNull(CrashEvidence.anrStack(trace, 42, "app"))
        assertNull(CrashEvidence.anrStack(trace.substringBefore("\"main\""), 72, "app"))
        assertNull(CrashEvidence.anrStack("", 72, "app"))
    }

    @Test fun anrEvidenceStaysDistinctOnBackgroundReplayAndMissingTrace() {
        val trace = "\"main\" tid=1\n" + " at app.Game.waitForFrame(Game.kt:9)\n".repeat(200)
        val stack = CrashEvidence.anrStack(trace, 72, "app")!!
        assertEquals(48, stack.lines().size)
        for (detail in listOf("", "\n" + stack)) {
            val x = exit.copy(ended = ReportSender.endedOf(ApplicationExitInfo.REASON_ANR),
                category = ReportSender.category(ApplicationExitInfo.REASON_ANR), kind = "anr",
                summary = "not responding (ANR)" + detail)
            val o = session().put("diagnostics", JSONObject().put("background", true).put("action", "recovery"))
            CrashEvidence.resolve(o, CrashEvidence.match(o, listOf(x), 1500))
            val id = CrashEvidence.eventId("install", x)
            assertNotEquals(id, CrashEvidence.eventId("install", exit))
            val event = CrashEvidence.crash(id, x, o)
            assertEquals("anr", ReportJson.session(o, null)!!.getString("ended"))
            assertEquals(o.getString("eventId"), event.getString("sessionId"))
            val d = event.getJSONObject("diagnostics")
            assertEquals("anr", d.getString("kind"))
            assertEquals("anr", d.getString("exit"))
            assertTrue(d.getBoolean("background") && d.getBoolean("exitMatched"))
            assertEquals("recovery", d.getString("action"))
            val dir = tmp.newFolder()
            CrashEvidence.stage(dir, event)
            CrashEvidence.acknowledge(CrashEvidence.pending(dir), 1, 503)
            CrashEvidence.stage(dir, event)
            assertEquals(id, CrashEvidence.pending(dir).single().second.getString("eventId"))
            CrashEvidence.acknowledge(CrashEvidence.pending(dir), 1, 204)
            assertTrue(CrashEvidence.pending(dir).isEmpty())
        }
    }
}
