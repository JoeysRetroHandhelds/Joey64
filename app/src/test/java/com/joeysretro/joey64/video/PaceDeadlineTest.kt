package com.joeysretro.joey64.video

import org.junit.Assert.assertEquals
import org.junit.Test

class PaceDeadlineTest {
    @Test fun aLaterHigherDeadlineIsNotTaken() {
        val m = HashMap<Int, Int>()
        assertEquals(15200, PaceDeadline.kept(m, 60, 15200))
        // GNL GoldenEye: measured again while behind, a two-refresh deadline
        assertEquals(15200, PaceDeadline.kept(m, 60, 30333))
        assertEquals(14900, PaceDeadline.kept(m, 60, 14900))
    }
    @Test fun eachRefreshRateKeepsItsOwn() {
        val m = HashMap<Int, Int>()
        assertEquals(15200, PaceDeadline.kept(m, 60, 15200))
        assertEquals(10300, PaceDeadline.kept(m, 120, 10300))
        assertEquals(15200, PaceDeadline.kept(m, 60, 31786))
    }
    @Test fun aSlowFirstDeadlineStands() {
        // Pocket Block: 27.6 ms at 60 Hz is its real deadline, over one refresh
        val m = HashMap<Int, Int>()
        assertEquals(27600, PaceDeadline.kept(m, 60, 27600))
    }
    @Test fun unknownRateTakesTheMeasurement() {
        val m = HashMap<Int, Int>()
        assertEquals(30333, PaceDeadline.kept(m, 0, 30333))
    }
}
