package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ShogiPositionTest {
    @Test fun wrapSkipsCapturedPiecesAndLeavesThePreviousFrameOut() {
        val spec=JSONObject(File("src/debug/assets/companion/NS3J.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("shogiPosition",plan.title?.scene)
        val row=mutableMapOf("shogiHead" to 39)
        fun piece(slot:Int,x:Int,y:Int,id:Int) {
            row["tile$slot"]=0xc10+192*id
            row["x$slot"]=4*x
            row["y$slot"]=4*y
        }
        piece(97,216,178,1)
        piece(98,88,26,29)
        piece(99,120,64,13)
        piece(1,216,178,7)
        for (slot in 2..38) piece(slot,25,40,0)
        assertEquals(mapOf(0 to 29,20 to 13,80 to 7),ShogiPosition.pieces(row))
        row["x99"]=4*121
        assertNull(ShogiPosition.pieces(row))
        row["x99"]=4*120
        row["tile98"]=0xc10
        assertNull(ShogiPosition.pieces(row))
        for (slot in 1..99) {
            val at=plan.names.indexOf("tile$slot")*PagePlan.STRIDE
            assertEquals(0xe4006+104*slot,plan.rows[at])
            assertEquals(2,plan.rows[at+1])
        }
    }
}
