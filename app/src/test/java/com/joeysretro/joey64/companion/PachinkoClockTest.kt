package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PachinkoClockTest {
    @Test fun clockAdvancesAcrossFloors() {
        val spec=JSONObject(File("src/debug/assets/companion/NPCJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("pachinkoClock",plan.title?.scene)
        for ((floor,minute) in listOf(0 to 5,1 to 14,1 to 15,0 to 19)) {
            val readings=mapOf("floor" to floor,"minute" to minute,"hour" to 10,
                "cash" to 30000,"hall" to 2,"sign" to 0xe909)
            for ((key,value) in readings) {
                val i=plan.names.indexOf(key)*PagePlan.STRIDE
                assertTrue(value in plan.rows[i+2]..plan.rows[i+3])
            }
            val page=PageRules.values(spec,plan.names,plan.names.map { readings[it] ?: 0 }.toIntArray(),setOf("panel","digits"))
            for ((key,value) in readings) assertEquals(value,page!![key])
        }
    }
}
