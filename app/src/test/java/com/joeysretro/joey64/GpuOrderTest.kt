package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Test

class GpuOrderTest {
    @Test
    fun keyJoinsEveryDriversNameForOneGpu() {
        for (n in listOf("Adreno (TM) 610", "Turnip Adreno (TM) 610", "Turnip Adreno 610",
                "PurpleVK-public Adreno 610 (git-62ac221a33)/unknown", "PurpleVK-public Adreno (TM) 610 (git-62ac221a33)"))
            assertEquals(n, "adreno 610", GpuOrder.key(n))
        assertEquals("adreno 830", GpuOrder.key("Adreno 830v1"))
        assertEquals("adreno 750", GpuOrder.key("Adreno (TM) 750"))
        assertEquals("adreno a32", GpuOrder.key("Turnip Adreno (TM) A32"))
        assertEquals("mali-g615 mc2", GpuOrder.key("Mali-G615 MC2"))
    }
}
