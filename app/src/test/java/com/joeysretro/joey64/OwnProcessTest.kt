package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OwnProcessTest {
    /** /proc/<pid> of another process shows nothing in a release build, and everything in the debug builds we test. */
    @Test fun noSourceAsksProcForAnotherProcess() {
        val src = listOf(File("src/main/java"), File("app/src/main/java")).first { it.isDirectory }
        val files = src.walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue(files.size > 100)
        val bad = files.filter { f -> f.readLines().any { l -> "\"/proc/$" in l } }.map { it.name }
        assertEquals(emptyList<String>(), bad)
    }
}
