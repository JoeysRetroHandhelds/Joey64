package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ToukonRingTest {
    @Test fun singlesCountersRequireBothWrestlersAndTheRing() {
        val spec = JSONObject(File("src/debug/assets/companion/NTOJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("toukonRing", plan.title?.scene)
        val values = mutableMapOf("redMoves" to 0x1200f4, "blueMoves" to 0x2490249,
            "redArt" to 0x7a6ac67c, "blueArt" to 0xc5c335ac.toInt(), "ring" to 0x2f302c31)
        listOf(85, 84, 44, 70).forEachIndexed { i, n ->
            values["red$i"] = n
            values["blue$i"] = 115
        }
        fun read() = PageRules.values(spec, plan.names, plan.names.map { values[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(44, read()!!["red2"])
        assertEquals(115, read()!!["blue3"])
        for (field in listOf("redArt", "blueArt", "ring", "redMoves", "blueMoves")) {
            val start = plan.names.indexOf(field) * PagePlan.STRIDE
            assertEquals(values.getValue(field), plan.rows[start + 2])
            assertEquals(values.getValue(field), plan.rows[start + 3])
        }
        for (corner in listOf("red", "blue")) for (i in 0..3) {
            val start = plan.names.indexOf(corner + i) * PagePlan.STRIDE
            assertEquals(1, plan.rows[start + 1])
            assertEquals(0, plan.rows[start + 2])
            assertEquals(120, plan.rows[start + 3])
        }
    }

    @Test fun sequelUsesItsOwnCountersAndLiveNameStrips() {
        val spec = JSONObject(File("src/debug/assets/companion/NT3J.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("toukonSecond", plan.title?.scene)
        for ((corner, address) in listOf("red" to 0x29664c, "blue" to 0x2a5024)) {
            for (i in 0..3) {
                val start = plan.names.indexOf(corner + i) * PagePlan.STRIDE
                assertEquals(address + i, plan.rows[start])
                assertEquals(135, plan.rows[start + 3])
            }
        }
        val chunks = spec.getJSONArray("chunks")
        assertEquals(0x397d08, chunks.getJSONArray(0).getInt(0))
        assertEquals(0x398508, chunks.getJSONArray(1).getInt(0))
        assertTrue(runCatching { PageArtwork.verifiedBank(spec, ByteArray(2560)) }.isFailure)
    }
}
