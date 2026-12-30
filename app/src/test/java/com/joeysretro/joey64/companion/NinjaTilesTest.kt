package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class NinjaTilesTest {
    @Test fun puzzleReadings() {
        val spec = JSONObject(File("src/debug/assets/companion/NHBJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("ninjaTiles", plan.title?.scene)
        val board = IntArray(49)
        for (i in 0..6) board[8*i] = 100+i
        board[43] = 12
        listOf(23,25,31,33).forEachIndexed { i, at -> board[at] = i+1 }
        val values = mutableMapOf("life" to 3, "clock" to 16113, "stage" to 1,
            "border" to 0x100010, "guard" to 0x28293132)
        fun read(): Map<String,Int>? {
            board.forEachIndexed { i, tile -> values["tile$i"] = tile }
            return PageRules.values(spec,plan.names,plan.names.map { values[it] ?: 0 }.toIntArray(),emptySet())
        }
        assertEquals(89, read()!!.getValue("clock")/180)
        board[8] = 0
        board[36] = 101
        assertEquals(101, read()!!["tile36"])
        board[8] = 101
        board[36] = 0
        values["life"] = 2
        values["clock"] = 16031
        assertEquals(2, read()!!["life"])
        board[36] = 16
        assertNull(read())
    }
}
