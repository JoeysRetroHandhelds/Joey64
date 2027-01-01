package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

/** The launch handoff's progress line (PipelineWarmup.parseProgress): fresh lines only, any field missing is no line. */
class PipelineWarmupProgressTest {
    private val now = 1_000_000L

    @Test fun freshLine() {
        val r = PipelineWarmup.parseProgress("4321 ${now - 200} 40 89 joey64 4", now)!!
        assertEquals(4321, r.pid); assertEquals(40, r.built); assertEquals(89, r.queued)
        assertEquals("joey64", r.driver); assertEquals(4, r.scale)
    }

    @Test fun beforeTheListIsQueued() {
        val r = PipelineWarmup.parseProgress("12 $now 0 0 - 0", now)!!
        assertEquals(0, r.queued); assertEquals("-", r.driver)
    }

    @Test fun staleOrFromTheFutureIsNotRunning() {
        assertNull(PipelineWarmup.parseProgress("12 ${now - PipelineWarmup.STALE_MS - 1} 1 2 joey64 4", now))
        assertNull(PipelineWarmup.parseProgress("12 ${now + PipelineWarmup.STALE_MS + 1} 1 2 joey64 4", now))
    }

    @Test fun brokenLines() {
        assertNull(PipelineWarmup.parseProgress("", now))
        assertNull(PipelineWarmup.parseProgress("12 $now 1 2 joey64", now))
        assertNull(PipelineWarmup.parseProgress("x $now 1 2 joey64 4", now))
        assertNull(PipelineWarmup.parseProgress("12 soon 1 2 joey64 4", now))
    }

    @Test fun olderLineHasNoWindow() {
        val r = PipelineWarmup.parseProgress("42 1000 3 89 joey64 4", 1000)!!
        assertEquals(0L, r.startAt); assertEquals(0L, r.windowMs)
        assertNull(PipelineWarmup.farFromDone(r, 1000, 1000))
    }

    @Test fun fastWarmUpIsWaitedFor() { // Odin 3 at 1 s: 16 -> 46 of 89 in 300 ms, about 0.7 s left
        val r = PipelineWarmup.parseProgress("42 2000 46 89 joey64 4 1000 16 300", 2000)!!
        assertNull(PipelineWarmup.farFromDone(r, 2000, 1000))
    }

    @Test fun slowWarmUpStopsAtOnce() { // RG477M at 1 s: 8 -> 11 of 89 in 300 ms, about 7.8 s left
        val r = PipelineWarmup.parseProgress("42 2000 11 89 malisx2 2 1000 8 300", 2000)!!
        assertNotNull(PipelineWarmup.farFromDone(r, 2000, 1000))
    }

    @Test fun noBuildInTheWindow() {
        val young = PipelineWarmup.parseProgress("42 1500 0 0 malisx2 2 1000 0 300", 1500)!! // half a second in: still loading
        assertNull(PipelineWarmup.farFromDone(young, 1500, 1000))
        val old = PipelineWarmup.parseProgress("42 2200 11 89 malisx2 2 1000 11 300", 2200)!! // 1.2 s in, one long build
        assertNotNull(PipelineWarmup.farFromDone(old, 2200, 1000))
        val short = PipelineWarmup.parseProgress("42 1300 0 0 malisx2 2 1000 0 100", 1300)!! // window too short to judge
        assertNull(PipelineWarmup.farFromDone(short, 1300, 1000))
    }

    @Test fun doneIsNeverFar() {
        val r = PipelineWarmup.parseProgress("42 5000 89 89 malisx2 2 1000 89 300", 5000)!!
        assertNull(PipelineWarmup.farFromDone(r, 5000, 1000))
    }

    private val game = "a".repeat(16) + "=01234567"
    private fun run(lists: Int, built: Int = 10, queued: Int = 900, window: Int = 5) =
        PipelineWarmup.parseProgress("42 2000 $built $queued malisx2 1 500 $window 300 - key $lists", 2000)!!

    @Test fun aStartTakesItsOwnPartOfTheLibrarysRun() {
        fun n(r: PipelineWarmup.Running, t: String = game, own: Boolean = false) = PipelineWarmup.narrow(r, t, own, 2000)
        assertEquals(40, run(40).lists)
        assertEquals(0, PipelineWarmup.parseProgress("42 2000 1 9 malisx2 1 500 0 300 - key", 2000)!!.lists)
        assertEquals(PipelineWarmup.Narrow.OWN, n(run(40)))
        assertEquals(PipelineWarmup.Narrow.LOAD, n(run(40), own = true))
        // Only the shared list and at most this game's: nothing to leave out.
        assertEquals(PipelineWarmup.Narrow.WAIT, n(run(0), own = true))
        assertEquals(PipelineWarmup.Narrow.WAIT, n(run(1)))
        assertEquals(PipelineWarmup.Narrow.OWN, n(run(1), PipelineRecords.COMMON))
        // Nearly through: 20 left at 50 in 300 ms.
        assertEquals(PipelineWarmup.Narrow.WAIT, n(run(40, 880, 900, 830)))
        assertEquals(PipelineWarmup.Narrow.WAIT, n(run(40, 900, 900, 900)))
        // Its class isn't known yet.
        assertEquals(PipelineWarmup.Narrow.LOOK_AGAIN, n(run(-1)))
        assertEquals(PipelineWarmup.Narrow.LOAD, n(run(-1), own = true))
        assertEquals(PipelineWarmup.Narrow.WAIT, n(run(40).copy(second = true)))
    }
}
