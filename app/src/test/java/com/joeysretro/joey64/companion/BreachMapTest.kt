package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class BreachMapTest {
    @Test fun followThePlayerAndHudAcrossPause() {
        val spec = JSONObject(File("src/main/assets/companion/NTKE.json").readText())
        val plan = PagePlan.of(spec)
        val row = plan.names.associateWith { 0 }.toMutableMap()
        fun page() = PageRules.values(spec, plan.names, plan.names.map { row.getValue(it) }.toIntArray(), emptySet())
        fun address(key: String, pointer: Int, base: Int): Int {
            val i = plan.names.indexOf(key) * PagePlan.STRIDE
            assertEquals(pointer, plan.rows[i])
            assertEquals(1, plan.rows[i + 8])
            return base + plan.rows[i + 9]
        }
        assertEquals(0x2d6820, address("digit", 0x19a9e4, 0x2d67a0))
        assertEquals(0x2d66c0, address("digit", 0x19a9e4, 0x2d6640))
        row.putAll(mapOf("area" to 825110830, "room" to 12579, "digit" to 40848,
            "hpRaw" to 25600, "arrows" to 20))
        for ((base, hp) in listOf(0x68f470 to 0x68fb58, 0x690350 to 0x690a38)) {
            assertEquals(hp, address("hpRaw", 0x12d8e0, base))
            assertEquals(hp + 4, address("tokens", 0x12d8e0, base))
            assertEquals(hp + 0x430, address("arrows", 0x12d8e0, base))
            row["player"] = base or Int.MIN_VALUE
            assertEquals(100, page()?.get("hp"))
            row["paused"] = 1
            assertEquals(PageRules.HELD, page())
            row["paused"] = 0
            assertEquals(20, page()?.get("arrows"))
            row["player"] = (base + 8) or Int.MIN_VALUE
            assertNull(page())
        }
    }
}
