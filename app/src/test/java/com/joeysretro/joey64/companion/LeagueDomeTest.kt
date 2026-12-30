package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LeagueDomeTest {
    @Test fun twentyPitchRace() {
        val spec=JSONObject(File("src/debug/assets/companion/NPLJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("leagueDome",plan.title?.scene)
        val limit=plan.names.indexOf("limit")*PagePlan.STRIDE
        assertEquals(20,plan.rows[limit+2])
        assertEquals(20,plan.rows[limit+3])
        for (pitch in listOf(0,4,12,19,20)) {
            val readings=mapOf("pitch" to pitch,"limit" to 20,"race" to 1,"team" to 0x1c631)
            for ((key,value) in readings) {
                val i=plan.names.indexOf(key)*PagePlan.STRIDE
                assertTrue(value in plan.rows[i+2]..plan.rows[i+3])
            }
            val page=PageRules.values(spec,plan.names,plan.names.map { readings[it] ?: 0 }.toIntArray(),setOf("board","digits","helmet"))
            assertEquals(pitch,page!!["pitch"])
        }
    }
}
