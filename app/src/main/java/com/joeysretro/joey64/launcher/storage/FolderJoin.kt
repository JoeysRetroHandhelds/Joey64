package com.joeysretro.joey64.launcher.storage

import android.content.Context
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.ImportStateBackup
import com.joeysretro.joey64.saves.SaveBackups
import java.io.File

/** [MoveJoin] for the app: the saves the player has to pick between are in [names]. */
internal class FolderJoin(private val from: FileSpace, private val work: File, private val tmp: File, private val waits: (String) -> Boolean,
                          /** Brings the old folder's save into the working copy, as a game's start does. Null: the old place is the working copy. */
                          private val pull: ((String) -> Unit)?) : MoveJoin {
    constructor(context: Context, from: DataFolder) : this(from.space, SrmSync.workDir(context), File(context.cacheDir, "sync"), { SrmSync.joined(context, it) },
        if (from.isInternal) null else { n -> SrmSync.pullNow(context, from.space, n) })

    val names = LinkedHashSet<String>()

    override fun save(from: FileSpace, to: FileSpace, path: List<String>): Boolean? = try {
        val name = path.drop(1).joinToString("/")
        fun same() = File(work, name).let { f -> f.isFile && from.openRead(path)?.use { SaveCheck.sum(it) } == f.inputStream().use { SaveCheck.sum(it) } }
        if (pull != null && !same()) { if (!waits(name)) pull.invoke(name) }
        // A backup of it too, in the folder the player picked: the working copy is only in Joey64's own storage.
        if (same() && SaveBackups.keepAside(to, name, from = File(work, name), taken = from.list(listOf(DataKind.Backups.dir)).mapTo(HashSet()) { it.name })) { names += name; true }
        else { JLog.w(TAG, "$name: this device's save can't be put down for the question"); null }
    } catch (e: Exception) { JLog.w(TAG, "${path.last()}: $e"); null }

    override fun state(from: FileSpace, to: FileSpace, path: List<String>, picture: List<String>?): SaveCheck.Sum? {
        val f = File.createTempFile("state-", ".tmp", tmp.apply { mkdirs() })
        return try {
            (from.openRead(path) ?: return null).use { i -> f.outputStream().use { i.copyTo(it) } }
            val sum = f.inputStream().use { SaveCheck.sum(it) }
            if (SaveCheck.judge(from, path, sum) != SaveCheck.Answer.Whole) return null
            val shown = picture?.let { p -> try { from.openRead(p)?.use { it.readBytes() } } catch (_: Exception) { null } }
            sum.takeIf { ImportStateBackup.keepFile(to, path.last(), f, sum, shown) }
        } catch (e: Exception) { JLog.w(TAG, "${path.last()}: $e"); null } finally { f.delete() }
    }

    private companion object { const val TAG = "Joey64DataFolder" }
}
