package com.joeysretro.joey64.launcher.storage

import android.content.Context
import androidx.core.net.toUri
import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.RetroArchImport
import com.joeysretro.joey64.saves.SaveBackups
import java.io.File
import java.io.IOException

/**
 * Game saves shared with RetroArch (Settings › Saves › Game saves). The player picks RetroArch's folder once; each game's
 * .srm is then kept the same there and in Joey64's data folder, under RetroArch's own names. Save states stay in Joey64.
 *
 * Joey64's copy is never given up: the two are two copies kept in step by content. [decide] compares both with what they
 * held when last in step, so the copy that changed since goes over the other one. When both did, nothing is written until
 * the player says which ([Clash]), and the one not used goes to the save backups first.
 */
object RetroArchSaves {
    private const val TAG = "Joey64RaSaves"
    private const val PREFS = "retroarch_saves"
    private const val TREE = "tree"
    private const val HOME = "home"

    /** What each save held when both were last the same, and where RetroArch's copy is when not in [HOME]. */
    interface Notes {
        fun get(key: String): String?
        fun put(key: String, value: String?)
    }

    enum class Step { Same, ToRetroArch, ToApp, Ask, None }

    /** The prints of Joey64's copy, RetroArch's and the one both had when last in step; null: there's none. */
    fun decide(joey: String?, retro: String?, was: String?): Step = when {
        joey == null && retro == null -> Step.None
        joey == retro -> Step.Same
        retro == null -> Step.ToRetroArch
        joey == null -> Step.ToApp
        retro == was -> Step.ToRetroArch
        joey == was -> Step.ToApp
        else -> Step.Ask
    }

    /** Two different saves of [name] ("Mario Kart 64 (USA).srm") and when each was written. */
    data class Clash(val name: String, val joeyAt: Long, val retroAt: Long) {
        val game get() = name.removeSuffix(".srm")
        val retroNewer get() = retroAt > joeyAt
    }

    /** [failed]: couldn't be read or written; both copies are as they were. */
    data class Outcome(val clashes: List<Clash>, val toRetroArch: Int, val toApp: Int, val failed: List<String>)

    /** Both places, apart from Android so it's unit tested (RetroArchSavesTest). */
    internal class Link(private val joey: FileSpace, private val retro: FileSpace, private val home: List<String>,
                        private val notes: Notes, private val temp: File) {
        /** Joey64's saves that RetroArch can have: save RAM, not disks or Transfer Pak copies. */
        fun mine(): List<String> = (joey.listKnown(listOf(DataKind.Saves.dir)) ?: throw IOException("Joey64's saves can't be listed"))
            .filter { !it.isDir && it.name.endsWith(".srm") }.map { it.name }

        private fun there(name: String): List<String> = notes.get("$name|at")?.split('/') ?: (home + name)

        /** Remembers a copy RetroArch has outside [home] (sorted by content folder, or from before it was sorted). */
        fun found(name: String, path: List<String>) = notes.put("$name|at", path.takeIf { it != home + name }?.joinToString("/"))

        private fun read(space: FileSpace, path: List<String>): WholeFile.Was? {
            space.invalidateListing(path.dropLast(1))
            val was = WholeFile.read(space, path, possible = { it.toLong() == RetroArchImport.N64_SRM_SIZE }) ?: return null
            // An empty or cut-off file is no save to keep the other one in step with.
            if (was.size != RetroArchImport.N64_SRM_SIZE) throw IOException("${path.last()}: ${was.size} bytes, not an N64 save")
            return was
        }

        private fun put(space: FileSpace, path: List<String>, over: WholeFile.Was?, bytes: ByteArray) {
            val ok = if (over == null) WholeFile.create(space, path, bytes) else WholeFile.replace(space, path, over, bytes)
            if (!ok) throw IOException("${path.last()} couldn't be written")
        }

        /** [bytes], a copy about to go, in Joey64's save backups, where the Saves page lists it. */
        private fun keep(name: String, bytes: ByteArray) {
            val f = File.createTempFile("ra-", ".srm", temp.apply { mkdirs() })
            try {
                f.writeBytes(bytes)
                if (!SaveBackups.keepAside(joey, name, from = f)) throw IOException("$name couldn't be backed up")
            } finally { f.delete() }
        }

        /**
         * Brings [name] in step. [use]: the player's answer to a [Clash], true for RetroArch's. [playing]: the core has
         * Joey64's copy in memory, so that one is never written.
         */
        fun sync(name: String, use: Boolean? = null, playing: Boolean = false): Pair<Step, Clash?> {
            val mine = SrmSync.savePath(name)
            val theirs = there(name)
            val a = read(joey, mine)
            val b = read(retro, theirs)
            val pa = a?.let { WholeFiles.print(it.bytes) }
            val pb = b?.let { WholeFiles.print(it.bytes) }
            var step = decide(pa, pb, notes.get("$name|sha"))
            if (step == Step.Ask && use != null) step = if (use) Step.ToApp else Step.ToRetroArch
            if (playing && step == Step.ToApp) return Step.None to null
            when (step) {
                Step.None -> notes.put("$name|sha", null)
                Step.Same -> notes.put("$name|sha", pa)
                Step.Ask -> return step to Clash(name, a!!.modified, b!!.modified)
                Step.ToRetroArch -> {
                    // The copy both had last is only an older one of Joey64's: a play writes it over every half minute.
                    if (b != null && pb != notes.get("$name|sha")) keep(name, b.bytes)
                    put(retro, theirs, b, a!!.bytes)
                    notes.put("$name|sha", pa)
                }
                Step.ToApp -> {
                    if (a != null) keep(name, a.bytes)
                    put(joey, mine, a, b!!.bytes)
                    notes.put("$name|sha", pb)
                }
            }
            return step to null
        }

        /** Every save in either place. [answers]: by name, true for RetroArch's. */
        fun syncAll(theirs: Collection<String>, answers: Map<String, Boolean> = emptyMap()): Outcome {
            val clashes = ArrayList<Clash>()
            val failed = ArrayList<String>()
            var out = 0
            var back = 0
            for (name in (mine() + theirs).distinct().sorted()) try {
                val (step, clash) = sync(name, answers[name])
                if (clash != null) clashes += clash
                if (step == Step.ToRetroArch) out++
                if (step == Step.ToApp) back++
            } catch (e: Exception) { failed += name; JLog.w(TAG, "$name: not in step: $e") }
            return Outcome(clashes, out, back, failed)
        }

        /** The saves that differ, with nothing written: what the first pick asks about. */
        fun clashes(theirs: Collection<String>): List<Clash> = (mine().toSet() intersect theirs.toSet()).sorted().mapNotNull { name ->
            val a = read(joey, SrmSync.savePath(name))
            val b = read(retro, there(name))
            if (a == null || b == null || decide(WholeFiles.print(a.bytes), WholeFiles.print(b.bytes), notes.get("$name|sha")) != Step.Ask) null
            else Clash(name, a.modified, b.modified)
        }

        /** Joey64's copy was deleted by the player: RetroArch's goes too while it's still that one, kept in the backups. */
        fun deleted(name: String) {
            val b = read(retro, there(name))
            if (b != null) {
                if (WholeFiles.print(b.bytes) != notes.get("$name|sha")) return
                keep(name, b.bytes)
                if (!WholeFile.delete(retro, there(name), b)) throw IOException("$name couldn't be removed")
            }
            notes.put("$name|sha", null)
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun notes(context: Context) = object : Notes {
        val p = prefs(context)
        override fun get(key: String) = p.getString("save|$key", null)
        override fun put(key: String, value: String?) { p.edit().putString("save|$key", value).commit() }
    }

    /** RetroArch's folder, or null while games save only in Joey64. */
    fun treeUri(context: Context): String? = prefs(context).getString(TREE, null)
    // PartNotes records paths from the tree root, including any sorted save subfolders.
    internal fun space(context: Context): FileSpace? = treeUri(context)?.let { TreeSpace(context.contentResolver, it.toUri()) }

    /** "RetroArch/saves/Mupen64Plus-Next": where the saves go, for the row's help. */
    fun where(context: Context): String? = treeUri(context)?.let { tree ->
        (listOf(android.provider.DocumentsContract.getTreeDocumentId(tree.toUri()).substringAfter(':')) + home(context)).filter { it.isNotEmpty() }.joinToString("/")
    }
    private fun home(context: Context) = prefs(context).getString(HOME, "").orEmpty().split('/').filter { it.isNotEmpty() }

    private fun link(context: Context, tree: String, home: List<String>, notes: Notes = notes(context)) = Link(DataFolders.current(context).space,
        TreeSpace(context.contentResolver, tree.toUri()), home, notes, File(context.cacheDir, "rasaves"))
    private fun link(context: Context): Link? = treeUri(context)?.let { link(context, it, home(context)) }

    /** What a pick found: ask about [clashes], then [finish]. */
    class Found internal constructor(val tree: String, internal val place: RetroArchImport.SavePlace, internal val notes: Fresh, val clashes: List<Clash>)

    /** A new folder's notes, kept apart until it's the one in use: a pick closed again changes nothing. */
    internal class Fresh : Notes {
        val kept = LinkedHashMap<String, String>()
        override fun get(key: String) = kept[key]
        override fun put(key: String, value: String?) { if (value == null) kept.remove(key) else kept[key] = value }
    }

    /** Looks at the picked folder; nothing is copied yet. Null when it isn't RetroArch's or can't be written. The caller holds its grant. */
    fun look(context: Context, tree: String): Found? = synchronized(SrmSync) {
        if (!SaveTransfer.prepare(context)) return null
        val space = TreeSpace(context.contentResolver, tree.toUri())
        if (!space.readable()) return null
        val picked = android.provider.DocumentsContract.getTreeDocumentId(tree.toUri()).substringAfter(':').split('/').filter { it.isNotEmpty() }
        val place = RetroArchImport.savePlace(space, picked) ?: return null
        val fresh = Fresh()
        val l = link(context, tree, place.home, fresh)
        for (f in place.files) l.found(f.name, f.path)
        Found(tree, place, fresh, l.clashes(place.files.map { it.name }))
    }

    /** Copies both ways with the player's [answers], and games save in both from then on. */
    fun finish(context: Context, found: Found, answers: Map<String, Boolean>): Outcome = synchronized(SrmSync) {
        val done = link(context, found.tree, found.place.home, found.notes).syncAll(found.place.files.map { it.name }, answers)
        prefs(context).edit().clear().putString(TREE, found.tree).putString(HOME, found.place.home.joinToString("/"))
            .apply { for ((k, v) in found.notes.kept) putString("save|$k", v) }.commit()
        JLog.i(TAG, "shared with RetroArch: ${done.toRetroArch} copied there, ${done.toApp} from there, ${done.clashes.size} differ, ${done.failed.size} failed")
        done
    }

    /** Everything both changed since, with the rest brought in step. Null when it's off or RetroArch's folder can't be reached. */
    fun syncAll(context: Context, answers: Map<String, Boolean> = emptyMap()): Outcome? = synchronized(SrmSync) {
        val tree = treeUri(context) ?: return null
        val space = TreeSpace(context.contentResolver, tree.toUri())
        if (!space.readable()) { JLog.w(TAG, "RetroArch's folder can't be reached"); return null }
        val l = link(context, tree, home(context))
        l.syncAll(space.list(home(context)).filter { !it.isDir && it.name.endsWith(".srm") && it.size == RetroArchImport.N64_SRM_SIZE }.map { it.name }, answers)
    }

    /** Back to Joey64 alone, after a last [syncAll]; RetroArch keeps its copies. */
    fun leave(context: Context) { prefs(context).edit().clear().commit() }

    /** Before the game loads, once the data folder's copy is current. True when Joey64's copy was replaced. */
    internal fun beforeGame(context: Context, saveName: String): Boolean = one(context, saveName, playing = false) == Step.ToApp
    /** While and after it plays. */
    internal fun afterSave(context: Context, saveName: String) { one(context, saveName, playing = true) }

    private fun one(context: Context, saveName: String, playing: Boolean): Step? {
        if (saveName.isEmpty()) return null
        val l = link(context) ?: return null
        return try {
            l.sync("$saveName.srm", playing = playing).first.also { if (it != Step.Same && it != Step.None) JLog.i(TAG, "$saveName: $it") }
        } catch (e: Exception) { JLog.w(TAG, "$saveName: not in step with RetroArch: $e"); null }
    }

    /** The player deleted [name] on the Saves page. */
    fun deleted(context: Context, name: String) {
        if (!name.endsWith(".srm") || '/' in name) return
        try { link(context)?.deleted(name) } catch (e: Exception) { JLog.w(TAG, "$name: RetroArch keeps its copy: $e") }
    }
}
