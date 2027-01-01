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

    @Test fun rebuiltScreenReusesTheHandedFileUntilItFinishes() {
        val f = rom().apply { writeText("game") }
        cache.use(f.path)
        cache.done(f.path, restartPath = f.path)
        cache.tidyOld(tmp.root, f.lastModified() + 3_600_000)
        assertEquals("game", f.readText())
        cache.use(f.path)
        cache.done(f.path)
        assertFalse(f.exists())
    }

    @Test fun swappedDisksStayWhileTheDriveIsOpen() {
        val dir = cache.driveDir(tmp.root).apply { mkdirs() }
        val disk = File(dir, "Second.ndd").apply { writeText("disk") }
        cache.tidyOld(tmp.root, dir.lastModified() + 3_600_000)
        cache.tidy(tmp.root)
        assertEquals("disk", disk.readText())
        cache.done(dir.path)
        assertFalse(dir.exists())
    }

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

    @Test fun aGameThatEndedLeavesNothingUnlessItIsHandedOver() {
        val a = rom().apply { writeText("a") }; val b = rom().apply { writeText("b") }
        val disk = File(cache.place(tmp.root, "dd").apply { mkdirs() }, "A Disk.ndd").apply { writeText("disk") }
        val library = File(File(tmp.root, "0123abcd").apply { mkdirs() }, "Game.z64").apply { writeText("kept for the next start") }
        for (f in listOf(a, b, disk, library)) cache.use(f.path)
        cache.tidy(tmp.root)
        assertTrue(a.isFile && b.isFile && disk.isFile)
        cache.hand(b.path)
        for (f in listOf(a, b, disk, library)) cache.done(f.path)
        assertFalse(a.exists()); assertTrue(b.isFile); assertFalse(disk.parentFile!!.exists()); assertTrue(library.isFile)
    }

    @Test fun theLibraryTakesWhatOlderPlaysLeft() {
        val now = System.currentTimeMillis()
        val old = File(tmp.root, "current-1.rom"); val legacy = File(tmp.root, "current.rom"); val young = File(tmp.root, "current-2.rom")
        val playing = rom(); val other = File(tmp.root, "other.rom")
        for (f in listOf(old, legacy, young, playing, other)) { f.writeText("x"); if (f != young) f.setLastModified(now - 3_600_000) }
        cache.use(playing.path)
        cache.tidyOld(tmp.root, now)
        assertEquals(listOf("current-2.rom", "other.rom", playing.name).sorted(), tmp.root.list()!!.sorted())
    }

    /** A settings restart after hours of play: the next process's library doesn't take the file before its game does. */
    @Test fun whatIsHandedOverIsYoungForTheNextProcess() {
        val f = rom().apply { writeText("x"); setLastModified(System.currentTimeMillis() - 3 * 3_600_000) }
        cache.hand(f.path)
        RomCache().tidyOld(tmp.root)
        assertTrue(f.isFile)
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
