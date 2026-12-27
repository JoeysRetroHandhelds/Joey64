package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.library.FzSaves.Part

/** Changing a data folder's save format, and copying saves out in either one (Settings › Saves). No Android here: unit tested. */
internal object SaveFormatWork {
    private const val TAG = "Joey64SaveFormat"
    private val SAVES = listOf(DataKind.Saves.dir)
    private const val SRM = ".srm"

    /** Why a file stays as it is. */
    enum class Why { NotInLibrary, SameRom, OtherSize }
    data class Left(val file: String, val why: Why)

    /** [names]: the saves that change. [owners]: which of several files with one ROM has the save in RMG's format ([RmgIndex]). */
    data class Survey(val names: List<String>, val left: List<Left>, val owners: Map<String, String>)

    /** [failed]: the ones still in their old format (they are used from there). */
    data class Changed(val names: List<String>, val failed: List<String>)

    /** What a change of [inner]'s saves to [to] would do. Changes nothing. */
    fun survey(inner: FileSpace, to: SaveFormat, games: RmgIndex): Survey {
        val names = ArrayList<String>()
        val left = ArrayList<Left>()
        val owners = HashMap<String, String>()
        if (to == SaveFormat.RetroArch) {
            for (e in inner.list(SAVES)) {
                if (e.isDir) continue
                val part = Part.entries.firstOrNull { e.name.endsWith(".${it.ext}") } ?: continue
                val name = games.gameOf(e.name.removeSuffix(".${part.ext}"))
                if (name == null) left += Left(e.name, Why.NotInLibrary)
                else if (e.size > part.max) left += Left(e.name, Why.OtherSize)
                else if (name !in names) names += name
            }
            return Survey(names, left, owners)
        }
        val view = SaveFormatSpace(inner, SaveFormat.RetroArch, { games })
        // A file that isn't a save has the name: the game keeps its .srm.
        val odd = HashSet<String>()
        for (e in inner.list(SAVES)) {
            val part = Part.entries.firstOrNull { !e.isDir && e.name.endsWith(".${it.ext}") && e.size > it.max } ?: continue
            games.gameOf(e.name.removeSuffix(".${part.ext}"))?.let { odd += it; left += Left(e.name, Why.OtherSize) }
        }
        val all = view.list(SAVES).filter { !it.isDir && it.name.endsWith(SRM) }.associateBy { it.name.removeSuffix(SRM) }
        for ((name, e) in all) {
            val n = games.name(name)
            if (e.size != FzSaves.SRM_SIZE.toLong()) { left += Left(e.name, Why.OtherSize); continue }
            if (n == null) { left += Left(e.name, Why.NotInLibrary); continue }
            val owner = owners.getOrPut(n.tag) {
                games.sameRom(name).mapNotNull { all[it] }.filter { it.size == FzSaves.SRM_SIZE.toLong() }.let { same ->
                    if (same.size < 2) same else same.sortedWith(compareBy<SpaceEntry> { blank(view, it.name) }.thenByDescending { it.modified })
                }.first().name.removeSuffix(SRM)
            }
            if (owner == name) { if (name !in odd) names += name } else left += Left(e.name, Why.SameRom)
        }
        return Survey(names, left, owners)
    }

    private fun read(space: FileSpace, file: String): ByteArray? = try {
        space.openRead(SAVES + file)?.use { it.readBytes() }?.takeIf { it.size == FzSaves.SRM_SIZE }
    } catch (e: Exception) { JLog.w(TAG, "can't read $file: $e"); null }

    private fun blank(space: FileSpace, file: String) = read(space, file)?.let(SaveParts::isBlank) == true

    /** Each of [names] to [space]'s format, the old files to the backups first. A failed one stays in use as it was. */
    fun change(space: SaveFormatSpace, names: List<String>, goOn: () -> Boolean = { true }): Changed {
        val done = ArrayList<String>()
        val failed = ArrayList<String>()
        for (name in names) {
            if (!goOn()) break
            if (space.settle(name) && space.changed(name)) done += name else failed += name
        }
        return Changed(done, failed)
    }

    /**
     * The save names of the games that have saved something in [from]; [only]: that game alone. One that can't be read is among
     * them, for [copy] to count.
     */
    fun saved(from: FileSpace, only: String? = null): List<String> = (if (from.unlisted(SAVES)) throw java.io.IOException("the saves can't be listed") else from.list(SAVES))
        .filter { !it.isDir && it.name.endsWith(SRM) && it.size == FzSaves.SRM_SIZE.toLong() && (only == null || it.name == only + SRM) }
        .filter { e -> read(from, e.name)?.let { !SaveParts.isBlank(it) } != false }
        .map { it.name.removeSuffix(SRM) }

    /** A file as it was when the player was asked: what the folder listed, and the [WholeFiles.print] of what was in it (null: it couldn't be read). */
    class Seen(val entry: SpaceEntry, val print: String?)

    /** [seen]: the files [folder] has already where these saves go. [folder]: the picked folder, written as `saves/`. */
    class CopyPlan(val names: List<String>, val seen: Map<String, List<Seen>>, val left: List<Left>, val folder: FileSpace) {
        val there: Set<String> get() = seen.keys
    }
    data class Copied(val names: List<String>, val kept: List<String>, val failed: List<String>)

    /** A copy of [names] (from [saved]) in [format], in the folder [to] itself. [games] must give every name its owner. */
    fun copyPlan(from: FileSpace, names: List<String>, format: SaveFormat, to: FileSpace, games: RmgIndex): CopyPlan {
        val out = PickedFolder(to, hideSrm = format == SaveFormat.Rmg)
        if (format == SaveFormat.RetroArch) {
            val mine = names.toSet()
            WholeFiles.restore(out, SAVES) { file -> file.takeIf { it.endsWith(SRM) && it.removeSuffix(SRM) in mine } }
            return CopyPlan(names, seen(out, names), emptyList(), out)
        }
        val left = ArrayList<Left>()
        val owners = HashMap<String, String>()
        val times = from.list(SAVES).associate { it.name.removeSuffix(SRM) to it.modified }
        val take = names.filter { name ->
            val n = games.name(name)
            if (n == null) { left += Left(name + SRM, Why.NotInLibrary); return@filter false }
            val owner = owners.getOrPut(n.tag) { games.sameRom(name).filter { it in names }.maxByOrNull { times[it] ?: 0L } ?: name }
            (owner == name).also { if (!it) left += Left(name + SRM, Why.SameRom) }
        }
        val folder = SaveFormatSpace(out, SaveFormat.Rmg, { games.with(owners) })
        folder.restoreCopies(take)
        return CopyPlan(take, seen(folder, take), left, folder)
    }

    private fun inTheWay(folder: FileSpace, name: String): List<SpaceEntry> =
        (folder as? SaveFormatSpace)?.inTheWay(name) ?: listOfNotNull(folder.entry(SAVES + (name + SRM)))
    private fun seen(folder: FileSpace, names: List<String>) = names.associateWith { name ->
        val at = (folder as? SaveFormatSpace)?.inner ?: folder
        inTheWay(folder, name).map { Seen(it, WholeFiles.printOf(at, SAVES + it.name)) }
    }.filterValues { it.isNotEmpty() }

    /** [stale]: the names whose newest save hasn't got to [from]: never copied, the older one there would go over what the folder has. */
    fun copy(from: FileSpace, plan: CopyPlan, replace: Boolean, stale: Set<String> = emptySet()): Copied {
        val done = ArrayList<String>(); val kept = ArrayList<String>(); val failed = ArrayList<String>()
        for (name in plan.names) {
            if (name in plan.there && !replace) { kept += name; continue }
            val ok = name !in stale && read(from, name + SRM)?.let { put(plan, name, it) } == true
            if (ok) done += name else failed += name
        }
        return Copied(done, kept, failed)
    }

    /** False, with the folder as it was, when it can't be written or something is there that wasn't when the player was asked. */
    private fun put(plan: CopyPlan, name: String, save: ByteArray): Boolean {
        val folder = plan.folder
        folder.invalidateListing(SAVES)
        val asked = plan.seen[name].orEmpty()
        if (!asked.map { it.entry }.containsAll(inTheWay(folder, name))) { JLog.w(TAG, "$name: the folder has another save for it now"); return false }
        // Another save can have the size and time of the one asked about: only the bytes read then may be replaced.
        fun same(w: WholeFiles.Whole) {
            if (asked.none { it.entry.name == w.path.last() && it.print == WholeFiles.print(w.bytes) }) throw java.io.IOException("${w.path.last()} isn't the file that was asked about")
        }
        if (folder is SaveFormatSpace) return folder.putParts(name, save, ::same)
        return try {
            val path = SAVES + (name + SRM)
            WholeFiles.put(folder, listOf(WholeFiles.Put(path, save, folder.entry(path)?.let { WholeFiles.read(folder, path, it).also(::same) })))
        } catch (e: Exception) { JLog.w(TAG, "$name: can't be copied: $e"); false }
    }

    /** Another emulator's folder [to] as a `saves/` for [SaveFormatSpace]: only the files right in it, nothing else to see or write. */
    private class PickedFolder(private val to: FileSpace, private val hideSrm: Boolean) : FileSpace {
        private fun at(path: List<String>): List<String>? = path.takeIf { it.size == 2 && it[0] == SAVES[0] }?.drop(1)
        private fun shown(name: String) = !(hideSrm && name.endsWith(SRM))
        override fun list(dir: List<String>) = if (dir == SAVES) to.list(emptyList()).filter { shown(it.name) } else emptyList()
        override fun exists(path: List<String>) = entry(path) != null
        override fun entry(path: List<String>) = at(path)?.takeIf { shown(it[0]) }?.let { to.entry(it) }
        override fun knownAbsent(path: List<String>) = at(path)?.let { !shown(it[0]) || to.knownAbsent(it) } ?: false
        override fun knownAbsent(dir: List<String>, names: Collection<String>) = dir == SAVES && to.knownAbsent(emptyList(), names.filter(::shown))
        override fun unlisted(dir: List<String>) = dir == SAVES && to.unlisted(emptyList())
        override fun invalidateListing(dir: List<String>) { if (dir == SAVES) to.invalidateListing(emptyList()) }
        override fun openRead(path: List<String>) = at(path)?.let { to.openRead(it) }
        override fun openWrite(path: List<String>) = to.openWrite(at(path) ?: throw java.io.IOException("outside the picked folder"))
        override fun rename(path: List<String>, newName: String) = at(path)?.let { to.rename(it, newName) } ?: false
        override fun delete(path: List<String>) = at(path)?.let { to.delete(it) } ?: false
        override fun setModified(path: List<String>, time: Long) = at(path)?.let { to.setModified(it, time) } ?: false
        override fun openFd(path: List<String>, mode: String) = at(path)?.let { to.openFd(it, mode) }
    }
}
