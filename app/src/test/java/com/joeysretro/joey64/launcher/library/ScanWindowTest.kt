package com.joeysretro.joey64.launcher.library

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanWindowTest {
    @Test fun lateWorkerCannotReplaceFailure() {
        val pool = Executors.newFixedThreadPool(2)
        val ready = CountDownLatch(1)
        val resume = CountDownLatch(1)
        val window = LibraryScanner.ScanWindow(0)
        var record = ""
        try {
            val first = pool.submit { error("fixture") }
            val late = pool.submit {
                ready.countDown()
                resume.await()
                window.progress(121000) { record = "running" }
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            try {
                first.get(5, TimeUnit.SECONDS)
                error("expected worker failure")
            } catch (_: java.util.concurrent.ExecutionException) {
                window.close()
                record = "failed"
            }
            pool.shutdown()
            resume.countDown()
            late.get(5, TimeUnit.SECONDS)
            assertEquals("failed", record)
        } finally {
            resume.countDown()
            pool.shutdownNow()
        }
    }

    @Test fun normalProgressRespectsIntervalsAndCancellation() {
        val sent = mutableListOf<Long>()
        val window = LibraryScanner.ScanWindow(1000)
        fun step(at: Long) = window.progress(at) { sent.add(at) }
        step(120999)
        step(121000)
        step(180999)
        step(181000)
        window.close()
        step(241000)
        assertEquals(listOf(121000L, 181000L), sent)
    }
}
