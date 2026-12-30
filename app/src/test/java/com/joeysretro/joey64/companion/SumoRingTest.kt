package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SumoRingTest {
    @Test fun theFirstNameGlyphSelectsTheMatchingBanner() {
        val spec=JSONObject(File("src/debug/assets/companion/NOSJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("sumoRing",plan.title?.scene)
        val menu=plan.names.indexOf("menu")*PagePlan.STRIDE
        assertEquals(0xfb4c,plan.rows[menu+2])
        assertEquals(0xfb4c,plan.rows[menu+3])
        val allowed=spec.getJSONObject("allowed").getJSONArray("first")
        assertEquals(5,allowed.length())
        listOf(0xac60,0x5be0,0x20e0,0x7260,0x3760).forEachIndexed { slot,first ->
            assertEquals(first,allowed.getInt(slot))
            assertEquals(slot,SumoRing.wrestler(first))
        }
    }
}
