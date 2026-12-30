package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BassFileTest {
    @Test fun arrowOnlySelectsTheThreeVerifiedEmptyFiles() {
        val spec=JSONObject(File("src/debug/assets/companion/NVBJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("bassFile",plan.title?.scene)
        val arrows=spec.getJSONObject("allowed").getJSONArray("arrow")
        assertEquals(listOf(1,2,3),(0 until arrows.length()).map { BassFile.slot(arrows.getInt(it)) })
        val cursor=plan.names.indexOf("cursor")*PagePlan.STRIDE
        assertEquals(0x42e8,plan.rows[cursor+2])
        assertEquals(0x42e8,plan.rows[cursor+3])
        for (i in 0 until 18) {
            val at=plan.names.indexOf("glyph$i")*PagePlan.STRIDE
            assertEquals(plan.rows[at+2],plan.rows[at+3])
        }
    }
}
