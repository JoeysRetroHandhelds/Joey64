package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class MahjongModeTest {
    @Test fun bottomRackCanDrawAndDiscardWithoutExposingTheOtherHands() {
        val spec = JSONObject(File("src/main/assets/companion/NIMJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("mahjongMode", plan.title?.scene)
        val fields = spec.getJSONObject("fields")
        val row = mutableMapOf("round" to 1, "table" to 3, "seat" to 1, "wall" to 42)
        val hand = listOf(0, 1, 4, 5, 8, 11, 22, 22, 22, 24, 25, 26, 28, 11)
        hand.forEachIndexed { i, value ->
            assertEquals(0xb527d+i, fields.getJSONArray("tile$i").getString(0).toInt(16))
            row["tile$i"] = value
        }
        assertEquals(row.keys, fields.keys().asSequence().toSet())
        fun read() = PageRules.values(spec, plan.names, plan.names.map { row[it] ?: 0 }.toIntArray(), emptySet())
        assertEquals(11, read()?.get("tile13"))
        row["tile13"] = 255
        row["tile6"] = 11
        assertEquals(11, read()?.get("tile6"))
        row["tile13"] = 34
        assertNull(read())
        row["tile13"] = 255
        row["table"] = 2
        assertNull(read())
        row["table"] = 1
        assertEquals(42, read()?.get("wall"))
        row["wall"] = 69
        assertNull(read())
    }
}
