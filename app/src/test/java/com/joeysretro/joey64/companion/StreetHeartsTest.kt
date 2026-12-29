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
        val row=mutableMapOf("rise" to 160f.toBits(),"heart" to 0x802fb538.toInt(),
            "pause" to 0,"dialogue" to 0,"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["rise"],read()?.get("rise"))
        for (key in listOf("pause","dialogue")) {
            row[key]=1
            assertEquals(PageRules.HELD,read())
            row[key]=0
        }
        row["heart"]=0
        assertNull(read())
    }
}
