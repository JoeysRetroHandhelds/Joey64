package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BellPocketTest {
    @Test fun onlyAlignedHeartDigitsAndTheFiveCharactersOutsideThePause() {
        val spec=JSONObject(File("src/main/assets/companion/NDRJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("bellPocket",plan.title?.scene)
        assertEquals(24*PagePlan.STRIDE,plan.title?.requests?.size)
        val row=mutableMapOf("height" to 101f.toBits(),"heart" to 0x801cf6d0.toInt(),"digit" to 0x801d00d0.toInt(),
            "pause" to 0,"face" to 0,"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["digit"],read()?.get("digit"))
        row["pause"]=1
        assertEquals(PageRules.HELD,read())
        row["pause"]=0
        for (face in 0..4) {
            row["face"]=face
            assertEquals(face,read()?.get("face"))
        }
        row["face"]=5
        assertNull(read())
        row["face"]=4
        row["digit"]=0x801d00d4.toInt()
        assertNull(read())
    }
}
