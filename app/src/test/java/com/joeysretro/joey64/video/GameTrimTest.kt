package com.joeysretro.joey64.video

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GameTrimTest {
    @Test fun parseSkipsCommentsAndBadLines() {
        val t = GameTrim.parse("# c\nNSME\t125\t41\t109\t83\nNP3\t1\t2\t3\t4\nNP3E\t125\t0\t109\tx\nNTUE\t125\t41\t109\t9999\nnp3e\t125\t0\t109\t83\n")
        assertArrayEquals(intArrayOf(125, 41, 109, 83), t["NSME"])
        assertArrayEquals(intArrayOf(125, 0, 109, 83), t["NP3E"]) // lower case code taken, upper-cased
        assertNull(t["NTUE"]) // over 4000 (40%) is no border
        assertEquals(2, t.size)
    }

    /** The shipped table: every line parses, and the games the fix was for are in it. */
    @Test fun shippedTableReads() {
        val f = listOf(File("src/main/assets/gametrim.tsv"), File("app/src/main/assets/gametrim.tsv")).first { it.exists() }
        val lines = f.readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        val t = GameTrim.parse(f.readText())
        assertEquals(lines.size, t.size)
        assertTrue(t.size > 700)
        assertArrayEquals(intArrayOf(125, 0, 109, 83), t["NP3E"]) // Pokemon Stadium 2 (USA): one border, no zoom
        assertArrayEquals(intArrayOf(125, 41, 109, 83), t["NSME"]) // Super Mario 64 (USA)
    }
}
