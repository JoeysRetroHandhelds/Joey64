package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BaselineScoreTest {
    @Test fun matchCountersAndBothPauseDraws() {
        val spec=JSONObject(File("src/debug/assets/companion/NTSP.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("baselineScore",plan.title?.scene)
        assertEquals(listOf(0,15,30,40),(0..3).map(BaselineScore::points))
        val row=mutableMapOf("match" to 0x8016dd30.toInt(),"points0" to 1,"points1" to 2,
            "games0" to 0,"games1" to 1,"pause" to 0,"pause2" to 0,"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(2,read()?.get("points1"))
        for (key in listOf("pause","pause2")) {
            row[key]=0x3dd900
            assertEquals(PageRules.HELD,read())
            row[key]=0
        }
        val p=plan.names.indexOf("points0")*PagePlan.STRIDE
        assertEquals(0x1169b0,plan.rows[p])
        assertEquals(3,plan.rows[p+3])
    }
}
