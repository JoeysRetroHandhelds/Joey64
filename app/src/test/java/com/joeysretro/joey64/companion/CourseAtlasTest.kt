package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class CourseAtlasTest {
    @Test fun courseQuoteKeepsItsTopBearingAndDropsUnusedColumns() {
        val alpha = IntArray(128)
        alpha[5 * 16 + 13] = 15
        alpha[7 * 16 + 10] = 10
        val title = CourseStars.apostrophe(alpha)
        assertEquals(9 * 16, title.size)
        assertEquals(listOf(23, 24, 46, 47), title.indices.filter { title[it] != 0 })
        assertEquals(10, title[46])
    }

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
