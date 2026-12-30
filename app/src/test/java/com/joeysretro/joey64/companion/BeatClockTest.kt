package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BeatClockTest {
    @Test fun displayedTimeUsesTheCountdownThroughStoppages() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NJEJ.json").readText()))
        assertEquals("beatClock",plan.title?.scene)
        val timer=plan.names.indexOf("ticks")*PagePlan.STRIDE
        assertEquals(0xf7b04,plan.rows[timer])
        assertEquals(9000,plan.rows[timer+3])
        assertArrayEquals(intArrayOf(5,10,0,0),BeatClock.digits(9000))
        assertArrayEquals(intArrayOf(4,10,5,9),BeatClock.digits(8999))
        assertArrayEquals(intArrayOf(1,10,0,2),BeatClock.digits(1885))
        val away=plan.names.indexOf("away")*PagePlan.STRIDE
        assertEquals(0xea6a5,plan.rows[away])
        assertEquals(2,plan.rows[away+3])
    }
}
