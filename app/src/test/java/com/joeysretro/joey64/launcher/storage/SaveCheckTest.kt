package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.RaFile
import com.joeysretro.joey64.launcher.library.RetroArchImport
import com.joeysretro.joey64.saves.AppBackup
import com.joeysretro.joey64.saves.BackupRestore
import com.joeysretro.joey64.saves.BackupWhen
import com.joeysretro.joey64.saves.DiskZip
import com.joeysretro.joey64.saves.SaveBackups
import com.joeysretro.joey64.saves.SaveManager
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Storage that gives no size, ends a read early or damages a file while renaming it: no save is lost to it ([SaveCheck]). */
class SaveCheckTest {
    @get:Rule val tmp = TemporaryFolder()

    private val path = listOf("saves", "Demo.srm")
    private val good = ByteArray(296960) { (it * 7).toByte() }
    private val newer = ByteArray(296960) { 17 }

    /** [dir] as a bad document provider gives it. */
    private class Bad(val dir: DirSpace, val noSize: Boolean = false, val cut: Int = 0, var damage: Boolean = false,
                      val only: (String) -> Boolean = { it.endsWith(".srm") }) : FileSpace by dir {
        val reads = HashMap<String, Int>()
        private fun shown(e: SpaceEntry) = if (noSize && !e.isDir) e.copy(size = 0) else e
        override fun list(dir: List<String>) = this.dir.list(dir).map(::shown)
        override fun entry(path: List<String>) = dir.entry(path)?.let(::shown)
        override fun openFd(path: List<String>, mode: String): android.os.ParcelFileDescriptor? = null
        override fun openRead(path: List<String>): java.io.InputStream? {
            reads.merge(path.last(), 1, Int::plus)
            val all = dir.openRead(path) ?: return null
            return if (cut > 0 && only(path.last())) all.use { it.readBytes() }.let { it.copyOf(minOf(cut, it.size)) }.inputStream() else all
        }
        override fun rename(path: List<String>, newName: String): Boolean =
            dir.rename(path, newName).also {
                if (it && damage && only(newName) && path.last().endsWith(FileCopy.PART_SUFFIX)) File(dir.root, (path.dropLast(1) + newName).joinToString("/")).writeBytes(byteArrayOf(9))
            }
    }

    private class Stamps : SrmSync.Stamps {
        val at = HashMap<String, Long>()
        val texts = HashMap<String, String?>()
        override fun get(key: String) = at[key] ?: -1L
        override fun put(key: String, at: Long) { this.at[key] = at }
        override fun text(key: String) = texts[key]
        override fun putText(key: String, value: String?) { texts[key] = value }
    }

    private fun dir() = DirSpace(tmp.newFolder())
    private fun DirSpace.put(name: String, bytes: ByteArray) = File(root, name).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
    private fun DirSpace.bytes(name: String) = File(root, name).takeIf { it.isFile }?.readBytes()
    private fun DirSpace.files() = root.walk().filter { it.isFile && it.name != ".nomedia" }.map { it.relativeTo(root).invariantSeparatorsPath }.toList().sorted()

    // 1. A data folder move

    @Test fun aMoveKeepsASaveWhoseReadEndedEarly() {
        for (noSize in listOf(false, true)) {
            val from = dir(); from.put("saves/Demo.srm", good)
            val to = dir()
            val r = DataMover.move(Bad(from, noSize, cut = 32), to, listOf(DataKind.Saves))
            assertEquals(listOf("saves/Demo.srm"), r.failed)
            assertEquals(0, r.moved)
            assertArrayEquals(good, from.bytes("saves/Demo.srm"))
            assertEquals(emptyList<String>(), to.files())
        }
    }

    @Test fun aShortCopyAlreadyThereIsNotTheSameSave() {
        val from = dir(); from.put("saves/Demo.srm", good)
        val to = dir(); to.put("saves/Demo.srm", good.copyOf(32))
        val r = DataMover.move(Bad(from, noSize = true, cut = 32), to, listOf(DataKind.Saves))
        assertEquals(listOf("saves/Demo.srm"), r.conflicts)
        assertArrayEquals(good, from.bytes("saves/Demo.srm"))
    }

    @Test fun aMoveWithoutSizesStillMovesWholeSaves() {
        val from = dir()
        from.put("saves/Demo.srm", good)
        from.put("saves/transferpak/Red.srm", ByteArray(32768) { 3 })
        from.put("saves/transferpak/Crystal.srm", ByteArray(32768 + 48) { 4 })
        from.put("saves/Odd.srm", ByteArray(1000) { 5 })
        from.put("states/Demo.state", ByteArray(1000) { 6 })
        val to = dir()
        val r = DataMover.move(Bad(from, noSize = true), Bad(to, noSize = true), listOf(DataKind.Saves, DataKind.States))
        // No size and no length a save can have: it stays where it is.
        // One whose length other such saves have too is copied, and stays as well: nothing says the copy is all of it.
        val kept = listOf("saves/Odd.srm", "saves/transferpak/Crystal.srm", "saves/transferpak/Red.srm", "states/Demo.state")
        assertEquals(kept, r.failed.sorted())
        assertEquals(1, r.moved)
        assertEquals(kept, from.files())
        assertEquals(listOf("saves/Demo.srm", "saves/transferpak/Crystal.srm", "saves/transferpak/Red.srm", "states/Demo.state"), to.files())
        // With a size it moves as it is, whatever its length.
        assertTrue(DataMover.move(from, to, listOf(DataKind.Saves)).complete)
        assertEquals(1000, to.bytes("saves/Odd.srm")!!.size)
        assertEquals(listOf("states/Demo.state"), from.files())
    }

    @Test fun aKnownSizeCostsNoSecondRead() {
        val from = dir(); from.put("saves/Demo.srm", good)
        val told = Bad(from)
        assertTrue(FileCopy.copyChecked(told, path, dir(), path))
        assertEquals(1, told.reads["Demo.srm"])
        val untold = Bad(from, noSize = true)
        assertTrue(FileCopy.copyChecked(untold, path, dir(), path))
        assertEquals(2, untold.reads["Demo.srm"])
    }

    @Test fun anImportWithoutSizesTakesOnlyWholeSaves() {
        val ra = dir(); ra.put("Mupen64Plus-Next/Demo.srm", good)
        val file = RaFile(DataKind.Saves, listOf("Mupen64Plus-Next", "Demo.srm"), 0, 0)
        val joey = dir(); joey.put("saves/Demo.srm", newer)
        val cut = RetroArchImport.copy(Bad(ra, noSize = true, cut = 32), joey, listOf(file), replace = true)
        assertEquals(0, cut.copied)
        assertArrayEquals(newer, joey.bytes("saves/Demo.srm"))
        assertEquals(1, RetroArchImport.copy(Bad(ra, noSize = true), joey, listOf(file), replace = true).copied)
        assertArrayEquals(good, joey.bytes("saves/Demo.srm"))
    }

    /** RetroArch's folder as an import found it, then as [now] gives it while copying: the size from the scan must still fit. */
    private fun import(now: (DirSpace) -> FileSpace, joey: FileSpace, bytes: ByteArray = good): Int {
        val ra = dir(); ra.put("saves/Demo.srm", bytes)
        val found = RetroArchImport.find(ra).saves
        assertEquals(296960L, found.single().size)
        return RetroArchImport.copy(now(ra), joey, found, replace = true).copied
    }

    @Test fun anImportKeepsTheSizeItsScanFound() {
        val short = listOf<(DirSpace) -> FileSpace>(
            { ra -> ra.put("saves/Demo.srm", good.copyOf(32)); ra },                         // shrank after the scan
            { ra -> ra.put("saves/Demo.srm", good.copyOf(32)); Bad(ra, noSize = true) },     // and no size to tell by
            { ra -> Bad(ra, cut = 32) },                                                      // the same 32 bytes every time, with the old size
            { ra -> Bad(ra, noSize = true, cut = 32) })                                       // and with none
        for ((i, now) in short.withIndex()) {
            val joey = dir()
            assertEquals("new $i", 0, import(now, joey))
            assertEquals("new $i", emptyList<String>(), joey.files())
            joey.put("saves/Demo.srm", newer)
            assertEquals("over $i", 0, import(now, joey))
            assertArrayEquals("over $i", newer, joey.bytes("saves/Demo.srm"))
        }
        val joey = dir()
        assertEquals(1, import({ Bad(it, noSize = true) }, joey))
        assertArrayEquals(good, joey.bytes("saves/Demo.srm"))
    }

    @Test fun anImportNeedsAWholeCopyOfTheSaveItReplaces() {
        val joey = dir(); joey.put("saves/Demo.srm", newer)
        assertEquals(0, import({ it }, Bad(joey, noSize = true, cut = 32)))
        assertArrayEquals(newer, joey.bytes("saves/Demo.srm"))
        assertEquals(listOf("saves/Demo.srm"), joey.files())
        assertEquals(1, import({ it }, Bad(joey, noSize = true)))
        assertArrayEquals(good, joey.bytes("saves/Demo.srm"))
        assertArrayEquals(newer, joey.bytes(joey.files().single { it.startsWith("backups/") }))
    }

    @Test fun anImportDamagedByTheRenameIsNotCountedAndTheOldSaveStays() {
        val joey = Bad(dir(), damage = true) { it == "Demo.srm" }
        assertEquals(0, import({ it }, joey))
        assertEquals(emptyList<String>(), joey.dir.files())
        joey.dir.put("saves/Demo.srm", newer)
        assertEquals(0, import({ it }, joey))
        assertArrayEquals(newer, joey.dir.bytes("saves/Demo.srm"))
    }

    @Test fun aStateDamagedByTheRenameIsNotCountedAndTheOldOneStays() {
        val ra = dir(); ra.put("states/Demo.state", ByteArray(5000) { 1 })
        val file = RaFile(DataKind.States, listOf("states", "Demo.state"), 5000, 0)
        val joey = Bad(dir(), damage = true) { it == "Demo.state" }
        assertEquals(0, RetroArchImport.copy(ra, joey, listOf(file), replace = false).copied)
        assertEquals(emptyList<String>(), joey.dir.files())
        joey.dir.put("states/Demo.state", ByteArray(4000) { 2 })
        assertEquals(0, RetroArchImport.copy(ra, joey, listOf(file), replace = true).copied)
        assertArrayEquals(ByteArray(4000) { 2 }, joey.dir.bytes("states/Demo.state"))
    }

    @Test fun aKnownSizeLetsAnUnusualWholeFileThrough() {
        val odd = ByteArray(1000) { 5 }
        val from = dir(); from.put("saves/Demo.srm", odd)
        for (space in listOf(from, Bad(from, noSize = true))) {
            val to = dir()
            assertTrue(FileCopy.copyChecked(space, path, to, path, 1000))
            assertArrayEquals(odd, to.bytes("saves/Demo.srm"))
            assertFalse(FileCopy.copyChecked(space, path, dir(), path, 1001))
        }
        assertFalse(FileCopy.copyChecked(Bad(from, noSize = true), path, dir(), path))
    }

    // 2. The copy a conflict keeps

    @Test fun aConflictNeedsAWholeCopyOfTheOtherSave() {
        val from = dir(); from.put("saves/Demo.srm", newer)
        val to = dir(); to.put("saves/Demo.srm", good)
        val target = Bad(to, noSize = true, cut = 32)
        val r = DataMover.settleSaves(from, target, DataMover.move(from, target, listOf(DataKind.Saves)), fromIsWorkingCopy = false)
        assertEquals(listOf("saves/Demo.srm"), r.conflicts)
        assertArrayEquals(newer, from.bytes("saves/Demo.srm"))
        assertArrayEquals(good, to.bytes("saves/Demo.srm"))
        assertEquals(listOf("saves/Demo.srm"), to.files())
        // Joey64's own working copy stays the one that plays: the folder's can't be read whole at the next start either.
        val r2 = DataMover.settleSaves(from, target, DataMover.move(from, target, listOf(DataKind.Saves)), fromIsWorkingCopy = true)
        assertEquals(listOf("saves/Demo.srm"), r2.conflicts)
        assertEquals(listOf("saves/Demo.srm"), from.files())
        SrmSync.pullFile(target, File(from.root, "saves"), "Demo.srm", Stamps())
        assertArrayEquals(newer, from.bytes("saves/Demo.srm"))
    }

    @Test fun aConflictWithoutSizesIsSettledWithWholeReads() {
        val from = dir(); from.put("saves/Demo.srm", newer)
        val to = dir(); to.put("saves/Demo.srm", good)
        val target = Bad(to, noSize = true)
        val r = DataMover.settleSaves(from, target, DataMover.move(from, target, listOf(DataKind.Saves)), fromIsWorkingCopy = true)
        assertTrue(r.complete)
        assertArrayEquals(newer, to.bytes("saves/Demo.srm"))
        assertArrayEquals(good, to.bytes(to.files().single { it.startsWith("backups/") }))
    }

    @Test fun aDamagedSaveNeverTakesAWholeOnesPlace() {
        // The folder's copy was damaged, the working copy is whole: back to Joey64's own storage, and to another folder.
        for (target in listOf(dir(), dir().let { Bad(it, noSize = true) })) {
            val to = (target as? Bad)?.dir ?: target as DirSpace
            val from = dir(); from.put("saves/Demo.srm", byteArrayOf(9))
            to.put("saves/Demo.srm", good)
            val r = DataMover.settleSaves(from, target, DataMover.move(from, target, listOf(DataKind.Saves)), fromIsWorkingCopy = false)
            assertEquals(listOf("saves/Demo.srm"), r.conflicts)
            assertArrayEquals(good, to.bytes("saves/Demo.srm"))
            assertArrayEquals(byteArrayOf(9), from.bytes("saves/Demo.srm"))
        }
        // A damaged working copy: the folder's whole one plays, ours goes to the old place's backups.
        val own = dir(); own.put("saves/Demo.srm", byteArrayOf(9))
        val folder = dir(); folder.put("saves/Demo.srm", good)
        DataMover.settleSaves(own, folder, DataMover.move(own, folder, listOf(DataKind.Saves)), fromIsWorkingCopy = true)
        assertArrayEquals(good, folder.bytes("saves/Demo.srm"))
        assertArrayEquals(byteArrayOf(9), own.bytes(own.files().single()))
        assertTrue(own.files().single().startsWith("backups/"))
    }

    @Test fun aBackupIsNeverMadeFromAShortRead() {
        val data = dir(); data.put("saves/Demo.srm", good)
        val run = SaveBackups.backUp(Bad(data, noSize = true, cut = 32), "Demo", BackupWhen.OnStart, 5)
        assertEquals(listOf("Demo.srm"), run.failed)
        assertEquals(listOf("saves/Demo.srm"), data.files())
        assertTrue(SaveBackups.backUp(Bad(data, noSize = true), "Demo", BackupWhen.OnStart, 5).ok)
        assertEquals(2, data.files().size)
    }

    @Test fun aDiskSaveBackupIsCheckedByWhatItHolds() {
        val zip = ByteArrayOutputStream()
        val disk = ByteArray(200_000) { (it * 31).toByte() }
        DiskZip.write(disk.inputStream(), zip, "Demo.ndd.disk_save", DiskZip.sum(disk.inputStream()), 0L)
        val name = "backups/Demo 2026-01-01 1200.ndd.disk_save.zip"
        val from = dir(); from.put(name, zip.toByteArray())
        val to = dir()
        val cut = Bad(from, noSize = true, cut = zip.size() / 2) { it.endsWith(".zip") }
        assertEquals(listOf(name), DataMover.move(cut, to, listOf(DataKind.Backups)).failed)
        assertArrayEquals(zip.toByteArray(), from.bytes(name))
        assertEquals(1, DataMover.move(Bad(from, noSize = true), to, listOf(DataKind.Backups)).moved)
    }

    // 3. A rename that damages the file

    @Test fun aDamagedPushPutsTheOldSaveBack() {
        val folder = Bad(dir()); folder.dir.put("saves/Demo.srm", good)
        val work = tmp.newFolder()
        val st = Stamps()
        SrmSync.pullFile(folder, work, "Demo.srm", st)
        val f = File(work, "Demo.srm")
        val stamp = st.get("Demo")
        f.writeBytes(newer)
        f.setLastModified(stamp + 5000)
        folder.damage = true
        assertFalse(SrmSync.pushFile(folder, work, "Demo.srm", st))
        assertArrayEquals(good, folder.dir.bytes("saves/Demo.srm"))
        assertEquals(listOf("saves/Demo.srm"), folder.dir.files())
        assertEquals(stamp, st.get("Demo"))
        // The storage works again: the same save goes out.
        folder.damage = false
        SrmSync.pullFile(folder, work, "Demo.srm", st)
        assertArrayEquals(newer, folder.dir.bytes("saves/Demo.srm"))
        assertArrayEquals(newer, f.readBytes())
    }

    @Test fun aDamagedMoveKeepsTheOriginal() {
        val from = dir(); from.put("saves/Demo.srm", good)
        val to = Bad(dir(), damage = true)
        assertEquals(listOf("saves/Demo.srm"), DataMover.move(from, to, listOf(DataKind.Saves)).failed)
        assertArrayEquals(good, from.bytes("saves/Demo.srm"))
        assertEquals(emptyList<String>(), to.dir.files())
        // Over another save there: that one stays too.
        to.dir.put("saves/Demo.srm", newer)
        val r = DataMover.settleSaves(from, to, DataMover.move(from, to, listOf(DataKind.Saves)), fromIsWorkingCopy = false)
        assertFalse(r.complete)
        assertArrayEquals(good, from.bytes("saves/Demo.srm"))
        assertArrayEquals(newer, to.dir.bytes("saves/Demo.srm"))
    }

    @Test fun aCutOffReplaceThatLeftADamagedSaveGetsTheOldOneBack() {
        val aside = "saves/Demo.srm" + FileCopy.OLD_SUFFIX
        val data = dir(); data.put("saves/Demo.srm", byteArrayOf(9)); data.put(aside, good)
        FileCopy.settleSwaps(data, listOf("saves"))
        assertArrayEquals(good, data.bytes("saves/Demo.srm"))
        assertEquals(listOf("saves/Demo.srm"), data.files())
        // A whole one there: the one set aside is the older, and goes.
        data.put("saves/Demo.srm", newer); data.put(aside, good)
        FileCopy.settleSwaps(data, listOf("saves"))
        assertArrayEquals(newer, data.bytes("saves/Demo.srm"))
        assertNull(data.bytes(aside))
        // Found by a move, and by the next replace.
        data.put("saves/Demo.srm", byteArrayOf(9)); data.put(aside, good)
        val to = dir()
        assertTrue(DataMover.move(data, to, listOf(DataKind.Saves)).complete)
        assertArrayEquals(good, to.bytes("saves/Demo.srm"))
        to.put("saves/Demo.srm", byteArrayOf(9)); to.put(aside, good)
        assertFalse(FileCopy.writeChecked(newer.inputStream(), to, path))
        assertArrayEquals(good, to.bytes("saves/Demo.srm"))
        assertTrue(FileCopy.writeChecked(newer.inputStream(), to, path))
        assertArrayEquals(newer, to.bytes("saves/Demo.srm"))
    }

    // 4. The first pull, a later one, and the backup file

    @Test fun aFirstPullTakesOnlyAWholeSave() {
        val data = dir(); data.put("saves/Demo.srm", good)
        val work = tmp.newFolder()
        val st = Stamps()
        SrmSync.pullFile(Bad(data, noSize = true, cut = 32), work, "Demo.srm", st)
        assertEquals(emptyList<String>(), work.list()!!.toList())
        assertEquals(-1L, st.get("Demo"))
        SrmSync.pullFile(Bad(data, noSize = true), work, "Demo.srm", st)
        assertArrayEquals(good, File(work, "Demo.srm").readBytes())
    }

    @Test fun aPullNeverTakesALengthNoSaveHasForAWorkingSave() {
        val data = dir(); data.put("saves/Demo.srm", good)
        val work = tmp.newFolder()
        val st = Stamps()
        SrmSync.pullFile(data, work, "Demo.srm", st)
        // The folder's copy was damaged there, and its size says so.
        data.put("saves/Demo.srm", byteArrayOf(9)).setLastModified(st.get("Demo") + 9000)
        SrmSync.pullFile(data, work, "Demo.srm", st)
        assertArrayEquals(good, File(work, "Demo.srm").readBytes())
        assertArrayEquals(byteArrayOf(9), data.bytes("saves/Demo.srm"))
        // A whole newer one comes in as before.
        data.put("saves/Demo.srm", newer).setLastModified(st.get("Demo") + 19000)
        SrmSync.pullFile(data, work, "Demo.srm", st)
        assertArrayEquals(newer, File(work, "Demo.srm").readBytes())
    }

    @Test fun aBackupFileStopsAtAShortSave() {
        val data = dir(); data.put("saves/Demo.srm", good)
        fun add(space: FileSpace) = ZipOutputStream(ByteArrayOutputStream()).use { zip ->
            AppBackup.appendFile(zip, ZipEntry("data/saves/Demo.srm"), space.openRead(path), space.entry(path)!!.size) { SaveCheck.judge(space, path, it) != SaveCheck.Answer.Unknown }
        }
        add(data)
        add(Bad(data, noSize = true))
        for (noSize in listOf(false, true)) try {
            add(Bad(data, noSize, cut = 32))
            throw AssertionError("a short save went in")
        } catch (_: IOException) { }
    }

    @Test fun aRestoreStopsAtAShortBackup() {
        val data = dir(); data.put("saves/Demo.srm", newer)
        val name = "Demo 2026-01-01 1200.srm"
        data.put("backups/$name", good)
        val row = SaveManager.Backup(name, "Demo.srm", 0L, 0L)
        try {
            BackupRestore.restore(Bad(data, noSize = true, cut = 32) { it == name }, tmp.newFolder(), row) { true }
            throw AssertionError("a short backup came back")
        } catch (_: IOException) { }
        assertArrayEquals(newer, data.bytes("saves/Demo.srm"))
        BackupRestore.restore(Bad(data, noSize = true), tmp.newFolder(), row) { true }
        assertArrayEquals(good, data.bytes("saves/Demo.srm"))
    }

    @Test fun aBackupsShortSaveNeverReplacesAWholeOne() {
        val data = dir(); data.put("saves/Demo.srm", newer)
        fun back(bytes: ByteArray, to: List<String>, space: FileSpace = data) = AppBackup.restoreData(bytes.inputStream(), space, to)
        assertFalse(back(good.copyOf(32), path))
        assertFalse(back(ByteArray(100), listOf("saves", "transferpak", "Red.srm")))
        assertFalse(back(good.copyOf(32), listOf("backups", "Demo 2026-01-01 1200.srm")))
        assertArrayEquals(newer, data.bytes("saves/Demo.srm"))
        assertEquals(listOf("saves/Demo.srm"), data.files())
        assertTrue(back(good, path))
        assertArrayEquals(good, data.bytes("saves/Demo.srm"))
        assertTrue(back(ByteArray(32816) { 1 }, listOf("saves", "transferpak", "Red.srm")))
        assertTrue(back(ByteArray(7), listOf("states", "Demo.state")))
        // Not written for another reason: the restore stops, as before.
        try {
            back(newer, path, Bad(data, damage = true))
            throw AssertionError("a damaged save counted as restored")
        } catch (_: IOException) { }
        assertArrayEquals(good, data.bytes("saves/Demo.srm"))
    }

    @Test fun aShortBackupOfOneSaveIsNotRestored() {
        val data = dir(); data.put("saves/Demo.srm", newer)
        val name = "Demo 2026-01-01 1200.srm"
        data.put("backups/$name", good.copyOf(32))
        try {
            BackupRestore.restore(data, tmp.newFolder(), SaveManager.Backup(name, "Demo.srm", 0L, 32L)) { true }
            throw AssertionError("a short backup came back")
        } catch (_: IOException) { }
        assertArrayEquals(newer, data.bytes("saves/Demo.srm"))
    }

    @Test fun lengthsASaveCanHave() {
        fun ok(name: String, vararg n: Long) = n.forEach { assertTrue("$name $it", SaveCheck.possible(listOf("saves") + name.split('/'), it)) }
        fun no(name: String, vararg n: Long) = n.forEach { assertFalse("$name $it", SaveCheck.possible(listOf("saves") + name.split('/'), it)) }
        ok("a.srm", 296960); no("a.srm", 0, 1, 32, 65536, 296959)
        ok("a.eep", 512, 2048); no("a.eep", 1, 1024)
        ok("a.sra", 32768, 98304, 131072); no("a.sra", 32, 16384)
        ok("a.fla", 131072); no("a.fla", 65536)
        ok("a.mpk", 32768, 131072, 2031616); no("a.mpk", 32, 33000, 2064384)
        ok("transferpak/a.srm", 512, 528, 8192, 8328, 32768, 32812, 32816, 131072); no("transferpak/a.srm", 0, 32, 4096, 16384)
        ok("a.p2.gb.sav", 32768); no("a.p2.gb.sav", 100)
        ok("a.ndd.disk_save", 64931840, 70627520); no("a.ndd.disk_save", 1 shl 20)
        ok("transferpak/ports.txt", 0, 5); ok("notes.txt", 0, 5)
        assertTrue(SaveCheck.possible(listOf("states", "a.srm"), 5))
        assertTrue(SaveCheck.possible(listOf("backups", "Red (Transfer Pak) 2026-01-01 1200.srm"), 32768))
        assertFalse(SaveCheck.possible(listOf("backups", "Demo 2026-01-01 1200.srm"), 32768))
        assertFalse(SaveCheck.possible(listOf("saves", "a.srm" + FileCopy.OLD_SUFFIX), 1))
    }

    @Test fun aBackupsSaveStateNamesComeBackOnlyToTheirOwnState() {
        val label = com.joeysretro.joey64.states.StateLabels.Label("Before Bowser", true)
        val from = DirSpace(tmp.newFolder("labels"))
        run {
            assertTrue(com.joeysretro.joey64.states.StateLabels.write(from, "A", 3, 7, label))
            val path = com.joeysretro.joey64.states.StateLabels.path("A", 3)
            assertTrue(AppBackup.isLabel(listOf("data") + path))
            assertFalse(AppBackup.isLabel(listOf("data", "states", "A.state2")))
            val bytes = from.openRead(path)!!.use { it.readBytes() }
            from.delete(path)
            assertTrue(AppBackup.restoreData(bytes.inputStream(), from, path))
            assertEquals(mapOf(3 to label), com.joeysretro.joey64.states.StateLabels.all(from, "A", mapOf(3 to 7L)))
            assertTrue(com.joeysretro.joey64.states.StateLabels.all(from, "A", mapOf(3 to 8L)).isEmpty())
        }
    }
}
