package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class CourseAtlasTest {
    @Test fun europeanGlyphUsesOneBitPerPixelInAtlasOrder() {
        val us = ByteBuffer.allocate(68).putInt(0x02000004)
        val eu = ByteBuffer.allocate(20).putInt(0x02000004)
        us.put(4, 0xf0.toByte()).put(7, 15).put(67, 15)
        eu.put(4, 0x81.toByte()).put(19, 1)
        val glyph = CourseStars.alpha(eu, 0, 0, true)
        assertArrayEquals(CourseStars.alpha(us, 0, 0, false), glyph)
        assertEquals(listOf(0, 7, 127), glyph.indices.filter { glyph[it] == 15 })
    }
}
