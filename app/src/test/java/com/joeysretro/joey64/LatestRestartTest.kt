package com.joeysretro.joey64

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LatestRestartTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun onlyTheNewestCounts() {
        val f = File(tmp.root, "restart")
        LatestRestart(f).sent("B")
        assertFalse(LatestRestart(f).replaced("B"))
        LatestRestart(f).sent("C")
        assertTrue(LatestRestart(f).replaced("B"))
        assertFalse(LatestRestart(f).replaced("C"))
        LatestRestart(f).sent("game") // a start in a later process took the files
        assertTrue(LatestRestart(f).replaced("C"))
        org.junit.Assert.assertEquals(listOf("restart"), tmp.root.list()!!.toList())
    }

    @Test fun oneThatCouldNotBeWrittenSaysSo() {
        val f = File(tmp.root, "restart")
        assertTrue(LatestRestart(f).sent("B"))
        File(tmp.root, "restart.part").mkdirs() // in the way of the next
        assertFalse(LatestRestart(f).sent("C"))
        assertFalse(LatestRestart(f).replaced("B"))
    }

    @Test fun nothingKnownDropsNothing() {
        val f = File(tmp.root, "restart")
        assertFalse(LatestRestart(f).replaced("B"))
        f.writeText("")
        assertFalse(LatestRestart(f).replaced("B"))
        LatestRestart(f).sent("C")
        assertFalse(LatestRestart(f).replaced(null))
        assertFalse(LatestRestart(tmp.root).replaced("B")) // a folder: not readable as a file
    }
}
