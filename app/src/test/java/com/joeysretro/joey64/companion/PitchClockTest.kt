package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PitchClockTest {
    @Test fun timerRollsDownAcrossTheMinuteBoundary() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NDSJ.json").readText()))
        assertEquals("pitchClock",plan.title?.scene)
        assertEquals(0x21cc84,plan.rows[plan.names.indexOf("minutes")*PagePlan.STRIDE])
        assertEquals(0x21cc88,plan.rows[plan.names.indexOf("seconds")*PagePlan.STRIDE])
        assertArrayEquals(intArrayOf(12,11,5,10,0,0,13),PitchClock.digits(5,0))
        assertArrayEquals(intArrayOf(12,11,4,10,5,9,13),PitchClock.digits(4,59))
        assertArrayEquals(intArrayOf(12,11,0,10,1,2,13),PitchClock.digits(0,12))
    }
}
