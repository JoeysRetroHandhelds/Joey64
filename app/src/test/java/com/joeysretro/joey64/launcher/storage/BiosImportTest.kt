package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.RomReader
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

/** The 64DD BIOS import's rules and disk reading (Settings › Library › 64DD BIOS, approved 2026-11-07). */
class BiosImportTest {
    private val z64 = byteArrayOf(0x80.toByte(), 0x27, 0x07, 0x40, 1, 2, 3, 4)

    @Test fun everyByteOrderBecomesBigEndian() {
        assertArrayEquals(z64, BiosImport.toBigEndian(z64))
        assertArrayEquals(z64, BiosImport.toBigEndian(byteArrayOf(0x27, 0x80.toByte(), 0x40, 0x07, 2, 1, 4, 3)))
        assertArrayEquals(z64, BiosImport.toBigEndian(byteArrayOf(0x40, 0x07, 0x27, 0x80.toByte(), 4, 3, 2, 1)))
        assertNull(BiosImport.toBigEndian(byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40))) // a cartridge ROM
        assertNull(BiosImport.identify(z64)) // starts like one, but no known MD5
    }

    private fun ipl(label: String) = BiosImport.KNOWN.first { it.label == label }

    @Test fun aBetaNeverReplacesTheRelease() {
        val v12 = ipl("Japan v1.2"); val beta = ipl("Japan v1.1 (beta)"); val usa = ipl("USA (prototype)")
        assertEquals(emptyList<BiosImport.Ipl>(), BiosImport.toWrite(listOf(beta), mapOf("IPL_JPN.n64" to v12)))
        assertEquals(listOf(v12), BiosImport.toWrite(listOf(v12), mapOf("IPL_JPN.n64" to beta)))
        assertEquals(listOf(beta), BiosImport.toWrite(listOf(beta), emptyMap()))
        // A folder of all of them: the best for each name.
        val all = BiosImport.toWrite(BiosImport.KNOWN, emptyMap())
        assertEquals(setOf("IPL_JPN.n64", "IPL_USA.n64", "IPL_DEV.n64"), all.map { it.file }.toSet())
        assertTrue(v12 in all && usa in all)
        // A file there Joey64 doesn't know is replaced.
        assertEquals(listOf(v12), BiosImport.toWrite(listOf(v12), mapOf("IPL_JPN.n64" to null)))
    }

    @Test fun rowValue() {
        assertNull(BiosImport.label(com.joeysretro.joey64.TestWords, emptyMap()))
        assertEquals("Japan v1.2", BiosImport.label(com.joeysretro.joey64.TestWords, mapOf("IPL_USA.n64" to ipl("USA (prototype)"), "IPL_JPN.n64" to ipl("Japan v1.2"))))
        assertEquals("USA (prototype)", BiosImport.label(com.joeysretro.joey64.TestWords, mapOf("IPL_USA.n64" to ipl("USA (prototype)"))))
        assertEquals("Set", BiosImport.label(com.joeysretro.joey64.TestWords, mapOf("IPL_JPN.n64" to null)))
    }

    @Test fun disksAreFoundByName() {
        assertTrue(RomFolderRules.isRomName("SimCity 64 (Japan).ndd"))
        assertTrue(RomFolderRules.isRomName("Disk.D64"))
        assertTrue(RomFolderRules.isN64FolderName("n64dd"))
        assertTrue(RomFolderRules.isN64FolderName("Nintendo 64DD"))
        assertFalse(RomFolderRules.isN64FolderName("gamecube"))
        assertEquals(listOf("n64", "n64dd"), RomFolderRules.foldersToScan("ROMs", listOf("n64", "n64dd", "snes")))
    }

    @Test fun aDiskIsHashedWhole() {
        val disk = ByteArray(1_200_000) { (it * 7).toByte() }
        val info = RomReader.read("x.ndd", ByteArrayInputStream(disk))!!
        assertEquals(BiosImport.md5(disk), info.md5)
        assertEquals(1_200_000L, info.size)
        assertEquals('J', info.header.region.code)
        assertNull(info.header.gameCode)
        // The same bytes named as a ROM: not an N64 ROM (no first word).
        assertNull(RomReader.read("x.z64", ByteArrayInputStream(disk)))
    }

    @Test fun aCommodore64DiskIsNotA64ddDisk() {
        // .d64 is also the C64's disk extension: 174,848 bytes for 35 tracks (code audit 2).
        val c64 = ByteArray(174_848) { (it * 3).toByte() }
        assertNull(RomReader.read("Impossible Mission.d64", ByteArrayInputStream(c64)))
        assertEquals(false, com.joeysretro.joey64.launcher.library.RomCheck.isN64("Impossible Mission.d64", ByteArrayInputStream(c64)))
        assertEquals(true, com.joeysretro.joey64.launcher.library.RomCheck.isN64("Disk.d64", ByteArrayInputStream(ByteArray(RomReader.MIN_DISK_SIZE.toInt()))))
    }

    @Test fun onlyFilesThatCanHoldAnIplAreOpened() {
        // A big BIOS folder: only 4 MiB plain files (any name), zips (any size) and small 7z files are read; plain first.
        val mb = 1024L * 1024
        val files = listOf(
            "scph1001.bin" to 512 * 1024L, "gba_bios.bin" to 16 * 1024L, "all-bios.zip" to 900 * mb,
            "N64DD_IPLROM_(J).n64" to 4 * mb, "dc_boot.bin" to 2 * mb, "ipl.7z" to 3 * mb, "huge.7z" to 40 * mb,
            "64DD IPL.v64" to 4 * mb, "unknown-size" to 0L, "ps2.rom" to 4 * mb + 1,
        )
        val kept = BiosImport.candidates(files, { it.first }, { it.second }).map { it.first }
        assertEquals(listOf("N64DD_IPLROM_(J).n64", "64DD IPL.v64", "unknown-size", "all-bios.zip", "ipl.7z"), kept)
    }

    /** A 64DD IPL dump in a ROM folder (2026-12-09, reports 316 and 356): 4 MiB starting 80 27 07 40 in any byte order. */
    @Test fun iplDumpBySizeAndFirstBytes() {
        val size = BiosImport.IPL_SIZE
        assertTrue(BiosImport.isIplDump(z64, size))
        assertTrue(BiosImport.isIplDump(byteArrayOf(0x27, 0x80.toByte(), 0x40, 0x07), size))
        assertTrue(BiosImport.isIplDump(byteArrayOf(0x40, 0x07, 0x27, 0x80.toByte()), size))
        assertFalse(BiosImport.isIplDump(z64, size - 1)) // not an IPL's size
        assertFalse(BiosImport.isIplDump(z64, 8 * 1024 * 1024))
        assertFalse(BiosImport.isIplDump(byteArrayOf(0x80.toByte(), 0x37, 0x12, 0x40), size)) // a cartridge ROM
        assertFalse(BiosImport.isIplDump(byteArrayOf(0x80.toByte(), 0x27, 0x07), size)) // too short to tell
    }

    /** The scan offers its IPL dumps to the import only while bios/ lacks the best of some name. */
    @Test fun completeOnlyWithTheBestOfEachName() {
        val v12 = ipl("Japan v1.2"); val beta = ipl("Japan v1.1 (beta)"); val usa = ipl("USA (prototype)"); val dev = ipl("Development")
        assertFalse(BiosImport.complete(emptyMap()))
        assertFalse(BiosImport.complete(mapOf("IPL_JPN.n64" to v12)))
        assertFalse(BiosImport.complete(mapOf("IPL_JPN.n64" to beta, "IPL_USA.n64" to usa, "IPL_DEV.n64" to dev)))
        assertFalse(BiosImport.complete(mapOf("IPL_JPN.n64" to v12, "IPL_USA.n64" to usa, "IPL_DEV.n64" to null)))
        assertTrue(BiosImport.complete(mapOf("IPL_JPN.n64" to v12, "IPL_USA.n64" to usa, "IPL_DEV.n64" to dev)))
    }
}
