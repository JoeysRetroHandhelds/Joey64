package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ClayMoldTest {
    @Test fun changingEitherLivePaletteInvalidatesTheDecodedMatch() {
        val spec = JSONObject(File("src/main/assets/companion/NCFE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        val matches = spec.getJSONObject("matchArt")
        assertTrue(matches.has(spec.getString("artSha256")))
        for (digest in matches.keys()) {
            val pair = matches.getJSONArray(digest)
            spec.put("decodedTeams", pair)
            values["sideAID"] = pair.getInt(0)
            values["sideBID"] = pair.getInt(1)
            assertNotNull(page())
            for (side in listOf("sideAID", "sideBID")) {
                val tag = values.getValue(side)
                values[side] = tag xor 1
                assertNull(page())
                values[side] = tag
            }
        }
    }
}
