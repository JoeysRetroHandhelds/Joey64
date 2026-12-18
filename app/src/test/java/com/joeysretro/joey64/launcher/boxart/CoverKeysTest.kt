package com.joeysretro.joey64.launcher.boxart

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CoverKeysTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun repeatedPicksChangeOnlyTheSelectedTileEvenWithIdenticalTimestamps() {
        val keys = CoverKeys()
        val chosen = tmp.newFile("custom.jpg")
        val other = tmp.newFile("downloaded.jpg")
        val unchanged = keys.key(other)
        val seen = mutableSetOf(keys.key(chosen))
        repeat(3) {
            keys.replaced(File(chosen.path))
            assertTrue(seen.add(keys.key(chosen)))
            assertEquals(unchanged, keys.key(other))
        }
    }

    @Test fun fileDateStillInvalidatesDownloads() {
        val keys = CoverKeys()
        val file = tmp.newFile("cover.jpg")
        val old = keys.key(file)
        assertTrue(file.setLastModified(file.lastModified() - 60000))
        assertNotEquals(old, keys.key(file))
    }
}
