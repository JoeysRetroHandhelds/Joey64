package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.hypot

class RivalMarkersTest {
    @Test fun regionalListsAndPointerLimits() {
        val counts = mapOf("NEPE" to 0x1aa00c, "NEPJ" to 0x1ad27c, "NEPP" to 0x1b2cac,
            "NAGE" to 0x13fc91, "NAGJ" to 0x13cd11, "NAGP" to 0x13eff1)
        for ((code, address) in counts) {
            val plan = PagePlan.of(JSONObject(File("src/main/assets/companion/$code.json").readText()))
            fun field(name: String, column: Int = 0) = plan.rows[plan.names.indexOf(name) * PagePlan.STRIDE + column]
            assertEquals(address, field("gridSize"))
            if (code.startsWith("NEP")) {
                for (slot in 1..11) for (key in listOf("rivalX$slot", "rivalY$slot")) {
                    assertEquals(field("object") + 136 * slot, field(key))
                    assertEquals(plan.names.indexOf("gridSize"), field(key, 5))
                    assertEquals(slot + 1, field(key, 6))
                    assertEquals(0, field(key, 7))
                    assertEquals(1, field(key, 8))
                }
            } else for (slot in 1..7) {
                assertEquals(field("x") + 12 * slot, field("rivalXY$slot"))
                assertEquals(field("sprite") + 12 * slot, field("sprite$slot"))
            }
        }
    }

    @Test fun trialAndSplitScreen() {
        val values = mutableMapOf("position" to 65535, "driverType1" to 0x41414949)
        assertFalse(RivalMarkers.racing(values, 1))
        values["driverType1"] = 0x4c6f636c
        assertTrue(RivalMarkers.racing(values, 1))
        values["position"] = 1
        values["driverType1"] = 0x41414949
        assertTrue(RivalMarkers.racing(values, 1))
    }

    @Test fun mapSpritesUseVisibleColors() {
        val v = mutableMapOf("sprite" to 20, "sprite1" to 32, "rivalXY1" to 0x280064, "rgba1" to 0xff5000ff.toInt())
        assertEquals(0xffff5000.toInt(), RivalMarkers.spriteColor(v, 1))
        v["sprite1"] = 0
        assertNull(RivalMarkers.spriteColor(v, 1))
        v["sprite1"] = 20
        v["rgba1"] = 0
        assertNull(RivalMarkers.spriteColor(v, 1))
    }

    @Test fun crowdedStart() {
        for (r in listOf(12f, 20f)) {
            val gap = if (r == 12f) 31f else 45f
            val layout = RivalMarkers(620f, 500f, r, gap)
            val dots = List(if (r == 12f) 11 else 7) { requireNotNull(layout.add(620f, 500f, it)) }
            for ((i, dot) in dots.withIndex()) {
                assertTrue(hypot(dot.x - 620f, dot.y - 500f) >= gap + r)
                for (other in dots.take(i)) assertTrue(hypot(dot.x - other.x, dot.y - other.y) >= 2*r + 3)
            }
        }
    }
}
