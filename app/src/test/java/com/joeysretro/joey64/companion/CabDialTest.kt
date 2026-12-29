package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CabDialTest {
    @Test fun runThroughFirstPassageOnly() {
        val spec=JSONObject(File("src/main/assets/companion/ND6J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("cabDial",plan.title?.scene)
        val row=mutableMapOf("gauge" to 0x8029a630.toInt(),"clock" to 427891,
            "due" to 429200,"speed" to 1100099866,"meters" to 1332)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertNotNull(read())
        row["paused"]=1
        assertEquals(PageRules.HELD,read())
        row["paused"]=0
        row["gauge"]=Int.MAX_VALUE
        assertNull(read())
        // These checks happen in the native read, before PageRules.values.
        for ((key,limit) in mapOf("due" to 429200,"ended" to 0,"speed" to 1107645781,"meters" to 1639)) {
            val offset=plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(if (key=="due") limit else 0,plan.rows[offset+2])
            assertEquals(limit,plan.rows[offset+3])
        }
    }
}
