package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CabinPulseTest {
    @Test fun eachMonitorHasItsOwnCyclingPalette() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NJ2J.json").readText()))
        assertEquals("cabinPulse",plan.title?.scene)
        for ((key,base) in listOf("hp" to 0x311680,"mp" to 0x311750)) {
            for (i in 1..31) {
                val row=plan.names.indexOf("$key$i")*PagePlan.STRIDE
                assertEquals(base+2*i,plan.rows[row])
                assertEquals(2,plan.rows[row+1])
            }
        }
        assertEquals(0xff000000.toInt(),CabinPulse.color(1))
        assertEquals(0xff9cffff.toInt(),CabinPulse.color(0x9fff))
    }
}
