package com.joeysretro.joey64.video

import org.junit.Assert.*
import org.junit.Test

class FolderSelectionTest {
    @Test fun deniedAndTransientGrantsNeverReplaceTheOldFolder() {
        for (denied in listOf(true, false)) {
            var folder = "old"
            val success = StoreFiles.selectFolder("new", { false }, { if (denied) throw SecurityException() },
                { folder = "new" }, { folder })
            assertFalse(success)
            assertEquals("old", folder)
        }
    }

    @Test fun failedMetadataSaveCannotAuthorizeOldGrantRelease() {
        assertFalse(StoreFiles.selectFolder("new", { true }, { error("already held") }, {}, { "old" }))
    }

    @Test fun existingReadGrantIsReusedAndNewGrantIsConfirmedBeforeWriting() {
        for (existing in listOf(true, false)) {
            var held = existing
            var requests = 0
            var folder = "old"
            assertTrue(StoreFiles.selectFolder("new", { held }, { requests++; held = true },
                { assertTrue(held); folder = "new" }, { folder }))
            assertEquals(if (existing) 0 else 1, requests)
        }
    }

    @Test fun onlyFreshlyAcquiredGrantsCanBeRolledBack() {
        for (old in listOf(true, false)) for (throws in listOf(true, false)) {
            var held = old
            var acquired = false
            assertFalse(StoreFiles.selectFolder("new", { held }, { held = true },
                { if (throws) error("no space") }, { "old" }, { acquired = true }))
            assertEquals(!old, acquired)
        }
    }

    @Test fun deniedReadDoesNotOwnAnyGrant() {
        var acquired = false
        assertFalse(StoreFiles.selectFolder("new", { false }, { throw SecurityException() },
            { fail() }, { "old" }, { acquired = true }))
        assertFalse(acquired)
    }
}
