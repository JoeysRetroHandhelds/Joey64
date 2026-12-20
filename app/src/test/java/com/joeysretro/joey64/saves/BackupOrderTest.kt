package com.joeysretro.joey64.saves

import com.joeysretro.joey64.launcher.storage.SpaceEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupOrderTest {
    private fun verify(ext: String) {
        val names = listOf("Demo 2026-12-20 1201", "Demo 2026-12-20 1200-10",
            "Demo 2026-12-20 1200-2", "Demo 2026-12-20 1200").map { it + ext }
        val files = names.mapIndexed { i, n -> SpaceEntry(n, false, 100L + i, 1L) }
        for (entries in listOf(files, files.reversed(), files.drop(2) + files.take(2))) {
            val result = SaveManager.backupRows("Demo", entries)
            assertEquals(names, result.map { it.name })
            assertEquals(files.map { it.size }, result.map { it.size })
        }
    }

    @Test fun movedCartridgeCopiesKeepNewestFirst() = verify(".srm")
    @Test fun movedDiskCopiesKeepNewestFirst() = verify(".ndd.disk_save.zip")
    @Test fun movedD64CopiesKeepNewestFirst() = verify(".d64.disk_save.zip")
}
