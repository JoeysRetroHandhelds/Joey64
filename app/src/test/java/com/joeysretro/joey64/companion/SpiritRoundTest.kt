package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SpiritRoundTest {
    @Test fun opposingBarsDrainAndHoldOnStart() {
        val spec=JSONObject(File("src/debug/assets/companion/NSSJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("spiritRound",plan.title?.scene)
        val row=mutableMapOf("tens" to 0x801e6460.toInt(),"ones" to 0x801e6730.toInt(),"left" to 1261696,"right" to -465829732,"state" to 2,
            "first" to -2144088728,"second" to -2144091272)
        assertEquals(PageRules.HELD,PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet()))
        row["state"]=1
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertNotNull(read())
        row["ones"]=0x801e6221.toInt()
        assertNull(read())
        assertEquals(1f,SpiritRound.fraction(0xac080,true),0f)
        assertEquals(0f,SpiritRound.fraction(0x240080,true),0f)
        assertEquals(1f,SpiritRound.fraction(0xe445c09c.toInt(),false),0f)
        assertEquals(0f,SpiritRound.fraction(0xe42c809c.toInt(),false),0f)
    }
}
