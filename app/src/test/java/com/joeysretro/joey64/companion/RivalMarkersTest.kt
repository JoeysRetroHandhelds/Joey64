package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.hypot

class RivalMarkersTest {
    @Test fun sixCourseSpritesPerRegion() {
        for ((code, base) in mapOf("NAGE" to 11320, "NAGJ" to 10212, "NAGP" to 17608)) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            val pointer = plan.names.indexOf(if (code == "NAGP") "coursePtr" else "course")
            val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
            val keys = (0 until images.length()).map { images.getJSONArray(it).getString(0) }.toSet()
            val raw = IntArray(plan.names.size) { plan.rows[it * PagePlan.STRIDE + 2] }
            for (delta in 0..72) {
                raw[pointer] = base + delta
                val row = PageRules.values(spec, plan.names, raw, keys)
                if (delta % 12 != 0 || delta == 72) {
                    assertNull("$code +$delta", row)
                    continue
                }
                val course = (if (code == "NAGJ") 10212 else 11320) + delta
                assertEquals("$code +$delta", course, row?.get("course"))
                for (prefix in listOf("map", "label", "view")) assertTrue("$code $prefix$course", "$prefix$course" in keys)
            }
        }
    }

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
