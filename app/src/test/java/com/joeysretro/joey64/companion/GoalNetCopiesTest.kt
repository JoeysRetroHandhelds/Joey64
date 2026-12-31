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
            val title = spec.getJSONObject("logo").getJSONArray("banks").getJSONObject(0).getJSONArray("images").getJSONArray(0)
            assertEquals(320,title.getInt(2))
            assertEquals(240,title.getInt(3))
            val banks = spec.getJSONArray("banks")
            val art = (0 until banks.length()).flatMap { i ->
                val images = banks.getJSONObject(i).getJSONArray("images")
                (0 until images.length()).map { images.getJSONArray(it).getString(0) }
            }
            for (team in 0..64) assertEquals(1,art.count { it == "flag$team" })
            for (digit in 0..9) assertTrue("$digit" in art)
            val fields = spec.getJSONObject("fields")
            val row = fields.keys().asSequence().associateWith { fields.getJSONArray(it).getLong(2).toInt() }.toMutableMap()
            fun read() = PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(), emptySet())
            row["blue"] = 21
            row["red"] = 13
            row["match"] = 16
            row["format"] = 74
            for (side in listOf(509,65027)) for ((first,second) in listOf(0 to 1,64 to 0,9 to 38)) {
                row["side"] = side
                row["teamA"] = first
                row["teamB"] = second
                assertEquals(first,read()?.get("teamA"))
                assertEquals(second,read()?.get("teamB"))
            }
            row["side"] = 0
            assertNull(read())
            row["side"] = 509
            row["paused"] = 1
            assertEquals(PageRules.HELD,read())
            row["paused"] = 0
            row["match"] = 0xffd0
            assertEquals(PageRules.HELD,read())
            row["match"] = 16
            row["format"] = 0
            assertEquals(1,read()?.get(PageRows.TITLE))
        }
    }
}
