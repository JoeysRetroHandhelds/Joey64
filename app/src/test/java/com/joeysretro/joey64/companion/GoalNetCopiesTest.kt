package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class GoalNetCopiesTest {
    @Test fun bothRevisionsHoldDuringGoalsAndIgnoreTheDemo() {
        val file = listOf("debug","main").map { File("src/$it/assets/companion/NPSJ.json") }.single { it.exists() }
        val base = JSONObject(file.readText())
        val sums = base.getJSONObject("copies").keys().asSequence().toList() + base.getString("sha256")
        assertEquals(2,sums.distinct().size)
        for (sum in sums) {
            val spec = requireNotNull(PageCopies.select(base,sum))
            val plan = PagePlan.of(spec)
            assertEquals(320,plan.title?.width)
            assertEquals(240,plan.title?.height)
            val fields = spec.getJSONObject("fields")
            val row = fields.keys().asSequence().associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
            fun read() = PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(), emptySet())
            row["blue"] = 21
            row["red"] = 13
            assertNotNull(read())
            row["paused"] = 1
            assertEquals(PageRules.HELD,read())
            row["paused"] = 0
            row["match"] = 0xffd0
            assertEquals(PageRules.HELD,read())
            row["match"] = 16
            row["format"] = 0
            assertNull(read())
        }
    }
}
