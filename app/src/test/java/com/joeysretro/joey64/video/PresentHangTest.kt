package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Test

class PresentHangTest {
    private var now = 1_000L
    private fun PresentHang.go(ms: Long, vararg since: Long, inFront: Boolean = true): Int {
        var r = -1
        var left = ms
        while (left > 0 && r < 0) { now += 500; left -= 500; r = tick(now, since, inFront) }
        return r
    }

    @Test fun aCallThatNeverComesBack() {
        val h = PresentHang()
        assertEquals(-1, h.go(9_500, 5, 0))
        assertEquals(0, h.go(1_500, 5, 0))
    }

    @Test fun thePresentThreadToo() = assertEquals(1, PresentHang().go(11_000, 0, 7))

    @Test fun newCallsStartOver() {
        val h = PresentHang()
        for (call in 1L..60L) assertEquals(-1, h.go(3_000, call, 0))
        assertEquals(-1, h.go(60_000, 0, 0))
    }

    @Test fun awayFromTheGameNothingCounts() {
        val h = PresentHang()
        assertEquals(-1, h.go(8_000, 5, 0))
        assertEquals(-1, h.go(600_000, 5, 0, inFront = false))
        assertEquals(-1, h.go(9_500, 5, 0))
        assertEquals(0, h.go(1_500, 5, 0))
    }

    @Test fun anotherSurfaceStartsOver() {
        val h = PresentHang()
        assertEquals(-1, h.go(9_000, 5, 0))
        h.reset()
        assertEquals(-1, h.go(9_000, 5, 0))
    }

    @Test fun aHeldMainThreadIsOneStep() {
        val h = PresentHang()
        assertEquals(-1, h.go(1_000, 5, 0))
        now += 60_000
        assertEquals(-1, h.tick(now, longArrayOf(5, 0), true))
    }
}
