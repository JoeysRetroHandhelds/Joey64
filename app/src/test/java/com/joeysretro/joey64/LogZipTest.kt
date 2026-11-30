package com.joeysretro.joey64

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipFile

/** LogFiles.zipTo: each share's zip has its own name and is whole (11-28: a player's zip arrived without its index). */
class LogZipTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun logs(): File = tmp.newFolder("logs").apply {
        File(this, "20261129-010000-1-app.log").writeText("app line\n".repeat(1000))
        File(this, "20261129-010000-1-system.log").writeText("system line\n")
    }

    @Test fun twoSharesGetTwoWholeZipsAndTheFirstIsLeftAlone() {
        val share = File(tmp.root, "share"); val logs = logs()
        val now = 1_764_400_000_000L
        val a = LogFiles.zipTo(share, logs, now)
        val aBytes = a.readBytes()
        val b = LogFiles.zipTo(share, logs, now) // same second: a second name, not the first file again
        assertNotEquals(a, b)
        assertTrue(aBytes.contentEquals(a.readBytes()))
        for (z in listOf(a, b)) ZipFile(z).use { zf ->
            assertEquals(setOf("logs/20261129-010000-1-app.log", "logs/20261129-010000-1-system.log"), zf.entries().toList().map { it.name }.toSet())
        }
        assertTrue(share.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test fun zipsOverADayOldAndLeftoverPartsGo() {
        val share = File(tmp.root, "share").apply { mkdirs() }; val logs = logs()
        val now = 1_764_400_000_000L
        val old = File(share, "joey64-logs-20261127-000000.zip").apply { writeText("x"); setLastModified(now - 25 * 3600_000L) }
        val young = File(share, "joey64-logs-20261129-000000.zip").apply { writeText("x"); setLastModified(now - 3600_000L) }
        val part = File(share, "joey64-logs-20261129-000001.zip.part").apply { writeText("x"); setLastModified(now - 11 * 60_000L) }
        // A .part another call is still writing stays (audit 0.2.10 Low 1)
        val writing = File(share, "joey64-logs-20261129-000002.zip.part").apply { writeText("x"); setLastModified(now - 5_000L) }
        val legacy = File(share, "joey64-logs.zip").apply { writeText("x"); setLastModified(now - 48 * 3600_000L) }
        LogFiles.zipTo(share, logs, now)
        assertFalse(old.exists()); assertFalse(part.exists()); assertFalse(legacy.exists())
        assertTrue(young.exists()); assertTrue(writing.exists())
    }
}
