package com.joeysretro.joey64.companion

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class HamsterVoiceTest {
    @Test fun cageTracksBothDepthOrders() {
        val spec=JSONObject(File("src/debug/assets/companion/NHSJ.json").readText())
        assertEquals("hamsterVoice",PagePlan.of(spec).title?.scene)
        val back=mapOf("order" to 0x2e18,"middleId" to 0x2078,"lastId" to 0xa758,"lastBank" to 0x8037)
        val front=mapOf("order" to 0x26c8,"lastId" to 0x2e18,"middleId" to 0x45c8,"middleBank" to 0x8036)
        assertEquals("last" to "first",HamsterVoice.slots(back))
        assertEquals("middle" to "last",HamsterVoice.slots(front))
        assertNull(HamsterVoice.slots(front+("middleBank" to 0x8037)))
        assertNull(HamsterVoice.slots(back+("middleId" to 0x45c8)))
    }
}
