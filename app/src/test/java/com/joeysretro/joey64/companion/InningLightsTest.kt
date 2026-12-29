package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InningLightsTest {
    @Test fun countAndBreakBetweenBatters() {
        for (code in listOf("NJ5J","NP6J","NPEJ","NPAJ","NP4J")) checkCount(code)
    }

    private fun checkCount(code:String) {
        val base=JSONObject(File("src/debug/assets/companion/$code.json").readText())
        val sums=listOf(base.getString("sha256"))+base.getJSONObject("copies").keys().asSequence().toList()
        assertEquals(if (code=="NJ5J" || code=="NP6J") 3 else 2,sums.size)
        for(sum in sums) {
            val spec=requireNotNull(PageCopies.select(base,sum))
            val plan=PagePlan.of(spec)
            assertEquals(if (code=="NPEJ") "inningSky" else if (code=="NP4J") "inningDome" else "inningLights",plan.title?.scene)
            val row=mutableMapOf("strikes" to 2,"balls" to 1,"outs" to 2,"inning" to 1,
                "half" to 0,"pause" to 0,"board" to 1704394751,"uniform" to 53459)
            if (code=="NP4J") {
                row["board"]=1154809855
                row["uniform"]=2307
            }
            fun read()=PageRules.values(spec,plan.names,plan.names.map{row[it]?:0}.toIntArray(),emptySet())
            assertEquals(2,read()?.get("strikes"))
            row["pause"]=1
            assertEquals(PageRules.HELD,read())
            row["pause"]=0
            row["half"]=1
            for(key in listOf("strikes","balls","outs")) row[key]=0
            if (code=="NP4J") assertNull(read()) else assertEquals(0,read()?.get("outs"))
            row["half"]=0
            row["balls"]=4
            assertNull(read())
        }
    }
}
