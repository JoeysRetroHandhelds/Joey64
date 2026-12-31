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
        val words = spec.getJSONArray("flagWords")
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        assertEquals(42, words.length())
        for ((a, b) in listOf(30 to 2, 0 to 41, 6 to 1)) {
            values["teamA"] = a
            values["teamB"] = b
            values["left"] = words.getInt(a)
            values["right"] = words.getInt(b)
            assertNotNull(page())
            assertEquals(false, CupPitch.swapped(words, values))
            values["menu"] = 1
            assertEquals(PageRules.HELD, page())
            values["menu"] = 0
            values["left"] = words.getInt(b)
            values["right"] = words.getInt(a)
            assertNotNull(page())
            assertEquals(true, CupPitch.swapped(words, values))
            values["teamB"] = 10
            assertNull(page())
            values["play"] = 8
            assertEquals(1, page()?.get(PageRows.TITLE))
            values["play"] = 5
        }
    }
}
