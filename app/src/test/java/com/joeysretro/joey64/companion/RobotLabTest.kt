package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class RobotLabTest {
    @Test fun selectedTextureAndVertexChooseTheWalkingFrame() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NR7J.json").readText()))
        assertEquals("robotLab",plan.title?.scene)
        val row=plan.names.indexOf("s")*PagePlan.STRIDE
        assertEquals(0xf0008,plan.rows[row])
        assertEquals(plan.names.indexOf("vertex"),plan.rows[row+5])
        assertEquals(1,plan.rows[row+7])
        assertEquals(listOf(0,4,8,9),listOf(0x9b28,0xbb28,0xdb28,0xe328).map { RobotLab.frame(it) })
        assertNull(RobotLab.frame(5))
        assertEquals(0,RobotLab.left(32))
        assertEquals(32,RobotLab.left(2080))
    }
}
