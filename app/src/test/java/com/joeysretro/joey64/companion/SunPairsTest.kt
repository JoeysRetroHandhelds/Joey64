package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SunPairsTest {
    @Test fun thePlayersReadDifferentPositionsInTheSameQueue() {
        val spec=JSONObject(File("src/debug/assets/companion/NPYJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("sunPairs",plan.title?.scene)
        assertEquals(232,plan.title?.height)
        assertEquals(18*PagePlan.STRIDE,plan.title?.requests?.size)
        val row=mutableMapOf("running" to 356,"pos0" to 8,"pos1" to 12,"score0" to 13,"score1" to 29)
        for (side in 0..1) {
            row["queue$side"]=0x80163720.toInt()
            for ((part,delta) in listOf(-3,-4,-1,-2).withIndex()) {
                val name="next$side$part"
                val j=plan.names.indexOf(name)*PagePlan.STRIDE
                val index=plan.rows[j+5]
                assertEquals("pos$side",plan.names[index])
                val pos=row.getValue("pos$side")
                assertEquals(0x163720+pos+delta,plan.rows[j]+(pos-plan.rows[j+6])*plan.rows[j+7])
                row[name]=1+part
            }
        }
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertNotNull(read())
        row["pause"]=0x30203
        assertEquals(PageRules.HELD,read())
        row["pause"]=0
        row["queue1"]=0x80163820.toInt()
        assertNull(read())
        row["queue1"]=0x80163720.toInt()
        val run=plan.names.indexOf("running")*PagePlan.STRIDE
        assertEquals(356,plan.rows[run+2])
        assertEquals(356,plan.rows[run+3])
    }
}
