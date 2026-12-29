package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CountryRunTest {
    @Test fun menuTimingDoesNotIdentifyTheCourse() {
        val spec = JSONObject(File("src/main/assets/companion/NCRE.json").readText())
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = names.associateWith { fields.getJSONArray(it).getInt(2) }.toMutableMap()
        fun page() = PageRules.values(spec, names, names.map { values.getValue(it) }.toIntArray(), emptySet())
        val plan = PagePlan.of(spec)
        fun bounds(key: String): List<Int> {
            val offset = plan.names.indexOf(key) * PagePlan.STRIDE
            return plan.rows.slice(offset + 2..offset + 3)
        }
        assertEquals(listOf(1, 1), bounds("loaded"))
        assertEquals(listOf(1, 1), bounds("grid"))
        assertEquals(listOf(1288, 1288), bounds("country"))
        for (race in listOf(0x12e2000, 0x12e5800, 0x12ef800, 0x1e88e00)) {
            values["race"] = race
            assertNotNull(page())
        }
        values["paused"] = 1
        assertEquals(PageRules.HELD, page())
        values["paused"] = 0
        values["race"] = 0x12e3800
        assertNull(page())
    }
}
