package com.joeysretro.joey64.launcher

import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.*
import org.junit.Test

class RoomCoverRequestsTest {
    @Test fun turningOffDuringScanCancelsLookupWithoutConsumingLaterAttempt() = runBlocking {
        val lock = Mutex(locked = true)
        val requests = RoomCoverRequests(lock)
        var allowed: Int? = 640
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            requests.once("a", { allowed }) { error("download while off") }
        }
        allowed = null
        lock.unlock()
        assertNull(waiting.await())
        assertNull(requests.once("a", { null }) { error("off") })
        val cover = File("synthetic")
        assertEquals(cover, requests.once("a", { 320 }) { assertEquals(320, it); cover })
        assertNull(requests.once("a", { 640 }) { error("second lookup") })
    }

    @Test fun waitingLookupsUseNewQualityAndOnlyOneAttemptEvenOnMiss() = runBlocking {
        val lock = Mutex(locked = true)
        val requests = RoomCoverRequests(lock)
        var width = 640
        val seen = mutableListOf<Int>()
        val waiting = List(2) {
            async(start = CoroutineStart.UNDISPATCHED) {
                requests.once("a", { width }) { seen += it; null }
            }
        }
        width = 320
        lock.unlock()
        waiting.forEach { assertNull(it.await()) }
        assertEquals(listOf(320), seen)
    }
}
