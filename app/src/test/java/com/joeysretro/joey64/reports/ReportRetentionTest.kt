package com.joeysretro.joey64.reports

import com.joeysretro.joey64.LogFiles
import com.joeysretro.joey64.reports.ReportRetention.Consent
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReportRetentionTest {
    @get:Rule val tmp = TemporaryFolder()
    private val root get() = File(tmp.root, "reports")
    private val logs get() = File(tmp.root, "logs").apply { mkdirs() }
    private fun name(i: Int) = "20261220-1000" + i.toString().padStart(2, '0') + "-1000"
    private fun group(i: Int) = listOf("app.log", "system.log", "exit-1.txt").map { File(logs, name(i) + "-" + it) }
    private fun add(i: Int) = group(i).forEach { it.writeText("synthetic $i") }
    private fun crash(i: Int) = JSONObject().put("pid", 1000).put("logName", name(i)).put("ended", "crash")
    private fun record(i: Int, obj: JSONObject, folder: String = "pending") =
        File(root, "$folder/$i.json").apply { parentFile!!.mkdirs(); writeText(obj.toString()) }
    private fun names(consent: Consent = Consent.ALL) = ReportRetention.protectedNames(root, false) { consent }

    @Test fun rolloverProtectsOnlyExactGroupAndReleasesAfterStaging() {
        repeat(19, ::add)
        LogFiles.prune(logs) { throw AssertionError("unnecessary queue read") }
        val event = crash(0)
        record(0, event)
        for (i in 19..41) {
            add(i)
            LogFiles.prune(logs) { names() }
            assertEquals(19 * 3, logs.listFiles()!!.size)
            assertTrue(group(0).all { it.isFile })
            assertTrue(group(i).all { it.isFile })
        }
        assertTrue(group(1).none { it.exists() })
        record(0, event.put("log", "masked"))
        assertEquals(setOf(name(0)), names())
        record(0, event.put("logId", "a".repeat(32)))
        add(42)
        LogFiles.prune(logs) { names() }
        assertTrue(group(0).none { it.exists() })
        assertNull(CrashEvidence.logFile(logs, 1000, name(0)))
    }

    @Test fun consentAndRemoval() {
        val f = record(0, crash(0).put("onceOnly", true))
        record(1, crash(1))
        assertEquals(setOf(name(0)), names(Consent.ONCE))
        assertEquals(setOf(name(0), name(1)), names())
        assertTrue(names(Consent.OFF).isEmpty())
        var on = true
        assertTrue(ReportRetention.protectedNames(root, false) {
            if (on) { on = false; Consent.ALL } else Consent.OFF
        }.isEmpty())
        assertTrue(f.delete())
        assertTrue(names(Consent.ONCE).isEmpty())
        repeat(20, ::add)
        LogFiles.prune(logs) { names(Consent.OFF) }
        assertTrue(group(0).none { it.exists() })
    }

    @Test fun unresolvedOpenAndPlannedAndMalformed() {
        record(0, crash(0).put("ended", "quit"), "open")
        record(1, crash(1).put("finished", true).put("ended", "quit"), "open")
        record(2, crash(2).put("diagnostics", JSONObject().put("exit", "planned")))
        record(3, crash(3).put("pid", 999))
        record(4, crash(4).put("logName", "../" + name(4)))
        record(5, crash(5)).writeText("{")
        record(6, crash(6).put("pad", "x".repeat(65536)))
        record(7, crash(7).put("logName", ""))
        assertEquals(setOf(name(0)), names())
    }

    @Test fun tenProtectedAtMostLeaveRoomForRecentSessions() {
        repeat(25, ::add)
        repeat(15) { record(it, crash(it)) }
        LogFiles.prune(logs) { names() }
        add(25)
        assertEquals((5..14).toList() + (16..25).toList(), (0..25).filter { group(it).all(File::exists) })
    }

    @Test fun boundedReadAndNoNewFiles() {
        assertTrue(names().isEmpty())
        assertFalse(root.exists())
        repeat(45) { record(it, crash(it)) }
        assertEquals(32, names().size)
        repeat(45) { record(it, crash(it).put("pad", "x".repeat(60000))) }
        assertEquals(8, names().size)
        assertEquals(45, File(root, "pending").listFiles()!!.size)
    }

    @Test fun queueReadFailureFallsBackToNormalRotation() {
        repeat(20, ::add)
        LogFiles.prune(logs) { throw java.io.IOException("synthetic") }
        assertTrue(group(0).none { it.exists() })
        assertEquals(19 * 3, logs.listFiles()!!.size)
        assertTrue(File(root, "open").apply { parentFile!!.mkdirs(); writeText("not a directory") }.isFile)
        record(1, crash(1))
        assertEquals(setOf(name(1)), names())
    }

    @Test fun excerptOnlyDoesNotWaitForFullLogAndTestPolicyIsRespected() {
        val issue = crash(0).put("ended", "quit").put("steadyPlayIssue", true).put("seconds", 120)
        record(0, issue)
        assertEquals(setOf(name(0)), names())
        record(0, issue.put("log", "masked"))
        assertTrue(names().isEmpty())
        assertEquals(setOf(name(0)), ReportRetention.protectedNames(root, true) { Consent.ALL })
    }

    @Test fun sessionNamesRequireExactAsciiFieldsAndPositivePid() {
        for (pid in listOf(1, 777, Int.MAX_VALUE)) {
            val stamp = "20261220-120102-$pid"
            assertTrue(CrashEvidence.matchesSession(pid, stamp))
            for (bad in listOf("x$stamp", "$stamp-", stamp.replaceFirst('-', '_'), stamp.drop(1),
                stamp.replaceFirst("2", "٢"), stamp.replace("-$pid", "-0$pid"), stamp + "\n")) {
                assertFalse(bad, CrashEvidence.matchesSession(pid, bad))
            }
        }
        assertFalse(CrashEvidence.matchesSession(0, "20261220-120102-0"))
    }

    @Test fun groupingMatchesLegacyFieldsEvenForOddFileNames() {
        repeat(22, ::add)
        for (key in listOf("-a", "0", "0-x", "0-x-y", "0-x-y-", "0-x-y-more-parts", "z")) {
            File(logs, key).writeText("synthetic")
        }
        val before = logs.listFiles()!!.groupBy { it.name.split('-').take(3).joinToString("-") }
        val expected = before.toSortedMap().values.toList().takeLast(19).flatten().toSet()
        LogFiles.prune(logs) { emptySet() }
        assertEquals(expected, logs.listFiles()!!.toSet())
    }

    @Test fun longStringsDoNotChangeWhichSessionCanBeKept() {
        val text = "x".repeat(6000)
        val f = record(0, crash(0).put("detail", text))
        val initial = f.readText()
        assertTrue(ReportRetention.retentionText(initial).length < 200)
        assertEquals(setOf(name(0)), names())
        assertEquals(initial, f.readText())
        for (key in listOf("logName", "ended", "pid")) {
            record(0, crash(0).put(key, text))
            assertTrue(names().isEmpty())
        }
        record(0, crash(0).put("log", text).put("logId", text))
        assertTrue(names().isEmpty())
        record(0, crash(0).put("detail", "$text\"logName\":\""+name(1)))
        assertEquals(setOf(name(0)), names())
        for (bad in listOf(initial.dropLast(1), initial.dropLast(3), "{", initial.replace(text, "x".repeat(65536)))) {
            f.writeText(bad)
            assertTrue(names().isEmpty())
        }
    }

    @Test fun ambiguousTextAndNumericStringsUseOriginalValues() {
        val text = "x".repeat(5000)
        for (v in listOf("Infinity".padEnd(6000), "NaN".padEnd(6000), "1".repeat(6000), "0".repeat(5000)+"1000", "$text\\", "$text#", "$text'", "$text/", "$text\n", "$text\"")) {
            val json = JSONObject().put("pid", v).toString()
            assertEquals(json, ReportRetention.retentionText(json))
        }
        val longKey = JSONObject().put(text, true).toString()
        assertEquals(longKey, ReportRetention.retentionText(longKey))
        val many = crash(0).put("log",text).put("nested", JSONObject().put("body",text))
        val result = JSONObject(ReportRetention.retentionText(many.toString()))
        assertEquals(name(0),result.getString("logName"))
        assertTrue(result.has("log") && result.getJSONObject("nested").has("body"))
    }
}
