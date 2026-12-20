package com.joeysretro.joey64.launcher.library

import java.util.concurrent.*
import java.util.concurrent.atomic.*
import org.junit.Test
import org.junit.Assert.*

class ScanParallelTest {
    private val pool = Executors.newFixedThreadPool(4)
    private val release = CountDownLatch(1)
    private val ready = CountDownLatch(2)
    private val waiting = CountDownLatch(1)
    private val proceed = CountDownLatch(1)
    private val active = AtomicBoolean(true)
    private val consent = AtomicBoolean(true)
    private val writes = AtomicInteger()
    private val clock = AtomicLong(119980)
    private val window = LibraryScanner.ScanWindow(0) { active.get() }
    private val offered = CountDownLatch(1)
    private fun keep() { offered.countDown(); if (consent.get()) writes.incrementAndGet() }
    private fun read() = pool.submit {
        ready.countDown()
        check(release.await(5, TimeUnit.SECONDS))
        window.progress(clock.get()) { keep() }
    }
    private fun runPair(checks: (Future<*>, Future<*>) -> Unit) {
        val a = read()
        val b = read()
        try {
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            checks(a,b)
        } finally {
            release.countDown()
            pool.shutdownNow()
            assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS))
        }
    }
    private fun waitOn(a: Future<*>) = window.await(a, {
        val t = clock.getAndUpdate { if (it == 119980L) 120000L else it }
        waiting.countDown()
        check(proceed.await(5, TimeUnit.SECONDS))
        t
    }, { active.get() }) { keep() }

    @Test fun revokedDuringWait() = runPair { a,b ->
        val waiter = pool.submit { waitOn(a) }
        assertTrue(waiting.await(5, TimeUnit.SECONDS))
        consent.set(false)
        proceed.countDown()
        assertTrue(offered.await(5, TimeUnit.SECONDS))
        release.countDown()
        waiter.get(5, TimeUnit.SECONDS)
        b.get(5, TimeUnit.SECONDS)
        assertEquals(0, writes.get())
    }

    @Test fun completionDoesNotLeaveATimer() = runPair { a,b ->
        val waiter = pool.submit { waitOn(a) }
        proceed.countDown()
        assertTrue(offered.await(5, TimeUnit.SECONDS))
        release.countDown()
        waiter.get(5, TimeUnit.SECONDS)
        b.get(5, TimeUnit.SECONDS)
        clock.set(240000L)
        waitOn(a)
        assertEquals(1,writes.get())
    }

    @Test fun interruptClosesWindowBeforeSiblingReturns() = runPair { a,b ->
        val stopped = CountDownLatch(1)
        val waiter = pool.submit {
            try { waitOn(a) }
            catch (_: InterruptedException) { window.close(); stopped.countDown() }
        }
        assertTrue(waiting.await(5,TimeUnit.SECONDS))
        proceed.countDown()
        assertTrue(waiter.cancel(true))
        assertTrue(stopped.await(5,TimeUnit.SECONDS))
        val before=writes.get()
        clock.set(240000L)
        release.countDown()
        a.get(5,TimeUnit.SECONDS)
        b.get(5,TimeUnit.SECONDS)
        assertEquals(before,writes.get())
    }

    @Test fun cancelledJobDoesNotPublishLateWorkerProgress() = runPair { a,b ->
        val waiter = pool.submit { waitOn(a) }
        assertTrue(waiting.await(5,TimeUnit.SECONDS))
        active.set(false)
        proceed.countDown()
        clock.set(240000L)
        release.countDown()
        waiter.get(5,TimeUnit.SECONDS)
        b.get(5,TimeUnit.SECONDS)
        assertEquals(0,writes.get())
    }
}
