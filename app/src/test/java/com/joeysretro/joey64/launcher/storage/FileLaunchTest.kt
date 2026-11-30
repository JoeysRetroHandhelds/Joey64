package com.joeysretro.joey64.launcher.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileLaunchTest {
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
