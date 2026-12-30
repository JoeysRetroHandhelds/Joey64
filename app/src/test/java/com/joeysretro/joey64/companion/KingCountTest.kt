package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class KingCountTest {
    @Test fun lampCountsAreSeparateFromThePitchTotal() {
        val plan=PagePlan.of(JSONObject(File("src/debug/assets/companion/NP2J.json").readText()))
        assertEquals("kingCount",plan.title?.scene)
        val p=plan.names.indexOf("pitch")*PagePlan.STRIDE
        val o=plan.names.indexOf("outs")*PagePlan.STRIDE
        assertEquals(0x1a1b36,plan.rows[p])
        assertEquals(0x12,plan.rows[p+3])
        assertEquals(0x1a1b37,plan.rows[o])
        assertEquals(0x40,plan.rows[o+3])
        assertEquals(2,KingCount.strikes(0x11))
        assertEquals(1,KingCount.balls(0x11))
        assertEquals(1,KingCount.outs(0x20))
        assertEquals(1,KingCount.strikes(0x0a))
        assertEquals(2,KingCount.balls(0x0a))
        assertEquals(2,KingCount.outs(0x40))
    }
}
