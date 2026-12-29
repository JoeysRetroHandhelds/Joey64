package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HardwoodTest {
    @Test fun allFourScoreboardMarkersMustBeFromOneLocation() {
        val spec = JSONObject(File("src/main/assets/companion/NXGE.json").readText())
        val names = spec.getJSONObject("fields").keys().asSequence().toList()
        val row = names.associateWith { 0 }.toMutableMap()
        row["home"] = 2
        row["away"] = 10
        fun page() = PageRules.values(spec, names, names.map { row.getValue(it) }.toIntArray(), emptySet())
        val markers = mapOf("scores" to 4353, "panel" to 3584, "ball" to 14112, "quarter" to 12593)
        for (mask in 0..15) {
            markers.entries.forEachIndexed { i, (key, value) ->
                val moved = mask and (1 shl i) != 0
                row[key] = if (moved) 0 else value
                row[key+"2"] = if (moved) value else 0
            }
            assertEquals(mask == 0 || mask == 15, page() != null)
        }
        row["away"] = 100
        assertNull(page())
    }
}
