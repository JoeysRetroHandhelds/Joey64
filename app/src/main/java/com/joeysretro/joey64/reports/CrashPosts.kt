package com.joeysretro.joey64.reports

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A crash handler only waits for a POST already running on another thread. */
internal object CrashPosts {
    /** Only for unanswered stacks and isolated refusals. Never evict the active retry queue. */
    fun trim(folder: File, now: Long = System.currentTimeMillis()) {
        val oldest = now - TimeUnit.DAYS.toMillis(30)
        folder.listFiles().orEmpty().filter { it.isFile && it.extension == "json" }
            .sortedByDescending { it.lastModified() }
            .forEachIndexed { index, file ->
                if (index >= 20 || file.lastModified() < oldest) file.delete()
            }
    }

    private class Flight(val thread: Thread, val done: CountDownLatch = CountDownLatch(1))
    @Volatile private var active: Flight? = null

    // ReportSender serializes the producers. Never hold a lock needed by the dying thread.
    fun <T> posting(block: () -> T): T {
        val flight = Flight(Thread.currentThread())
        active = flight
        try {
            return block()
        } finally {
            active = null
            flight.done.countDown()
        }
    }

    fun awaitExisting(timeoutMs: Long = 3000) {
        val flight = active ?: return
        if (flight.thread != Thread.currentThread()) flight.done.await(timeoutMs, TimeUnit.MILLISECONDS)
    }

    // Reserve before network I/O so a process death cannot restart the daily quota.
    fun reserve(day: String, previousDay: String?, count: Int, save: (String, Int) -> Boolean): Boolean {
        val used = if (previousDay == day) count else 0
        return used in 0..1 && save(day, used + 1)
    }
}
