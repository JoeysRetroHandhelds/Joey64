package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SpiritRoundTest {
    @Test fun opposingBarsDrainAndHoldOnStart() {
        val spec=JSONObject(File("src/main/assets/companion/NSSJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("spiritRound",plan.title?.scene)
        val row=mutableMapOf("tens" to 0x801e6460.toInt(),"ones" to 0x801e6730.toInt(),"left" to 1261696,"right" to -465829732,"stage" to 3,
            "first" to 0x8033ce98.toInt(),"second" to 0x8033c4a8.toInt())
        fun read()=PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        // Every robot against every other, on every stage; the game numbers ten of each.
        for (one in 0..9) for (two in 0..9) {
            row["first"]=0x8033c300.toInt()+424*one
            row["second"]=0x8033c300.toInt()+424*two
            row["stage"]=two
            assertNotNull(read())
        }
        row["first"]=0x8033c300.toInt()+4
        assertNull(read())
        row["first"]=0x8033c300.toInt()
        row["ones"]=0x801e6221.toInt()
        assertNull(read())
        assertEquals(1f,SpiritRound.fraction(0xac080,true),0f)
        assertEquals(0f,SpiritRound.fraction(0x240080,true),0f)
        assertEquals(1f,SpiritRound.fraction(0xe445c09c.toInt(),false),0f)
        assertEquals(0f,SpiritRound.fraction(0xe42c809c.toInt(),false),0f)
    }
}
