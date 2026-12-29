package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MatchPlansTest {
    @Test fun eachFightNeedsItsOwnBankAndAFreshReading() {
        val spec = JSONObject(File("src/main/assets/companion/NBFE.json").readText())
        val first = PagePlan.of(spec)
        val matches = MatchPlans(spec, first)
        val input = IntArray(first.names.size)
        fun pair(a: Int, b: Int) {
            input[first.names.indexOf("fighter0ID")] = a
            input[first.names.indexOf("fighter1ID")] = b
        }
        fun unchanged() = matches.ready(input) { error("Unexpected plan change") }
        pair(6, 0)
        assertTrue(unchanged())
        pair(5, 4)
        assertFalse(unchanged())
        pair(6, 4)
        assertFalse(matches.ready(input) { false })
        val art = spec.getJSONObject("matchArt")
        for ((a, b, palette) in listOf(Triple(6,4,0x34b3d0), Triple(5,0,0x364f10),
            Triple(7,0,0x36d390), Triple(6,0,0x359cb0))) {
            pair(a, b)
            var installed = false
            assertFalse(matches.ready(input) { rows ->
                installed = true
                val base = first.names.size
                assertEquals(palette, rows[(base + 4) * PagePlan.STRIDE])
                assertEquals(palette + 568, rows[(base + 5) * PagePlan.STRIDE])
                assertTrue((0 until 6).sumOf { rows[(base + it) * PagePlan.STRIDE + 2] } <= 96 * 1024)
                true
            })
            assertTrue(installed)
            assertTrue(unchanged())
            val verified = art.keys().asSequence().map { art.getJSONArray(it) }
                .single { it.getInt(0) == a && it.getInt(1) == b }
            spec.put("decodedTeams", verified)
            input[first.names.indexOf("clock")] = 42
            assertEquals(42, PageRules.values(spec, first.names, input, emptySet())?.get("clock"))
            pair(a, b xor 4)
            assertNull(PageRules.values(spec, first.names, input, emptySet()))
        }
    }
}
