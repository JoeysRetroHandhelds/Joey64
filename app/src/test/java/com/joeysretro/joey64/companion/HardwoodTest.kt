package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HardwoodTest {
    @Test fun scoresShowOnlyWhereBothScoreboardPicturesAreLoaded() {
        for (code in listOf("NXGE", "NXGP")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val names = spec.getJSONObject("fields").keys().asSequence().toList()
            val row = mutableMapOf("home" to 2, "away" to 10, "scores" to 4353, "ball" to 14112)
            fun page() = PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), emptySet())
            assertNotNull(page())
            for ((key, value) in mapOf("scores" to 4353, "ball" to 14112)) {
                row[key] = 0
                assertNull(page())
                row[key] = value
            }
            row["away"] = 100
            assertNull(page())
        }
    }

    // The ball is 2,030 bytes: its last two and the two after it are read from a clear corner of the ball itself.
    @Test fun picturesAreFollowedFromTheGamesOwnPointers() {
        val plan = PagePlan.of(JSONObject(File("src/main/assets/companion/NXGE.json").readText()))
        val at = plan.names.size * PagePlan.STRIDE
        val rows = plan.rows.drop(at).chunked(PagePlan.STRIDE).filter { it[4] == 0 }
        assertEquals(listOf(5600, 32, 2028, 4, 512), rows.map { it[2] })
        assertEquals(listOf(1, 0, 1, 1, 0), rows.map { it[8] })
        assertEquals(listOf(0, 0, 0, 2024, 0), rows.map { it[9] })
        assertTrue(rows.all { it[1] == 0 && it[3] == 0 })
    }
}
