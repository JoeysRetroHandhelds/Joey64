package com.joeysretro.joey64.launcher.update

import org.junit.Assert.assertEquals
import org.junit.Test

class AppUpdatesRetryTest {
    @Test fun unreadableRepliesLeaveTheLastSuccessAndFailureStreakAlone() {
        var successes = 0
        var failures = 0
        for ((body, testing) in listOf("{" to false, "[" to true, "[]" to false, "{}" to true)) {
            try {
                AppUpdates.checkedRelease(body, "0.2.17", testing) { successes++; failures = 0 }
                org.junit.Assert.fail("invalid feed accepted")
            } catch (_: org.json.JSONException) {
                failures++
            }
        }
        assertEquals(0, successes)
        assertEquals(8L * 60_000, AppUpdates.retryWait(failures))
    }

    @Test fun validChecksRecordSuccessWithAndWithoutAnOffer() {
        val body = """{"assets":[{"name":"Joey64-0.2.18.apk","browser_download_url":"https://example.test/app.apk"}]}"""
        var checks = 0
        assertEquals(null, AppUpdates.checkedRelease(body, "0.2.18", false) { checks++ })
        assertEquals("0.2.18", AppUpdates.checkedRelease("[$body]", "0.2.17", true) { checks++ }?.version)
        assertEquals(2, checks)
    }

    @Test fun waitDoublesThenStaysAtFifteenMinutes() {
        val minutes = (1..8).map { AppUpdates.retryWait(it) / 60_000L }
        assertEquals(listOf(1L, 2L, 4L, 8L, 15L, 15L, 15L, 15L), minutes)
    }
}
