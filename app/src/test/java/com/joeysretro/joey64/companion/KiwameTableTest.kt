package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class KiwameTableTest {
    @Test fun handAndDrawAcrossRevisions() {
        val base=JSONObject(File("src/debug/assets/companion/NKMJ.json").readText())
        val revision=PageCopies.select(base,base.getJSONObject("copies").keys().next())!!
        for ((spec,address,hand) in listOf(
            Triple(base,"274620",listOf(6,7,7,22,25,36,38,38,39,41,50,53,53,21)),
            Triple(revision,"276ae0",listOf(1,3,5,5,8,18,21,22,33,34,35,40,52,51))
        )) {
            val plan=PagePlan.of(spec)
            assertEquals("kiwameTable",plan.title?.scene)
            assertEquals(address,spec.getJSONObject("fields").getJSONArray("tile0").getString(0))
            val values=mutableMapOf("cursor" to 13,"turn" to 14,"table" to 65535)
            hand.forEachIndexed { i,tile -> values["tile$i"]=tile }
            fun read()=PageRules.values(spec,plan.names,plan.names.map { values[it] ?: 0 }.toIntArray(),setOf("faces0","faces1","faces2"))
            assertEquals(hand.last(),read()!!["tile13"])
            values.putAll(mapOf("cursor" to 0,"turn" to 0,"tile13" to 0))
            assertEquals(0,read()!!["tile13"])
            values["tile0"]=16
            assertNull(read())
        }
    }

    @Test fun tileFacesMatchSuitBoundaries() {
        assertEquals(listOf(28,36,0,8,14,22,42,46,48,-1),
            listOf(1,9,17,25,33,41,49,53,55,0).map(KiwameTable::face))
    }
}
