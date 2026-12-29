package com.joeysretro.joey64.reports

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ReportDeliveryTest {
    @get:Rule val tmp = TemporaryFolder()
    private val root get() = tmp.root
    private val logs get() = File(root, "logs")
    private val sessions get() = File(root, "pending")
    private val crashes get() = File(root, "crashes")
    private fun id(i: Int) = i.toString(16).padStart(32, '0')

    private fun session(i: Int, once: Boolean = false) {
        val row = JSONObject().put("eventId", id(i)).put("md5", id(900)).put("gpu", "synthetic")
            .put("driver", "driver" + i).put("onceOnly", once).put("logId", id(i))
            .put("seconds", 60).put("frames", 3600).put("ended", if (i == 1) "anr" else "quit")
        ReportFiles.write(File(sessions, "$i.json"), row.toString())
        ReportFiles.write(File(logs, id(i) + ".wait.gz"), "synthetic")
    }

    private fun crash(i: Int) {
        val event = ReportJson.crash(id(900), "host", "not responding (ANR)")
            .put("eventId", id(i)).put("diagnostics", JSONObject().put("kind", "anr").put("exit", "anr"))
        if (i == 101) event.put("sessionId", id(1))
        CrashEvidence.stage(crashes, event)
    }

    private fun deliver(once: Boolean = false, allowed: () -> Boolean = { true },
                        reserve: () -> Boolean = { true },
                        sender: (String) -> ReportSender.Response) = ReportSender.deliver(
        root, once, CrashEvidence.pending(sessions), emptyMap(),
        "3f2b8c1e-9a4d-4e6f-8b2a-1c3d5e7f9a0b", "0.2.16", null,
        if (once) ReportSender.Extras(library = LibraryRecords.Pending("{}") to JSONObject().put("type", "library"),
            covers = listOf(JSONObject().put("type", "nocover") to "blocked")) else ReportSender.Extras(),
        { "" to "" }, { ReportJson.Device("synthetic", "local", null, it.first, it.second, 33) },
        allowed, sender, { _, _ -> error("Unexpected library event") }, {}, reserve
    )

    @Test fun refusedCrashDoesNotBlockSessionsOrOtherCrashes() {
        session(1)
        crash(101)
        crash(102)
        val sizes = mutableListOf<Int>()
        assertEquals(ReportSender.Outcome.Sent, deliver { body ->
            sizes.add(JSONObject(body).getJSONArray("events").length())
            ReportSender.Response(if (body.contains(id(101))) 400 else 204)
        })
        assertEquals(listOf(3, 1, 1, 1), sizes)
        assertTrue(File(root, "refused").listFiles()!!.single().readText().contains(id(101)))
        assertEquals(ReportSender.Outcome.NothingToSend, deliver { error("replayed") })
    }

    @Test fun isolationSurvivesExhaustedBudget() {
        repeat(3) { crash(101 + it) }
        var budget = 2
        assertEquals(ReportSender.Outcome.Failed, deliver(reserve = { budget-- > 0 }) {
            ReportSender.Response(400)
        })
        assertEquals(2, CrashEvidence.pending(crashes).size)
        assertEquals(ReportSender.Outcome.Sent, deliver {
            assertEquals(1, JSONObject(it).getJSONArray("events").length())
            ReportSender.Response(204)
        })
        assertFalse(File(root, "split-crashes").exists())
    }

    @Test fun dailyQuotaRequiresDurableReservation() {
        val saved = mutableListOf<Int>()
        for (n in 0..2) assertEquals(n < 2, CrashPosts.reserve("today", "today", n) { _, count -> saved.add(count) })
        assertTrue(CrashPosts.reserve("today", "yesterday", 2) { _, count -> saved.add(count) })
        assertEquals(listOf(1, 2, 1), saved)
        assertFalse(CrashPosts.reserve("today", null, 0) { _, _ -> false })
    }

    @Test fun unansweredAndRefusedQueuesHaveIndependentAgeAndCountLimits() {
        val now = 1_800_000_000_000L
        for (name in listOf("java", "refused")) {
            val dir = tmp.newFolder(name)
            fun add(i: Int, age: Long) = File(dir, "$i.json").apply {
                writeText("{}")
                assertTrue(setLastModified(now - age))
            }
            val expired = add(30, TimeUnit.DAYS.toMillis(30) + 1000)
            val boundary = add(31, TimeUnit.DAYS.toMillis(30))
            CrashPosts.trim(dir, now)
            assertFalse(expired.exists())
            assertTrue(boundary.exists())
            val newest = List(22) { add(it, it * 1000L) }
            CrashPosts.trim(dir, now)
            assertEquals(newest.take(20).toSet(), dir.listFiles()!!.toSet())
        }
    }

    @Test(timeout = 2000) fun handlerWaitsOnlyForAnotherThreadsActivePost() {
        CrashPosts.awaitExisting()
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val worker = kotlin.concurrent.thread {
            CrashPosts.posting {
                CrashPosts.awaitExisting()
                entered.countDown()
                release.await(3, TimeUnit.SECONDS)
            }
        }
        try {
            entered.await()
            val start = System.nanoTime()
            CrashPosts.awaitExisting(50)
            assertTrue(System.nanoTime() - start >= TimeUnit.MILLISECONDS.toNanos(40))
        } finally {
            release.countDown()
            worker.join()
        }
        CrashPosts.awaitExisting()
    }

    @Test fun revocationBetweenBatchesBlocksSecondRequest() {
        session(1)
        session(2)
        var enabled = true
        var sends = 0
        val outcome = deliver(allowed = { enabled }) {
            enabled = false
            sends++
            ReportSender.Response(204)
        }
        assertEquals(ReportSender.Outcome.Failed, outcome)
        assertEquals(1, sends)
        assertEquals("1.json", CrashEvidence.pending(sessions).single().first.name)
        assertTrue(File(logs, id(1) + ".wait.gz").exists())
    }

    @Test fun oneOffLogIsNotStarvedByUnrelatedLogs() {
        repeat(8) { ReportFiles.write(File(logs, id(it) + ".gz"), "other") }
        session(9, true)
        session(10)
        crash(99)
        assertEquals(ReportSender.Outcome.Sent, deliver(true) {
            val events = JSONObject(it).getJSONArray("events")
            assertEquals(1, events.length())
            assertEquals(id(9), events.getJSONObject(0).getString("eventId"))
            ReportSender.Response(204)
        })
        assertEquals(id(9) + ".once.gz", SessionLogs.ready(logs.listFiles()!!, true).single().name)
        assertEquals(1, CrashEvidence.pending(crashes).size)
        assertEquals("10.json", CrashEvidence.pending(sessions).single().first.name)
        assertEquals(ReportSender.Outcome.NothingToSend, deliver(true) { error("One-off leaked") })
    }

    @Test(timeout = 55000) fun actualHttpAndWorkerRetry() {
        assumeTrue("Opt in with the local Node 24 fixture", System.getenv("JOEY64_RETRY_SMOKE") == "1")
        val fixture = File("../server/reports/test/retry-loopback.js").canonicalFile
        check(fixture.isFile)
        val proc = ProcessBuilder("node", fixture.path).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        try {
            val input = proc.inputStream.bufferedReader()
            val port = input.readLine().toInt()
            val bodies = mutableListOf<String>()
            val counts = mutableListOf<String>()
            val send: (String) -> ReportSender.Response = { body ->
                bodies.add(body)
                val response = ReportSender.post("http://127.0.0.1:$port", "0.2.16", body)
                check(response.code > 0)
                counts.add(input.readLine())
                response
            }
            session(1)
            session(2)
            repeat(51) { crash(it + 101) }
            assertEquals(ReportSender.Outcome.Failed, deliver(sender = send))
            assertEquals(listOf("1,1,50,0", "2,1,50,0"), counts)
            assertEquals(1, CrashEvidence.pending(crashes).size)
            assertEquals("1.json", CrashEvidence.pending(sessions).single().first.name)
            assertTrue(File(logs, id(1) + ".wait.gz").exists())
            assertTrue(File(logs, id(2) + ".gz").exists())
            assertEquals(ReportSender.Outcome.Failed, deliver(sender = send))
            assertEquals("3,2,51,1", counts.last())
            assertEquals(1, CrashEvidence.pending(crashes).size)
            assertTrue(File(logs, id(1) + ".wait.gz").exists())
            assertEquals(ReportSender.Outcome.Sent, deliver(sender = send))
            assertEquals("4,2,51,1", counts.last())
            assertEquals(1, bodies.drop(1).distinct().size)
            assertTrue(CrashEvidence.pending(crashes).isEmpty())
            assertTrue(CrashEvidence.pending(sessions).isEmpty())
            assertTrue(File(logs, id(1) + ".gz").exists())
            session(3, true)
            session(4)
            crash(501)
            assertEquals(ReportSender.Outcome.Sent, deliver(true, sender = send))
            assertEquals("5,3,51,1", counts.last())
            assertEquals(id(3) + ".once.gz", SessionLogs.ready(logs.listFiles()!!, true).single().name)
            assertEquals(1, CrashEvidence.pending(crashes).size)
            assertEquals("4.json", CrashEvidence.pending(sessions).single().first.name)
            assertEquals(ReportSender.Outcome.NothingToSend, deliver(true, sender = send))
            assertEquals(5, bodies.size)
        } finally {
            proc.outputStream.close()
            if (!proc.waitFor(2, TimeUnit.SECONDS)) proc.destroyForcibly()
        }
    }
}
