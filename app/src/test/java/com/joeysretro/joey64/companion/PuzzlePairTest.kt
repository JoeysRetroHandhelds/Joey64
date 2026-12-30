package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PuzzlePairTest {
    @Test fun playerAndRivalScores() {
        val spec = JSONObject(File("src/debug/assets/companion/NPZJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("puzzlePair", plan.title?.scene)
        val base = 0x801f3200.toInt()
        val values = mutableMapOf("scoreA" to 120, "scoreB" to 40,
            "match" to 117637376, "floor" to 1107176,
            "next0" to 28, "next1" to 24, "next2" to 20, "next3" to 28,
            "clock0" to base, "clock1" to base, "clock2" to base+272, "clock3" to base)
        fun read() = PageRules.values(spec,plan.names,plan.names.map { values[it] ?: 0 }.toIntArray(),emptySet())
        assertEquals(120, read()!!["scoreA"])
        assertEquals(40, read()!!["scoreB"])
        values["next0"] = 17
        assertNull(read())
    }
}
