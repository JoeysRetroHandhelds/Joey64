package com.joeysretro.joey64.reports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExitHistoryApiTest {
    @Test fun androidTenReadsNoExitHistory() {
        var read = false
        val got = ReportSender.fromApi30(29) { read = true; listOf("exit") }
        assertFalse("exit history must not be read below API 30", read)
        assertTrue(got.isEmpty())
    }

    @Test fun androidElevenAndUpReadIt() {
        for (sdk in listOf(30, 34, 36)) {
            var read = false
            val got = ReportSender.fromApi30(sdk) { read = true; listOf("exit") }
            assertTrue(read)
            assertEquals(listOf("exit"), got)
        }
    }
}
