package com.joeysretro.joey64.companion

import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShogiDeskTest {
    @Test fun bishopPromotion() {
        val spec = JSONObject(File("src/debug/assets/companion/NMSJ.json").readText())
        val plan = PagePlan.of(spec)
        assertEquals("shogiDesk", plan.title?.scene)
        assertTrue(plan.rows.size <= 320*PagePlan.STRIDE)
        assertEquals(-1, ShogiDesk.piece(0))
        assertEquals(7, ShogiDesk.piece(136))
        assertEquals(0, ShogiDesk.piece(1))
        assertEquals(12, ShogiDesk.piece(0x8e))
        assertEquals(-1, ShogiDesk.destination(81))
        assertEquals(47, ShogiDesk.destination(47))
        assertEquals(64, ShogiDesk.destination(0xc0))
    }
}
