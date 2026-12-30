package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SumoRingTest {
    @Test fun bothMetersFollowTheBout() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NOSJ.json").readText()))
        assertEquals("sumoRing",plan.title?.scene)
        assertEquals(0x10cf68,plan.rows[plan.names.indexOf("strainLeft")*PagePlan.STRIDE])
        fun pair(a:Float,b:Float)=SumoRing.meters(mapOf("strainLeft" to a.toBits(),"strainRight" to b.toBits()))
        assertEquals(100 to 63,pair(0f,14.563f))
        assertEquals(62 to 71,pair(14.846f,11.389f))
        assertNull(pair(40f,5.757f))
        assertNull(pair(0f,Float.NaN))
    }
}
