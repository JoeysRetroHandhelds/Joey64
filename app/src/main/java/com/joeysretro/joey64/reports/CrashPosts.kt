package com.joeysretro.joey64.reports

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A crash handler only waits for a POST already running on another thread. */
internal object CrashPosts {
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
