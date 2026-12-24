package com.joeysretro.joey64.achievements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookUpsTest {
    private val looks = LookUps(30_000)

    @Test fun `a game never asked for is asked at once`() = assertEquals(0L, looks.wait("A", 7, 1_000_000, 0))

    @Test fun `an old answer doesn't hold a page back`() = assertEquals(0L, looks.wait("A", 7, 1_000_000, 1_000_000 - 30_000))

    @Test fun `a fresh answer holds it for the rest of the gap`() = assertEquals(20_000L, looks.wait("A", 7, 1_000_000, 1_000_000 - 10_000))

    @Test fun `in and out of the page is one request a gap, answered or not`() {
        assertTrue(looks.begin("A", 7, 1_000_000)); looks.end("A", 7)
        assertEquals(29_000L, looks.wait("a", 7, 1_001_000, 0))
        assertEquals(0L, looks.wait("A", 7, 1_030_000, 0))
        assertEquals(0L, looks.wait("A", 8, 1_001_000, 0))
        assertEquals(0L, looks.wait("B", 7, 1_001_000, 0))
    }

    @Test fun `one look-up of a game at a time`() {
        assertTrue(looks.begin("A", 7, 1)); assertFalse(looks.begin("A", 7, 40_000)); assertTrue(looks.begin("A", 8, 1))
        looks.end("A", 7); assertTrue(looks.begin("A", 7, 40_000))
    }

    @Test fun `a time ahead of the clock doesn't block`() {
        assertTrue(looks.begin("A", 7, 9_000_000)); looks.end("A", 7)
        assertEquals(0L, looks.wait("A", 7, 1_000_000, 8_000_000))
    }
}
