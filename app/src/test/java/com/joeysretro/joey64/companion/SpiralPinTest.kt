package com.joeysretro.joey64.companion

import org.junit.Assert.*
import org.junit.Test

class SpiralPinTest {
    private val clear = ShortArray(480*270)
    private fun position(x: Float, y: Float, z: Float) = mapOf(
        "map" to 1, "bearX" to x.toBits(), "bearY" to y.toBits(), "bearZ" to z.toBits())

    @Test fun elevationMovesThePinButCompletionDoesNot() {
        val top = position(100f, 1800f, 100f)
        val high = requireNotNull(SpiralMountain.locate(top, clear))
        val low = requireNotNull(SpiralMountain.locate(position(100f, 400f, 100f), clear))
        assertTrue(high.y < low.y - 300f)
        assertFalse(high.hidden)
        assertEquals(high, SpiralMountain.locate(top + ("completion" to 100), clear))
    }

    @Test fun nearerTerrainObscuresBanjo() {
        val behind = position(-350f, 1064f, -362f)
        val depth = ShortArray(clear.size) { 4400 }
        assertTrue(requireNotNull(SpiralMountain.locate(behind, depth)).hidden)
    }

    @Test fun noFictitiousPosition() {
        val top = position(100f, 1800f, 100f)
        assertNull(SpiralMountain.locate(top - "bearY", clear))
        assertNull(SpiralMountain.locate(top + ("map" to 2), clear))
        assertNull(SpiralMountain.locate(position(Float.NaN, 400f, 0f), clear))
        assertNull(SpiralMountain.locate(position(0f, 1500f, 9000f), clear))
    }
}
