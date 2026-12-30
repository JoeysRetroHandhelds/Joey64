package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SumoEditTest {
    @Test fun bothMetersFollowTheBout() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NO2J.json").readText()))
        assertEquals("sumoEdit",plan.title?.scene)
        assertEquals(0xed7c4,plan.rows[plan.names.indexOf("pushLeft")*PagePlan.STRIDE])
        fun pair(a:Int,b:Long)=SumoEdit.meters(mapOf("pushLeft" to a,"pushRight" to b.toInt()))
        assertEquals(58 to 100,pair(0x12007c,0xe44880b0))
        assertEquals(100 to 87,pair(0x7807c,0xe44540b0))
        assertNull(pair(0x12007c,0xe44880b4))
        assertNull(pair(0x2f807c,0xe42e40d8))
    }
}
