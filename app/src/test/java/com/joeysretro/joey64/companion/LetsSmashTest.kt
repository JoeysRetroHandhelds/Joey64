package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LetsSmashTest {
    @Test fun changingEndsKeepsTheScoreboardOrder() {
        val spec = JSONObject(File("src/main/assets/companion/NTSJ.json").readText())
        assertEquals("baselineScore", PagePlan.of(spec).title?.scene)
        val fields = spec.getJSONObject("fields")
        val names = fields.keys().asSequence().toList()
        val values = mutableMapOf("match" to 0x80169720.toInt(), "games1" to 1, "points1" to 2)
        fun read() = PageRules.values(spec, names, names.map { values[it] ?: 0 }.toIntArray(), emptySet())
        val page = requireNotNull(read())
        assertEquals(0, page["points0"])
        assertEquals(2, page["points1"])
        assertEquals(1, page["games1"])
        assertEquals(0x80169720L, fields.getJSONArray("match").getLong(2))
        for (key in names.filter { it.startsWith("pause") }) {
            values[key] = 0x3a8360
            assertEquals(PageRules.HELD, read())
            values[key] = 0
        }
        values["games1"] = 2
        assertEquals(2, read()?.get("games1"))
    }
}
