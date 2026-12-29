package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class StageMeterTest {
    @Test fun stageGaugeAndButtons() {
        val spec=JSONObject(File("src/debug/assets/companion/NDFJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("stageMeter",plan.title?.scene)
        val level=plan.names.indexOf("level")*PagePlan.STRIDE
        assertEquals(1,plan.rows[level+2])
        assertEquals(26,plan.rows[level+3])
        for (buttons in listOf(0,1,2,4,8,15)) {
            val row=mapOf("level" to 9,"scale" to 704,"buttons" to buttons,"@resident" to 0)
            val values=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
            assertEquals(buttons,values?.get("buttons"))
        }
    }
}
