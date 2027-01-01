package com.joeysretro.joey64.disks

import android.content.Context
import android.net.Uri
import com.joeysretro.joey64.DiskFixes
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import com.joeysretro.joey64.RomFiles
import com.joeysretro.joey64.launcher.data.GameFile
import com.joeysretro.joey64.launcher.data.LibraryDb
import com.joeysretro.joey64.launcher.library.ArchiveReader
import com.joeysretro.joey64.launcher.library.RomReader
import com.joeysretro.joey64.launcher.storage.DataFolders
import com.joeysretro.joey64.launcher.storage.RomFolders
import com.joeysretro.joey64.launcher.storage.SrmSync
import com.joeysretro.joey64.launcher.storage.openChannel
import com.joeysretro.joey64.saves.SaveBackups
import com.joeysretro.joey64.saves.SavesStore
import com.joeysretro.joey64.states.GameStates
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * The drive of the 64DD game being played: the disk it started from ([start]), the one in it ([now]) and the library's
 * others. Every disk keeps its own save, the file it has when it is started by itself: read from the data folder before the
 * disk goes in the first time, and [saveNames] are the ones to write back there. Everything but [now], [names] and [saveNames]
 * runs off the main thread, one at a time (the states' thread). [dir]: where the other disks are unpacked.
 */
class DiskDrive(context: Context, startPath: String, startSave: String, startTitle: String, private val startMd5: String?, internal val dir: File) {
    private val context = context.applicationContext

    /** A disk: its [title], the save it goes by, and its unpacked file once it has been in the drive ([path]). */
    class Disk(internal val name: String, val saveName: String, internal val file: GameFile?, internal val md5: String?, @Volatile var path: String? = null) {
        /** Its 4 characters; null: not known. */
        @Volatile var id: String? = null; internal set
        /** The name shown ([Disks.titles]). */
        @Volatile var title: String = Disks.titles(listOf(name)).first(); internal set
    }

    val start = Disk(startTitle, startSave, null, startMd5, startPath)
    /** The disk in the drive; null: none. */
    @Volatile var now: Disk? = start; private set
    @Volatile private var others: List<Disk>? = null
    private val used = LinkedHashSet<Disk>()

    /** The saves of the disks that were in the drive besides the one the game started from. */
    val saveNames: List<String> get() = synchronized(used) { used.map { it.saveName } }

    fun isIn(disk: Disk?) { now = disk }

    /** The Change disk list. Reads each disk's 4 characters the first time. */
    fun rows(): List<Disks.Row<Disk>> {
        if (start.id == null) start.id = if (now === start) NativeBridge.diskId() else null
        return Disks.rows(listOf(start) + library(), now, start, { it.id }, { it.title })
    }

    sealed interface Need {
        data object Nothing : Need
        class Put(val disk: Disk?) : Need
        /** [title] isn't in the library ("": which disk it was isn't known). */
        class Missing(val title: String) : Need
    }

    /** What has to be in the drive for a state made with the disk [id] ([NativeBridge.stateDiskId]). */
    fun forState(id: String?): Need {
        val inIt = NativeBridge.diskId()
        if (id == null || inIt == null || id == inIt) return Need.Nothing
        if (id == Disks.NONE) return Need.Put(null)
        if (start.id == null && now === start) start.id = inIt
        val disk = (listOf(start) + library()).filter { it.id == id }.let { d -> d.firstOrNull { it.path != null } ?: d.firstOrNull() }
            ?: return Need.Missing(Disks.nameOf(id))
        return try { ready(disk); Need.Put(disk) } catch (e: Exception) {
            JLog.e(TAG, "64DD: ${disk.title} can't be read: $e")
            Need.Missing(disk.title)
        }
    }

    /** [Dropped]: a state loaded meanwhile put its own disk in. */
    enum class Result { Done, Busy, NotOpened, NotSaved, Dropped }

    private var next: Disk? = null

    /** Asks for [disk] (null: an empty drive). Null: it is on its way, about a second of the game ([finished]). */
    fun begin(disk: Disk?): Result? {
        if (disk != null) try { ready(disk) } catch (e: Exception) {
            JLog.e(TAG, "64DD: ${disk.title} can't be read: $e")
            return Result.NotOpened
        }
        next = disk
        return if (NativeBridge.changeDisk(now?.path.orEmpty(), disk?.path.orEmpty())) null else Result.Busy
    }

    /** How the change went; null while it is under way. */
    fun finished(): Result? {
        val was = now
        val result = when (NativeBridge.diskStatus()) {
            WORKING -> return null
            DONE -> Result.Done
            BUSY -> Result.Busy
            NOT_OPENED -> Result.NotOpened
            NOT_SAVED -> Result.NotSaved
            else -> Result.Dropped
        }
        JLog.i(TAG, "64DD: ${was?.title ?: "nothing"} out, ${next?.title ?: "nothing"} in: $result")
        if (result == Result.Done) {
            now = next
            next?.let { if (it.id == null) it.id = NativeBridge.diskId() }
            // What the game wrote on the old disk goes to the data folder now, not only when the game ends.
            if (was != null) SrmSync.push(context, was.saveName)
        }
        return result
    }

    /** [disk]'s file unpacked, and its save here. */
    private fun ready(disk: Disk) {
        if (disk.path?.let { File(it).isFile } == true) return
        val f = disk.file ?: throw IOException("no file")
        dir.mkdirs()
        val part = File(dir, "part.tmp")
        val uri = Uri.parse(f.uri)
        val inner = RomFiles.extract({ context.contentResolver.openInputStream(uri) }, part, f.name) { context.contentResolver.openChannel(uri) }
            ?: throw IOException("no disk in it")
        val name = inner.ifEmpty { f.name }
        if (!RomReader.isDiskName(name)) { part.delete(); throw IOException("no disk in it") }
        val out = File(dir, "${disk.saveName}.${name.substringAfterLast('.').lowercase()}")
        if (!part.renameTo(out)) throw IOException("can't write ${out.name}")
        SrmSync.pull(context, disk.saveName)
        val opts = SavesStore(context).read()
        SaveBackups.maybeBackUp(DataFolders.current(context).space, disk.saveName, opts.backups, opts.backupsKeep)
        DiskFixes.fixFor(out, disk.md5)?.let { (_, fix) ->
            JLog.i(TAG, DiskFixes.apply(fix, out, File(File(context.filesDir, "saves"), "${out.name}.disk_save")))
        }
        synchronized(used) { used += disk }
        disk.path = out.path
    }

    /** The library's other disks, looked up once. */
    private fun library(): List<Disk> = others ?: try {
        val db = LibraryDb.get(context)
        db.libraryGames().filter { it.md5 != startMd5 && it.headerKey == null && it.headerId == null }.mapNotNull { g ->
            val f = db.filesOf(g.id).firstOrNull { RomFolders.stillReadable(context, Uri.parse(it.treeUri)) } ?: return@mapNotNull null
            val save = GameStates.saveNameOf(f.name)
            if (save == start.saveName) return@mapNotNull null
            val id = idOf(f) ?: return@mapNotNull null
            Disk(g.ownName ?: g.title, save, f, g.md5).also { it.id = id.text }
        }.also { found ->
            others = found
            (listOf(start) + found).let { all -> Disks.titles(all.map { it.name }).forEachIndexed { i, t -> all[i].title = t } }
        }
    } catch (e: Exception) { JLog.e(TAG, "64DD: the library's disks can't be read: $e"); emptyList() }

    private class Id(val text: String?)

    /** [f]'s 4 characters when it is a disk, or holds one (their text null: not a full dump). Null: it's no disk, or can't be read. */
    private fun idOf(f: GameFile): Id? = try {
        val uri = Uri.parse(f.uri)
        val open = { context.contentResolver.openInputStream(uri) }
        val take = { name: String, s: InputStream -> if (RomReader.isDiskName(name)) Id(if (name.endsWith(".ndd", ignoreCase = true)) Disks.idIn(s) else null) else null }
        when (ArchiveReader.kindOf(f.name, open)) {
            ArchiveReader.Kind.ZIP -> ArchiveReader.firstInZipCompat({ context.contentResolver.openChannel(uri) }, open, take)
            ArchiveReader.Kind.SEVEN_Z -> context.contentResolver.openChannel(uri)?.use { ArchiveReader.firstIn7z(it, take) }
            else -> if (RomReader.isDiskName(f.name)) open()?.use { take(f.name, it.buffered()) } else null
        }
    } catch (e: Exception) { JLog.w(TAG, "64DD: ${f.name} can't be read: $e"); null }

    private companion object {
        const val TAG = "Joey64"
        const val WORKING = 1
        const val DONE = 2
        const val BUSY = 3
        const val NOT_OPENED = 4
        const val NOT_SAVED = 5
    }
}
