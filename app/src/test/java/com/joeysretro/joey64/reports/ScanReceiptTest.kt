package com.joeysretro.joey64.reports

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ScanReceiptTest {
    @get:Rule val tmp = TemporaryFolder()
    private val pending by lazy { tmp.newFile("library.json") }
    private val sent by lazy { tmp.newFile("library-sent.txt") }

    private fun scan(outcome: String, done: Int) = LibraryRecords.partial(
        1, 0, 50, 0, 0, 0, LibraryRecords.ScanTime(outcome, done, done, 50, 125000, 2)
    ).toString()

    private fun replaceDuringSend(code: Int, outcome: String) {
        pending.writeText(scan("running", 1))
        val posting = LibraryRecords.Pending(pending.readText())
        val next = scan(outcome, 2)
        pending.writeText(next)
        LibraryRecords.finish(pending, sent, posting, code)
        assertTrue(pending.isFile)
        assertEquals(next, pending.readText())
        val event = ReportJson.libraryEvent(LibraryRecords.Pending(pending.readText()).record)!!
        assertEquals(outcome, event.getString("outcome"))
        assertEquals(2, event.getInt("done"))
    }

    @Test fun acceptedProgressPreservesFailure() = replaceDuringSend(204, "failed")
    @Test fun rejectedProgressPreservesCompletion() = replaceDuringSend(400, "done")
    @Test fun tooLargePreservesFurtherProgress() = replaceDuringSend(413, "running")

    @Test fun matchingAcceptanceRecordsExactKey() {
        val raw = " " + scan("running", 1)
        pending.writeText(raw)
        LibraryRecords.finish(pending, sent, LibraryRecords.Pending(raw), 204)
        assertFalse(pending.exists())
        assertEquals(raw, sent.readText())
    }

    @Test fun matchingRejectionPreservesLastSuccess() {
        sent.writeText("previous")
        for (code in listOf(400, 413)) {
            pending.writeText(scan("running", 1))
            LibraryRecords.finish(pending, sent, LibraryRecords.Pending(pending.readText()), code)
            assertFalse(pending.exists())
            assertEquals("previous", sent.readText())
        }
    }

    @Test fun transientFailureKeepsSnapshot() {
        val raw = scan("running", 1)
        pending.writeText(raw)
        sent.writeText("previous")
        LibraryRecords.finish(pending, sent, LibraryRecords.Pending(raw), 503)
        assertEquals(raw, pending.readText())
        assertEquals("previous", sent.readText())
    }

    @Test fun clearedQueueStaysEmptyAfterLateSuccess() {
        val snapshot = LibraryRecords.Pending(scan("running", 1))
        pending.delete()
        sent.delete()
        LibraryRecords.finish(pending, sent, snapshot, 204)
        assertFalse(sent.exists())
    }
    @Test fun queuedFailureSurvivesOldReplyAndRemainsNamelessOnRetry() {
        for (code in listOf(204, 400, 413)) {
            pending.writeText(scan("running", 1))
            val posting = LibraryRecords.Pending(pending.readText())
            val old = org.json.JSONObject(scan("failed", 2))
                .put("error", "IOException: open failed: EXAMPLE.z64")
                .put("names", org.json.JSONObject()
                    .put("failed", org.json.JSONArray(listOf("[read: IOException EXAMPLE] EXAMPLE.z64")))
                    .put("dirs", org.json.JSONArray(listOf("EXAMPLE"))))
            pending.writeText(old.toString())
            LibraryRecords.finish(pending, sent, posting, code)
            val retry = LibraryRecords.Pending(pending.readText())
            val wire = ReportJson.libraryEvent(retry.record)!!
            assertEquals("failed", wire.getString("outcome"))
            assertEquals(2, wire.getInt("done"))
            assertFalse(wire.toString().contains("EXAMPLE"))
            assertTrue(wire.toString().contains(".z64"))
            LibraryRecords.finish(pending, sent, retry, 204)
            assertFalse(pending.exists())
        }
    }
}
