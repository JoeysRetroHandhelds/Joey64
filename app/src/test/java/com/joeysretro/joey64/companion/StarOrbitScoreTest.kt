package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StarOrbitScoreTest {
    @Test fun winningThrowCountsOnceThroughReplay() {
        val spec = JSONObject(File("src/debug/assets/companion/NFYJ.json").readText())
        val plan = PagePlan.of(spec)
        for (side in 0..1) {
            val key = "score$side"
            val raw = IntArray(plan.names.size) { plan.rows[it * PagePlan.STRIDE + 2] }
            fun score() = PageRules.values(spec, plan.names, raw, emptySet())?.get(key)
            raw[plan.names.indexOf(key + "0")] = 2
            raw[plan.names.indexOf(key + "1")] = 2
            raw[plan.names.indexOf(key + "Winner")] = 1
            assertEquals(2, score())
            raw[plan.names.indexOf(key + "Wins")] = 1
            raw[plan.names.indexOf("replay")] = 1
            assertEquals(2, score())
            raw[plan.names.indexOf(key + "Winner")] = 0
            raw[plan.names.indexOf("replay")] = 0
            assertEquals(2, score())
        }
    }
}
