package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CoastTrailTest {
    @Test fun eachRiderFollowsThePlayerTableOnBothRaceStarts() {
        val spec = JSONObject(File("src/main/assets/companion/NGBE.json").readText())
        val plan = PagePlan.of(spec)
        fun field(name: String, offset: Int): Int {
            val i = plan.names.indexOf(name) * PagePlan.STRIDE
            assertEquals(0x92ed4, plan.rows[i])
            assertEquals(1, plan.rows[i + 8])
            assertEquals(offset, plan.rows[i + 9])
            return i
        }
        repeat(12) { rider ->
            val base = -124 * rider
            val type = when (rider) {
                0 -> "bike"
                1 -> "opponent"
                else -> "opponent$rider"
            }
            val i = field(type, base + 84)
            val expected = if (rider == 0) 0x80023340.toInt() else 0x8002fb30.toInt()
            assertEquals(expected, plan.rows[i + 2])
            assertEquals(expected, plan.rows[i + 3])
            assertEquals(1, plan.rows[field("x$rider", base) + 4])
            assertEquals(1, plan.rows[field("z$rider", base + 8) + 4])
        }
    }
}
