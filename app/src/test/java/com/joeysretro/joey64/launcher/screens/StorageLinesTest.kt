package com.joeysretro.joey64.launcher.screens

import com.joeysretro.joey64.TestWords
import org.junit.Assert.assertEquals
import org.junit.Test

class StorageLinesTest {
    @Test fun displayedPartsMatchTheCombinedSize() {
        val parts = listOf("A" to 24_000_000L, "B" to 8_000_000L)
        assertEquals("30 MB", storageSize(parts.sumOf { it.second }))
        assertEquals(listOf("A" to "23 MB", "B" to "7 MB"), storageLines(parts, TestWords))
    }

    @Test fun groupTheRestBeforeRounding() {
        val mb = 1L shl 20
        val parts = (5 downTo 1).map { it.toString() to (it * mb + mb / 2) }
        val lines = storageLines(parts, TestWords)
        assertEquals(4, lines.size)
        assertEquals(17, lines.sumOf { it.second.substringBefore(" ").toInt() })
        assertEquals(emptyList<Pair<String, String>>(), storageLines(emptyList(), TestWords))
    }
}
