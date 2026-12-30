package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PartyStacksTest {
    @Test fun bothSettledPilesStopOnPauseAndResults() {
        val spec=JSONObject(File("src/debug/assets/companion/NPTJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("partyStacks",plan.title?.scene)
        assertEquals(424,plan.title?.height)
        assertEquals(0x1c8b80,plan.title?.requests?.first())
        val row=mutableMapOf("state" to 0x5300a208,"left" to 1368,"right" to 40,
            "seconds" to 43,"ticks" to 35,"72" to 1,"76" to 128,"77" to 128)
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertEquals(128,read()?.get("76"))
        row["state"]=0x5300e208
        assertEquals(PageRules.HELD,read())
        row["state"]=0x5300a209
        assertNotNull(read())
        row["state"]=0x5300b209
        assertNull(read())
    }
}
