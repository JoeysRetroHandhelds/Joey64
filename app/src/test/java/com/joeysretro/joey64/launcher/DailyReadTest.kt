package com.joeysretro.joey64.launcher

import com.joeysretro.joey64.launcher.library.LibraryArrange
import com.joeysretro.joey64.launcher.library.LookFor
import kotlinx.coroutines.*
import com.joeysretro.joey64.launcher.library.LibraryScanner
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
        LibraryReads.runScan(10L, record) { assertEquals(0, writes); result() }
        assertEquals(1, writes)
        assertFalse(LibraryArrange.lookNow(LookFor.Daily, day, 10L))
        assertTrue(LibraryArrange.lookNow(LookFor.Daily, day, 11L))
    }

    @Test fun manualAndEveryLaunchReadsDoNotMoveDailyMarker() = runBlocking {
        var reads = 0
        LibraryReads.runScan(null, { fail("unexpected marker") }) { reads++; result() }
        assertEquals(1, reads)
    }

    private fun result(skipped: Int = 0, failed: Int = 0) = LibraryScanner.Result(
        folders = 2, foldersSkipped = skipped, files = failed, read = 0, notRoms = 0, unchanged = 0,
        gone = 0, threads = 1, failed = failed, games = 0, listMillis = 0, readMillis = 0,
    )

    @Test fun noAccessibleFoldersLeavesTodayEligible() = runBlocking {
        var day = 9L
        LibraryReads.runScan(10L, { day = it }) { result(skipped = 2) }
        assertTrue(LibraryArrange.lookNow(LookFor.Daily, day, 10L))
        LibraryReads.runScan(10L, { day = it }) { result() }
        assertFalse(LibraryArrange.lookNow(LookFor.Daily, day, 10L))
    }

    @Test fun partialReadAndFailedFileDoNotRepeatAnEntireLibrary() = runBlocking {
        val written = mutableListOf<Long>()
        LibraryReads.runScan(10L, { written.add(it) }) { result(skipped = 1) }
        LibraryReads.runScan(11L, { written.add(it) }) { result(failed = 1) }
        assertEquals(listOf(10L, 11L), written)
    }

    @Test fun markerWriteFailureAllowsNextLaunchToTryAgain() = runBlocking {
        var scans = 0
        try {
            LibraryReads.runScan(10L, { throw java.io.IOException("marker") }) { scans++; result() }
            fail("expected marker failure")
        } catch (e: java.io.IOException) { assertEquals("marker", e.message) }
        var day = 9L
        LibraryReads.runScan(10L, { day = it }) { scans++; result() }
        assertEquals(2, scans)
        assertEquals(10L, day)
    }
}
