package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FlowerHandTest {
    @Test fun onlyThePlayersRemainingCardsAreShownInOrder() {
        val spec=JSONObject(File("src/debug/assets/companion/NHFJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("flowerHand",plan.title?.scene)
        val slots=listOf(0,40,39,24,3,35,0,0)
        val hand=slots.indices.associate { "c$it" to slots[it] }
        assertEquals(listOf(40,39,24,3,35),FlowerHand.hand(hand))
        for (i in slots.indices) {
            val row=plan.names.indexOf("c$i")*PagePlan.STRIDE
            assertEquals(0xc1a1c+i,plan.rows[row])
            assertEquals(48,plan.rows[row+3])
        }
        val gate=plan.names.indexOf("dealt")*PagePlan.STRIDE
        assertEquals(1,plan.rows[gate+2])
        assertEquals(1,plan.rows[gate+3])
    }
}
