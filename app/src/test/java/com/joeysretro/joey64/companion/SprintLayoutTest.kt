package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class SprintLayoutTest {
    @Test fun dashClockRequiresOneOfTheTwoVerifiedEventMarkers() {
        val spec = JSONObject(File("src/main/assets/companion/N3HE.json").readText())
        val keys = spec.getJSONObject("fields").keys().asSequence().toList()
        val row = keys.associateWith { 0 }.toMutableMap()
        fun page() = PageRules.values(spec, keys, keys.map { row.getValue(it) }.toIntArray(), emptySet())
        row["mode"] = 11
        row["hundredths"] = 2
        assertNull(page())
        for (key in listOf("event", "dashEvent")) {
            row[key] = 13076
            assertEquals(2, page()?.get("hundredths"))
            row["pause"] = 1
            assertEquals(PageRules.HELD, page())
            row["pause"] = 0
            row["mode"] = 21
            assertNull(page())
            row["mode"] = 11
            row[key] = 0
        }
        row["event"] = 1
        row["dashEvent"] = 13076
        assertNull(page())
        row["event"] = 0
        row["mode"] = 10
        row["pause"] = 1
        assertEquals(PageRules.HELD, page())
    }
}
