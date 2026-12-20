package com.joeysretro.joey64.saves

import com.joeysretro.joey64.controls.GameBoyFiles
import com.joeysretro.joey64.launcher.storage.DirSpace
import com.joeysretro.joey64.launcher.storage.FileSpace
import com.joeysretro.joey64.launcher.storage.SrmSync
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class TransferBackupsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val blue = TransferBackups.Pick(GameBoyFiles.saveFileFor("Blue.gb"), "picked")
    private val second = TransferBackups.Pick(GameBoyFiles.saveFileFor("Blue.gb", 2), "new")
    private val root by lazy { tmp.newFolder() }
    private val space by lazy { DirSpace(root) }
    private val save get() = File(root, "saves/${blue.path}")
    private fun seed(pick: TransferBackups.Pick = blue, text: String = "earlier") {
        File(root, "saves/${pick.path}").apply { parentFile.mkdirs(); writeText(text) }
        assertTrue(SaveBackups.keepAside(space, pick.path, 1700000000000))
    }
    private fun rows() = TransferBackups.list(listOf(blue), space.list(listOf("backups")))
    private fun restore(copy: TransferBackups.Copy, dest: FileSpace = space, files: File = root) =
        TransferBackups.restore(dest, files, files != root, listOf(blue), copy)

    @Test fun selectedCopiesOnlyAndSameMinuteNewestFirst() {
        seed()
        seed(second)
        seed(text = "later")
        File(root, "backups/Blue 2026-12-12 1245.srm").writeText("N64")
        val all = space.list(listOf("backups"))
        assertEquals(2, rows().size)
        assertEquals(5L, rows().first().size)
        assertEquals(3, TransferBackups.list(listOf(blue, blue, second), all).size)
        assertTrue(TransferBackups.list(emptyList(), all).isEmpty())
        assertTrue(TransferBackups.list(listOf(blue, blue.copy(source = "other")), all).isEmpty())
    }

    @Test fun restoreKeepsTodayAndSurvivesNextStartWithoutReadingThePick() {
        seed()
        seed(second, "other")
        val n64 = File(root, "saves/Blue.srm").apply { writeText("N64") }
        save.writeText("current")
        assertTrue(restore(rows().single()))
        assertEquals("current", File(root, "backups/${rows().first().name}").readText())
        val loaded = GameBoyFiles.saveCopyIn(File(root, "transferpak"), File(root, "saves"), "Stadium",
            "Blue.gb", "picked", 1, 1, { error("picker read") }, { Long.MAX_VALUE })
        assertEquals("earlier", loaded?.readText())
        assertEquals("N64", n64.readText())
        assertEquals("other", File(root, "saves/${second.path}").readText())
    }

    @Test fun failedKeepOrUnreadableCurrentBlocksReplacement() {
        seed()
        save.writeText("current")
        val copy = rows().single()
        val broken = object : FileSpace by space {
            override fun openWrite(path: List<String>) = throw IOException("full")
        }
        assertFalse(restore(copy, broken))
        val blind = object : FileSpace by space {
            override fun openRead(path: List<String>) = if (path == SrmSync.savePath(blue.path)) null else space.openRead(path)
        }
        assertFalse(restore(copy, blind))
        assertEquals("current", save.readText())
    }

    @Test fun staleOrForgedRowCannotChangeProgress() {
        seed()
        val copy = rows().single()
        save.writeText("current")
        assertFalse(restore(copy.copy(name = "../other.srm")))
        assertFalse(restore(copy.copy(pick = second)))
        File(root, "backups/${copy.name}").writeText("changed size")
        assertFalse(restore(copy))
        assertEquals("current", save.readText())
    }

    @Test fun failureAfterKeepingCurrentRollsBackThePickNote() {
        seed()
        save.writeText("current")
        val note = File(root, "transferpak/gb/Blue.source").apply { parentFile.mkdirs(); writeText("other") }
        val broken = object : FileSpace by space {
            override fun openWrite(path: List<String>): java.io.OutputStream {
                if (path.first() == "saves") throw IOException("full")
                return space.openWrite(path)
            }
        }
        assertFalse(restore(rows().single(), broken))
        assertEquals("current", save.readText())
        assertEquals("other", note.readText())
        assertEquals(2, rows().size)
    }

    @Test fun missingCurrentCanBeRecreatedButEmptyBackupCannotReplaceIt() {
        seed()
        val copy = rows().single()
        assertTrue(save.delete())
        assertTrue(restore(copy))
        assertEquals("earlier", save.readText())
        File(root, "backups/${copy.name}").writeText("")
        assertFalse(restore(rows().single()))
        assertEquals("earlier", save.readText())
    }

    @Test fun ambiguousProviderListingBlocksTheRestore() {
        seed()
        save.writeText("current")
        val copy = rows().single()
        val repeated = object : FileSpace by space {
            override fun list(dir: List<String>) = space.list(dir).let {
                if (dir.first() == "saves") it + it else it
            }
        }
        assertFalse(restore(copy, repeated))
        assertEquals("current", save.readText())
        assertEquals(1, rows().size)
    }

    @Test fun shortReadOfCurrentSaveIsNeverKeptAsComplete() {
        seed()
        save.writeText("current")
        val short = object : FileSpace by space {
            override fun openRead(path: List<String>) =
                if (path == SrmSync.savePath(blue.path)) "cur".byteInputStream() else space.openRead(path)
        }
        assertFalse(restore(rows().single(), short))
        assertEquals("current", save.readText())
        assertEquals(1, rows().size)
    }

    @Test fun externalFolderNeverDiscardsPendingWorkingSave() {
        seed()
        save.writeText("current")
        val files = tmp.newFolder()
        val work = File(files, "saves/${blue.path}").apply { parentFile.mkdirs(); writeText("pending") }
        val copy = rows().single()
        assertFalse(restore(copy, space, files))
        assertEquals("pending", work.readText())
        assertEquals("current", save.readText())
        work.writeText("current")
        assertTrue(restore(copy, space, files))
        assertFalse(work.exists())
        assertEquals("earlier", save.readText())
    }

    @Test fun progressWrittenDuringFinalBackupReadIsNotDiscarded() {
        seed()
        save.writeText("current")
        val files = tmp.newFolder()
        val work = File(files, "saves/${blue.path}").apply { parentFile.mkdirs(); writeText("current") }
        val copy = rows().single()
        val note = File(files, "transferpak/gb/${blue.tag}.source")
        val delayed = object : FileSpace by space {
            override fun openRead(path: List<String>): java.io.InputStream? {
                if (path.last() == copy.name && note.exists()) work.writeText("updated")
                return space.openRead(path)
            }
        }
        assertFalse(restore(copy, delayed, files))
        assertEquals("updated", work.readText())
        assertEquals("current", save.readText())
        assertFalse(note.exists())
    }

    @Test fun progressReappearingDuringStagingStopsTheSwap() {
        seed()
        save.writeText("current")
        val files = tmp.newFolder()
        val work = File(files, "saves/${blue.path}").apply { parentFile.mkdirs(); writeText("current") }
        val delayed = object : FileSpace by space {
            override fun openRead(path: List<String>): java.io.InputStream? {
                if (path == SrmSync.savePath(blue.path) && !work.exists()) work.writeText("updated")
                return space.openRead(path)
            }
        }
        assertFalse(restore(rows().single(), delayed, files))
        assertEquals("updated", work.readText())
        assertEquals("current", save.readText())
    }
}
