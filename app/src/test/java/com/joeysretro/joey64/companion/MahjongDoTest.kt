package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MahjongDoTest {
    @Test fun drawLeavesTheHandOnDiscard() {
        val spec = JSONObject(File("src/debug/assets/companion/NMAJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("mahjongDo", plan.title?.scene)
        val row = mutableMapOf("rack" to 13, "draw" to 0xd3, "discard" to 0, "seat" to 1,
            "faces" to 0x11111022, "pause" to 0)
        for (i in 0..3) row["score$i"] = 250
        val codes = listOf(0xc0,0xc5,0xc8,0xd2,0xd4,0xe1,0xe6,0xe7,0xb0,0xb2,0x73,0xb3,0xf3)
        codes.forEachIndexed { i,v -> row["hand$i"] = v }
        fun read() = PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertEquals(listOf(7,12,15,18,20,26,31,32,0,2,3,3,3,19), MahjongDo.hand(requireNotNull(read())))
        row["discard"] = 2
        assertEquals(13,MahjongDo.hand(requireNotNull(read()))?.size)
        row["pause"] = 1
        assertEquals(PageRules.HELD, read())
        row["pause"] = 0
        row["hand0"] = 0xff
        assertNull(read())
    }
}
