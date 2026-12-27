package com.joeysretro.joey64

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RomCacheTest {
    @get:Rule val tmp = TemporaryFolder()
    private val cache = RomCache()
    private fun rom() = cache.place(tmp.root, "current", ".rom")
    private fun disks() = cache.place(tmp.root, "dd")

    @Test fun theSamePlaceUntilItIsHandedOver() {
        assertEquals("current.rom", rom().name)
        assertEquals("current.rom", rom().name)
        cache.hand(rom().path)
        assertEquals("current-1.rom", rom().name)
        cache.hand(rom().path)
        assertEquals("current-2.rom", rom().name)
        assertEquals("dd", disks().name)
    }

    @Test fun aDiskHandedOverKeepsItsFolder() {
        cache.hand(File(disks(), "A Disk.ndd").path)
        assertEquals("dd-1", disks().name)
        assertEquals("current.rom", rom().name)
    }

    @Test fun tidyLeavesWhatIsHandedOverAndEverythingElse() {
        for (n in listOf("current.rom", "current-1.rom", "current-2.rom", "dd-cart.rom", "other-1.rom")) File(tmp.root, n).writeText(n)
        for (n in listOf("dd", "dd-1", "dd-2")) File(File(tmp.root, n).apply { mkdirs() }, "x.ndd").writeText(n)
        cache.hand(File(tmp.root, "current-1.rom").path)
        cache.hand(File(tmp.root, "dd-2/x.ndd").path)
        cache.tidy(tmp.root)
        assertEquals(listOf("current-1.rom", "current.rom", "dd", "dd-2", "dd-cart.rom", "other-1.rom"), tmp.root.list()!!.sorted())
        assertEquals("dd-2", File(tmp.root, "dd-2/x.ndd").readText())
    }
}
