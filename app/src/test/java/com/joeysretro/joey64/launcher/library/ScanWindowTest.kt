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

    @Test fun stalledBeforeFirstCompletionKeepsOneUpdatePerMinute() {
        var now = 5000L
        val window = LibraryScanner.ScanWindow(now)
        val updates = mutableListOf<Long>()
        var reads = 0
        val future = object : java.util.concurrent.FutureTask<Unit>({ Unit }) {
            override fun get() { /* the worker eventually completed */ }
            override fun get(timeout: Long, unit: TimeUnit) {
                if (++reads <= 3) {
                    now += unit.toMillis(timeout)
                    throw java.util.concurrent.TimeoutException()
                }
            }
        }
        window.await(future, { now }, { true }) { updates.add(now) }
        assertEquals(listOf(125000L, 185000L, 245000L), updates)
        window.progress(now) { error("same minute") }
    }

    @Test fun cancelledOrClosedWaitDoesNotKeepARecord() {
        for (close in listOf(true, false)) {
            val window = LibraryScanner.ScanWindow(0)
            var active = true
            var now = 0L
            val future = object : java.util.concurrent.FutureTask<Unit>({ Unit }) {
                override fun get() {}
                override fun get(timeout: Long, unit: TimeUnit) {
                    check(now == 0L)
                    now += unit.toMillis(timeout)
                    if (close) window.close() else active = false
                    throw java.util.concurrent.TimeoutException()
                }
            }
            window.await(future, { now }, { active }) { error("closed or cancelled") }
        }
    }

    @Test fun completedAndFailedWorkersAreNeverSwallowed() {
        val window = LibraryScanner.ScanWindow(0)
        val complete = java.util.concurrent.FutureTask<Unit> { Unit }.apply { run() }
        window.await(complete, { error("no clock") }, { true }) { error("already complete") }
        val failed = java.util.concurrent.FutureTask<Unit> { error("test failure") }.apply { run() }
        try {
            window.await(failed, { 0L }, { true }) { error("failed") }
            error("failure lost")
        } catch (e: java.util.concurrent.ExecutionException) {
            assertEquals("test failure", e.cause?.message)
        }
    }

    @Test fun workerProgressAndTimedWaitShareOneWindow() {
        val window = LibraryScanner.ScanWindow(0)
        val records = mutableListOf<Long>()
        var now = 120000L
        window.progress(now) { records.add(now) }
        val worker = object : java.util.concurrent.FutureTask<Unit>({ Unit }) {
            override fun get(timeout: Long, unit: TimeUnit) {
                if (now == 120000L) {
                    assertEquals(60000L, unit.toMillis(timeout))
                    now += 60000L
                    window.progress(now) { records.add(now) }
                    throw java.util.concurrent.TimeoutException()
                }
            }
        }
        window.await(worker, { now }, { true }) { error("duplicate") }
        assertEquals(listOf(120000L, 180000L), records)
    }

    @Test fun diagnosticFailureDoesNotAbortTheRead() {
        val window = LibraryScanner.ScanWindow(0)
        var now = 0L
        var completed = false
        val worker = object : java.util.concurrent.FutureTask<Unit>({ Unit }) {
            override fun get(timeout: Long, unit: TimeUnit) {
                if (now == 0L) {
                    now += unit.toMillis(timeout)
                    throw java.util.concurrent.TimeoutException()
                }
                completed = true
            }
        }
        window.await(worker, { now }, { true }) { throw java.io.IOException("storage unavailable") }
        assertTrue(completed)
    }
}
