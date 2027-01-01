package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GridPositionTest {
    @Test fun standingsWaitForHudAndRejectDuplicatePlaces() {
        val file = listOf("debug", "main").map { File("src/$it/assets/companion/NF2P.json") }.single { it.exists() }
        val spec = JSONObject(file.readText())
        val plan = PagePlan.of(spec)
        val row = mutableMapOf("driver" to 7, "hudRank" to 8, "hold" to 0, "finish" to 0)
        repeat(22) {
            row["id$it"] = it
            row["rank$it"] = it + 1
        }
        fun read() = PageRules.values(spec, plan.names, plan.names.map(row::getValue).toIntArray(), emptySet())
        assertNotNull(read())
        // A Grand Prix has its qualifying list here from the start, an exhibition race none.
        row["finish"] = 21
        assertNotNull(read())
        row["rank7"] = 9
        row["rank8"] = 8
        assertNull(read())
        row["hudRank"] = 9
        assertNotNull(read())
        row["rank8"] = 9
        assertNull(read())
        row["rank8"] = 8
        row["hold"] = 1
        assertEquals(PageRules.HELD, read())
    }
}
