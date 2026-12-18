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
}
