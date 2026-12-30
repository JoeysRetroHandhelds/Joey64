package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class HumanGrandPrixTest {
    @Test fun melbourneReadsAllCarsAndPausesAtTheMenu() {
        val spec=JSONObject(File("src/debug/assets/companion/NHGJ.json").readText())
        val plan=PagePlan.of(spec)
        fun field(name:String)=plan.names.indexOf(name)*PagePlan.STRIDE
        for (i in 0..21) {
            assertEquals(0xb4608+i*1208,plan.rows[field("x$i")])
            assertEquals(0xb4610+i*1208,plan.rows[field("z$i")])
        }
        assertEquals(0,plan.rows[field("driver")+3])
        assertEquals(0x12221,plan.rows[field("courseMap")+2])
        assertTrue(PageRows.paused(spec,mapOf("paused" to 1)))
        assertFalse(PageRows.paused(spec,mapOf("paused" to 0)))
    }
}
