package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class HybridHeavenTest {
    @Test fun creatureBattleReadsBothFightersAndKeepsTheOriginalPictures() {
        val spec = JSONObject(File("src/main/assets/companion/NHYJ.json").readText())
        val original = JSONObject(File("src/main/assets/companion/NHVE.json").readText())
        val plan = PagePlan.of(spec)
        fun row(name: String) = plan.names.indexOf(name) * PagePlan.STRIDE
        for ((i, base) in listOf(0x1bf2cc, 0x1bf668).withIndex()) {
            assertEquals(base + 2, plan.rows[row("life$i")])
            assertEquals(base + 6, plan.rows[row("charge$i")])
            assertEquals(base + 10, plan.rows[row("energy$i")])
            // Fighters come with 87 to 129 HP and grow. A knockout ends the page.
            assertEquals(1, plan.rows[row("life${i}Max") + 2])
            assertEquals(9999, plan.rows[row("life${i}Max") + 3])
            assertEquals(1, plan.rows[row("life$i") + 2])
        }
        fun title(spec: JSONObject) = spec.getJSONObject("logo").getJSONObject("resident")
        val art = spec.getJSONArray("banks")
        val first = original.getJSONArray("banks")
        assertEquals(first.length(), art.length())
        for (n in 0 until art.length()) {
            assertEquals("goemon-pic", art.getJSONObject(n).getString("codec"))
            assertEquals(first.getJSONObject(n).getJSONArray("images").toString(),
                art.getJSONObject(n).getJSONArray("images").toString())
        }
        assertEquals(title(original).getString("artSha256"), title(spec).getString("artSha256"))
    }
}
