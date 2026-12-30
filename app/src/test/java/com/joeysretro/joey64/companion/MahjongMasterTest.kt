package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MahjongMasterTest {
    @Test fun discardMovesOutOfTheHand() {
        val spec = JSONObject(File("src/debug/assets/companion/NMMJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("mahjongMaster",plan.title?.scene)
        val row = mutableMapOf("masterFaces" to 0x62d362d3, "rack" to 13, "river" to 0, "draw" to 0x97)
        listOf(1,2,6,18,24,37,38,41,49,52,53,54,54).forEachIndexed { i,v -> row["tile$i"] = v }
        fun read() = PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        fun hand() = requireNotNull(MahjongMaster.hand(requireNotNull(read())))
        assertEquals(listOf(9,10,14,1,7,22,23,26,27,30,31,32,32,6),hand().tiles)
        assertTrue(hand().discards.isEmpty())
        row["draw"] = 0
        row["river"] = 1
        row["out0"] = 0x97
        assertEquals(13,hand().tiles.size)
        assertEquals(listOf(6),hand().discards)
        row["draw"] = 0xa7
        assertEquals(24,hand().tiles.last())
        row["out0"] = 0x90
        assertNull(read())
    }
}
