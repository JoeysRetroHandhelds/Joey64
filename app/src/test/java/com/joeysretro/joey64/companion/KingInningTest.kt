package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class KingInningTest {
    @Test fun scoreAndHalfUseTheLiveInningRecord() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NPKJ.json").readText()))
        assertEquals("kingInning",plan.title?.scene)
        for ((i,key) in listOf("inning","half","away","home").withIndex()) {
            val row=plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(0x379190+i,plan.rows[row])
            assertEquals(0,plan.rows[row+2])
            assertEquals(if (key=="away") 0 else 1,plan.rows[row+3])
        }
        assertEquals("d1",KingInning.inning(0))
        assertEquals("d2",KingInning.inning(1))
    }
}
