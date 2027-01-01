package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RazorClockTest {
    @Test fun clockFollowsLoadedTimedParksRegardlessOfRider() {
        val spec=JSONObject(File("src/main/assets/companion/NFQE.json").readText())
        val names=PagePlan.of(spec).names
        val ticks=spec.getJSONObject("fields").getJSONArray("ticks")
        assertTrue(ticks.getInt(3)>=180*4096)
        assertEquals(599,ticks.getInt(3) ushr 12)
        for (level in 0..8) {
            val raw=IntArray(names.size)
            raw[names.indexOf("level")]=level
            raw[names.indexOf("ticks")]=180*4096
            raw[names.indexOf("parkRecord")]=0x800cc95c.toInt()+188*level
            fun page(mode: Int): Map<String,Int>? {
                raw[names.indexOf("session")]=mode
                return PageRules.values(spec,names,raw,setOf("plate","font"))
            }
            assertNotNull(page(if (level<3) 0 else 1))
            assertNotNull(page(5))
            assertNull(page(3))
            assertNull(page(9))
            for ((time,seconds) in listOf(383820 to 93,451064 to 110,450989 to 110)) {
                raw[names.indexOf("ticks")]=time
                assertEquals(seconds,page(0)!!.getValue("ticks") ushr 12)
            }
            raw[names.indexOf("level")]=(level+1)%9
            assertNull(page(0))
        }
    }
}
