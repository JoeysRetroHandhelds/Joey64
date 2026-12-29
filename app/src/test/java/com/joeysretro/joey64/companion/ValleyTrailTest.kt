package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ValleyTrailTest {
    @Test fun bothTitleLayersFitAlongsideTheExploredFloor() {
        val spec=JSONObject(File("src/debug/assets/companion/NSIJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("valleyTrail",plan.title?.scene)
        assertEquals(4*PagePlan.STRIDE,plan.title!!.requests.size)
        assertTrue(plan.rows.size<=320*PagePlan.STRIDE)
        val data=mutableMapOf("font" to 0x8013d980.toInt(),"x" to 52,"y" to 19,
            "floor" to 1,"level" to 1,"hp1" to 1,"hp2" to 5,"cap1" to 1,"cap2" to 5,
            "last" to 0x11000000,"room58" to 8257536,"seen58" to 67092480)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { data[it] ?: 0 }.toIntArray(),emptySet())
        assertNotNull(read())
        data["floor"]=2
        assertNotNull(read())
        data["floor"]=3
        assertNull(read())
        data["floor"]=1
        data["last"]=0
        assertNull(read())
    }
}
