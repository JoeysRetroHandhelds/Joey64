package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class AnthillTest {
    @Test fun allStagesFollowTheSameMovingAtlasOutsideAttractPlay() {
        for (code in listOf("NBYE","NBYP","NBYD","NBYF","NBYI")) {
            val spec = JSONObject(File("src/main/assets/companion/$code.json").readText())
            val plan = PagePlan.of(spec)
            fun field(key: String) = plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(1,plan.rows[field("level")+2])
            assertEquals(17,plan.rows[field("level")+3])
            assertEquals(0,plan.rows[field("demo")+2])
            assertEquals(0,plan.rows[field("demo")+3])
            assertEquals(1,plan.rows[field("playerState")+2])
            assertEquals(8,spec.getJSONArray("chunks").length())
            for (i in 0 until 8) {
                val start = (plan.names.size+i)*PagePlan.STRIDE
                assertEquals(plan.rows[field("graphics")],plan.rows[start])
                assertEquals(1,plan.rows[start+8])
            }
            for (health in 0..4) {
                val row = PageRules.values(spec,listOf("health","lives"),intArrayOf(health,5),emptySet())
                assertEquals(health+1,row?.get("hits"))
            }
        }
    }
}
