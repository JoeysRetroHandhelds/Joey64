package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class QuackAttackTest {
    @Test fun forestEdgeStartsOnlyWithTheLevelCounters() {
        val spec = JSONObject(File("src/main/assets/companion/NDQP.json").readText())
        val plan = PagePlan.of(spec)
        val row = mutableMapOf("active" to 0, "stars" to 0, "lives" to 3, "pause" to 0,
            "counter" to 0x8059018c.toInt(), "owner" to 0x8058fdf8.toInt())
        fun read() = PageRules.values(spec, plan.names, plan.names.map { row.getValue(it) }.toIntArray(), emptySet())
        assertEquals(1, read()?.get(PageRows.TITLE))
        row["active"] = 1
        assertNull(read())
        row["counter"] = 0x8058c340.toInt()
        assertNull(read())
        row["owner"] = 0x8058bfac.toInt()
        assertEquals(0, read()?.get("stars"))
        row["stars"] = 1
        assertEquals(1, read()?.get("stars"))
        row["pause"] = 1
        assertEquals(PageRules.HELD, read())
        row["pause"] = 0
        assertEquals(3, read()?.get("lives"))
        row["stars"] = 100
        assertNull(read())
    }
}
