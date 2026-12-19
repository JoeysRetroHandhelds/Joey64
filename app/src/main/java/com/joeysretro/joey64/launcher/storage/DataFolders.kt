package com.joeysretro.joey64.launcher.storage

import android.content.Context
import com.joeysretro.joey64.JLog
import java.io.File
import java.io.IOException

/**
 * Which data folder is in use (Settings › Saves › Data folder, approved Saves mockup 2026-11-07,
 * screen 10), read without waiting, so the game screen and the launcher see the same one. The
 * launcher's DataStore keeps a copy ([com.joeysretro.joey64.launcher.settings.LauncherSettings.dataFolder]).
 *
 * What moves with it ([KINDS]): saves, states, screenshots, the cheats turned on, save backups, the BIOS files, and
 * a copy of the settings ([com.joeysretro.joey64.saves.SettingsMirror]; Joey64 reads its own, which
 * are read before anything else), and the texture packs Joey64 made or copied (textures/, played from there; Joey
 * 2026-12-07). Box art is shown from Joey64's own storage and copied into the folder (boxart/, CoverMirror).
 */
object DataFolders {
    private const val PREFS = "data_folder"
    private const val KEY = "tree"
    val KINDS = listOf(DataKind.Saves, DataKind.States, DataKind.Screenshots, DataKind.Cheats, DataKind.Backups, DataKind.Bios, DataKind.Textures)

    /** The picked folder's tree URI, or null for Joey64's own storage. */
    fun treeUri(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    fun current(context: Context): DataFolder = DataFolder.of(context, treeUri(context))

    fun set(context: Context, treeUri: String?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply { if (treeUri == null) remove(KEY) else putString(KEY, treeUri) }.commit()
        SrmSync.forget(context)
    }
}

/**
 * The core reads and writes save RAM by path, in Joey64's own `files/saves/` (libretro's save
 * directory). With a picked data folder, that's a working copy: [pull] brings the folder's copy in
 * before the game loads, [push] puts the working copy back while and after it plays. A working copy
 * changed since it was last in step (Joey64 closed before it was pushed) is the newest, so [pull]
 * pushes it instead. Blocks: call it off the main thread (the game start's own wait is fine).
 */
object SrmSync {
    private const val TAG = "Joey64SrmSync"

    /** [name]'s path in saves/: a Transfer Pak copy is in a folder of its own ("transferpak/<game>.srm"). */
    fun savePath(name: String): List<String> = listOf(DataKind.Saves.dir) + name.split('/')
    private const val PREFS = "srm_sync"

    /** When each file was last in step with the picked folder (its working copy's time), by key. */
    interface Stamps {
        fun get(key: String): Long
        fun put(key: String, at: Long)
        /** A name kept with the stamps (the backup a never-pulled working copy is kept in), or null. */
        fun text(key: String): String?
        fun putText(key: String, value: String?)
    }

    private fun stamps(context: Context) = object : Stamps {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        override fun get(key: String) = p.getLong(key, -1L)
        override fun put(key: String, at: Long) { p.edit().putLong(key, at).commit() }
        override fun text(key: String): String? = p.getString(key, null)
        override fun putText(key: String, value: String?) { p.edit().putString(key, value).commit() }
    }
    private fun workDir(context: Context) = File(context.filesDir, DataKind.Saves.dir)

    /**
     * A game's save files in `saves/`: its save RAM, and for a 64DD disk the core's disk save (the whole disk,
     * "<save name>.ndd.disk_save", 2026-11-07).
     */
    fun names(saveName: String) = listOf("$saveName.srm", "$saveName.ndd.disk_save", "$saveName.d64.disk_save")
    /**
     * What goes to and from the picked folder: [names] and each player's Transfer Pak Game Boy save copy (not on the Saves
     * page): named after the Game Boy game picked in the game's controls (GameBoyFiles.saveFileFor, 2026-12-12), and the
     * old N64-named copies (always: one that only the folder has, or that comes back from a device on 0.2.15, comes in and moves).
     */
    private fun syncNames(context: Context, saveName: String): List<String> {
        val gb = com.joeysretro.joey64.controls.GameBoyFiles
        // The old N64-named copies always: one that arrives after this device's move (another device on 0.2.15, a restored
        // backup) comes in and moves at the start (GameBoyFiles.saveCopy); a missing one costs a lookup.
        val legacy = (1..4).map { gb.saveFileName(saveName, it) }
        val now = try {
            gb.copyNames(com.joeysretro.joey64.controls.ControlsStore(context).forGame(saveName).players, gb.keptTags(context)).filterNotNull()
        } catch (e: Exception) { emptyList() }
        return (names(saveName) + legacy + now).distinct()
    }

    /**
     * A Transfer Pak copy moved to its Game Boy name (GameBoyFiles.saveCopy): the picked folder's copy under the old name
     * goes too, or a later pull would bring the old progress back under it.
     */
    @Synchronized
    fun retire(context: Context, name: String) {
        forgetFile(context, name)
        val folder = DataFolders.current(context)
        if (folder.isInternal) return
        retireIn(folder.space, name)
    }
    /** [retire]'s data-folder side (unit tests). */
    internal fun retireIn(space: FileSpace, name: String) {
        try { space.delete(savePath(name)); JLog.i(TAG, "$name: moved, the data folder's copy removed") }
        catch (e: Exception) { JLog.e(TAG, "$name: can't remove the data folder's old copy: $e") }
    }
    /** The save RAM keeps its old key (the save name). */
    private fun key(name: String) = if (name.endsWith(".srm")) name.removeSuffix(".srm") else name

    /** Before the game loads. */
    @Synchronized
    fun pull(context: Context, saveName: String) {
        val folder = DataFolders.current(context)
        if (folder.isInternal || saveName.isEmpty()) return
        val st = stamps(context)
        // A replace in the folder cut off by a kill (FileCopy.swapIn) left the old copy aside: back under its name first.
        // The whole sweep once a process per folder (the two listings cost about 95 ms a start through the Duo's
        // provider, 2026-12-12, compat/dtime2.sh), and only marked done when the folder could be read and both listings
        // ran; a cut-off replace that turns up later (this process's own failed rename, another device sharing the
        // folder) is put back name by name in pullFile, where the game's copy isn't found.
        val tree = DataFolders.treeUri(context)
        if (swapsSettledIn != tree) {
            var ok = folder.space !is TreeSpace || (folder.space as TreeSpace).readable()
            for (dir in listOf(listOf(DataKind.Saves.dir), listOf(DataKind.Saves.dir, com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR)))
                try { FileCopy.settleSwaps(folder.space, dir).let { if (it > 0) JLog.i(TAG, "${dir.joinToString("/")}: $it copies a cut-off replace set aside put back") } }
                catch (e: Exception) { ok = false; JLog.w(TAG, "can't settle cut-off replaces in ${dir.joinToString("/")}: $e") }
            if (ok) swapsSettledIn = tree
        }
        // The Transfer Pak's copy names first: the names below come from both devices' notes.
        com.joeysretro.joey64.controls.GameBoyFiles.syncPorts(workDir(context), folder.space)
        for (n in syncNames(context, saveName)) pullFile(folder.space, workDir(context), n, st)
    }

    /** Puts the game's working copies in the picked folder when they changed since the last time. */
    @Synchronized
    fun push(context: Context, saveName: String) {
        val folder = DataFolders.current(context)
        if (folder.isInternal || saveName.isEmpty()) return
        val st = stamps(context)
        com.joeysretro.joey64.controls.GameBoyFiles.syncPorts(workDir(context), folder.space)
        for (n in syncNames(context, saveName)) pushFile(folder.space, workDir(context), n, st)
    }

    /** Every working copy that changed (before a backup or a move reads the picked folder). */
    @Synchronized
    fun pushAll(context: Context) {
        val folder = DataFolders.current(context)
        if (folder.isInternal) return
        val st = stamps(context)
        workDir(context).listFiles { x -> x.isFile && (x.name.endsWith(".srm") || x.name.endsWith(".disk_save") || x.name.endsWith(".gb.sav")) }
            ?.forEach { pushFile(folder.space, workDir(context), it.name, st) }
        // The Transfer Pak's Game Boy copies, in their own folder.
        val gb = com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR
        com.joeysretro.joey64.controls.GameBoyFiles.syncPorts(workDir(context), folder.space)
        File(workDir(context), gb).listFiles { x -> x.isFile && x.name.endsWith(".srm") }?.forEach { pushFile(folder.space, workDir(context), "$gb/${it.name}", st) }
    }

    /** [name]'s working copy went (the Saves page restored or deleted it): nothing about it is in step any more. */
    fun forgetFile(context: Context, name: String) {
        val k = key(name)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(k).remove("$k|size").remove("$k|mod")
            .remove("$k|held").remove("$k|heldIn").remove("$k|sha").commit()
    }

    /** The folder changed: nothing is in step with the new one yet. */
    fun forget(context: Context) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit(); swapsSettledIn = null }

    /** The folder whose cut-off replaces this process has put back ([pull]); null: none yet. */
    @Volatile private var swapsSettledIn: String? = null

    /** Whether the folder's copy of [name] has exactly [f]'s bytes. */
    private fun sameBytes(space: FileSpace, name: String, f: File): Boolean {
        val theirs = space.openRead(savePath(name)) ?: return false
        return theirs.use { a -> f.inputStream().use { b ->
            val x = ByteArray(1 shl 16); val y = ByteArray(1 shl 16)
            var same = true
            while (same) {
                val n = fill(a, x); val m = fill(b, y)
                same = n == m && (0 until n).all { x[it] == y[it] }
                if (n == 0) break
            }
            same
        } }
    }

    /** Reads until [buf] is full or the stream ends; how many bytes. */
    private fun fill(input: java.io.InputStream, buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) { val r = input.read(buf, n, buf.size - n); if (r < 0) break; n += r }
        return n
    }

    /** The folder's copy of [name] as its listing gives it (size, time), or null when it has none or no time. */
    private fun folderStamp(space: FileSpace, name: String): Pair<Long, Long>? =
        space.list(savePath(name).dropLast(1)).firstOrNull { it.name == name.substringAfterLast('/') && !it.isDir }?.takeIf { it.modified > 0 }?.let { it.size to it.modified }

    /** Remembers the folder's copy as it is now in step with the working copy, so an unchanged one isn't pulled again. */
    private fun noteFolder(space: FileSpace, name: String, st: Stamps, inStep: File? = null, known: Pair<Long, Long>? = null) {
        val k = key(name)
        val fs = known ?: folderStamp(space, name)
        st.put("$k|size", fs?.first ?: -1L); st.put("$k|mod", fs?.second ?: -1L)
        // The bytes in step, for saves up to 2 MB (a 64DD disk save goes by size and time alone): a folder copy whose
        // time changed but whose bytes didn't (a sync app writing it again) isn't taken for another device's save.
        st.putText("$k|sha", inStep?.takeIf { it.isFile && it.length() <= HASHED_MAX }?.let { sha(it.readBytes()) })
    }

    private const val HASHED_MAX = 2L shl 20
    private fun sha(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    /**
     * Whether the folder's copy of [name] changed since this device was last in step with it (another device saved
     * there meanwhile): its size or time differ from the ones noted, and its bytes are neither [f]'s nor the ones in step.
     */
    private fun folderMovedOn(space: FileSpace, name: String, f: File, st: Stamps): Boolean {
        val k = key(name)
        val fs = folderStamp(space, name)
        if (fs == null) return false
        if (fs.first == st.get("$k|size") && fs.second == st.get("$k|mod")) return false
        if (sameBytes(space, name, f)) return false
        // No bytes noted (stamps from before this check): size and time alone have been wrong after a SAF write, so
        // trust them as before.
        val was = st.text("$k|sha") ?: return false
        if (fs.first > HASHED_MAX) return true
        val now = space.openRead(savePath(name))?.use { sha(it.readBytes()) } ?: return false
        return now != was
    }

    /**
     * [name] from [space]'s saves/ into [work]; a working copy changed since it was last in step goes out instead. Both in
     * step and the folder's copy as it was then (size and time): nothing to copy (a 64DD disk save is 64.9 MB, and this
     * runs at every start; code audit 2).
     */
    /**
     * The game's copy isn't in the folder: a replace cut off between its two renames (FileCopy.swapIn) may have left it as
     * "<name>.joey64-old". That goes back under its name and is read. Null when there's none.
     */
    private fun oldPutBack(space: FileSpace, name: String): java.io.InputStream? {
        val path = savePath(name)
        val old = path.dropLast(1) + (path.last() + FileCopy.OLD_SUFFIX)
        if (!space.exists(old) || !space.rename(old, path.last())) return null
        JLog.i(TAG, "$name: a cut-off replace's old copy put back under its name")
        return space.openRead(path)
    }

    fun pullFile(space: FileSpace, work: File, name: String, st: Stamps) {
        val f = File(work, name)
        val rec = st.get(key(name))
        // A new start keeps aside its own backup: only this start's pushes replace it, never what an earlier start kept.
        st.putText("${key(name)}|heldIn", null)
        try {
            // An interrupted save can leave an empty working file under the old stamp.
            val empty = f.isFile && f.length() == 0L
            if (!empty && f.isFile && rec >= 0 && f.lastModified() != rec) {
                JLog.i(TAG, "$name: the working copy is newer, pushing it first"); pushFile(space, work, name, st)
                // Kept aside because the folder moved on: the folder's copy comes in below.
                if (st.get(key(name)) >= 0) return
            }
            if (!empty && f.isFile && st.get(key(name)) >= 0) {
                val fs = folderStamp(space, name)
                if (fs != null && fs.first == st.get("${key(name)}|size") && fs.second == st.get("${key(name)}|mod")) {
                    JLog.i(TAG, "$name: in step with the data folder, not copied"); return
                }
            }
            val input = space.openRead(savePath(name)) ?: oldPutBack(space, name)
            if (input == null) {
                // No copy, or the folder can't be read now: told apart in the log; pushFile never writes over a copy
                // this device didn't pull (code audit 4, B-H1).
                if (space is TreeSpace && !space.readable()) JLog.w(TAG, "$name: the data folder can't be read now; the game starts without its copy")
                if (f.isFile) pushFile(space, work, name, st); return
            }
            f.parentFile?.mkdirs()
            var stage: File? = null
            val size: Long
            val fs: Pair<Long, Long>?
            try {
                size = input.use { source ->
                    val part = File.createTempFile(".srm-", ".part", f.parentFile)
                    stage = part
                    part.outputStream().use { source.copyTo(it, 1 shl 16) }
                }
                val part = checkNotNull(stage)
                fs = folderStamp(space, name)
                if (size <= 0 || part.length() != size || (fs != null && fs.first > 0 && fs.first != size))
                    throw IOException("incomplete save: $name")
                if (empty && f.exists() && (!f.isFile || f.length() != 0L))
                    throw IOException("working save changed during recovery")
                if (!part.renameTo(f)) throw IOException("cannot install save: $name")
            } finally {
                stage?.delete()
            }
            fs?.let { f.setLastModified(it.second) }
            st.put(key(name), f.lastModified())
            st.put("${key(name)}|held", -1L)
            st.putText("${key(name)}|heldIn", null)
            noteFolder(space, name, st, f, fs)
            JLog.i(TAG, "$name: pulled $size bytes from the data folder")
        } catch (e: Exception) {
            JLog.e(TAG, "$name: can't pull: $e")
        }
    }

    /** [name] from [work] to [space]'s saves/, when it changed since it was last in step. */
    fun pushFile(space: FileSpace, work: File, name: String, st: Stamps) {
        val f = File(work, name)
        if (!f.isFile) return
        val at = f.lastModified()
        if (st.get(key(name)) == at) return
        val size = f.length()
        // The core may truncate a save before rewriting it. Retry on the next push.
        if (size <= 0L) return
        // In step once, but another device saved to the folder since (this one started while the folder couldn't be
        // read, so it played its old working copy): treated as never pulled, so the branch below keeps this copy
        // aside and the next start pulls the folder's (code audit 4, the stale push).
        if (st.get(key(name)) >= 0) {
            try {
                if (folderMovedOn(space, name, f, st)) {
                    JLog.w(TAG, "$name: the data folder's copy changed since they were last in step; not written over")
                    st.put(key(name), -1L)
                }
            } catch (e: Exception) {
                JLog.e(TAG, "$name: can't compare with the data folder's copy: $e"); return
            }
        }
        // Never in step with the folder, and the folder has its own copy: the game started while the folder couldn't
        // be read, so this working copy began blank or old. It never goes over the folder's copy: when they differ it's
        // kept in the folder's backups (Restore a backup lists it), and the next start pulls the folder's copy back
        // (code audit 4, B-H1).
        if (st.get(key(name)) < 0 && folderStamp(space, name) != null) {
            try {
                if (sameBytes(space, name, f)) { st.put(key(name), at); noteFolder(space, name, st, f); return }
                if (st.get("${key(name)}|held") == at) return
                // One backup for the whole stretch: each later push (every 30 s while the game saves) takes the place of
                // the one kept before, so a long play leaves one backup with its newest copy, not one per push.
                val before = st.text("${key(name)}|heldIn")
                val now = com.joeysretro.joey64.saves.SaveBackups.keepAsideReplacing(space, name, from = f, replace = before)
                if (now != null) {
                    st.put("${key(name)}|held", at)
                    if (now.isNotEmpty()) st.putText("${key(name)}|heldIn", now)
                    JLog.w(TAG, "$name: never pulled from the data folder (it couldn't be read at the start); kept aside as $now, the folder's copy left as it was")
                }
            } catch (e: Exception) {
                JLog.e(TAG, "$name: can't compare with the data folder's copy: $e")
            }
            return
        }
        try {
            // Checked and renamed into place: a push cut off leaves the folder's last whole copy, which another
            // device would otherwise pull over its own save. A disk save the core wrote to while it was read is a torn
            // copy: it's dropped, and the next push (30 s) takes it again (code audit 3, p1 L9).
            var torn = false
            if (!f.inputStream().use { FileCopy.writeChecked(it, space, savePath(name)) {
                    (f.lastModified() == at && f.length() == size).also { same -> if (!same) torn = true } } }) {
                if (torn) { JLog.i(TAG, "$name: written while it was copied, pushed next time"); return }
                throw IOException("can't write $name")
            }
            st.put(key(name), at)
            noteFolder(space, name, st, f)
            JLog.i(TAG, "$name: pushed ${f.length()} bytes to the data folder")
        } catch (e: Exception) {
            JLog.e(TAG, "$name: can't push: $e")
        }
    }
}
