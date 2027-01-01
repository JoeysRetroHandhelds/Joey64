package com.joeysretro.joey64.launcher.boxart

import org.junit.Assert.*
import org.junit.Test

class CoverKeysTest {
    @Test fun allocationFailureWhileReadingOrDecodingLeavesTheNextCoverUsable() {
        fun load(read: () -> Int, decode: (Int) -> Int) = coverOrNull { decode(read()) }
        assertNull(load({ throw OutOfMemoryError() }, { fail(); it }))
        assertNull(load({ 123 }, { throw OutOfMemoryError() }))
        assertEquals(123, load({ 123 }, { it }))
        assertEquals(32, CoverImages.sample(12000, 9000, 300))
        assertEquals(8, CoverImages.sample(48000, 300, 300))
    }

    @Test fun repeatedPicksChangeOnlyTheSelectedTile() {
        val keys = CoverKeys()
        val unchanged = keys.key("a.jpg")
        val seen = mutableSetOf(keys.key("custom/a.jpg"))
        repeat(3) {
            keys.replaced("custom/a.jpg")
            assertTrue(seen.add(keys.key("custom/a.jpg")))
            assertEquals(unchanged, keys.key("a.jpg"))
        }
        assertNotEquals(keys.key("a.jpg", 300), keys.key("a.jpg"))
    }

    @Test fun aCoverIsHalvedOnlyWhileItFillsTheTile() {
        assertEquals(2, CoverImages.sample(640, 448, 300))
        assertEquals(1, CoverImages.sample(640, 448, 420))
        assertEquals(4, CoverImages.sample(640, 448, 150))
        // A tall one fills the tile's width, a very flat one its height.
        assertEquals(1, CoverImages.sample(320, 448, 300))
        assertEquals(1, CoverImages.sample(1024, 200, 300))
        assertEquals(1, CoverImages.sample(0, 0, 300))
    }
}
