package com.joeysretro.joey64.launcher.storage

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StartLookTest {
    private val scope = CoroutineScope(Dispatchers.IO)

    @Test fun waitsForAReadOnItsWay() = runBlocking {
        val look = StartLook(scope, "primary:") { Thread.sleep(50); "card:ROMs/n64" }
        look.refresh()
        assertEquals("card:ROMs/n64", look.get(5_000))
    }

    @Test fun aStuckReadGivesTheFallbackAndIsNotJoinedByMore() = runBlocking {
        val hold = CountDownLatch(1)
        val reads = AtomicInteger()
        val look = StartLook(scope, "primary:") { reads.incrementAndGet(); hold.await(); "card:ROMs" }
        look.refresh()
        val t = System.nanoTime()
        assertEquals("primary:", look.get(60))
        assertTrue((System.nanoTime() - t) / 1_000_000 < 3_000)
        look.refresh(); look.refresh()
        assertEquals("primary:", look.get(60))
        assertEquals(1, reads.get())
        hold.countDown()
        assertEquals("card:ROMs", look.get(5_000))
    }

    @Test fun aFailedReadKeepsTheLastAnswer() = runBlocking {
        var fail = false
        val look = StartLook(scope, "primary:") { if (fail) throw SecurityException() else "primary:ROMs" }
        assertEquals("primary:", look.get(1_000))
        look.refresh()
        assertEquals("primary:ROMs", look.get(5_000))
        fail = true
        look.refresh()
        assertEquals("primary:ROMs", look.get(5_000))
    }
}
