package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SwapStallTest {
    private fun auto() = SwapStall(2_000, 6)

    /** Looks every 250 ms until [end]; [fails] gives the count at a time. The time the driver was given up, or null. */
    private fun SwapStall.watch(end: Long, start: Long = 250, steady: (Long) -> Boolean = { true }, fails: (Long) -> Int): Long? {
        var t = start
        while (t <= end) { if (tick(t, fails(t), steady(t))) return t; t += 250 }
        return null
    }

    @Test fun aDriverThatNeverMakesOneIsGivenUpInTwoSeconds() {
        assertEquals(2_250L, auto().watch(10_000) { (it / 250).toInt() + 1 })
        assertEquals(5_250L, SwapStall(5_000, 14).watch(20_000) { (it / 250).toInt() + 1 })
        // Creates that take a second each still end it.
        assertEquals(6_000L, auto().watch(60_000) { (it / 1_000).toInt() })
    }

    @Test fun aBurstFromResizingDoesNot() {
        // Attach, its retry and six resizes 32 ms apart: eight failures at the first look, then a swapchain.
        assertNull(auto().watch(10_000) { if (it < 500) 8 else 0 })
        // The same burst with nothing after it, and ones that go on for less than two seconds.
        assertNull(auto().watch(10_000) { 8 })
        assertNull(auto().watch(10_000) { if (it <= 2_000) (it / 32).toInt() else 0 })
    }

    @Test fun eachTurnStartsTheTimeOver() {
        val s = auto()
        var n = 0
        for (t in 0L..20_000L step 250) { if (t % 1_500 == 0L) { s.reset(); n += 4 }; assertFalse("at $t", s.tick(t, ++n, true)) }
    }

    @Test fun anOldCountAfterAPauseSaysNothing() {
        val s = auto()
        // Eight failures from before, looked at while paused, and on coming back until new ones have run two seconds.
        assertNull(s.watch(5_000, steady = { it > 3_000 }) { 8 })
        assertEquals(7_250L, s.watch(20_000, start = 5_250) { 8 + ((it - 5_250) / 250).toInt() })
        // Paused in between: the time starts over.
        assertEquals(6_250L, auto().watch(20_000, steady = { it !in 1_500L..4_000L }) { (it / 250).toInt() })
    }

    @Test fun aSwapchainInBetweenStartsItOver() {
        assertNull(auto().watch(30_000) { ((it / 250) % 7).toInt() })
        assertTrue(auto().watch(30_000) { if (it < 4_000) 0 else ((it - 4_000) / 250).toInt() } != null)
    }
}
