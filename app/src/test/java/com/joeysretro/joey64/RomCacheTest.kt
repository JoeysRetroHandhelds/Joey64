package com.joeysretro.joey64

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RomCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private val cache = RomCache()
    private fun rom(c: RomCache = cache) = c.place(tmp.root, "current", ".rom")

    @Test fun everyStartHasANameOfItsOwn() {
        val names = List(100) { rom().name } + List(100) { cache.place(tmp.root, "dd").name }
        assertEquals(200, names.toSet().size)
    }

    /** B's restart is still to run when its process goes; C starts in the next one. B finds nothing, not C's game. */
    @Test fun aLaterProcessNeverPutsAnotherGameUnderTheSameName() {
        val b = rom().apply { writeText("B") }
        cache.hand(b.path)
        cache.tidy(tmp.root)
        assertEquals("B", b.readText())
        val next = RomCache()
        next.tidy(tmp.root)
        rom(next).writeText("C")
        assertFalse(b.exists())
    }

    @Test fun tidyLeavesWhatIsHandedOverAndEverythingElse() {
        val disk = File(cache.place(tmp.root, "dd").apply { mkdirs() }, "A Disk.ndd").apply { writeText("disk") }
        cache.hand(disk.path)
        rom().writeText("old"); File(cache.place(tmp.root, "dd").apply { mkdirs() }, "x.ndd").writeText("old")
        for (n in listOf("current.rom", "dd-cart.rom", "other-1.rom")) File(tmp.root, n).writeText(n)
        File(File(tmp.root, "dd").apply { mkdirs() }, "x.ndd").writeText("before")
        cache.tidy(tmp.root)
        assertEquals(listOf(disk.parentFile!!.name, "dd-cart.rom", "other-1.rom").sorted(), tmp.root.list()!!.sorted())
        assertTrue(disk.isFile)
    }
}
