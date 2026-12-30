package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PhotoRoomTest {
    @Test fun skipTheWindowAndStopWhenEnteringOptions() {
        val spec=JSONObject(File("src/debug/assets/companion/NMPJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("photoRoom",plan.title?.scene)
        assertEquals(560,plan.title?.width)
        assertEquals(358,plan.title?.height)
        fun read(door:Int,moving:Int=0,room:Int=0x40f):Map<String,Int>? {
            val row=mapOf("door" to door,"moving" to moving,"room" to room,"@resident" to 0)
            return PageRules.values(spec,plan.names,plan.names.map { row.getValue(it) }.toIntArray(),emptySet())
        }
        for (i in listOf(0,1,3,4,5,6,7)) assertEquals(i,read(i)?.get("door"))
        assertNull(read(2,1))
        val room=plan.names.indexOf("room")*PagePlan.STRIDE
        assertEquals(0x40f,plan.rows[room+2])
        assertEquals(0x40f,plan.rows[room+3])
        assertEquals(1,plan.rows[plan.names.indexOf("moving")*PagePlan.STRIDE+3])
    }
}
