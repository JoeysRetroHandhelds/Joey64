package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class HamsterVoiceTest {
    @Test fun conversationOnlyUsesTheTwoResidentPortraits() {
        val spec=JSONObject(File("src/debug/assets/companion/NHSJ.json").readText())
        val plan=PagePlan.of(spec)
        assertEquals("hamsterVoice",plan.title?.scene)
        val ids=spec.getJSONObject("allowed").getJSONArray("speaker")
        assertEquals(listOf("boy","professor"),(0 until ids.length()).map { HamsterVoice.face(ids.getInt(it)) })
        val guest=plan.names.indexOf("guest")*PagePlan.STRIDE
        assertEquals(0x6990,plan.rows[guest+2])
        assertEquals(0x6990,plan.rows[guest+3])
        assertTrue(runCatching { HamsterVoice.face(0x6fe0) }.isFailure)
    }
}
