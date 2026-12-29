package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CupPitchTest {
    @Test fun holdOnlyWhenTheMatchFlagsAreInOrder() {
        val spec = JSONObject(File("src/main/assets/companion/NJPE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        val flags = spec.getJSONObject("matchArt")
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        assertEquals(3, flags.length())
        for (hash in flags.keys()) {
            val teams = flags.getJSONArray(hash)
            spec.put("decodedTeams", teams)
            values["teamB"] = teams.getInt(1)
            values["right"] = mapOf(2 to 833, 5 to 53249, 24 to 65535).getValue(teams.getInt(1))
            assertNotNull(page())
            values["menu"] = 1
            assertEquals(PageRules.HELD, page())
            values["menu"] = 0
            values["teamB"] = 10
            assertNull(page())
        }
    }
}
