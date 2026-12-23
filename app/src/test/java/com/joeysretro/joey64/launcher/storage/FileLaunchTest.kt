package com.joeysretro.joey64.launcher.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileLaunchTest {
    @Test fun wrongFolderAndExistingReadGrantsNeverRequestAccess() {
        assertFalse(FileLaunch.retainRead(false, { error("unexpected lookup") }, { error("unexpected grant") }))
        var taken = false
        assertTrue(FileLaunch.retainRead(true, { true }, { taken = true }))
        assertFalse(taken)
    }

    @Test fun onlyRestartOnceReadAccessIsDurable() {
        assertFalse(FileLaunch.retainRead(true, { false }, { throw SecurityException() }))
        assertFalse(FileLaunch.retainRead(true, { false }, {}))
        var read = false
        assertTrue(FileLaunch.retainRead(true, { read }, { read = true }))
    }

    @Test fun invalidSegmentsNeverResolveThroughAnExistingTree() {
        for (path in listOf("/sdcard/ROMs/../Else/game.z64", "/storage/ABCD-1234/./x", "/sdcard/a\u0000b"))
            assertNull(FileLaunch.docIdOf(path))
        assertEquals("primary:ROMs/.hidden/a..b.gz", FileLaunch.docIdOf("/sdcard/ROMs/.hidden/a..b.gz"))
    }

    @Test fun docIds() {
        assertEquals("primary:Roms/n64/Smash.z64", FileLaunch.docIdOf("/storage/emulated/0/Roms/n64/Smash.z64"))
        assertEquals("primary:Roms/n64/Smash.z64", FileLaunch.docIdOf("/sdcard//Roms/n64/Smash.z64"))
        assertEquals("1A2B-3C4D:Roms/n64/a b.zip", FileLaunch.docIdOf("/storage/1A2B-3C4D/Roms/n64/a b.zip"))
        assertNull(FileLaunch.docIdOf("/data/local/tmp/x.z64"))
    }

    @Test fun parents() {
        assertEquals("primary:Roms/n64", FileLaunch.parentOf("primary:Roms/n64/x.z64"))
        assertEquals("primary:", FileLaunch.parentOf("primary:x.z64"))
    }

    @Test fun treeCovers() {
        assertTrue(FileLaunch.covers("primary:Roms", "primary:Roms/n64/x.z64"))
        assertTrue(FileLaunch.covers("primary:", "primary:Roms/x.z64"))
        assertFalse(FileLaunch.covers("primary:Roms", "primary:Roms2/x.z64"))
        assertFalse(FileLaunch.covers("1A2B-3C4D:Roms", "primary:Roms/x.z64"))
    }
}
