package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CrayonDuelTest {
    @Test fun portraitsStayWithTheirFighters() {
        checkPair("NKRP",0xacb88,6,0)
        checkPair("NKRP",0xacb88,9,0)
        checkPair("NKRJ",0xac338,2,5)
    }

    private fun checkPair(code:String,base:Int,left:Int,right:Int) {
        val spec=JSONObject(File("src/debug/assets/companion/$code.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("crayonDuel",plan.title?.scene)
        assertEquals(196,plan.title?.height)
        assertEquals(base,plan.rows[plan.names.indexOf("life0")*PagePlan.STRIDE])
        assertEquals(base+240,plan.rows[plan.names.indexOf("life1")*PagePlan.STRIDE])
        val chunks=spec.getJSONArray("chunks")
        assertTrue(chunks.length()<=48)
        assertTrue((0 until chunks.length()).sumOf { chunks.getJSONArray(it).getInt(1) }<=96*1024)
        val pairs=spec.getJSONObject("matchArt")
        val key=pairs.keys().asSequence().single { pairs.getJSONArray(it).getInt(0)==left }
        spec.put("decodedTeams",pairs.getJSONArray(key))
        val row=mutableMapOf("life0" to 1,"life1" to 320,"fighter0" to left,"fighter1" to right,"pause" to 1,"@resident" to 0)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        assertNotNull(read())
        row["pause"]=5
        assertEquals(PageRules.HELD,read())
        row["pause"]=1
        row["fighter0"]=right
        assertNull(read())
    }
}
