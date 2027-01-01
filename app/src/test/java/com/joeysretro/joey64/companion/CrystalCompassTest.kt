package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CrystalCompassTest {
    @Test fun compassAndCrystalsWaitDuringDialogueAndCameraCuts() {
        val spec=JSONObject(File("src/main/assets/companion/ND2J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("crystalCompass",plan.title?.scene)
        assertEquals(0x2158e0,plan.title?.requests?.first())
        assertEquals(14*PagePlan.STRIDE,plan.title?.requests?.size)
        val row=mutableMapOf("heading" to 181,"crystals" to 3,"playing" to 1,"input" to 1,
            "needle" to 0x800802a4.toInt(),"counter" to 0x80080694.toInt(),"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertEquals(row["heading"],read()?.get("heading"))
        assertEquals(row["crystals"],read()?.get("crystals"))
        for (key in listOf("input","playing")) {
            row[key]=0
            assertEquals(PageRules.HELD,read())
            row[key]=1
        }
        row["needle"]=7
        assertNull(read())
        row["needle"]=0x800802a4.toInt()
        row["counter"]=0
        assertNull(read())
    }

    @Test fun liveObjectsSupplyBothReadingsAndTheirPictures() {
        val spec=JSONObject(File("src/main/assets/companion/ND2J.json").readText())
        val plan=PagePlan.of(spec)
        for ((key,base,offset) in listOf(Triple("heading",0x1016a4,162),Triple("crystals",0x1016c0,88))) {
            val row=plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(base,plan.rows[row])
            assertEquals(1,plan.rows[row+8])
            assertEquals(offset,plan.rows[row+9])
        }
        val chunks=spec.getJSONArray("chunks")
        for (i in 0 until chunks.length()) {
            val chain=chunks.getJSONArray(i).getJSONArray(3)
            assertEquals(152,chain.getInt(0))
            assertEquals(if(i%2==0) 108 else 12,chain.getInt(1))
            assertEquals(0,chain.getInt(2))
        }
    }
}
