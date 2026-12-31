package com.joeysretro.joey64.launcher.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChipLinesTest {
    @Test fun chipsThatFitStayOnOneLine() {
        assertEquals(listOf(listOf(0, 1, 2)), chipLines(listOf(80, 160, 70), 330, 8))
        assertEquals(listOf(listOf(0, 1, 2)), chipLines(listOf(80, 160, 70), 326, 8))
    }

    @Test fun theLongestGoesUnderTheRest() {
        assertEquals(listOf(listOf(0, 2), listOf(1)), chipLines(listOf(80, 160, 70), 325, 8))
        assertEquals(listOf(listOf(2), listOf(0), listOf(1)), chipLines(listOf(80, 160, 70), 120, 8))
        assertEquals(listOf(listOf(0)), chipLines(listOf(400), 120, 8))
    }

    @Test fun packedKeysAreAllReached() {
        val m = KeyboardModel()
        m.light(3, 10) // Android's, which moves to the last row
        m.pack(listOf(49, 62, 60, 62, 49))
        assertEquals(KeyboardModel.Kind.Char, m.lit.kind)
        assertEquals(10, m.rows[3].size)
        assertEquals(listOf(KeyboardModel.Kind.Shift, KeyboardModel.Kind.Symbols, KeyboardModel.Kind.Space, KeyboardModel.Kind.Android, KeyboardModel.Kind.Clear), m.rows[4].map { it.kind })
        val seen = HashSet<KeyboardModel.Key>()
        for (r in m.rows.indices) for (c in m.rows[r].indices) {
            m.light(r, c)
            m.move(0, 1, false); seen += m.lit
            m.light(r, c)
            m.move(1, 0, false); seen += m.lit
        }
        assertTrue(m.rows.flatten().all { it in seen })
        m.light(4, 4); m.pack(null)
        assertEquals(KeyboardModel.Kind.Clear, m.lit.kind)
    }
}
