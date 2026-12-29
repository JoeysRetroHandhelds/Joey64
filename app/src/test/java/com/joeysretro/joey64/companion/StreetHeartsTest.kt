package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class StreetHeartsTest {
    @Test fun streetJumpRequiresTheHeartAndStopsDuringTextOrPause() {
        val spec=JSONObject(File("src/debug/assets/companion/N3DJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("streetHearts",plan.title?.scene)
        val row=mutableMapOf("rise" to 160f.toBits(),"task" to 0x80120638.toInt(),
            "length" to 0x7420,"end" to 0xdf000000.toInt(),
            "pause" to 0,"dialogue" to 0,"@resident" to 0)
        for(i in 0..5) {
            row["half$i"]=0x802fb4a8.toInt()+144*(i%2)
            val k=plan.names.indexOf("half$i")*PagePlan.STRIDE
            assertEquals(plan.names.indexOf("length"),plan.rows[k+5])
            assertEquals(0x1276fc+152*i,plan.rows[k]+row.getValue("length")*plan.rows[k+7])
        }
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["rise"],read()?.get("rise"))
        for (key in listOf("pause","dialogue")) {
            row[key]=1
            assertEquals(PageRules.HELD,read())
            row[key]=0
        }
        row["half4"]=0
        assertNull(read())
    }
}
