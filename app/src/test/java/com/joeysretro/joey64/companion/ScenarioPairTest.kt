package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ScenarioPairTest {
    @Test fun scenarioSwitchWaitsForBothPortraits() {
        val spec=JSONObject(File("src/debug/assets/companion/NS4J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("scenarioPair",plan.title?.scene)
        val matches=MatchPlans(spec,plan)
        val input=IntArray(plan.names.size)
        assertFalse(matches.ready(input) { error("Missing portrait") })
        for(i in listOf(1,2,3,0)) {
            input[plan.names.indexOf("scenario")]=i
            input[plan.names.indexOf("slotAddress")]=0x802cc5e0.toInt()+0x4920*(i%2)
            assertFalse(matches.ready(input) { true })
            assertTrue(matches.ready(input) { error("Duplicate install") })
        }
    }
}
