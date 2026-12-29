package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MastersHoleTest {
    @Test fun courseUsesBothPointersAndKeepsWaialaeOrigin() {
        val spec=JSONObject(listOf("debug","main").map { File("src/$it/assets/companion/NM9J.json") }
            .single { it.exists() }.readText())
        val plan=PagePlan.of(spec)
        val banks=spec.getJSONArray("banks")
        val holes=(2 until banks.length()).map {
            banks.getJSONObject(it).getJSONArray("images").getJSONArray(0).getString(0)
        }.toSet()
        assertEquals(18,holes.size)
        val row=mutableMapOf("sections" to 13,"targets" to 0x802821d0.toInt(),"trees" to 0x80281958.toInt())
        fun result()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),holes)
        assertEquals("hole186400_184232",WaialaeBoard.hole(row))
        assertNotNull(result())
        row["paused"]=1
        assertEquals(PageRules.HELD,result())
        row["paused"]=0
        row["overlay"]=0x80108c90.toInt()
        row["card"]=1
        assertEquals(PageRules.HELD,result())
        row["overlay"]=1
        row["prompt"]=1
        row["card"]=0x28410118
        assertEquals(PageRules.HELD,result())
        row["prompt"]=0
        assertNotNull(result())
        row["trees"]=row.getValue("trees")+8
        assertNull(result())
        assertEquals("hole204800_201352",WaialaeBoard.hole(mapOf("sections" to 14,
            "targets" to 0x8024b010.toInt()+204800,"trees" to 0x8024b010.toInt()+201352)))
    }
}
