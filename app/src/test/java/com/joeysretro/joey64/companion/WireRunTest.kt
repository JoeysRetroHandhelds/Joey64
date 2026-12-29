package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class WireRunTest {
    @Test fun retryFollowsTheNewWandAndDials() {
        val spec = JSONObject(File("src/debug/assets/companion/NIRJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("wireRun", plan.title?.scene)
        fun pointer(key: String, vararg hops: Int) {
            val row = plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(hops.size,plan.rows[row+8])
            assertArrayEquals(hops,plan.rows.copyOfRange(row+9,row+9+hops.size))
        }
        pointer("wandX",4,20)
        pointer("wandY",4,22)
        pointer("tens",42)
        pointer("ones",90)
        assertEquals(352,WireRun.mapX(1152))
        assertEquals(456,WireRun.mapY(64))
        assertEquals(488,WireRun.mapY(-64))
    }
}
