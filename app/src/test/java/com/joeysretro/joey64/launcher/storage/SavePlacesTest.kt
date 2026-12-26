package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.launcher.library.RaFile
import com.joeysretro.joey64.launcher.library.RetroArchImport
import com.joeysretro.joey64.saves.AppBackup
import com.joeysretro.joey64.saves.BackupRestore
import com.joeysretro.joey64.saves.BackupWhen
import com.joeysretro.joey64.saves.SaveBackups
import com.joeysretro.joey64.saves.SaveManager
import com.joeysretro.joey64.saves.TransferBackups
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/**
 * Every place that removes, renames or overwrites an in-game save, against every answer [SaveCheck] can give about the file it
 * looks at. Whatever the place does, no whole save is lost: on Unknown every whole save that was there still is, under
 * whatever name; else at least one is.
 */
class SavePlacesTest {
    @get:Rule val tmp = TemporaryFolder()

    /** What reading the looked-at file does. */
    private enum class Read { Whole, WholeNoSize, Damaged, Throws, ThrowsOnce, Null, NullOnce, ShortSized, ShortNoSize, PlausibleNoSize, BadAfterRename }

    /** One kind of save: [plausible], a shorter length such a save can have too (0: this kind has one length). */
    private class Save(val rel: String, val length: Int, val plausible: Int) {
        val path = listOf("saves") + rel.split("/")
        val old = ByteArray(length) { (it * 7 + 1).toByte() }
        val new = ByteArray(length) { (it * 5 + 2).toByte() }
        val other = ByteArray(length) { (it * 3 + 3).toByte() }
        val shown = path.joinToString("/")
    }

    private val saves = listOf(Save("Demo.srm", 296960, 0), Save("transferpak/Red.srm", 32768, 8192),
        Save("Demo.eep", 2048, 512), Save("Demo.mpk", 131072, 32768))

    /** [dir], whose files that [hit] names read as [read] says. */
    private class Faulty(val dir: DirSpace, val read: Read, val save: Save, val hit: (String) -> Boolean) : FileSpace by dir {
        private var renamed = false
        private val seen = HashSet<String>()
        private val noSize = read == Read.WholeNoSize || read == Read.ShortNoSize || read == Read.PlausibleNoSize
        private fun shown(e: SpaceEntry) = if (noSize && hit(e.name) && !e.isDir) e.copy(size = 0) else e
        override fun list(dir: List<String>) = this.dir.list(dir).map(::shown)
        override fun entry(path: List<String>) = dir.entry(path)?.let(::shown)
        override fun openFd(path: List<String>, mode: String): android.os.ParcelFileDescriptor? = null
        override fun rename(path: List<String>, newName: String) = dir.rename(path, newName).also { if (it && hit(newName)) renamed = true }
        override fun openRead(path: List<String>): java.io.InputStream? {
            if (!hit(path.last())) return dir.openRead(path)
            fun cut(n: Int) = dir.openRead(path)?.use { it.readBytes() }?.let { it.copyOf(minOf(n, it.size)).inputStream() }
            return when (read) {
                Read.Whole, Read.WholeNoSize, Read.Damaged -> dir.openRead(path)
                Read.Throws -> throw IOException("no")
                Read.ThrowsOnce -> if (seen.add(path.last())) throw IOException("no") else dir.openRead(path)
                Read.Null -> null
                Read.NullOnce -> if (seen.add(path.last())) null else dir.openRead(path)
                Read.ShortSized, Read.ShortNoSize -> cut(32)
                Read.PlausibleNoSize -> cut(if (save.plausible > 0) save.plausible else 32)
                Read.BadAfterRename -> if (renamed) cut(32) else dir.openRead(path)
            }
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

    /** One run of a place: folders whose files are counted before and after, and what the looked-at file is called. */
    private inner class Run(val save: Save, val read: Read) {
        val roots = ArrayList<DirSpace>()
        private val before = ArrayList<ByteArray>()
        private val started get() = before.isNotEmpty()
        fun dir() = DirSpace(tmp.newFolder()).also { roots += it }
        fun DirSpace.put(name: String, bytes: ByteArray) = File(root, name).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
        /** The file the place looks at: damaged on the storage itself for [Read.Damaged]. */
        fun DirSpace.looked(name: String, bytes: ByteArray) = put(name, if (read == Read.Damaged) byteArrayOf(9) else bytes)
        fun DirSpace.faulty(hit: (String) -> Boolean = { it == save.path.last() }) = Faulty(this, read, save, hit)
        fun all() = roots.flatMap { r -> r.root.walk().filter { it.isFile }.map { it.readBytes() }.toList() }
        fun whole(b: ByteArray) = b.contentEquals(save.old) || b.contentEquals(save.new) || b.contentEquals(save.other)
        fun start() { before += all().filter(::whole) }
        /** Runs [act] twice (it's looked at again the next time), then checks. */
        fun act(place: String, times: Int = 2, all: Boolean = true, act: () -> Unit) {
            start()
            repeat(times) { try { act() } catch (_: IOException) { } }
            val after = all()
            val what = "$place, ${save.rel}, $read"
            assertTrue("$what: no test without a whole save", before.isNotEmpty())
            val told = read == Read.Whole || read == Read.WholeNoSize || read == Read.Damaged
            if (!all || told || read == Read.BadAfterRename) assertTrue("$what: no whole save left", after.any(::whole))
            // A read that fails once works the next time: only what the place was asked to replace may have gone by then.
            else if (read == Read.ThrowsOnce || read == Read.NullOnce) assertTrue("$what: no whole save left", after.any(::whole))
            else for (b in before) assertTrue("$what: a whole save is gone", after.any { it.contentEquals(b) })
        }
    }

    /** [all]: on Unknown every whole save must still be there; false where the looked-at file isn't the one it turns on. */
    private fun each(place: String, times: Int = 2, kinds: List<Save> = saves, all: Boolean = true, act: Run.() -> (() -> Unit)) {
        for (save in kinds) for (read in Read.entries) {
            val run = Run(save, read)
            val go = run.act()
            run.act(place, times, all, go)
        }
    }

    private val backedUp get() = saves.filter { it.rel.endsWith(".srm") }

    // FileCopy

    @Test fun settlingACutOffReplace() {
        each("settleSwaps, the file") {
            val d = dir(); d.looked(save.shown, save.new); d.put(save.shown + FileCopy.OLD_SUFFIX, save.old)
            val s = d.faulty(); { FileCopy.settleSwaps(s, save.path.dropLast(1)) }
        }
        each("settleSwaps, the old one", all = false) {
            val d = dir(); d.put(save.shown, save.new); d.looked(save.shown + FileCopy.OLD_SUFFIX, save.old)
            val s = d.faulty { it.endsWith(FileCopy.OLD_SUFFIX) }; { FileCopy.settleSwaps(s, save.path.dropLast(1)) }
        }
        each("settleSwaps, a damaged file and the old one") {
            val d = dir(); d.put(save.shown, byteArrayOf(9)); d.put(save.shown + FileCopy.OLD_SUFFIX, save.old)
            val s = d.faulty { true }; { FileCopy.settleSwaps(s, save.path.dropLast(1)) }
        }
    }

    @Test fun writingOverASave() {
        each("writeChecked") {
            val d = dir(); d.looked(save.shown, save.old); dir().put("mine", save.new)
            val s = d.faulty(); { FileCopy.writeChecked(save.new.inputStream(), s, save.path) }
        }
        each("writeChecked, with one set aside") {
            val d = dir(); d.looked(save.shown, save.old); d.put(save.shown + FileCopy.OLD_SUFFIX, save.other); dir().put("mine", save.new)
            val s = d.faulty(); { FileCopy.writeChecked(save.new.inputStream(), s, save.path) }
        }
        each("writeChecked, a damaged one") {
            val d = dir(); d.put(save.shown, save.old)
            val s = d.faulty(); { FileCopy.writeChecked(byteArrayOf(1, 2), s, save.path) }
        }
        each("replaceChecked, the new one") {
            val a = dir(); a.looked(save.shown, save.new); val b = dir(); b.put(save.shown, save.old)
            val s = a.faulty(); { FileCopy.replaceChecked(s, save.path, b, save.path) }
        }
        each("replaceChecked, the one there") {
            val a = dir(); a.put(save.shown, save.new); val b = dir(); b.looked(save.shown, save.old)
            val s = b.faulty(); { FileCopy.replaceChecked(a, save.path, s, save.path) }
        }
    }

    private fun FileCopy.writeChecked(bytes: ByteArray, to: FileSpace, path: List<String>) = writeChecked(bytes.inputStream(), to, path)

    @Test fun wholeFilesReplaceAndDelete() {
        each("putBytes") {
            val d = dir(); d.put(save.shown, save.old); dir().put("mine", save.new)
            val s = d.faulty(); { FileCopy.putBytes(s, save.path, save.new, SaveCheck.Sum.of(save.old)); Unit }
        }
        each("deleteStill, another file by now") {
            val d = dir(); d.put(save.shown, save.other)
            val s = d.faulty { true }; { FileCopy.deleteStill(s, save.path, SaveCheck.Sum.of(save.old)); Unit }
        }
        each("deleteStill, with one set aside") {
            val d = dir(); d.looked(save.shown, save.other); d.put(save.shown + FileCopy.OLD_SUFFIX, save.old)
            val s = d.faulty(); { FileCopy.deleteStill(s, save.path, SaveCheck.Sum.of(save.new)); Unit }
        }
    }

    // A data folder move

    @Test fun movingTheDataFolder() {
        val kinds = listOf(DataKind.Saves)
        each("move, the source") {
            val a = dir(); a.looked(save.shown, save.old); val b = dir(); b.put("saves/Else.srm", save.other)
            val s = a.faulty(); { DataMover.move(s, b, kinds); Unit }
        }
        each("move, the copy") {
            val a = dir(); a.put(save.shown, save.old); val b = dir()
            val s = b.faulty(); { DataMover.move(a, s, kinds); Unit }
        }
        each("move, a shorter one there already") {
            val a = dir(); a.put(save.shown, save.old); val b = dir()
            b.put(save.shown, save.old.copyOf(if (save.plausible > 0) save.plausible else 32))
            val s = a.faulty(); { DataMover.move(s, b, kinds); Unit }
        }
        each("move, one set aside") {
            val a = dir(); a.looked(save.shown, save.new); a.put(save.shown + FileCopy.OLD_SUFFIX, save.old); val b = dir()
            val s = a.faulty(); { DataMover.move(s, b, kinds); Unit }
        }
        each("move, a temporary copy") {
            val a = dir(); a.looked(save.shown, save.new); a.put(save.shown + FileCopy.PART_SUFFIX, save.old); val b = dir()
            val s = a.faulty(); { DataMover.move(s, b, kinds); Unit }
        }
        for (working in listOf(false, true)) {
            each("settleSaves, the source, working $working") {
                val a = dir(); a.looked(save.shown, save.new); val b = dir(); b.put(save.shown, save.old)
                val s = a.faulty(); { DataMover.settleSaves(s, b, DataMover.move(s, b, kinds), working); Unit }
            }
            each("settleSaves, the new place, working $working") {
                val a = dir(); a.put(save.shown, save.new); val b = dir(); b.looked(save.shown, save.old)
                val s = b.faulty(); { DataMover.settleSaves(a, s, DataMover.move(a, s, kinds), working); Unit }
            }
        }
    }

    // A picked data folder kept in step

    @Test fun pullingPushingAndRetiring() {
        each("pullFile", kinds = backedUp) {
            val d = dir(); d.put(save.shown, save.old)
            val work = dir(); val st = Stamps()
            SrmSync.pullFile(d, work.root, save.rel, st)
            assertTrue(File(work.root, save.rel).isFile)
            d.looked(save.shown, save.new).setLastModified(st.get(save.rel.removeSuffix(".srm")) + 9000)
            val s = d.faulty(); { SrmSync.pullFile(s, work.root, save.rel, st) }
        }
        for (inStep in listOf(false, true)) each("pushFile, in step $inStep", kinds = backedUp) {
            val d = dir(); d.put(save.shown, save.old)
            val work = dir(); val st = Stamps()
            if (inStep) SrmSync.pullFile(d, work.root, save.rel, st)
            d.looked(save.shown, save.old)
            work.put(save.rel, save.new).setLastModified(System.currentTimeMillis() + 9000)
            val s = d.faulty(); { SrmSync.pushFile(s, work.root, save.rel, st); Unit }
        }
        each("pushFile, a damaged working copy", kinds = backedUp) {
            val d = dir(); d.put(save.shown, save.old)
            val work = dir(); val st = Stamps()
            SrmSync.pullFile(d, work.root, save.rel, st)
            work.put(save.rel, byteArrayOf(9)).setLastModified(System.currentTimeMillis() + 9000)
            val s = d.faulty(); { SrmSync.pushFile(s, work.root, save.rel, st); Unit }
        }
        each("retireIn", kinds = backedUp) {
            val d = dir(); d.put(save.shown, save.old)
            val s = d.faulty(); { SrmSync.retireIn(s, save.rel) }
        }
    }

    // Imports, restores and backups

    @Test fun importingAndRestoring() {
        for (size in listOf(0L, -1L)) {
            each("RetroArch import, its file, size $size", kinds = saves.take(1)) {
                val ra = dir(); ra.looked("saves/Demo.srm", save.new); val joey = dir(); joey.put(save.shown, save.old)
                val f = RaFile(DataKind.Saves, listOf("saves", "Demo.srm"), if (size < 0) 296960L else 0L, 0)
                val s = ra.faulty(); { RetroArchImport.copy(s, joey, listOf(f), replace = true); Unit }
            }
            each("RetroArch import, the one here, size $size", kinds = saves.take(1)) {
                val ra = dir(); ra.put("saves/Demo.srm", save.new); val joey = dir(); joey.looked(save.shown, save.old)
                val f = RaFile(DataKind.Saves, listOf("saves", "Demo.srm"), if (size < 0) 296960L else 0L, 0)
                val s = joey.faulty(); { RetroArchImport.copy(ra, s, listOf(f), replace = true); Unit }
            }
        }
        each("restoreData") {
            val d = dir(); d.looked(save.shown, save.old); dir().put("zip", save.new)
            val s = d.faulty(); { AppBackup.restoreData(save.new.inputStream(), s, save.path); Unit }
        }
        each("restoreData, a short one") {
            val d = dir(); d.put(save.shown, save.old)
            val s = d.faulty(); { AppBackup.restoreData(ByteArray(32).inputStream(), s, save.path); Unit }
        }
        val name = "Demo 2026-01-01 1200.srm"
        each("Restore a backup, the one here", kinds = saves.take(1)) {
            val d = dir(); d.looked(save.shown, save.old); d.put("backups/$name", save.new)
            val s = d.faulty(); {
                BackupRestore.restore(s, tmp.newFolder(), SaveManager.Backup(name, "Demo.srm", 0L, 0L)) { SaveBackups.backUp(s, "Demo", BackupWhen.OnStart, 1).ok }
            }
        }
        each("Restore a backup, the backup", kinds = saves.take(1)) {
            val d = dir(); d.put(save.shown, save.old); d.looked("backups/$name", save.new)
            val s = d.faulty { it == name }; {
                BackupRestore.restore(s, tmp.newFolder(), SaveManager.Backup(name, "Demo.srm", 0L, 0L)) { SaveBackups.backUp(s, "Demo", BackupWhen.OnStart, 5).ok }
            }
        }
        each("Backups past the number to keep", kinds = saves.take(1)) {
            val d = dir(); d.looked(save.shown, save.old); d.put("backups/$name", save.new)
            val s = d.faulty(); { SaveBackups.backUp(s, "Demo", BackupWhen.OnStart, 1); Unit }
        }
        val red = "Red (Transfer Pak) 2026-01-01 1200.srm"
        for (here in listOf(true, false)) each("Transfer Pak restore, the one here $here", kinds = saves.filter { it.rel.startsWith("transferpak/") }) {
            val d = dir(); val files = dir()
            if (here) d.looked(save.shown, save.old) else d.put(save.shown, save.old)
            if (here) d.put("backups/$red", save.new) else d.looked("backups/$red", save.new)
            val pick = TransferBackups.Pick("transferpak/Red.srm", "new")
            val s = d.faulty { if (here) it == "Red.srm" else it == red }; {
                TransferBackups.list(listOf(pick), s.list(listOf("backups"))).lastOrNull()?.let { TransferBackups.restore(s, files.root, true, listOf(pick), it) }
                Unit
            }
        }
    }

    // What the answers are, and what still has to work

    @Test fun theThreeAnswers() {
        for (save in saves) for (read in Read.entries) {
            val d = DirSpace(tmp.newFolder())
            File(d.root, save.shown).apply { parentFile!!.mkdirs(); writeBytes(if (read == Read.Damaged) byteArrayOf(9) else save.old) }
            val want = when (read) {
                Read.Whole, Read.BadAfterRename -> SaveCheck.Answer.Whole
                Read.WholeNoSize -> if (save.plausible == 0) SaveCheck.Answer.Whole else SaveCheck.Answer.Unknown
                Read.Damaged -> SaveCheck.Answer.Damaged
                else -> SaveCheck.Answer.Unknown
            }
            assertEquals("${save.rel} $read", want, SaveCheck.look(Faulty(d, read, save) { it == save.path.last() }, save.path))
        }
    }

    @Test fun aMoveWithoutASizeCopiesAnAmbiguousSaveAndKeepsIt() {
        for (save in saves) for (read in listOf(Read.WholeNoSize, Read.PlausibleNoSize)) {
            val a = DirSpace(tmp.newFolder()); val b = DirSpace(tmp.newFolder())
            val f = File(a.root, save.shown).apply { parentFile!!.mkdirs(); writeBytes(save.old) }
            val r = DataMover.move(Faulty(a, read, save) { it == save.path.last() }, b, listOf(DataKind.Saves))
            val told = save.plausible == 0 && read == Read.WholeNoSize
            assertEquals("${save.rel} $read", if (told) emptyList<String>() else listOf(save.shown), r.failed)
            assertEquals("${save.rel} $read", !told, f.exists())
            assertEquals("${save.rel} $read", save.plausible > 0 || told, b.exists(save.path))
        }
    }

    @Test fun twoDamagedOnesDoNotKeepAWholeOneOut() {
        for (save in saves) {
            val d = DirSpace(tmp.newFolder())
            for (n in listOf(save.shown, save.shown + FileCopy.OLD_SUFFIX)) File(d.root, n).apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(9)) }
            assertTrue(FileCopy.writeChecked(save.new, d, save.path))
            assertTrue(File(d.root, save.shown).readBytes().contentEquals(save.new))
            assertEquals(1, d.list(save.path.dropLast(1)).count { !it.isDir })
        }
    }
}
