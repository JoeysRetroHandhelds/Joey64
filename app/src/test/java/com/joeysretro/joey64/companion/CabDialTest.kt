package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CabDialTest {
    @Test fun runThroughFirstPassageOnly() {
        val spec=JSONObject(File("src/debug/assets/companion/ND6J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("cabDial",plan.title?.scene)
        val row=mutableMapOf("gauge" to 0x8029a630.toInt(),"clock" to 427891,
            "due" to 429200,"speed" to 1100099866,"meters" to 1332)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertNotNull(read())
        row["paused"]=1
        assertEquals(PageRules.HELD,read())
        row["paused"]=0
        for (key in listOf("gauge","due","ended","speed","meters")) {
            val saved=row[key] ?: 0
            row[key]=if (key=="ended") 1 else Int.MAX_VALUE
            assertNull(read())
            row[key]=saved
        }
    }
}
