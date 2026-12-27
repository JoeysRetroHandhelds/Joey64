package com.joeysretro.joey64.states

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaySavesTest {
    private val queue = ArrayList<Runnable>()
    private val saves = PlaySaves { queue.remove(it) }
    private var quitting = false

    private fun job(ran: () -> Unit) = object : Runnable {
        override fun run() {
            if (quitting) return
            ran()
            queue.add(this)
        }
    }

    private fun second() { val due = queue.toList(); queue.clear(); due.forEach { it.run() } }

    @Test fun aSaveThatEndedDuringARefusedRestartGoesOn() {
        var recovery = 0; var timed = 0
        val a = job { recovery++ }; val b = job { timed++ }
        saves.start(a) { queue.add(a) }
        saves.start(b) { queue.add(b) }
        second()
        quitting = true
        queue.remove(a) // the restart takes the recovery state's back
        second() // the timed one runs and ends
        quitting = false
        second()
        assertEquals(listOf(1, 1), listOf(recovery, timed))
        saves.again()
        second(); second()
        assertEquals(listOf(3, 3), listOf(recovery, timed))
    }

    @Test fun aSaveStillQueuedIsntDoubled() {
        var runs = 0
        val a = job { runs++ }
        saves.start(a) { queue.add(a) }
        saves.again(); saves.again()
        second()
        assertEquals(1, runs)
        assertEquals(1, queue.size)
    }
}
