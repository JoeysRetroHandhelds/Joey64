package com.joeysretro.joey64.video

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.NativeBridge
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * The player's own Lossless.dll (Settings › Video › Lossless Scaling file). Joey64's copy lives in no_backup, outside
 * `files`: Android's backup, Back up Joey64, the data folder, its settings copy, reports and Share logs all read `files`
 * or their own folders, so none of them can take it. Its path, size and contents are never logged.
 */
class LosslessFile(private val dir: File, private val check: (File) -> Boolean) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "lossless"), ::usable)

    private val file = File(dir, "Lossless.dll")

    val added: Boolean get() = file.isFile
    /** When it was added, ms (0: none). */
    val addedAt: Long get() = file.lastModified()

    /** Copies [from] in and keeps it only when it can be used; an earlier one stays until then, and a Remove meanwhile wins. */
    fun add(from: InputStream): Boolean {
        val began: Int
        val part = synchronized(lock) {
            dir.mkdirs()
            if (adding++ == 0) dir.listFiles { f -> f.name.endsWith(PART) }?.forEach { it.delete() } // left by a process that ended
            began = removals
            File(dir, "new${++parts}$PART")
        }
        return try {
            part.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = from.read(buf)
                    if (n < 0) break
                    if (n == 0) throw IOException("nothing read")
                    total += n
                    if (total > MAX) throw IOException("too big")
                    out.write(buf, 0, n)
                }
                out.fd.sync()
            }
            check(part) && synchronized(lock) { began == removals && part.renameTo(file) }
        } catch (_: IOException) { false } finally { synchronized(lock) { part.delete(); adding-- } }
    }

    /** True once nothing of it is left. */
    fun remove(): Boolean = synchronized(lock) { removals++; dir.deleteRecursively(); !dir.exists() }

    /** Gives the kept file to the host for the game about to start. Blocking. */
    fun load(): Boolean = file.isFile && open(file) { NativeBridge.importPlayerModules(it) }

    companion object {
        private const val MAX = 64L shl 20
        private const val TAG = "Joey64Video"
        private const val PART = ".part"
        // One pick can still be copying while Remove or another pick runs.
        private val lock = Any()
        private var adding = 0
        private var removals = 0
        private var parts = 0

        private fun open(f: File, use: (Int) -> Boolean): Boolean = try {
            ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { use(it.fd) }
        } catch (_: IOException) { false }

        private fun usable(f: File) = open(f) { NativeBridge.checkPlayerModules(it) }

        /** The file picked in Android's picker. Blocking. */
        fun pick(context: Context, uri: Uri): Boolean {
            val ok = try { context.contentResolver.openInputStream(uri)?.use { LosslessFile(context).add(it) } == true }
                catch (_: IOException) { false } catch (_: SecurityException) { false }
            JLog.i(TAG, if (ok) "interpolation: the player's file added" else "interpolation: the picked file can't be used")
            return ok
        }

        /** Remove: the file goes, and Interpolation is Off again wherever it was Lossless Scaling. */
        fun remove(context: Context) {
            val gone = LosslessFile(context).remove()
            turnOff(VideoStore(context))
            JLog.i(TAG, if (gone) "interpolation: the player's file removed" else "interpolation: the player's file couldn't be removed")
        }

        internal fun turnOff(store: VideoStore) {
            val all = store.all()
            if (all[VideoKey.Interp] == Interpolation.LS) store.saveAll(all - VideoKey.Interp)
            for (g in store.gamesWithOwn()) {
                val m = store.game(g) ?: continue
                if (m[VideoKey.Interp] == Interpolation.LS) store.saveGame(g, m + (VideoKey.Interp to "off"))
            }
        }
    }
}
