package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ScenarioPairTest {
    @Test fun movementOverlayUsesTheSameOriginAsTheBay() {
        val spec=JSONObject(File("src/debug/assets/companion/NS4J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("scenarioPair",plan.title?.scene)
        assertEquals(143,plan.names.count { it.startsWith("land") })
        assertEquals(59,plan.names.count { it.startsWith("move") })
        assertEquals(0x2b4ac,plan.rows[plan.names.indexOf("cursor")*PagePlan.STRIDE])
        assertEquals(6f,ScenarioPair.column(0x260080),0f)
        assertEquals(0f,ScenarioPair.row(0x260080),0f)
        assertEquals(9f,ScenarioPair.column(0x320240),0f)
        assertEquals(7f,ScenarioPair.row(0x320240),0f)
    }
}
