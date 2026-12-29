package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CityTerrainTest {
    @Test fun mapPlanesFitTheReaderAndRequireTheCompass() {
        val spec=JSONObject(File("src/debug/assets/companion/NS2J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals(305,plan.names.size)
        assertEquals(300,plan.rows.indices.step(PagePlan.STRIDE).count { plan.rows[it+4]==3 })
        val row=mutableMapOf("bearing" to 0x3555551a,"world" to 0x80205280.toInt(),"layer" to 0x801eb720.toInt())
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertNotNull(read())
        row["layer"]=0x801f7a10.toInt()
        assertEquals(PageRules.HELD,read())
        row["bearing"]=0
        assertNull(read())
        row["titleCmd"]=0xfd100000.toInt()
        row["sign"]=0x801bcab8.toInt()
        assertEquals(1,read()?.get("@title"))
    }
}
