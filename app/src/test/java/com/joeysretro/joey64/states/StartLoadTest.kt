package com.joeysretro.joey64.states

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    /** Continue's state fails, a slot loads, Undo load state: the game runs from power-on again, and its state is protected again. */
    @Test fun undoBringsBackWhatAFailedStartProtects() {
        fun failedStart(fromIt: Boolean) = RecoveryHold().also { it.playStarts(fromIt); it.startFailed() }
        val h = failedStart(true)
        val first = h.now()
        h.loaded(true); assertFalse(h.holds); assertFalse(h.failed)
        val second = h.now()
        h.loaded(true)
        h.undone(second); assertFalse(h.holds)                   // back in the first slot loaded, a real place
        h.undone(first); assertTrue(h.holds); assertTrue(h.failed)
        assertEquals(keep, h.end(own = true, from = true))
        h.loaded(false); assertTrue(h.holds)                     // a load that fails changes nothing
        h.loaded(true); assertFalse(h.holds)                     // one that works does, also after an undo
        assertEquals(own, h.end(own = true, from = true))
        // Auto or a slot failed at the start: the recovery state there is an earlier play's.
        failedStart(false).let { val b = it.now(); it.loaded(true); it.undone(b); assertTrue(it.holds); assertTrue(it.failed); assertFalse(it.waiting) }
        // An ordinary play: nothing to bring back.
        RecoveryHold().let { it.playStarts(true); it.loaded(true); val b = it.now(); it.loaded(true); it.undone(b); assertFalse(it.holds) }
    }

    /** The slot's play wrote its own recovery state before the undo: the one waited for is gone, and quitting removes this play's. */
    @Test fun undoAfterThisPlaysOwnRecoveryState() {
        val h = RecoveryHold()
        h.playStarts(true); h.startFailed()
        val b = h.now()
        h.loaded(true); h.wrote(); h.undone(b)
        assertFalse(h.waiting); assertTrue(h.failed); assertTrue(h.holds)  // the play from power-on writes nothing over it
        assertEquals(own, h.end(own = true, from = true))
    }

    /**
     * A game whose first frame comes at [first] ms: a load is served right after it, or gives up 10 s after it was asked for.
     * Off screen until [back] and otherwise paused until [paused], where one is turned down at once; [busy] asks find another
     * request in the way. [good]: the core takes the state.
     */
    private class Game(val first: Long, val quitAt: Long = Long.MAX_VALUE, val back: Long = 0L, val good: Boolean = true, val paused: Long = 0L, var busy: Int = 0) {
        var now = 0L; var tries = 0; var unseen = false
        fun run() = StartLoad.run({ now >= first }, { now >= quitAt }, { now < back }, { unseen }, { now }, { now += it }) {
            tries++; unseen = true
            val until = minOf(maxOf(first, now), quitAt)
            if (now < back || now < paused) false
            else if (busy > 0) { busy--; false }
            else if (until - now > 10_000) { now += 10_000; false }
            else { now = until; unseen = now < first; good && !unseen }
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
        Game(6_100, back = 6_000).let { assertTrue(it.run()); assertEquals(6_100L, it.now); assertEquals(1, it.tries) }
        Game(0, back = 60_000).let { assertTrue(it.run()); assertEquals(1, it.tries) }
        Game(100, back = 60_000, quitAt = 5_000).let { assertFalse(it.run()); assertEquals(0, it.tries) }
    }

    @Test fun pausedOrBusyForAMomentItIsAskedAgain() {
        // The game thread is stopped 10 ms before anyone knows the game is off screen.
        Game(2_000, paused = 500).let { assertTrue(it.run()); assertEquals(2_000L, it.now) }
        // The driver trial's look at the picture has the one place a request goes, before or after the first frame.
        Game(100, busy = 2).let { assertTrue(it.run()); assertEquals(3, it.tries) }
        Game(0, busy = 3).let { assertTrue(it.run()); assertEquals(4, it.tries) }
        // Neither makes a bad state one to try twice.
        Game(100, busy = 1, good = false).let { assertFalse(it.run()); assertEquals(2, it.tries) }
    }

    @Test fun aCoreStuckAfterItsFirstFrameIsNotWaitedForAgain() {
        var now = 0L; var tries = 0
        assertFalse(StartLoad.run({ true }, { false }, { false }, { true }, { now }, { now += it }) { tries++; now += 10_000; false })
        assertEquals(1, tries)
    }

    @Test fun aRestartForSettingsAsksForTheStateThatNeverLoaded() {
        fun next(fresh: Boolean = false, saved: Boolean = false, failed: Boolean = false, asked: String? = null) = StartLoad.afterRestart(fresh, saved, failed, asked, "recovery")
        assertEquals("recovery", next(failed = true, asked = "recovery"))
        assertEquals("auto", next(failed = true, asked = "auto"))
        assertEquals("slot:3", next(failed = true, asked = "slot:3"))
        assertEquals("recovery", next(saved = true, asked = "auto"))
        assertEquals("recovery", next(saved = true))
        assertNull(next())
        assertNull(next(asked = "auto"))                                      // it loaded, but this moment couldn't be written
        assertNull(next(fresh = true, failed = true, asked = "recovery"))     // Restart fresh stays fresh
    }

    @Test fun theOnlyCopySurvivesRestartsUntilItLoads() {
        val h = RecoveryHold()
        var file = "the place"
        fun save(what: String): Boolean { if (h.holds) return false; file = what; return true }
        var load: String? = "recovery"
        repeat(3) {
            h.playStarts(load == "recovery"); h.startFailed()
            assertFalse(save("periodic")); assertFalse(save("background"))
            load = StartLoad.afterRestart(fresh = false, saved = save("restart"), failed = true, asked = load, recovery = "recovery")
            assertEquals("recovery", load)
            assertEquals(keep, h.end(own = true, from = true))
        }
        assertEquals("the place", file)
        h.playStarts(true); h.loaded(true)
        assertTrue(save("periodic"))
    }

    @Test fun anAutoStateOrSlotThatDidntLoadLeavesAnOlderRecoveryAlone() {
        val h = RecoveryHold()
        h.playStarts(false); assertFalse(h.holds)
        h.startFailed(); assertTrue(h.holds); assertFalse(h.waiting)
        assertEquals(keep, h.end(own = false, from = false))
        h.loaded(false); assertTrue(h.holds)
        h.loaded(true); assertFalse(h.holds)                                  // one picked by hand did
        h.startFailed(); h.playStarts(false); assertFalse(h.holds)
    }
}
