package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RallyGarageTest {
    @Test fun lettersComeFromTheCartridgeAndLimitsFromTheCar() {
        for (code in listOf("NL2E", "NL2J", "NL2P", "NL2X")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            // Only the part names are read from memory: the race moves its letters, and drops them in a pause.
            val chunks = spec.getJSONArray("chunks")
            assertEquals(52, (0 until chunks.length()).sumOf { chunks.getJSONArray(it).getInt(1) })
            assertEquals("rnc1", spec.getJSONObject("cartridge").getJSONArray("banks").getJSONObject(0).getString("codec"))
            val plan = PagePlan.of(spec)
            for ((i, name) in plan.names.withIndex()) if (name.startsWith("cap")) {
                val row = plan.rows.slice(i * PagePlan.STRIDE until (i + 1) * PagePlan.STRIDE)
                assertTrue(name, row[2] > 0 && row[3] >= 15150) // none before a race, and never divided by
            }
            val at = { key: String -> spec.getJSONObject("fields").getJSONArray(key).getString(0).toInt(16) }
            assertEquals(at("cap0") + 16, at("cap8"))
        }
    }
}
