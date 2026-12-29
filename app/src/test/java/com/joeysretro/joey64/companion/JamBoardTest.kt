package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class JamBoardTest {
    @Test fun eachTeamUsesItsOwnHudLabelAndScore() {
        val spec = JSONObject(File("src/main/assets/companion/NB9E.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        val images = spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        val keys = (0 until images.length()).map { images.getJSONArray(it).getString(0) }
        assertTrue(('A'..'Z').all { it.toString() in keys })
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        for ((side, base) in listOf("away" to 0x53ea8, "home" to 0x53ea0)) {
            for (i in 0..2) {
                val key = side + "Code" + i
                assertEquals(base+i, fields.getJSONArray(key).getString(0).toInt(16))
                assertEquals(base+16+i, fields.getJSONArray(side+i).getString(0).toInt(16))
                values[key] = 90
                assertNotNull(page())
                values[key] = 58
                assertNull(page())
                values[key] = 65
            }
            values[side+"Term"] = 65
            assertNull(page())
            values[side+"Term"] = 0
        }
    }
}
