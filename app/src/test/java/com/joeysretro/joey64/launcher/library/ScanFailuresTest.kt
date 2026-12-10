package com.joeysretro.joey64.launcher.library

import com.joeysretro.joey64.reports.LibraryRecords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException

/** Files the library scan couldn't read: which are read again, and what the report's record says about them. */
class ScanFailuresTest {
    @Test fun everyErrorButAnUnreadableZipIsReadAgain() {
        assertTrue(ScanPlanner.readAgain(IOException("read failed: EIO (I/O error)")))
        assertTrue(ScanPlanner.readAgain(FileNotFoundException("open failed: ENOENT (No such file or directory)")))
        assertTrue(ScanPlanner.readAgain(SecurityException("Permission Denial")))
        assertFalse(ScanPlanner.readAgain(ArchiveReader.ZipUnreadable("invalid CEN header")))
    }

    @Test fun theTagHasTheClassAndErrnoButNoName() {
        val e = FileNotFoundException("/storage/1234-ABCD/ROMs/Zelda (EUROPE) ENOENT.z64: open failed: ENOENT (No such file or directory)")
        assertEquals("[read: FileNotFoundException ENOENT] ", LibraryRecords.readFailTag(e))
        // the innermost cause, as errorText
        assertEquals("[read: IOException EIO] ", LibraryRecords.readFailTag(RuntimeException(IOException("read failed: EIO (I/O error)"))))
        // no errno in the message: the class alone, the message left out
        assertEquals("[read: SecurityException] ", LibraryRecords.readFailTag(SecurityException("Permission Denial: reading Zelda.z64")))
    }

    @Test fun taggedFailuresAreCountedByKindWithoutNames() {
        val tag = LibraryRecords.readFailTag(IOException("read failed: EIO (I/O error)"))
        val kinds = LibraryRecords.kinds(listOf(tag + "Super Mario 64 (USA).z64", tag + "Zelda.z64", "[read: SecurityException] Kirby.n64"))
        assertEquals(listOf("[read: IOException EIO] .z64 x2", "[read: SecurityException] .n64").sorted(),
            (0 until kinds.length()).map { kinds.getString(it) }.sorted())
    }
}
