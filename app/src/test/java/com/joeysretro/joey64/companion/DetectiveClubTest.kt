package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DetectiveClubTest {
    @Test fun fourPlayersKeepTheirOwnStatsAndNameTiles() {
        val spec = JSONObject(File("src/debug/assets/companion/N64J.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("detectiveClub", plan.title?.scene)
        assertEquals(listOf(133,166,103,99),listOf(0xa5ed,0xa5dc,0xa5b9,0xa5b1).map(DetectiveClub::glyph))
        assertEquals(listOf(21,64,12,25,52,12),listOf(0xa4b7,0xa4e7,0xa4a6,0xa4bf,0xa4ed,0xa4a6).map(DetectiveClub::glyph))
        assertEquals(-1,DetectiveClub.glyph(0))
        val row = mutableMapOf<String,Int>()
        val keys = listOf("member","life","stars","power","search","speed")
        val players = listOf(listOf(1,20,20,2,2,2),listOf(1,20,20,2,2,2),
            listOf(5,20,30,2,2,1),listOf(4,30,10,3,2,1))
        players.forEachIndexed { i,values ->
            row["ready$i"] = 1
            keys.forEachIndexed { k,key -> row["$key$i"] = values[k] }
        }
        val result = requireNotNull(PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet()))
        assertEquals(30,result["stars2"])
        assertEquals(10,result["stars3"])
        assertEquals(3,result["power3"])
    }
}
