package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class HybridHeavenTest {
    @Test fun creatureBattleReadsBothFightersAndKeepsTheOriginalPictures() {
        val spec = JSONObject(File("src/debug/assets/companion/NHYJ.json").readText())
        val original = JSONObject(File("src/main/assets/companion/NHVE.json").readText())
        val plan = PagePlan.of(spec)
        fun row(name: String) = plan.names.indexOf(name) * PagePlan.STRIDE
        for ((i, base) in listOf(0x1bf2cc, 0x1bf668).withIndex()) {
            assertEquals(base + 2, plan.rows[row("life$i")])
            assertEquals(base + 6, plan.rows[row("charge$i")])
            assertEquals(base + 10, plan.rows[row("energy$i")])
            val max = if (i == 0) 100 else 120
            assertEquals(max, plan.rows[row("life${i}Max") + 2])
            assertEquals(max, plan.rows[row("life${i}Max") + 3])
        }
        fun title(spec: JSONObject) = spec.getJSONObject("logo").getJSONObject("resident")
        assertEquals(original.getString("artSha256"), spec.getString("artSha256"))
        assertEquals(title(original).getString("artSha256"), title(spec).getString("artSha256"))
    }
}
