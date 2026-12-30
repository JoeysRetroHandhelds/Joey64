package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class MahjongModeTest {
    @Test fun horizontalHandPositionChoosesTheMode() {
        val spec=JSONObject(File("src/debug/assets/companion/NIMJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("mahjongMode",plan.title?.scene)
        val x=spec.getJSONObject("allowed").getJSONArray("handX")
        assertEquals(listOf("family","study"),(0 until x.length()).map { MahjongMode.card(x.getInt(it)) })
        val at=plan.names.indexOf("handX")*PagePlan.STRIDE
        assertEquals(0x8526c,plan.rows[at])
        assertEquals(2,plan.rows[at+1])
        assertTrue(runCatching { MahjongMode.card(75) }.isFailure)
    }
}
