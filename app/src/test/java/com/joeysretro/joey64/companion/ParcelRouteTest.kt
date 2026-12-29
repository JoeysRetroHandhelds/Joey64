package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ParcelRouteTest {
    @Test fun beachArrowStopsDuringPauseAndRejectsOtherScenes() {
        val spec=JSONObject(File("src/debug/assets/companion/NTXP.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("parcelRoute",plan.title?.scene)
        val row=mutableMapOf("scene" to 52,"active" to 1f.toBits(),"scale" to (-1.29f).toBits(),
            "arrowX" to (-90f).toBits(),"arrowY" to 93f.toBits(),"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["arrowX"],read()?.get("arrowX"))
        row["active"]=0
        assertEquals(PageRules.HELD,read())
        val scene=plan.names.indexOf("scene")*PagePlan.STRIDE
        assertEquals(52,plan.rows[scene+2])
        assertEquals(52,plan.rows[scene+3])
    }
}
