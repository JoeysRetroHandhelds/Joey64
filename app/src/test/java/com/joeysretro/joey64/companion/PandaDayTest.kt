package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PandaDayTest {
    @Test fun statusBarsUseSeparatePlayerBytes() {
        val spec=JSONObject(File("src/debug/assets/companion/NGLJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("pandaDay",plan.title?.scene)
        assertEquals(376,plan.title?.height)
        assertEquals(0x2d3dc0,spec.getJSONObject("logo").getJSONObject("resident").getJSONArray("tiles").getJSONArray(1).getInt(0))
        val row=mutableMapOf("mode" to 27,"ready" to 1,"@resident" to 0)
        for (i in 0..3) {
            row["looks$i"]=listOf(220,140,170,100)[i]
            row["energy$i"]=listOf(120,140,170,115)[i]
            for ((k,start) in listOf("looks" to 0x120844,"energy" to 0x120848)) {
                assertEquals(start+i,plan.rows[plan.names.indexOf(k+i)*PagePlan.STRIDE])
            }
        }
        val read=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(220,read?.get("looks0"))
        assertEquals(115,read?.get("energy3"))
    }
}
