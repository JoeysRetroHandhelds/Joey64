package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.saves.BackupWhen
import com.joeysretro.joey64.saves.SaveBackups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * A data folder move onto a folder that already has a save of the same name (code audit 3, H1): Joey64's copy takes
 * its place and the one that was there goes to the new folder's backups, so nothing is replaced unseen.
 */
class SettleSavesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val now = SimpleDateFormat("yyyy-MM-dd HHmm", Locale.US).parse("2026-11-11 0905")!!.time
    private fun space(name: String) = DirSpace(tmp.newFolder(name))
    private fun DirSpace.put(path: String, text: String) = File(root, path).apply { parentFile?.mkdirs(); writeText(text) }
    private fun DirSpace.read(path: String) = File(root, path).takeIf { it.exists() }?.readText()
    private fun DirSpace.backups() = File(root, "backups").list().orEmpty().filter { it != ".nomedia" }.sorted()

    @Test fun anEmptySaveNeverTakesARealOnesPlace() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/Zelda.srm", "")
        from.put("saves/Mario.srm", "mine")
        to.put("saves/Zelda.srm", "progress")
        to.put("saves/Mario.srm", "")
        val moved = DataMover.move(from, to)
        val r = DataMover.settleSaves(from, to, moved, fromIsWorkingCopy = true, now = now)
        assertTrue(r.conflicts.isEmpty())
        assertEquals("progress", to.read("saves/Zelda.srm"))
        assertEquals("mine", to.read("saves/Mario.srm"))
        assertFalse(to.backups().any { it.startsWith("Zelda") })
        assertEquals("", from.read("backups/" + from.backups().single()))
        assertNull(from.read("saves/Zelda.srm"))
        assertNull(from.read("saves/Mario.srm"))
    }

    @Test fun anEmptySaveLeavesOneThatCantBeRead() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/Zelda.srm", "")
        to.put("saves/Zelda.srm", "progress")
        val moved = DataMover.move(from, to)
        val unreadable = object : FileSpace by to { override fun openRead(path: List<String>) = if (path.last() == "Zelda.srm") null else to.openRead(path) }
        val r = DataMover.settleSaves(from, unreadable, moved, fromIsWorkingCopy = true, now = now)
        assertEquals(listOf("saves/Zelda.srm"), r.conflicts)
        assertEquals("progress", to.read("saves/Zelda.srm"))
        assertEquals("", from.read("saves/Zelda.srm"))
        // The same with one that opens and then fails.
        val failing = object : FileSpace by to {
            override fun openRead(path: List<String>) = if (path.last() == "Zelda.srm") object : java.io.InputStream() {
                override fun read(): Int = throw java.io.IOException("denied")
            } else to.openRead(path)
        }
        val r2 = DataMover.settleSaves(from, failing, moved, fromIsWorkingCopy = true, now = now)
        assertEquals(listOf("saves/Zelda.srm"), r2.conflicts)
        assertEquals("progress", to.read("saves/Zelda.srm"))
        assertEquals("", from.read("saves/Zelda.srm"))
    }

    /** A provider that gives a real save's bytes at the move's comparison and nothing at the opens [emptyAt] picks (the first is 0); [listed] is the size it lists. */
    private fun shortReads(space: DirSpace, listed: Long?, emptyAt: (Int) -> Boolean) = object : FileSpace by space {
        var opens = 0
        override fun openRead(path: List<String>): java.io.InputStream? =
            if (path.last() == "Zelda.srm" && emptyAt(opens++)) "".byteInputStream() else space.openRead(path)
        override fun entry(path: List<String>) = space.entry(path)?.let { if (listed != null && it.name == "Zelda.srm") it.copy(size = listed) else it }
    }

    @Test fun aSaveThatReadsAsNothingButListsASizeIsNeverRemoved() {
        for (working in listOf(true, false)) {
            val from = space("old$working")
            val to = space("new$working")
            from.put("saves/Zelda.srm", "newer progress")
            to.put("saves/Zelda.srm", "older")
            val provider = shortReads(from, null) { it >= 1 }
            val moved = DataMover.move(provider, to)
            assertEquals(listOf("saves/Zelda.srm"), moved.conflicts)
            val r = DataMover.settleSaves(provider, to, moved, fromIsWorkingCopy = working, now = now)
            assertEquals(listOf("saves/Zelda.srm"), r.conflicts)
            assertEquals("newer progress", from.read("saves/Zelda.srm"))
            assertEquals("older", to.read("saves/Zelda.srm"))
        }
    }

    @Test fun aSaveOfUnknownSizeInAPickedFolderIsNeverRemoved() {
        // No size listed, and one empty read or only empty ones after the move's comparison.
        val patterns = listOf<(Int) -> Boolean>({ it == 1 }, { it >= 1 })
        for ((n, emptyAt) in patterns.withIndex()) {
            val from = space("old$n")
            val to = space("new$n")
            from.put("saves/Zelda.srm", "newer progress")
            to.put("saves/Zelda.srm", "older")
            val provider = shortReads(from, 0L, emptyAt)
            val moved = DataMover.move(provider, to)
            val r = DataMover.settleSaves(provider, to, moved, fromIsWorkingCopy = false, now = now)
            assertEquals(listOf("saves/Zelda.srm"), r.conflicts)
            assertEquals("newer progress", from.read("saves/Zelda.srm"))
            assertEquals("older", to.read("saves/Zelda.srm"))
        }
    }

    @Test fun anEmptySaveInAPickedFolderStaysThere() {
        val from = space("picked")
        val to = space("internal")
        from.put("saves/Zelda.srm", "")
        to.put("saves/Zelda.srm", "progress")
        val r = DataMover.settleSaves(from, to, DataMover.move(from, to), fromIsWorkingCopy = false, now = now)
        assertEquals(listOf("saves/Zelda.srm"), r.conflicts)
        assertEquals("", from.read("saves/Zelda.srm"))
        assertEquals("progress", to.read("saves/Zelda.srm"))
    }

    @Test fun aTransferPakCopyIsSettledApartFromTheN64Game() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/transferpak/Perfect Dark (USA).srm", "gb-mine")
        to.put("saves/transferpak/Perfect Dark (USA).srm", "gb-theirs")
        val moved = DataMover.move(from, to)
        assertEquals(listOf("saves/transferpak/Perfect Dark (USA).srm"), moved.conflicts)
        val r = DataMover.settleSaves(from, to, moved, fromIsWorkingCopy = true, now = now)
        assertEquals(1, r.keptAside)
        assertEquals("gb-mine", to.read("saves/transferpak/Perfect Dark (USA).srm"))
        // Kept as the Game Boy game's backup, never one the N64 Perfect Dark (USA) would list or restore.
        assertEquals(listOf("Perfect Dark (USA) (Transfer Pak) 2026-11-11 0905.srm"), to.backups())
        assertTrue(com.joeysretro.joey64.saves.BackupRules.backupsOf("Perfect Dark (USA)", to.backups()).isEmpty())
    }

    @Test fun theOldPlacesTransferPakFolderGoesOnceSettled() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/transferpak/Pokemon Blue.srm", "mine")
        from.put("saves/transferpak/ports.txt", "2\tpokemon blue\t1\t100\n")
        to.put("saves/transferpak/Pokemon Blue.srm", "theirs")
        to.put("saves/transferpak/ports.txt", "3\tpokemon red\t1\t200\n")
        to.put("saves/Other.srm", "x")
        val moved = DataMover.move(from, to)
        DataMover.settleSaves(from, to, moved, fromIsWorkingCopy = false, now = now)
        assertTrue(!File(from.root, "saves/transferpak").exists())
        assertTrue(!File(from.root, "saves").exists())
    }

    @Test fun copyNamesThatCantBeReadOnOneSideStayAsTheyAre() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/transferpak/ports.txt", "2\tpokemon blue\t5\t100\n")
        to.put("saves/transferpak/ports.txt", "3\tpokemon red\t1\t200\n")
        val moved = DataMover.move(from, to)
        assertEquals(listOf("saves/transferpak/ports.txt"), moved.conflicts)
        // The old place's listing says it's there, but it can't be read now.
        val stale = object : FileSpace by from { override fun openRead(path: List<String>) = if (path.last() == "ports.txt") null else from.openRead(path) }
        val r = DataMover.settleSaves(stale, to, moved, fromIsWorkingCopy = true, now = now)
        assertEquals(listOf("saves/transferpak/ports.txt"), r.conflicts)
        assertEquals("2\tpokemon blue\t5\t100\n", from.read("saves/transferpak/ports.txt"))
        assertEquals("3\tpokemon red\t1\t200\n", to.read("saves/transferpak/ports.txt"))
        // Both readable: merged into the new place, gone from the old.
        val r2 = DataMover.settleSaves(from, to, moved, fromIsWorkingCopy = true, now = now)
        assertTrue(r2.conflicts.isEmpty())
        assertNull(from.read("saves/transferpak/ports.txt"))
        assertEquals("2\tpokemon blue\t5\t100\n3\tpokemon red\t1\t200\n", to.read("saves/transferpak/ports.txt"))
    }

    @Test fun refusedSourceCleanupKeepsTheOldGrantEligibleAfterSettlement() {
        val from = space("old")
        val to = space("new")
        val save = "saves/Zelda.srm"
        val notes = "saves/transferpak/ports.txt"
        from.put(save, "mine")
        to.put(save, "theirs")
        from.put(notes, "2\tblue\t1\t100\n")
        to.put(notes, "3\tred\t1\t200\n")
        val readOnly = object : FileSpace by from {
            override fun delete(path: List<String>) = false
        }
        val moved = DataMover.move(readOnly, to)
        val result = DataMover.settleSaves(readOnly, to, moved, fromIsWorkingCopy = false, now = now)
        assertFalse(result.complete)
        assertEquals(setOf(save, notes), result.failed.toSet())
        assertTrue(result.conflicts.isEmpty())
        assertEquals(0, result.moved)
        assertEquals(1, result.keptAside)
        assertEquals("mine", from.read(save))
        assertEquals("mine", to.read(save))
        assertEquals("theirs", to.read("backups/" + to.backups().single()))
        assertEquals("2\tblue\t1\t100\n", from.read(notes))
        assertEquals("2\tblue\t1\t100\n3\tred\t1\t200\n", to.read(notes))
    }

    @Test fun joey64sSaveWinsAndTheOtherGoesToBackups() {
        val from = space("internal")
        val to = space("picked")
        from.put("saves/Zelda.srm", "mine")
        to.put("saves/Zelda.srm", "theirs")

        val moved = DataMover.move(from, to)
        assertEquals(listOf("saves/Zelda.srm"), moved.conflicts)
        val r = DataMover.settleSaves(from, to, moved, fromIsWorkingCopy = true, now = now)

        assertEquals(1, r.keptAside)
        assertTrue(r.conflicts.isEmpty())
        assertEquals("mine", to.read("saves/Zelda.srm"))
        assertEquals(listOf("Zelda 2026-11-11 0905.srm"), to.backups())
        assertEquals("theirs", to.read("backups/Zelda 2026-11-11 0905.srm"))
        assertNull(from.read("saves/Zelda.srm"))
        assertFalse(File(from.root, "saves").exists())
    }

    @Test fun otherKindsStayAsConflicts() {
        val from = space("internal")
        val to = space("picked")
        from.put("states/Zelda.state1", "mine")
        to.put("states/Zelda.state1", "theirs")

        val r = DataMover.settleSaves(from, to, DataMover.move(from, to), fromIsWorkingCopy = true, now = now)

        assertEquals(listOf("states/Zelda.state1"), r.conflicts)
        assertEquals(0, r.keptAside)
        assertEquals("mine", from.read("states/Zelda.state1"))
        assertEquals("theirs", to.read("states/Zelda.state1"))
    }

    @Test fun aSaveThatCantBeKeptAsideStaysWhereItWas() {
        val from = space("picked1")
        val to = space("picked2")
        from.put("saves/Zelda.srm", "mine")
        to.put("saves/Zelda.srm", "theirs")
        // The new folder's backups can't be written: a file where the folder would be.
        to.put("backups", "not a folder")

        val r = DataMover.settleSaves(from, to, DataMover.move(from, to), fromIsWorkingCopy = false, now = now)

        assertEquals(listOf("saves/Zelda.srm"), r.conflicts)
        assertEquals("theirs", to.read("saves/Zelda.srm"))
        assertEquals("mine", from.read("saves/Zelda.srm"))
    }

    @Test fun backUpSaysWhichFilesFailed() {
        val space = space("picked")
        space.put("saves/Zelda.srm", "save")
        space.put("backups", "not a folder")

        val run = SaveBackups.backUp(space, "Zelda", BackupWhen.OnStart, 5, now)

        assertFalse(run.ok)
        assertEquals(listOf("Zelda.srm"), run.failed)
        assertFalse(SaveBackups.keepAside(space, "Zelda.srm", now))
    }

    @Test fun keepAsideIsNeverPruned() {
        val space = space("picked")
        space.put("saves/Zelda.srm", "one")
        for (i in 0 until 4) {
            space.put("saves/Zelda.srm", "copy $i")
            assertTrue(SaveBackups.keepAside(space, "Zelda.srm", now))
        }
        assertEquals(4, space.backups().size)
        assertTrue(SaveBackups.isSaveFile("Zelda.ndd.disk_save"))
        assertFalse(SaveBackups.isSaveFile(".srm"))
        assertFalse(SaveBackups.isSaveFile("Zelda.state1"))
    }
}
