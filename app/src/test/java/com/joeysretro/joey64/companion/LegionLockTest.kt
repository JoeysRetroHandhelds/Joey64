package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class LegionLockTest {
    @Test fun arenaReticleRequiresAnExactFrameAndHoldsOnStart() {
        val spec=JSONObject(File("src/debug/assets/companion/NLLJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("legionLock",plan.title?.scene)
        val row=mutableMapOf("top" to 312,"base" to 384,"pause" to 0,"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        for (i in 0..8) {
            row["lock"]=0x802fbbd0.toInt()+0x2e8*i
            assertEquals(312,read()?.get("top"))
        }
        row["pause"]=4
        assertEquals(PageRules.HELD,read())
        row["pause"]=0
        row["lock"]=0x802fbbd4.toInt()
        assertNull(read())
    }
}
