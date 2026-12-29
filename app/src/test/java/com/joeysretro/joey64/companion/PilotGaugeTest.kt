package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PilotGaugeTest {
    @Test fun pilotTitleAndPauseNeedTheOriginalGaugeLayout() {
        val spec=JSONObject(File("src/debug/assets/companion/NBNJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("pilotGauge",plan.title?.scene)
        assertEquals(4*PagePlan.STRIDE,plan.title!!.requests.size)
        assertEquals("pilotGauge",spec.getJSONArray("page").getJSONArray(0).getString(0))
        val row=mutableMapOf("paused" to 1,"max" to 10,"capacity" to 500)
        fun signal()=PageRules.signal(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray())
        assertEquals(PageRules.HELD,signal())
        row["max"]=0
        assertNull(signal())
        row["max"]=10
        row["capacity"]=0
        assertNull(signal())
        row["capacity"]=500
        row["paused"]=0
        assertNull(signal())
    }
}
