package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
