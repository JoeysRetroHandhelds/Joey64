package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TrumpChapterTest {
    @Test fun theHandSelectsOneOfTwelveContentsLabels() {
        val spec=JSONObject(File("src/debug/assets/companion/NTCJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("trumpChapter",plan.title?.scene)
        val hand=plan.names.indexOf("hand")*PagePlan.STRIDE
        assertEquals(0x2e58,plan.rows[hand+2])
        assertEquals(0x2e58,plan.rows[hand+3])
        val chapter=plan.names.indexOf("chapter")*PagePlan.STRIDE
        assertEquals(0x1a0e10,plan.rows[chapter])
        assertEquals(0,plan.rows[chapter+2])
        assertEquals(11,plan.rows[chapter+3])
        val images=spec.getJSONArray("banks").getJSONObject(0).getJSONArray("images")
        val keys=(0 until images.length()).map { images.getJSONArray(it).getString(0) }
        assertEquals((0..11).map { "entry$it" },keys.filter { it.startsWith("entry") })
    }
}
