package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MahjongSchoolTest {
    @Test fun drawMustBelongToTheVisibleRack() {
        val spec = JSONObject(File("src/debug/assets/companion/NMJJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("mahjongSchool",plan.title?.scene)
        val slot = plan.names.indexOf("draw") * PagePlan.STRIDE
        assertEquals(0x1704a8,plan.rows[slot])
        assertEquals(1,plan.rows[slot+8])
        assertEquals(8,plan.rows[slot+9])
        val sprite = 0x800ba8a0.toInt()
        val row = mutableMapOf("cursor" to 4, "drawX" to 234, "drawFace" to sprite, "draw" to 33)
        val tiles = listOf(0,1,3,5,5,9,13,14,23,25,26,28,30)
        tiles.forEachIndexed { i,id ->
            row["tile$i"] = id
            row["side$i"] = sprite
        }
        fun read() = PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        assertEquals(tiles + 33,MahjongSchool.hand(requireNotNull(read())))
        row["drawX"] = 0
        assertNull(read())
        row["drawX"] = 234
        row["drawFace"] = 0x800ba864.toInt()
        assertNull(read())
        row["drawFace"] = sprite
        row["side9"] = 0
        assertNull(read())
    }
}
