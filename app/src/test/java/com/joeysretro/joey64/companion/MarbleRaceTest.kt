package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MarbleRaceTest {
    @Test fun trackAndScoreFieldsAreIndependent() {
        val spec = JSONObject(File("src/debug/assets/companion/NB6J.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("marbleRace", plan.title?.scene)
        for ((name, address) in listOf("left" to 0x12cd08, "right" to 0x12cd0c, "elapsed" to 0x12d290)) {
            val start = plan.names.indexOf(name) * PagePlan.STRIDE
            assertEquals(address, plan.rows[start])
            assertEquals(4, plan.rows[start + 1])
        }
        val race = plan.names.indexOf("race") * PagePlan.STRIDE
        assertEquals(1, plan.rows[race + 2])
        assertEquals(1, plan.rows[race + 3])
    }

    @Test fun progressStaysBetweenFlags() {
        assertEquals(0f, MarbleRace.marker(300), 0f)
        assertEquals(0.5f, MarbleRace.marker(2414), 0f)
        assertEquals(1f, MarbleRace.marker(4528), 0f)
    }
}
