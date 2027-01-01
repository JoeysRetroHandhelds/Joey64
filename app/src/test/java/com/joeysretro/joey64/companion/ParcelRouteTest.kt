package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ParcelRouteTest {
    @Test fun beachArrowStopsDuringPauseAndRejectsOtherScenes() {
        val spec=JSONObject(File("src/main/assets/companion/NTXP.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("parcelRoute",plan.title?.scene)
        val row=mutableMapOf("scene" to 52,"level" to 750208313,"active" to 1f.toBits(),"scale" to (-1.29f).toBits(),
            "arrowX" to (-90f).toBits(),"arrowY" to 93f.toBits(),"@resident" to 0)
        row["buffer"]=0x80450900.toInt()
        row["length"]=0x2d20
        for (b in 0..1) for (k in 0..1) for (i in 0..2) row["box$b$k$i"]=0
        for (i in 0..2) row["box11$i"]=0x8061cf78.toInt()
        assertEquals(1,ParcelRoute.parcelFrame(row))
        row["box111"]=0x8061cb78.toInt()
        assertNull(ParcelRoute.parcelFrame(row))
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["arrowX"],read()?.get("arrowX"))
        row["active"]=0
        assertEquals(PageRules.HELD,read())
        row["level"]=0x04780479
        assertNotEquals(PageRules.HELD,read())
        val scene=plan.names.indexOf("scene")*PagePlan.STRIDE
        // This number differs with the language and the menus gone through before the beach.
        assertEquals(1,plan.rows[scene+2])
        assertEquals(99,plan.rows[scene+3])
    }
}
