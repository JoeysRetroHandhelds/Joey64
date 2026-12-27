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

    private val panel = PaceScreen(0, 60)
    private val tv = PaceScreen(2, 60)

    @Test fun aFrameStillUnderWayIsNotTheNextScreens() {
        val f = PaceSamples(30)
        val run = f.begin(panel)
        repeat(29) { assertEquals(PaceSamples.MORE, f.add(run, panel, 1_000_000)) }
        // Frame 30 is asked for, the game moves to the TV, then the frame comes.
        f.end()
        assertEquals(PaceSamples.OLD, f.add(run, tv, 1_000_000))
        assertEquals(false, f.runs(run))
    }
    @Test fun aFrameOfTheOldMeasurementIsNotTheNewOnes() {
        val f = PaceSamples(2)
        val old = f.begin(panel)
        f.add(old, panel, 1_000_000)
        val new = f.begin(tv)
        assertEquals(PaceSamples.OLD, f.add(old, tv, 1_000_000))
        assertEquals(PaceSamples.MORE, f.add(new, tv, 8_500_000))
        assertEquals(8_500_000, f.add(new, tv, 8_500_000))
    }
    @Test fun aScreenOrRateThatChangesUnderItEndsNothingWrongly() {
        val f = PaceSamples(2)
        val run = f.begin(panel)
        f.add(run, panel, 1_000_000)
        assertEquals(PaceSamples.OLD, f.add(run, PaceScreen(0, 120), 1_000_000))
        assertEquals(PaceSamples.OLD, f.add(run, tv, 1_000_000))
        assertEquals(true, f.runs(run)) // so it is measured again
    }
    @Test fun theMedianOfWhatCounts() {
        val f = PaceSamples(3)
        val run = f.begin(panel)
        assertEquals(PaceSamples.MORE, f.add(run, panel, -5))
        assertEquals(PaceSamples.MORE, f.add(run, panel, 200_000_000))
        f.add(run, panel, 30); f.add(run, panel, 10)
        assertEquals(20, f.add(run, panel, 20))
        assertEquals(PaceSamples.OLD, f.add(run, panel, 20))
    }
}
