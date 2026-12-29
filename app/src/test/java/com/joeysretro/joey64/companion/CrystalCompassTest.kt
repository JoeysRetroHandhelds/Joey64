package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CrystalCompassTest {
    @Test fun compassAndCrystalsWaitDuringDialogueAndCameraCuts() {
        val spec=JSONObject(File("src/debug/assets/companion/ND2J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("crystalCompass",plan.title?.scene)
        assertEquals(0x2158e0,plan.title?.requests?.first())
        assertEquals(14*PagePlan.STRIDE,plan.title?.requests?.size)
        val row=mutableMapOf("heading" to 181,"crystals" to 3,"playing" to 1,"input" to 1,
            "scene" to 6,"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["heading"],read()?.get("heading"))
        assertEquals(row["crystals"],read()?.get("crystals"))
        for (key in listOf("input","playing")) {
            row[key]=0
            assertEquals(PageRules.HELD,read())
            row[key]=1
        }
        row["scene"]=7
        assertNull(read())
    }
}
