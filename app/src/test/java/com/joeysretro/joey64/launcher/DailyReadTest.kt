package com.joeysretro.joey64.launcher

import com.joeysretro.joey64.launcher.library.LibraryArrange
import com.joeysretro.joey64.launcher.library.LookFor
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class DailyReadTest {
    @Test fun interruptionBeforeCompletionLeavesTodayEligible() = runBlocking {
        var day = 9L
        val entered = CompletableDeferred<Unit>()
        val job = launch {
            LibraryReads.runScan(10L, { day = it }) {
                entered.complete(Unit)
                awaitCancellation()
            }
        }
        entered.await()
        assertEquals(9L, day)
        job.cancelAndJoin()
        assertTrue(LibraryArrange.lookNow(LookFor.Daily, day, 10L))
    }

    @Test fun failedScanCanRetryThenSuppressesOnlyItsOwnDay() = runBlocking {
        var day = 9L
        var writes = 0
        val record: suspend (Long) -> Unit = { day = it; writes++ }
        try {
            LibraryReads.runScan(10L, record) { throw java.io.IOException("unavailable") }
            fail("expected scan failure")
        } catch (_: java.io.IOException) { }
        assertEquals(0, writes)
        assertTrue(LibraryArrange.lookNow(LookFor.Daily, day, 10L))
        LibraryReads.runScan(10L, record) { assertEquals(0, writes) }
        assertEquals(1, writes)
        assertFalse(LibraryArrange.lookNow(LookFor.Daily, day, 10L))
        assertTrue(LibraryArrange.lookNow(LookFor.Daily, day, 11L))
    }

    @Test fun manualAndEveryLaunchReadsDoNotMoveDailyMarker() = runBlocking {
        var reads = 0
        LibraryReads.runScan(null, { fail("unexpected marker") }) { reads++ }
        assertEquals(1, reads)
    }
}
