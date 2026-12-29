package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BubblePressTest {
    @Test fun bothPuzzleModesHonorPauseAndRejectOtherBoards() {
        val spec = JSONObject(File("src/main/assets/companion/NB3E.json").readText())
        val names = PagePlan.of(spec).names
        val row = names.associateWith { 0 }.toMutableMap()
        row.putAll(mapOf("scene" to 2, "active" to 136, "depth" to 14, "sand" to 59725,
            "loaded" to 2, "reserve" to 3, "points3" to 4, "p7" to 4, "p17" to 255))
        fun page() = PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), emptySet())
        for (mode in listOf(7, 17)) {
            row["mode"] = mode
            assertEquals(4, page()?.get("points3"))
            row["pause"] = 1
            assertEquals(PageRules.HELD, page())
            row["pause"] = 0
        }
        row["depth"] = 28
        assertNull(page())
        row["depth"] = 14
        for (mode in listOf(5, 6, 12)) {
            row["mode"] = mode
            assertNull(page())
        }
    }
}
