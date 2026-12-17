package com.joeysretro.joey64.launcher.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The data folder's bios/ is where the 64DD IPLs live; the core's system copy follows it (2026-11-07). */
class BiosSyncTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun copiesInReplacesChangedAndRemovesGone() {
        val data = tmp.newFolder("data")
        val space = DirSpace(data)
        val sys = File(tmp.root, "system/Mupen64plus")
        File(data, "bios").mkdirs()
        val jpn = ipl(7)
        File(data, "bios/IPL_JPN.n64").writeBytes(jpn)
        assertEquals(1, BiosSync.refresh(space, sys))
        assertArrayEquals(jpn, File(sys, "IPL_JPN.n64").readBytes())

        // A different file under the same name (another dump picked): replaced.
        val jpn2 = jpn.copyOf().also { it[100] = 1 }
        File(data, "bios/IPL_JPN.n64").writeBytes(jpn2)
        val dev = ipl(5)
        File(data, "bios/IPL_DEV.n64").writeBytes(dev)
        assertEquals(2, BiosSync.refresh(space, sys))
        assertArrayEquals(jpn2, File(sys, "IPL_JPN.n64").readBytes())
        assertArrayEquals(dev, File(sys, "IPL_DEV.n64").readBytes())

        // Removed from bios/ (or a data folder without it): the core's copy goes too.
        File(data, "bios/IPL_DEV.n64").delete()
        File(sys, "IPL.n64").writeBytes(byteArrayOf(1)) // put straight into the system folder: not kept
        assertEquals(1, BiosSync.refresh(space, sys))
        assertFalse(File(sys, "IPL_DEV.n64").exists())
        assertFalse(File(sys, "IPL.n64").exists())
        assertFalse(File(sys, "IPL_JPN.n64.part").exists())
    }

    /** An empty, cut or wrong-size file in bios/ is left out: the core's copy goes, and nothing counts it (RA review 2026-12-16). */
    @Test fun anEmptyOrCutIplIsLeftOut() {
        val data = tmp.newFolder("data")
        val space = DirSpace(data)
        val sys = File(tmp.root, "system/Mupen64plus")
        File(data, "bios").mkdirs()
        val good = ipl(3)
        File(data, "bios/IPL_JPN.n64").writeBytes(good)
        assertEquals(1, BiosSync.refresh(space, sys))
        for (bad in listOf(ByteArray(0), good.copyOf(4 * 1024 * 1024 - 1), good.copyOf(1024), good + byteArrayOf(0),
                ByteArray(4 * 1024 * 1024))) {
            File(data, "bios/IPL_JPN.n64").writeBytes(bad)
            assertEquals("${bad.size} bytes", 0, BiosSync.refresh(space, sys))
            assertFalse(File(sys, "IPL_JPN.n64").exists())
            assertFalse(BiosImport.usable(space, "IPL_JPN.n64"))
            assertTrue(BiosImport.installed(space).isEmpty())
        }
        // The whole IPL again: back in, in each byte order.
        for (order in listOf(good, swap16(good), swap32(good))) {
            File(data, "bios/IPL_JPN.n64").writeBytes(order)
            assertEquals(1, BiosSync.refresh(space, sys))
            assertTrue(BiosImport.usable(space, "IPL_JPN.n64"))
            assertArrayEquals(order, File(sys, "IPL_JPN.n64").readBytes())
        }
        assertFalse(BiosImport.usable(space, "IPL_USA.n64")) // missing
    }

    @Test fun usableWantsTheWholeIpl() {
        val good = ipl(9)
        assertTrue(BiosImport.usable(good))
        assertTrue(BiosImport.usable(good.inputStream()))
        assertFalse(BiosImport.usable(ByteArray(0)))
        assertFalse(BiosImport.usable(ByteArray(0).inputStream()))
        assertFalse(BiosImport.usable(good.copyOf(3).inputStream()))
        assertFalse(BiosImport.usable(good.copyOf(good.size - 4)))
        assertFalse(BiosImport.usable(good.copyOf(good.size - 4).inputStream()))
        assertFalse(BiosImport.usable((good + good).inputStream()))
        assertFalse(BiosImport.usable(ByteArray(good.size).inputStream())) // right size, not an IPL
        // Invalid input is never one Joey64 knows, so the import can't write it over a good IPL.
        assertNull(BiosImport.identify(ByteArray(0)))
        assertNull(BiosImport.identify(good.copyOf(1024)))
    }

    /** A 4 MiB IPL-shaped file (first word 80 27 07 40), its other bytes from [seed]. */
    private fun ipl(seed: Int) = ByteArray(4 * 1024 * 1024) { (it * seed).toByte() }.also {
        it[0] = 0x80.toByte(); it[1] = 0x27; it[2] = 0x07; it[3] = 0x40
    }
    private fun swap16(b: ByteArray) = b.copyOf().also { var i = 0; while (i + 1 < it.size) { val t = it[i]; it[i] = it[i + 1]; it[i + 1] = t; i += 2 } }
    private fun swap32(b: ByteArray) = b.copyOf().also { var i = 0; while (i + 3 < it.size) { val a = it[i]; val c = it[i + 1]; it[i] = it[i + 3]; it[i + 1] = it[i + 2]; it[i + 2] = c; it[i + 3] = a; i += 4 } }

    @Test fun noBiosFolder() {
        val space = DirSpace(tmp.newFolder("data"))
        assertEquals(0, BiosSync.refresh(space, File(tmp.root, "sys")))
    }
}
