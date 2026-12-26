package com.joeysretro.joey64.states

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A start from a state whose first frame is late or never comes (a driver that draws nothing) keeps the player's place. */
class StartLoadTest {
    private val own = RecoveryHold.End.CLEAR
    private val answered = RecoveryHold.End.ANSWERED
    private val keep = RecoveryHold.End.KEEP

    @Test fun aStateThatNeverLoadedIsKeptHoweverTheGameCloses() {
        val h = RecoveryHold()
        h.playStarts(true); assertTrue(h.waiting)
        assertEquals(keep, h.end(own = false, from = true))
        assertEquals(keep, h.end(own = true, from = true))       // a settings restart's state, once deleted here
        h.loaded(false); assertTrue(h.waiting)
        h.playStarts(true); assertTrue(h.waiting)                // the restart on the next driver
        h.loaded(true); assertFalse(h.waiting)
        assertEquals(answered, h.end(own = false, from = true))
        assertEquals(own, h.end(own = true, from = true))
    }

    @Test fun aPlayNotStartedFromItIsAsBefore() {
        val h = RecoveryHold()
        h.playStarts(false); assertFalse(h.waiting)
        assertEquals(keep, h.end(own = false, from = false))
        assertEquals(answered, h.end(own = false, from = true))  // Continue in Hardcore starts fresh
        assertEquals(own, h.end(own = true, from = false))
        h.playStarts(true); h.loaded(true)                       // a state picked by hand counts too
        assertFalse(h.waiting)
    }

    /** A game whose first frame comes at [first] ms: a load is served right after it, or gives up 10 s after it was asked for. */
    private class Game(val first: Long, val quitAt: Long = Long.MAX_VALUE, val back: Long = 0L, val good: Boolean = true) {
        var now = 0L; var tries = 0
        fun run() = StartLoad.run({ now >= first }, { now >= quitAt }, { now < back }, { now }, { now += it }) {
            tries++
            val until = minOf(maxOf(first, now), quitAt)
            if (now < back) false
            else if (until - now > 10_000) { now += 10_000; false }
            else { now = until; good && now >= first }
        }
    }

    @Test fun aLateFirstFrameStillLoads() {
        Game(100).let { assertTrue(it.run()); assertEquals(1, it.tries) }
        Game(9_999).let { assertTrue(it.run()); assertEquals(1, it.tries) }
        Game(12_300).let { assertTrue(it.run()); assertEquals(2, it.tries) }
        Game(65_000).let { assertTrue(it.run()); assertEquals(7, it.tries) }
    }

    @Test fun itEndsWhenNobodyWaitsOrTheStateIsBad() {
        Game(Long.MAX_VALUE / 2, quitAt = 23_000).let { assertFalse(it.run()); assertEquals(23_000L, it.now) }
        Game(100, good = false).let { assertFalse(it.run()); assertEquals(1, it.tries) }
        Game(12_000, good = false).let { assertFalse(it.run()); assertEquals(2, it.tries) }
        Game(0, good = false).let { assertFalse(it.run()); assertEquals(1, it.tries) }
    }

    @Test fun leftBeforeTheFirstFrameItLoadsOnComingBack() {
        Game(6_100, back = 6_000).let { assertTrue(it.run()); assertEquals(6_100L, it.now) }
    }
}
