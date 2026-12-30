package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NorthIslandTest {
    @Test fun villageAndMenuStayWithinChart() {
        val spec=JSONObject(File("src/debug/assets/companion/NUMJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("northIsland",plan.title?.scene)
        for ((east,south) in listOf(1856 to 1628,2204 to 1792,1784 to 1792,2736 to 1792)) {
            val readings=mapOf("east" to east,"south" to south,"width" to 108,"height" to 39)
            for ((key,value) in readings) {
                val i=plan.names.indexOf(key)*PagePlan.STRIDE
                assertTrue(value in plan.rows[i+2]..plan.rows[i+3])
            }
            val page=PageRules.values(spec,plan.names,plan.names.map { readings[it] ?: 0 }.toIntArray(),setOf("island"))
            assertEquals(east,page!!["east"])
            assertEquals(south,page["south"])
        }
    }
}
