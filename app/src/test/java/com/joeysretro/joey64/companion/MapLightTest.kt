package com.joeysretro.joey64.companion

import org.junit.Assert.*
import org.junit.Test

class MapLightTest {
    private fun map(bright: Int, clear: Int = 0) = IntArray(100) { if (it < clear) 0 else if (it % 5 == 0) 0xff000000.toInt() or bright * 0x10101 else 0xff050505.toInt() }

    @Test fun aMapThatReadsWellStaysAsDrawn() {
        val map = map(60)
        val before = map.clone()
        assertFalse(MapLight.lift(map))
        assertArrayEquals(before, map)
    }

    @Test fun aDarkMapIsRaisedAsAWhole() {
        val map = map(24)
        assertTrue(MapLight.lift(map))
        assertEquals(0xff606060.toInt(), map[0])
        assertEquals(0xff141414.toInt(), map[1])
    }

    @Test fun clearGroundStaysClearAndDoesNotCount() {
        val map = map(24, clear = 50)
        assertTrue(MapLight.lift(map))
        assertEquals(0, map[0])
        assertEquals(0xff606060.toInt(), map[50])
    }

    @Test fun aBrightSpotOnADarkMapKeepsItsColour() {
        val map = map(24)
        map[3] = 0xffff8000.toInt()
        assertTrue(MapLight.lift(map))
        assertEquals(0xffff8000.toInt(), map[3])
    }

    @Test fun anEmptyMapStaysEmpty() = assertFalse(MapLight.lift(IntArray(100)))
}
