package com.joeysretro.joey64.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** Failed starts for reports (Joey 2026-11-30): what's sent, as the server takes it (validate.js "startfail"). */
class StartFailRecordsTest {
    private val md5 = "0123456789ABCDEF0123456789ABCDEF"

    @Test fun sendsIdHeaderWhyFormatAndLogNeverTheTime() {
        val e = ReportJson.startFailEvent(StartFailRecords.record(md5.lowercase(), "refused", "z64", "11-30 19:35:04"), "NSME", "core: refused")!!
        assertEquals("startfail", e.getString("type"))
        assertEquals(md5.lowercase(), e.getString("md5"))
        assertEquals("refused", e.getString("why"))
        assertEquals("z64", e.getString("format"))
        assertEquals("NSME", e.getString("header"))
        assertEquals("core: refused", e.getString("log"))
        assertFalse(e.has("until"))
    }

    @Test fun badRecordsAreDropped() {
        assertNull(ReportJson.startFailEvent(StartFailRecords.record("x", "refused", null), null, null))
        assertNull(ReportJson.startFailEvent(StartFailRecords.record(md5.lowercase(), "crashed", null), null, null))
        val e = ReportJson.startFailEvent(StartFailRecords.record(md5.lowercase(), "stopped", null), "bad header!", null)!!
        assertFalse(e.has("header")); assertFalse(e.has("format")); assertFalse(e.has("log"))
    }

    @Test fun formatFromTheFileName() {
        assertEquals("z64", StartFailRecords.format("Super Mario 64 - Shining Stars.Z64"))
        assertEquals("7z", StartFailRecords.format("hack.7z"))
        assertNull(StartFailRecords.format("hack.rar"))
        assertNull(StartFailRecords.format(null))
        assertEquals(1234, StartFailRecords.pidOf(File("1764540000000-1234.json")))
    }

    @Test fun theExcerptEndsAtTheFailure() {
        val lines = listOf(
            "11-30 19:35:01.100 1 1 I Joey64: loading", "  a stack line", "11-30 19:35:04.900 1 1 E Joey64: the game didn't start",
            "11-30 19:35:05.000 1 1 I Joey64Input: resume", "11-30 19:40:00.000 1 1 I Joey64: library",
        )
        assertEquals(lines.take(3), ReportSender.until(lines, "11-30 19:35:04"))
        assertEquals(lines, ReportSender.until(lines, null))
        assertEquals(lines, ReportSender.until(lines, "11-30 23:00:00"))
    }
}
