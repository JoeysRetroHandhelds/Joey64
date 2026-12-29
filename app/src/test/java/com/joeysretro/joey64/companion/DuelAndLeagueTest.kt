package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DuelAndLeagueTest {
    private fun profile(code:String)=JSONObject(listOf("debug","main")
        .map { File("src/$it/assets/companion/$code.json") }.single { it.exists() }.readText())

    @Test fun liveClockStopsOnlyWithTheMatchLoaded() {
        val spec=profile("NJLJ")
        val plan=PagePlan.of(spec)
        assertEquals("leagueClock",plan.title?.scene)
        val row=mutableMapOf("limit" to 240,"seconds" to 48,"pause" to 1,"active" to 1)
        fun signal()=PageRules.signal(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray())
        assertEquals(PageRules.HELD,signal())
        row["limit"]=0
        assertNull(signal())
        row["limit"]=240
        row["active"]=0
        assertNull(signal())
        row["active"]=1
        row["pause"]=0
        assertNull(signal())
    }

    @Test fun circuitPauseEndsWhenLeavingEvenWithMapStillLoaded() {
        val spec=profile("NCGJ")
        val plan=PagePlan.of(spec)
        val row=mutableMapOf("roster" to 0x801f90c0.toInt(),"paused" to 2,"grid" to 1,
            "bend" to 0x11100000,"line" to 0x11111111)
        fun signal()=PageRules.signal(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray())
        assertEquals(PageRules.HELD,signal())
        row["leaving"]=1
        assertNull(signal())
        row["leaving"]=0
        row["demo"]=1
        assertNull(signal())
        row["demo"]=0
        row["roster"]=0
        assertNull(signal())
        assertEquals(892f,CountryRun.circuitX((-40.6f).toBits()),1f)
        assertEquals(498f,CountryRun.circuitY(254f.toBits()),1f)
    }

    @Test fun trainingPauseRequiresBothRobots() {
        val spec=JSONObject(File("src/main/assets/companion/NCZJ.json").readText())
        val plan=PagePlan.of(spec)
        val row=mutableMapOf("pause" to 1,"panel" to 104,"robot0" to 0x8020231c.toInt(),"robot1" to 0x8023f5d4.toInt())
        fun signal()=PageRules.signal(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray())
        assertEquals(PageRules.HELD,signal())
        row["robot1"]=0
        assertNull(signal())
        row["robot1"]=0x8023f5d4.toInt()
        row["pause"]=3
        assertNull(signal())
    }
}
