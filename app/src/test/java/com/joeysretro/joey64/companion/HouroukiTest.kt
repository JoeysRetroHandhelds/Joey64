package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HouroukiTest {
    @Test fun highlightedTileFollowsTheCursor() {
        val spec = JSONObject(File("src/debug/assets/companion/NMHJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("hourouki", plan.title?.scene)
        val row = mutableMapOf("wall" to 53, "cursor" to 0x80346610.toInt(), "rack" to 0xfd500000.toInt())
        val addresses = listOf(0x803979d8,0x80398df8,0x8039b638,0x8039e888,0x8039fca8,
            0x800ba4b8,0x800baec8,0x800baec8,0x800bccf8,0x800bccf8,0x803a1ad8,0x803a24e8,0x803a5738,0x800ba4b8)
        addresses.forEachIndexed { i,v -> row["tile$i"] = v.toInt() }
        fun read() = PageRules.values(spec,plan.names,plan.names.map { row[it] ?: 0 }.toIntArray(),emptySet())
        val hand = requireNotNull(Hourouki.hand(requireNotNull(read())))
        assertEquals(listOf(11,13,17,22,24,1,2,2,5,5,27,28,33,1),hand.tiles)
        assertEquals(11,hand.selected)
        row["cursor"] = 0x803464e0.toInt()
        assertEquals(9,Hourouki.hand(requireNotNull(read()))?.selected)
        row["cursor"] = 0x803464e1.toInt()
        assertNull(read())
        row["cursor"] = 0x80346740.toInt()
        row["tile0"] = 0x800bf538.toInt()
        assertNull(read())
        row["tile0"] = 0x803979d9.toInt()
        assertNull(read())
    }
}
