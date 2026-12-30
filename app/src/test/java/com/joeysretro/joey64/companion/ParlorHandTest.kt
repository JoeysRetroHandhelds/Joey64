package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ParlorHandTest {
    @Test fun localDiscardsUseTheFaceByteWithoutFlags() {
        val spec=JSONObject(File("src/debug/assets/companion/NNRJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("parlorHand",plan.title?.scene)
        val readings=mutableMapOf("count" to 14,"cursor" to 13,"discards" to 5,"table" to 0xa529)
        listOf(4,4,5,6,9,16,19,21,21,27,39,40,40,38).forEachIndexed { i,v -> readings["in$i"]=v }
        listOf(35,41,29,4,25).forEachIndexed { i,v -> readings["out$i"]=v }
        val discard=plan.names.indexOf("out2")*PagePlan.STRIDE
        assertEquals(0x2004d7,plan.rows[discard])
        assertEquals(1,plan.rows[discard+1])
        fun read()=PageRules.values(spec,plan.names,plan.names.map { readings[it] ?: 0 }.toIntArray(),setOf("cloth"))
        assertEquals(29,read()!!["out2"])
        assertEquals(listOf(24,30,21,2,17),listOf(35,41,29,4,25).map(ParlorHand::slot))
        readings["in5"]=12
        assertNull(read())
    }
}
