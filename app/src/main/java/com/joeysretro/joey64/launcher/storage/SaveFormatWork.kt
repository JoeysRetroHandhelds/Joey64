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
            if (owner == name) names += name else left += Left(e.name, Why.SameRom)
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
            if (space.settle(name) && space.settled(name)) done += name else failed += name
        }
        return Changed(done, failed)
    }

    /** The save names of the games that have saved something in [from]; [only]: that game alone. */
    fun saved(from: FileSpace, only: String? = null): List<String> = from.list(SAVES)
        .filter { !it.isDir && it.name.endsWith(SRM) && it.size == FzSaves.SRM_SIZE.toLong() && (only == null || it.name == only + SRM) }
        .filter { e -> read(from, e.name)?.let { !SaveParts.isBlank(it) } == true }
        .map { it.name.removeSuffix(SRM) }

    /** [there]: the saves [folder] has already. [folder]: the picked folder, written as `saves/`. */
    class CopyPlan(val names: List<String>, val there: Set<String>, val left: List<Left>, val folder: FileSpace)
    data class Copied(val names: List<String>, val kept: List<String>, val failed: List<String>)

    /** A copy of [names] (from [saved]) in [format], in the folder [to] itself. [games] must give every name its owner. */
    fun copyPlan(from: FileSpace, names: List<String>, format: SaveFormat, to: FileSpace, games: RmgIndex): CopyPlan {
        val out = PickedFolder(to, hideSrm = format == SaveFormat.Rmg)
        if (format == SaveFormat.RetroArch) return CopyPlan(names, names.filterTo(HashSet()) { out.exists(SAVES + (it + SRM)) }, emptyList(), out)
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
        return CopyPlan(take, take.filterTo(HashSet()) { folder.exists(SAVES + (it + SRM)) }, left, folder)
    }

    fun copy(from: FileSpace, plan: CopyPlan, replace: Boolean): Copied {
        val done = ArrayList<String>(); val kept = ArrayList<String>(); val failed = ArrayList<String>()
        for (name in plan.names) {
            if (name in plan.there && !replace) { kept += name; continue }
            val path = SAVES + (name + SRM)
            val ok = read(from, name + SRM)?.let { bytes ->
                (if (name in plan.there) FileCopy.writeChecked(bytes.inputStream(), plan.folder, path) else FileCopy.createChecked(bytes.inputStream(), plan.folder, path)) &&
                    (plan.folder as? SaveFormatSpace)?.settled(name) != false
            } == true
            // Nothing half written stays in another emulator's folder.
            if (!ok) (plan.folder as? SaveFormatSpace)?.let {
                if (name in plan.there) it.inner.delete(SAVES + (name + SRM + SaveFormatSpace.NEW)) else it.delete(path)
            }
            if (ok) done += name else failed += name
        }
        return Copied(done, kept, failed)
    }

    /** Another emulator's folder [to] as a `saves/` for [SaveFormatSpace]: only the files right in it, nothing else to see or write. */
    private class PickedFolder(private val to: FileSpace, private val hideSrm: Boolean) : FileSpace {
        private fun at(path: List<String>): List<String>? = path.takeIf { it.size == 2 && it[0] == SAVES[0] }?.drop(1)
        private fun shown(name: String) = !(hideSrm && name.endsWith(SRM))
        override fun list(dir: List<String>) = if (dir == SAVES) to.list(emptyList()).filter { shown(it.name) } else emptyList()
        override fun exists(path: List<String>) = entry(path) != null
        override fun entry(path: List<String>) = at(path)?.takeIf { shown(it[0]) }?.let { to.entry(it) }
        override fun invalidateListing(dir: List<String>) { if (dir == SAVES) to.invalidateListing(emptyList()) }
        override fun openRead(path: List<String>) = at(path)?.let { to.openRead(it) }
        override fun openWrite(path: List<String>) = to.openWrite(at(path) ?: throw java.io.IOException("outside the picked folder"))
        override fun rename(path: List<String>, newName: String) = at(path)?.let { to.rename(it, newName) } ?: false
        override fun delete(path: List<String>) = at(path)?.let { to.delete(it) } ?: false
        override fun setModified(path: List<String>, time: Long) = at(path)?.let { to.setModified(it, time) } ?: false
        override fun openFd(path: List<String>, mode: String) = at(path)?.let { to.openFd(it, mode) }
    }
}
