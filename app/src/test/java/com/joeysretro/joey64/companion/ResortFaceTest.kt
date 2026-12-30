package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ResortFaceTest {
    @Test fun theTwoRowsSelectEightDifferentPortraits() {
        val spec=JSONObject(File("src/debug/assets/companion/NBJJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("resortFace",plan.title?.scene)
        for (key in listOf("first","last")) {
            val at=plan.names.indexOf(key)*PagePlan.STRIDE
            assertEquals(plan.rows[at+2],plan.rows[at+3])
        }
        val images=spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        val keys=(0 until images.length()).map { images.getJSONArray(it).getString(0) }.toSet()
        for (i in 0..7) {
            assertEquals(i,ResortFace.selection(mapOf("row" to i/4,"column" to i%4)))
            for (tile in 0..3) assertTrue("face${i}_$tile" in keys)
        }
    }
}
