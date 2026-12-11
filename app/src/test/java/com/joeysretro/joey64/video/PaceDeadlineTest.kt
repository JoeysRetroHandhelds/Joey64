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

    @Test fun keyedByThePanelModeNotTheRenderRate() {
        // RG 55G1: activeMode=30.50 Hz (61.00 Hz) once a 30 fps game's layer drops its render rate
        assertEquals(61, PaceDeadline.keyHz(61.0f, 30.5f))
        val m = HashMap<Int, Int>()
        assertEquals(15393, PaceDeadline.kept(m, PaceDeadline.keyHz(61.0f, 61.0f), 15393))
        assertEquals(15393, PaceDeadline.kept(m, PaceDeadline.keyHz(61.0f, 30.5f), 31786))
        assertEquals(30, PaceDeadline.keyHz(0f, 30.0f))
    }
}
