package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartTurnTest {
    @Test fun pausedLookupAndRomReadEachWaitForTheirOwnResume() {
        val turn = StartTurn()
        val events = mutableListOf<String>()
        turn.whenResumed(false) { events += "create" }
        assertTrue(events.isEmpty())
        assertFalse(turn.free(false))
        turn.resume()
        assertEquals(listOf("create"), events)
        turn.whenResumed(false) { events += "launch" }
        assertFalse(turn.free(false))
        assertEquals(listOf("create"), events)
        turn.resume()
        turn.resume()
        assertEquals(listOf("create", "launch"), events)
        assertTrue(turn.free(false))
        turn.whenResumed(true) { events += "foreground" }
        assertEquals("foreground", events.last())
    }

    /** The game screen's start in small: each look waits until [waits] is 0, then the game loads. */
    private class Screen(var waits: Int) {
        val turn = StartTurn(); val due = ArrayDeque<() -> Unit>(); var loads = 0; var started = false
        fun launch() {
            if (!turn.free(started)) return
            if (waits > 0) { waits--; due.add(turn.later { launch() }); return }
            loads++; started = true
        }
        fun surfaceAgain() { if (turn.free(started)) launch() }
    }

    @Test fun aSurfaceMadeAgainDuringAWaitDoesNotStartTheGameTwice() {
        val s = Screen(waits = 3)
        s.launch()
        while (s.due.isNotEmpty()) { s.surfaceAgain(); assertTrue(s.due.size == 1); s.due.removeFirst()(); s.surfaceAgain() }
        assertEquals(1, s.loads)
    }

    @Test fun theWaitsOwnLookIsLetThrough() {
        val t = StartTurn(); var ran = false
        val look = t.later { ran = t.free(false) }
        assertTrue(t.waiting); assertFalse(t.free(false))
        look()
        assertTrue(ran); assertFalse(t.waiting); assertFalse(t.free(true))
    }
}
