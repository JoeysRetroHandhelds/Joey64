package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ZoolFieldTest {
    @Test fun townUsesTextAnchorsWithinTheMap() {
        val plan = PagePlan.of(JSONObject(File("src/debug/assets/companion/NMZJ.json").readText()))
        assertEquals("zoolField", plan.title?.scene)
        for ((name, address) in listOf("x" to 0x40040, "y" to 0x40042)) {
            val row = plan.names.indexOf(name) * PagePlan.STRIDE
            assertEquals(address, plan.rows[row])
            assertEquals(2, plan.rows[row + 1])
            for ((key, point) in ZoolField.destinations) {
                val value = if (name == "x") key.first else key.second
                assertTrue(value in plan.rows[row + 2]..plan.rows[row + 3])
                assertTrue(point.first in 0..287 && point.second in 0..223)
            }
        }
        assertEquals(42 to 167, ZoolField.destinations[68 to 148])
        assertEquals(244 to 88, ZoolField.destinations[252 to 104])
    }
}
