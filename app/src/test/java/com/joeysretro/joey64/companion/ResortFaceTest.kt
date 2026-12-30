package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ResortFaceTest {
    @Test fun theFourAccountsFollowTheOrderOfPlay() {
        val spec = JSONObject(File("src/debug/assets/companion/NBJJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("resortFace", plan.title?.scene)
        fun row(name: String) = plan.names.indexOf(name) * PagePlan.STRIDE
        assertEquals(30000, plan.rows[row("goal")+2])
        assertEquals(0x1a207e, plan.rows[row("player")])
        assertEquals(3, plan.rows[row("player")+3])
        for (i in 0..3) assertEquals(0x1a209c + 52*i, plan.rows[row("gold$i")])
        val chunks = spec.getJSONArray("chunks")
        assertTrue(chunks.length() <= 48)
        for (i in 0 until chunks.length()) {
            val tile = chunks.getJSONArray(i)
            val start = tile.getInt(0)
            if (start in 0x215cd8 until 0x215f58) {
                val x = (start - 0x215cd8) % 40
                assertTrue(x + tile.getInt(1) <= 12 || x >= 28)
            }
        }
    }
}
