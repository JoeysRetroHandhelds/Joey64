package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SolidFlightTest {
    @Test fun scoreContinuesWithNoSpareShips() {
        val spec=JSONObject(File("src/debug/assets/companion/CDZJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("solidFlight",plan.title?.scene)
        assertEquals(108,plan.title?.height)
        val row=mutableMapOf("active" to 1,"stop" to 0,"ships" to 0,"score" to 2400,"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["score"],read()?.get("score"))
        assertEquals(3,plan.rows[plan.names.indexOf("ships")*PagePlan.STRIDE+3])
        row["stop"]=62
        assertEquals(PageRules.HELD,read())
    }
}
