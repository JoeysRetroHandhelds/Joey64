package com.joeysretro.joey64.launcher.storage

import android.content.Context
import com.joeysretro.joey64.JLog
import java.io.File
import java.io.IOException

/**
 * Which data folder is in use (Settings › Saves › Data folder, Saves mockup 2026-11-07,
 * screen 10), read without waiting, so the game screen and the launcher see the same one. The
 * launcher's DataStore keeps a copy ([com.joeysretro.joey64.launcher.settings.LauncherSettings.dataFolder]).
 *
 * What moves with it ([KINDS]): saves, states, screenshots, the cheats turned on, save backups, the BIOS files, and
 * a copy of the settings ([com.joeysretro.joey64.saves.SettingsMirror]; Joey64 reads its own, which
 * are read before anything else), and the texture packs Joey64 made or copied (textures/, played from there since
 * 2026-12-07). Box art is in the folder alone too (boxart/, CoverStore).
 */
object DataFolders {
    private const val PREFS = "data_folder"
    private const val KEY = "tree"
    val KINDS = listOf(DataKind.Saves, DataKind.States, DataKind.Screenshots, DataKind.Cheats, DataKind.Backups, DataKind.Bios, DataKind.Textures)

    /** The picked folder's tree URI, or null for Joey64's own storage. */
    fun treeUri(context: Context): String? = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)

    fun current(context: Context): DataFolder = DataFolder.of(context, treeUri(context))

    private val inUse = Any()

    /**
     * Runs [taken], a waiting save let go of once it's in the folder [tree], only while that is still the folder in use.
     * False when another was picked since: the save then goes in there too.
     */
    fun ifStill(context: Context, tree: String?, taken: () -> Unit): Boolean = synchronized(inUse) {
        (treeUri(context) == tree).also { if (it) taken() }
    }

    /** SharedPreferences changes memory even when its disk write fails. Put the
     * previous selection back before exposing a retry to the user. [oldLost]: the folder in use can't be read, so
     * nothing moved: it may be this very one, renamed or on a card with another id ([SrmSync.lastInStep]). */
    fun set(context: Context, treeUri: String?, oldLost: Boolean = false): Boolean {
        val same = if (oldLost && treeUri != null) SrmSync.lastInStep(context, DataFolder.of(context, treeUri).space) else emptyMap()
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getString(KEY, null)
        fun write(value: String?) = prefs.edit().apply {
            if (value == null) remove(KEY) else putString(KEY, value)
        }.commit()
        var saved = false
        synchronized(inUse) {
            try {
                saved = write(treeUri)
            } finally {
                if (!saved && !write(previous)) JLog.e("Joey64DataFolder", "folder rollback could not be persisted")
            }
        }
        if (saved) SrmSync.forget(context, same)
        return saved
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
    /** The digest of [name]'s copies when the working copy and the picked folder's were last the same, or null. */
    internal fun inStep(context: Context, name: String): String? = stamps(context).let { st -> if (st.get(key(name)) < 0) null else st.text("${key(name)}|sha") }
    /**
     * Games whose save here and the one in the data folder are both to stay until the player has picked one: the folder had
     * its own when it was picked. Until then neither goes over the other, in either direction. Kept with the folder it is for.
     */
    internal fun joined(context: Context, name: String): Boolean = DataFolders.treeUri(context)?.let { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(JOIN + name, null) == it } == true
    internal fun joinedNames(context: Context): List<String> = DataFolders.treeUri(context)?.let { tree -> context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.filter { it.key.startsWith(JOIN) && it.value == tree }.map { it.key.removePrefix(JOIN) } }.orEmpty()
    /** Before the folder [tree] is the one in use. False when it can't be kept: it mustn't be used then. */
    internal fun join(context: Context, tree: String, names: Collection<String>): Boolean =
        names.isEmpty() || context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply { for (n in names) putString(JOIN + n, tree) }.commit()
    internal fun picked(context: Context, name: String) { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(JOIN + name).commit() }
    private const val JOIN = "join|"

    /** Whether the folder's copy of [name] isn't the one last in step, by its size and time in the listing at hand. */
    internal fun folderChanged(context: Context, space: FileSpace, name: String): Boolean = stamps(context).let { st ->
        st.get(key(name)) >= 0 && folderStamp(space, name).let { it == null || it.first != st.get("${key(name)}|size") || it.second != st.get("${key(name)}|mod") }
    }

    /** Every save in step with the folder now: its path there, its digest and its time. */
    internal fun allInStep(context: Context): Map<String, Pair<String, Long>> {
        val work = workDir(context); val st = stamps(context); val gb = com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR
        return (workNames(work, "") + workNames(File(work, gb), "$gb/")).mapNotNull { n ->
            val at = st.get(key(n)); val f = File(work, n)
            if (at < 0 || f.lastModified() != at) null else st.text("${key(n)}|sha")?.let { savePath(n).joinToString("/") to (it to at) }
        }.toMap()
    }

    internal fun workDir(context: Context) = File(context.filesDir, DataKind.Saves.dir)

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
    internal fun syncNames(context: Context, saveName: String): List<String> {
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
        // Kept in the backups first: when it can't be read whole, this device may never have had what it holds.
        if (space.exists(savePath(name)) && !com.joeysretro.joey64.saves.SaveBackups.keepAside(space, name)) {
            JLog.w(TAG, "$name: moved, the data folder's copy can't be read and stays"); return
        }
        try { space.delete(savePath(name)); JLog.i(TAG, "$name: moved, the data folder's copy removed") }
        catch (e: Exception) { JLog.e(TAG, "$name: can't remove the data folder's old copy: $e") }
    }
    /** The save RAM keeps its old key (the save name). */
    private fun key(name: String) = if (name.endsWith(".srm")) name.removeSuffix(".srm") else name

    /** Before the game loads. Saves shared with RetroArch: its copy, when that one is newer, comes in through the data folder's. */
    @Synchronized
    fun pull(context: Context, saveName: String) {
        pullFolder(context, saveName)
        if (RetroArchSaves.beforeGame(context, saveName)) pullFolder(context, saveName)
    }

    /** [name] as [space] has it, by the rules of a game's start. */
    internal fun pullNow(context: Context, space: FileSpace, name: String) = pullFile(space, workDir(context), name, stamps(context))

    private fun pullFolder(context: Context, saveName: String) {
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
            var ok = (folder.space.raw() as? TreeSpace)?.readable() != false
            // In a folder with a save format, a save half put in it is finished too.
            try { (folder.space as? SaveFormatSpace)?.settleAll() } catch (e: Exception) { ok = false; JLog.w(TAG, "can't settle cut-off saves: $e") }
            for (dir in listOf(listOf(DataKind.Saves.dir), listOf(DataKind.Saves.dir, com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR)))
                try { FileCopy.settleSwaps(folder.space.raw(), dir).let { if (it > 0) JLog.i(TAG, "${dir.joinToString("/")}: $it copies a cut-off replace set aside put back") } }
                catch (e: Exception) { ok = false; JLog.w(TAG, "can't settle cut-off replaces in ${dir.joinToString("/")}: $e") }
            if (ok) swapsSettledIn = tree
        }
        // One copy of the game's save, in the folder's format: another program or device can have left it in the other one.
        (folder.space as? SaveFormatSpace)?.settle(saveName)
        // The Transfer Pak's copy names first: the names below come from both devices' notes.
        com.joeysretro.joey64.controls.GameBoyFiles.syncPorts(workDir(context), folder.space)
        for (n in syncNames(context, saveName)) if (!joined(context, n)) pullFile(folder.space, workDir(context), n, st)
    }

    /** Puts the game's working copies in the picked folder when they changed since the last time, and in RetroArch's. */
    @Synchronized
    fun push(context: Context, saveName: String) {
        pushFolder(context, saveName)
        RetroArchSaves.afterSave(context, saveName)
    }

    private fun pushFolder(context: Context, saveName: String) {
        val folder = DataFolders.current(context)
        if (folder.isInternal || saveName.isEmpty()) return
        val st = stamps(context)
        com.joeysretro.joey64.controls.GameBoyFiles.syncPorts(workDir(context), folder.space)
        for (n in syncNames(context, saveName)) if (!joined(context, n)) pushFile(folder.space, workDir(context), n, st)
    }

    /** Every working copy that changed (before a backup, a move or an import reads the picked folder). [skipEmpty]: an empty one doesn't count as failed. [left]: gets the ones that couldn't go. */
    @Synchronized
    fun pushAll(context: Context, skipEmpty: Boolean = false, left: MutableList<File>? = null): Boolean {
        val folder = DataFolders.current(context)
        if (folder.isInternal) return true
        val wait = joinedNames(context).toSet()
        return pushAllIn(folder.space, workDir(context), stamps(context), skipEmpty, left) { it in wait }
    }

    internal fun pushAllIn(space: FileSpace, work: File, st: Stamps, skipEmpty: Boolean = false, left: MutableList<File>? = null, waits: (String) -> Boolean = { false }): Boolean {
        var ok = true
        // Every save this device had in step goes back then, not only those played since.
        val gone = savesGone(space)
        fun pushDir(dir: File, prefix: String) {
            if (!dir.exists()) return
            val files = dir.listFiles() ?: run { ok = false; return }
            for (file in files) {
                val n = file.name
                if (!file.isFile || !isWorkName(n, prefix)) continue
                if (waits(prefix + n)) { left?.add(file); continue }
                if (skipEmpty && file.length() == 0L) { JLog.w(TAG, "$prefix$n: empty, not a save: left out"); continue }
                if (!pushFile(space, work, prefix + n, st, verifyHeld = true, resend = gone && st.get(key(prefix + n)) >= 0)) { ok = false; left?.add(file) }
            }
        }
        pushDir(work, "")
        val gb = com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR
        com.joeysretro.joey64.controls.GameBoyFiles.syncPorts(work, space)
        pushDir(File(work, gb), "$gb/")
        return ok
    }

    /** [name]'s working copy went (the Saves page restored or deleted it): nothing about it is in step any more. */
    fun forgetFile(context: Context, name: String) {
        val k = key(name)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(k).remove("$k|size").remove("$k|mod")
            .remove("$k|held").remove("$k|heldIn").remove("$k|sha").remove("$k|sent").remove(JOIN + name).commit()
    }

    /** The folder changed: nothing is in step with the new one yet, except [same] ([lastInStep]). */
    internal fun forget(context: Context, same: Map<String, Step> = emptyMap()) {
        val wait = joinedNames(context); val tree = DataFolders.treeUri(context)
        val e = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear()
        for (n in wait) e.putString(JOIN + n, tree)
        for ((k, s) in same) e.putLong(k, s.at).putLong("$k|size", s.size).putLong("$k|mod", s.modified).putString("$k|sha", s.sha)
        e.commit(); swapsSettledIn = null
    }

    /** A save's stamp, by its key: its working copy's time when last in step, and the folder's copy as it was then. */
    internal data class Step(val at: Long, val size: Long, val modified: Long, val sha: String?)

    /**
     * The saves whose copy in [space], a folder picked while the one in use can't be read, is still the one last in step
     * with this device: a renamed folder picked again. Without their stamps a working copy with days of play the lost
     * folder never got counted as never pulled: it was kept aside and the folder's old copy came back in.
     */
    @Synchronized
    internal fun lastInStep(context: Context, space: FileSpace): Map<String, Step> = lastInStepIn(space, workDir(context), stamps(context))

    internal fun lastInStepIn(space: FileSpace, work: File, st: Stamps): Map<String, Step> {
        val gb = com.joeysretro.joey64.controls.GameBoyFiles.COPY_DIR
        val names = workNames(work, "") + workNames(File(work, gb), "$gb/")
        val out = HashMap<String, Step>()
        for (name in names) try {
            val k = key(name)
            val sent = sentOf(name, st)
            if (st.get(k) < 0 && sent.isEmpty()) continue
            // A copy that isn't there goes in as new, one that differs is kept apart: both as with any new folder.
            val fs = folderStamp(space, name)
            val there = folderSha(space, name) ?: continue
            sent[there]?.let { out[k] = Step(it, fs?.first ?: -1L, fs?.second ?: -1L, there) }
            if (there in sent) continue
            if (st.get(k) < 0) continue
            val was = st.text("$k|sha")
            if (was != null) { if (there != was) continue }
            // A stamp from before they held a digest: the size and time are the same, which doesn't prove the bytes are. The
            // folder's copy is kept in its backups before the newer one may go over it.
            else if (name.endsWith(".disk_save") || fs == null || fs.first != st.get("$k|size") || fs.second != st.get("$k|mod") ||
                !com.joeysretro.joey64.saves.SaveBackups.keepAside(space, name)) continue
            out[k] = Step(st.get(k), fs?.first ?: -1L, fs?.second ?: -1L, there)
        } catch (e: Exception) { JLog.w(TAG, "$name: can't compare with the picked folder's copy: $e") }
        if (names.isNotEmpty()) JLog.i(TAG, "the picked folder has ${out.size} of ${names.size} saves as they were last in step")
        return out
    }

    /** The digest of the folder's copy of [name], read whole now; null when there's none. */
    private fun folderSha(space: FileSpace, name: String): String? {
        val input = space.openRead(savePath(name)) ?: return null
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        providerRead(name, input).use {
            val buf = ByteArray(65536)
            while (true) { val n = fill(it, buf); if (n == 0) break; digest.update(buf, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * The working copies noted right before they went in the folder ([pushFile]), digest to time, until a push is recorded or
     * the folder's copy says none went in. More than one: a push that failed can come after one that landed unseen.
     */
    private fun sentOf(name: String, st: Stamps): Map<String, Long> = st.text("${key(name)}|sent").orEmpty().split(';').mapNotNull { n ->
        n.substringBefore(' ').toLongOrNull()?.let { n.substringAfter(' ') to it }
    }.toMap()

    /** False with too many still undecided: none is given up for a new one, so nothing new goes in until the folder can be read. */
    private fun noteSent(name: String, st: Stamps, at: Long, digest: String): Boolean {
        val all = (sentOf(name, st) - digest).toList() + (digest to at)
        if (all.size > SENT_MAX) return false
        st.putText("${key(name)}|sent", all.joinToString(";") { (d, time) -> "$time $d" })
        return true
    }
    private const val SENT_MAX = 200

    /**
     * A push that ended between the folder taking the copy and its stamp (the folder went away before the copy was read
     * back, or the process ended): when the folder's copy is the very one sent, it's in step as of then. Without this it
     * looked like another device's, and a working copy saved since was kept aside for it. False when it can't be told now:
     * the folder has a copy that can't be read.
     */
    private fun settleSent(space: FileSpace, name: String, st: Stamps): Boolean {
        val sent = sentOf(name, st)
        if (sent.isEmpty()) return true
        try {
            val there = folderSha(space, name)
            if (there == null) {
                if (space.exists(savePath(name))) return false
                if (knownGone(space, name)) st.putText("${key(name)}|sent", null)
                return true
            }
            val at = sent[there]
            if (at == null) {
                // Still the one last in step: none of them went in.
                if (st.get(key(name)) >= 0 && there == st.text("${key(name)}|sha")) st.putText("${key(name)}|sent", null)
                return true
            }
            st.put(key(name), at)
            noteFolder(space, name, st, published = there)
            st.putText("${key(name)}|sent", null)
            JLog.i(TAG, "$name: the data folder has the copy sent last, now noted")
            return true
        } catch (e: Exception) { JLog.w(TAG, "$name: can't tell yet whether the copy sent last is in the data folder: $e"); return false }
    }

    private fun isWorkName(n: String, prefix: String) =
        n.endsWith(".srm") || (prefix.isEmpty() && (n.endsWith(".disk_save") || n.endsWith(".gb.sav")))
    private fun workNames(dir: File, prefix: String) =
        dir.listFiles().orEmpty().filter { it.isFile && isWorkName(it.name, prefix) }.map { prefix + it.name }

    /** The folder can be read and has no saves/ any more: it was deleted and made again. */
    private fun savesGone(space: FileSpace): Boolean = try {
        space.raw().invalidateListing(emptyList())
        space.raw().knownAbsent(emptyList(), listOf(DataKind.Saves.dir))
    } catch (e: Exception) { false }

    /** The folder whose cut-off replaces this process has put back ([pull]); null: none yet. */
    @Volatile private var swapsSettledIn: String? = null

    /** Whether the folder's copy of [name] has exactly [f]'s bytes. */
    // Even a provider without trustworthy size metadata may return an unbounded stream.
    // Read just one extra byte to distinguish a disk at the limit from a larger file.
    private fun providerRead(name: String, input: java.io.InputStream): java.io.InputStream {
        if (!name.endsWith(".disk_save")) return input
        return object : java.io.FilterInputStream(input) {
            private var left = DISK_MAX
            override fun read(): Int = super.read().also {
                if (it >= 0 && --left < 0) throw IOException("oversized disk save")
            }
            override fun read(b: ByteArray): Int = read(b, 0, b.size)
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = super.read(b, off, minOf(len, left.toInt() + 1))
                if (n > 0) {
                    left -= n
                    if (left < 0) throw IOException("oversized disk save")
                }
                return n
            }
        }
    }

    private fun sameBytes(space: FileSpace, name: String, f: File): Boolean {
        val theirs = space.openRead(savePath(name)) ?: return false
        return providerRead(name, theirs).use { a -> f.inputStream().use { b ->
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
        while (n < buf.size) {
            val r = input.read(buf, n, buf.size - n)
            if (r < 0) break
            if (r == 0) throw IOException("stalled save read")
            n += r
        }
        return n
    }

    /** The folder's copy of [name] as its listing gives it (size, time), or null when it has none or no time. */
    private fun folderStamp(space: FileSpace, name: String): Pair<Long, Long>? =
        space.entry(savePath(name))?.takeIf { !it.isDir && it.modified > 0 }?.let { it.size to it.modified }

    /** Remembers the folder's copy as it is now in step with the working copy, so an unchanged one isn't pulled again. */
    private fun noteFolder(space: FileSpace, name: String, st: Stamps, inStep: File? = null, known: Pair<Long, Long>? = null, published: String? = null) {
        val k = key(name)
        val fs = known ?: folderStamp(space, name)
        st.put("$k|size", fs?.first ?: -1L); st.put("$k|mod", fs?.second ?: -1L)
        val digest = if (!name.endsWith(".disk_save") && (inStep?.length() ?: fs?.first ?: 0L) > SNAPSHOT_MAX) null
            else published ?: inStep?.let(::fileSha)
        st.putText("$k|sha", digest)
    }

    private const val SNAPSHOT_MAX = 2L shl 20
    // A normal 64DD disk image fits below 80 MiB. Bound reads even for an opaque provider.
    private const val DISK_MAX = 80L shl 20
    private fun limit(name: String) = if (name.endsWith(".disk_save")) DISK_MAX else SNAPSHOT_MAX

    private fun fileSha(f: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val bytes = ByteArray(65536)
            while (true) {
                val n = fill(input, bytes)
                if (n == 0) break
                digest.update(bytes, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    // Old disk stamps carry no digest. Reconcile both copies before trusting them.
    private fun workingChanged(f: File, name: String, st: Stamps): Boolean {
        val k = key(name)
        if (f.lastModified() != st.get(k)) return true
        val was = st.text("$k|sha") ?: return name.endsWith(".disk_save")
        return fileSha(f) != was
    }

    /** A changed local save may replace only the folder bytes we last synchronized.
     * A sync client can preserve both the time and size of a different save. [absent]: told when that's false because the
     * folder has none, so nothing there was compared. */
    private fun folderMovedOn(space: FileSpace, name: String, f: File, st: Stamps, publishing: Boolean = false, absent: () -> Unit = {}): Boolean {
        val path = savePath(name)
        val k = key(name)
        val entry = space.entry(path)
        if (entry == null && !space.exists(path)) {
            // Deleted outside Joey64: this device's copy goes in as new. Only when a listing that worked says so, with no
            // copy a cut-off replace set aside (that one goes back first, [oldPutBack]).
            if (publishing && name.endsWith(".disk_save") && st.get(k) >= 0 &&
                !knownGone(space, name))
                throw IOException("cannot verify previous disk save")
            absent()
            return false
        }
        if (entry?.isDir == true || st.get(k) < 0) return true
        val was = st.text("$k|sha")
        if (was == null) {
            // A disk save's stamp from before they held a digest: only a working copy that changed may replace the
            // folder's, and only while a fresh listing gives that one's size and time as they were then.
            if (name.endsWith(".disk_save")) {
                if (f.lastModified() == st.get(k)) return true
                if (publishing) space.invalidateListing(path.dropLast(1))
                val now = space.entry(path)
                return now == null || now.isDir || now.size <= 0 || now.modified <= 0 ||
                    now.size != st.get("$k|size") || now.modified != st.get("$k|mod")
            }
            if (entry != null && entry.modified > 0 && entry.modified == st.get("$k|mod") &&
                entry.size == st.get("$k|size")) return false
            return !sameBytes(space, name, f)
        }
        if (entry != null && entry.size > limit(name)) {
            if (name.endsWith(".disk_save")) throw IOException("oversized disk save")
            return true
        }
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val input = space.openRead(path) ?: throw IOException("cannot verify folder save")
        var count = 0L
        providerRead(name, input).use {
            val buf = ByteArray(65536)
            while (true) {
                val n = it.read(buf)
                if (n < 0) break
                if (n == 0) throw IOException("stalled save read")
                count += n
                if (count > limit(name)) return true
                digest.update(buf, 0, n)
            }
        }
        if (entry != null && entry.size > 0 && count != entry.size) throw IOException("short save read")
        if (publishing && name.endsWith(".disk_save")) {
            // EOF at the old length may be a short read of a newer, longer file.
            // Require a fresh length before allowing a destructive replacement.
            space.invalidateListing(path.dropLast(1))
            val current = space.entry(path)
            if (current?.isDir == true) throw IOException("disk save became a folder")
            val length = current?.size?.takeIf { it > 0 }
                ?: space.openFd(path, "r")?.use { fd -> fd.statSize }
            if (length != count || count == 0L) throw IOException("unverified disk save length")
        }
        val there = digest.digest().joinToString("") { "%02x".format(it) }
        // The copy this device sent last is its own, also before that push was recorded ([settleSent]).
        return there != was && there !in sentOf(name, st)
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

    /** A listing that worked shows neither [name] nor a copy a cut-off replace set aside. */
    private fun knownGone(space: FileSpace, name: String): Boolean {
        val path = savePath(name)
        return space.knownAbsent(path) && space.knownAbsent(path.dropLast(1) + (path.last() + FileCopy.OLD_SUFFIX))
    }

    fun pullFile(space: FileSpace, work: File, name: String, st: Stamps) {
        val f = File(work, name)
        settleSent(space, name, st)
        val rec = st.get(key(name))
        // A new start keeps aside its own backup: only this start's pushes replace it, never what an earlier start kept.
        st.putText("${key(name)}|heldIn", null)
        // A previous start's stamp cannot prove the backup still exists or
        // contains today's bytes. Keep-aside compares the latest backup again.
        if (st.get("${key(name)}|held") >= 0) st.put("${key(name)}|held", -1L)
        try {
            // A failed keep-aside leaves the stamp negative. Retry before allowing a pull,
            // including after restart, and never replace unprotected local progress.
            // An interrupted write can leave an empty working file under the
            // previous stamp. Recover it from the folder before the next launch.
            val empty = f.isFile && f.length() == 0L
            if (!empty && f.isFile && ((rec >= 0 && workingChanged(f, name, st)) ||
                    (rec < 0 && space.exists(savePath(name))))) {
                JLog.i(TAG, "$name: the working copy is newer, pushing it first"); pushFile(space, work, name, st)
                // Kept aside because the folder moved on: the folder's copy comes in below.
                if (st.get(key(name)) >= 0 || st.get("${key(name)}|held") != f.lastModified()) return
            }
            if (!empty && f.isFile && st.get(key(name)) >= 0) {
                val fs = folderStamp(space, name)
                if (fs != null && fs.first == st.get("${key(name)}|size") && fs.second == st.get("${key(name)}|mod") &&
                    !folderMovedOn(space, name, f, st)) {
                    JLog.i(TAG, "$name: in step with the data folder, not copied"); return
                }
            }
            val local = if (f.isFile) f.length() to f.lastModified() else null
            if (empty && local != null && local.first != 0L) throw IOException("working save recovered during pull")
            if (local == null && f.exists()) throw IOException("not a working save: $name")
            val input = space.openRead(savePath(name)) ?: oldPutBack(space, name)
            if (input == null) {
                // No copy, or the folder can't be read now: told apart in the log; pushFile never writes over a copy
                // this device didn't pull (code audit 4, B-H1).
                if ((space.raw() as? TreeSpace)?.readable() == false) JLog.w(TAG, "$name: the data folder can't be read now; the game starts without its copy")
                // A save that was in step and is gone from the folder goes back even when nothing was played since. A disk
                // save's push checks for itself that it is gone; save RAM only when a listing that worked says so.
                if (f.isFile) pushFile(space, work, name, st, resend = rec >= 0 && (name.endsWith(".disk_save") || knownGone(space, name))); return
            }
            // Close the provider before publication. A short or failed read
            // must not replace progress or advance the synchronization stamp.
            var stage: File? = null
            val read: SaveCheck.Sum
            val fs: Pair<Long, Long>?
            try {
                read = providerRead(name, input).use { i ->
                    f.parentFile?.mkdirs()
                    val part = File.createTempFile(".srm-", ".part", f.parentFile)
                    stage = part
                    part.outputStream().use { out ->
                        val buf = ByteArray(1 shl 16)
                        val crc = java.util.zip.CRC32()
                        var total = 0L
                        while (true) {
                            val n = fill(i, buf)
                            if (n == 0) break
                            out.write(buf, 0, n)
                            crc.update(buf, 0, n)
                            total += n
                        }
                        SaveCheck.Sum(total, crc.value)
                    }
                }
                val part = checkNotNull(stage)
                val size = read.length
                val entry = space.entry(savePath(name))
                val expected = entry?.size?.takeIf { it > 0 }
                if (entry?.isDir == true || size <= 0 || part.length() != size ||
                    (expected != null && size != expected) ||
                    (expected == null && f.isFile && size < f.length())) {
                    throw IOException("incomplete save: $name")
                }
                val answer = SaveCheck.judge(space, savePath(name), read)
                // Not even as a first copy: a play would go on from a cut one, and its save then go over the whole one.
                if (answer == SaveCheck.Answer.Unknown) throw IOException("can't tell whether it's all of $name ($size bytes)")
                // The folder can hold a damaged one of a size it knows. The working save is never swapped for that.
                if (answer == SaveCheck.Answer.Damaged && f.isFile && (size < f.length() || SaveCheck.possible(savePath(name), f.length())))
                    throw IOException("not a whole save: $name has $size bytes")
                fs = entry?.takeIf { it.modified > 0 }?.let { it.size to it.modified }
                // The copy this device sent last, seen only now: the working copy goes on from it and isn't replaced by it.
                val sent = sentOf(name, st)
                if (sent.isNotEmpty() && f.isFile && f.length() > 0L) fileSha(part).let { there -> sent[there]?.let { at ->
                    st.put(key(name), at)
                    noteFolder(space, name, st, known = fs, published = there)
                    st.putText("${key(name)}|sent", null)
                    JLog.i(TAG, "$name: the data folder has the copy sent last, not copied"); return
                } }
                fs?.let { part.setLastModified(it.second) }
                // A save can appear after exists(), including via oldPutBack.
                // Never let that path bypass protection of an unsynced file.
                if (local != null && local.first > 0L && st.get(key(name)) < 0 && st.get("${key(name)}|held") != local.second &&
                    !com.joeysretro.joey64.saves.SaveBackups.keepAside(space, name, from = f)) {
                    throw IOException("cannot protect working save: $name")
                }
                val changed = if (local == null) f.exists() else !f.isFile || local != (f.length() to f.lastModified())
                if (changed) {
                    throw IOException("working save changed during pull: $name")
                }
                // Same directory. Never remove the old file to retry a failed rename.
                if (!part.renameTo(f)) throw IOException("can't put $name in place")
            } finally {
                stage?.delete()
            }
            st.put(key(name), f.lastModified())
            st.put("${key(name)}|held", -1L)
            st.putText("${key(name)}|heldIn", null)
            noteFolder(space, name, st, f, fs)
            st.putText("${key(name)}|sent", null)
            JLog.i(TAG, "$name: pulled ${read.length} bytes from the data folder")
        } catch (e: Exception) {
            JLog.e(TAG, "$name: can't pull: $e")
        } finally {
            // Nothing came in and there's no working copy to go on from: the game's save starts over, and that one never
            // counts as following the folder's.
            if (f.length() == 0L) { if (st.get(key(name)) >= 0) st.put(key(name), -1L); st.putText("${key(name)}|sent", null) }
        }
    }

    /** [name] from [work] to [space]'s saves/, when it changed since it was last in step, or with [resend]. */
    fun pushFile(space: FileSpace, work: File, name: String, st: Stamps, verifyHeld: Boolean = false, resend: Boolean = false): Boolean {
        val f = File(work, name)
        if (!f.isFile) return false
        val at = f.lastModified()
        // A core can truncate before rewriting. Never publish that transient
        // file or mark it synced, even if its timestamp did not change.
        val size = f.length()
        if (size <= 0L || (name.endsWith(".disk_save") && size > DISK_MAX)) return false
        if (!settleSent(space, name, st)) return false
        try {
            if (!workingChanged(f, name, st) && !resend) return true
        } catch (e: IOException) {
            JLog.e(TAG, "$name: cannot check local progress: $e")
            return false
        }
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
                JLog.e(TAG, "$name: can't compare with the data folder's copy: $e"); return false
            }
        }
        // A damaged working copy goes only over a damaged one: else it's kept aside below, and the next start pulls the folder's.
        if (st.get(key(name)) >= 0 && !SaveCheck.possible(savePath(name), size)) {
            // Its size when they were last in step, which it still has ([folderMovedOn]).
            val there = st.get("${key(name)}|size")
            if (if (there > 0) SaveCheck.possible(savePath(name), there) else SaveCheck.look(space, savePath(name)) != SaveCheck.Answer.Damaged) {
                JLog.w(TAG, "$name: $size bytes can't be a whole save; the data folder's copy stays")
                st.put(key(name), -1L)
            }
        }
        // Never in step with the folder, and the folder has its own copy: the game started while the folder couldn't
        // be read, so this working copy began blank or old. It never goes over the folder's copy: when they differ it's
        // kept in the folder's backups (Restore a backup lists it), and the next start pulls the folder's copy back
        // (code audit 4, B-H1).
        if (st.get(key(name)) < 0 && (folderStamp(space, name) != null || space.exists(savePath(name)))) {
            try {
                if (sameBytes(space, name, f)) { st.put(key(name), at); noteFolder(space, name, st, f); return true }
                // The copy sent last, which couldn't be found above ([settleSent]), or can't be told from it now: next time.
                val sent = sentOf(name, st)
                if (sent.isNotEmpty() && folderSha(space, name).let { it == null || it in sent }) return false
                if (!verifyHeld && st.get("${key(name)}|held") == at) return true
                // One backup for the whole stretch: each later push (every 30 s while the game saves) takes the place of
                // the one kept before, so a long play leaves one backup with its newest copy, not one per push.
                val before = st.text("${key(name)}|heldIn")
                val now = com.joeysretro.joey64.saves.SaveBackups.keepAsideReplacing(space, name, from = f, replace = before)
                if (now != null) {
                    st.put("${key(name)}|held", at)
                    if (now.isNotEmpty()) st.putText("${key(name)}|heldIn", now)
                    JLog.w(TAG, "$name: never pulled from the data folder (it couldn't be read at the start); kept aside as $now, the folder's copy left as it was")
                    return f.lastModified() == at && f.length() == size
                }
            } catch (e: Exception) {
                JLog.e(TAG, "$name: can't compare with the data folder's copy: $e")
            }
            return false
        }
        try {
            // Checked and renamed into place: a push cut off leaves the folder's last whole copy, which another
            // device would otherwise pull over its own save. A disk save the core wrote to while it was read is a torn
            // copy: it's dropped, and the next push (30 s) takes it again (code audit 3, p1 L9).
            var torn = false
            // Whether the folder had none as the copy was about to go in: one that shows up then was never compared.
            var none = false
            // Record the bytes actually sent. The core may save again during the
            // provider rename without changing the timestamp or file length.
            val snapshot = if (size <= SNAPSHOT_MAX) f.readBytes() else null
            if (snapshot != null && snapshot.size.toLong() != size) return false
            val sent = java.security.MessageDigest.getInstance("SHA-256")
            var published: String? = null
            val input = java.security.DigestInputStream(snapshot?.inputStream() ?: f.inputStream(), sent)
            if (!input.use { FileCopy.writeChecked(it, space, savePath(name), known = true, onlyNew = { none }) {   // [folderMovedOn] has
                    // Another device can save while our .part is being written.
                    // Returning false here also cleans up the staged file.
                    val safe = try {
                        !folderMovedOn(space, name, f, st, publishing = true) { none = true } && (!none || !resend || knownGone(space, name))
                    } catch (_: Exception) { false }
                    published = sent.digest().joinToString("") { "%02x".format(it) }
                    torn = try {
                        f.lastModified() != at || f.length() != size ||
                            fileSha(f) != published
                    } catch (_: IOException) { true }
                    // Noted before it goes in: what follows can be cut off ([settleSent]).
                    safe && !torn && noteSent(name, st, at, checkNotNull(published))
                } }) {
                if (torn) { JLog.i(TAG, "$name: written while it was copied, pushed next time"); return false }
                throw IOException("can't write $name")
            }
            st.put(key(name), at)
            noteFolder(space, name, st, published = checkNotNull(published))
            st.putText("${key(name)}|sent", null)
            if (workingChanged(f, name, st)) return false
            JLog.i(TAG, "$name: pushed ${f.length()} bytes to the data folder")
            return true
        } catch (e: Exception) {
            JLog.e(TAG, "$name: can't push: $e")
            return false
        }
    }
}
