package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.library.FzSaves.Part
import com.joeysretro.joey64.launcher.storage.WholeFiles.Put
import com.joeysretro.joey64.launcher.storage.WholeFiles.Whole
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** How a data folder's in-game saves are named and written (Settings › Saves › Save format). */
enum class SaveFormat {
    /** One .srm a game, named after the ROM file. */
    RetroArch,
    /** An .eep, .sra, .fla or .mpk a kind of save, named after the game ([RmgNames]). */
    Rmg,
}

/**
 * A data folder that has a save format of its own (one that never had stays the plain [inner]). Everything else in Joey64 goes
 * on reading and writing `saves/<save name>.srm` and `backups/<save name> <time>.srm`; here those are the files of [format],
 * put together when read and taken apart when written. Whatever [format] says, a save the folder has in the other one is found
 * too, so a change cut off anywhere leaves every game with its save.
 *
 * A save of several files can't be renamed into place in one go. So the whole new save goes first, checked, under
 * "<name>.srm[NEW]": from then on that file is the save, for reading too. Its parts are written and checked after it, and it
 * goes last ([finish]); one left by a cut-off is finished at the game's next start ([settle]).
 *
 * When a game has a save in both formats, the newer one with something in it is used; the other goes to the backups, in its own
 * format, before anything of it is removed. [onKept] gets the save name.
 */
internal class SaveFormatSpace(
    val inner: FileSpace,
    val format: SaveFormat,
    index: () -> RmgIndex,
    private val onKept: (String) -> Unit = {},
) : FileSpace by inner {
    val games by lazy(index)

    private val saves = DataKind.Saves.dir
    private val backups = DataKind.Backups.dir

    /**
     * One save's files. [behind]: files the ones in use hide (the core reads the first name it finds). [odd]: files under its
     * names that are too large to be a save, or give no bytes where only Joey64's own storage would say that they are empty;
     * nothing is ever written over one.
     */
    private class Found(val new: SpaceEntry?, val srm: SpaceEntry?, val parts: Map<Part, SpaceEntry>, val behind: List<SpaceEntry>, val odd: Map<Part, SpaceEntry>) {
        val any get() = new != null || srm != null || parts.isNotEmpty()
        val both get() = srm != null && parts.isNotEmpty()
    }

    private fun baseOf(path: List<String>): String? =
        if (path.size == 2 && (path[0] == saves || path[0] == backups) && path[1].endsWith(SRM)) path[1].removeSuffix(SRM).ifEmpty { null } else null

    /** The save or backup name [stem] (a part's name without its extension) belongs to in [dir]. */
    private fun ownerOf(dir: String, stem: String): String? =
        if (dir == backups) stem.takeIf { BACKUP.containsMatchIn(it) } else games.gameOf(stem)

    private fun partOf(e: SpaceEntry): Part? = Part.entries.firstOrNull { e.name.endsWith(".${it.ext}") && e.size <= it.max }

    /** Not an empty file. A size of 0 can also be a provider that doesn't know it: then a byte is read. */
    private fun filled(dir: String, e: SpaceEntry) = !e.isDir &&
        (e.size > 0 || try { inner.openRead(listOf(dir, e.name))?.use { it.read() >= 0 } == true } catch (_: Exception) { false })

    private fun find(dir: String, base: String): Found {
        val rows = inner.list(listOf(dir))
        // Some providers list a full folder as empty while each file can be opened by name (TreeSpace.direct).
        fun named(name: String): SpaceEntry? =
            (if (rows.isEmpty()) inner.entry(listOf(dir, name)) else rows.firstOrNull { it.name == name })?.takeIf { !it.isDir }
        val gone = named(base + SRM + GONE)
        fun dead(e: SpaceEntry) = gone != null && (e.modified <= 0 || e.modified <= gone.modified + CLOCK_STEP)
        val parts = LinkedHashMap<Part, SpaceEntry>()
        val behind = ArrayList<SpaceEntry>()
        val odd = LinkedHashMap<Part, SpaceEntry>()
        val name = if (dir == saves) games.owned(base) else null
        if (dir == backups || name != null) for (p in Part.entries) {
            val all = when {
                name == null -> listOfNotNull(named("$base.${p.ext}"))
                rows.isEmpty() -> listOfNotNull(name.legacy?.let { named("$it.${p.ext}") }, named("${name.base}.${p.ext}"))
                else -> rows.filter { it.name.endsWith(".${p.ext}") && games.gameOf(it.name.removeSuffix(".${p.ext}")) == base }
                    .sortedWith(compareBy<SpaceEntry> {
                        when (it.name.removeSuffix(".${p.ext}")) { name.legacy -> 0; name.base -> 1; else -> 2 }
                    }.thenByDescending { it.modified })
            }.also { l -> l.firstOrNull { it.size > p.max || it.size == 0L && inner !is DirSpace && !filled(dir, it) }?.let { odd[p] = it } }.filter { partOf(it) == p && !dead(it) && filled(dir, it) }
            all.firstOrNull()?.let { parts[p] = it }
            behind += all.drop(1)
        }
        // An empty .srm (a write cut off) is a save only where there is no other.
        return Found(named(base + SRM + NEW), named(base + SRM)?.takeIf { !dead(it) && (parts.isEmpty() || filled(dir, it)) }, parts, behind, odd)
    }

    /** The names a file of [base]'s save can have in [dir] that aren't listed there. */
    private fun missing(dir: String, base: String): List<String> {
        val stems = if (dir == backups) listOf(base) else games.owned(base)?.let { listOfNotNull(it.base, it.legacy) }.orEmpty()
        val all = stems.flatMap { s -> Part.entries.map { "$s.${it.ext}" } } + (base + SRM) + (base + SRM + NEW)
        val listed = inner.list(listOf(dir)).mapTo(HashSet()) { it.name }
        return all.filter { if (listed.isEmpty()) inner.entry(listOf(dir, it)) == null else it !in listed }
    }

    /**
     * Throws unless [f] is all there is of [base]'s save: a kind the listing left out, or one that can't be opened, would be
     * taken for never saved, and go into the joined save erased.
     */
    private fun sure(dir: String, base: String, f: Found) {
        for (e in f.odd.values) if (e.size == 0L && inner.openRead(listOf(dir, e.name))?.use { it.read(); true } != true) throw IOException("can't open ${e.name}")
        if (!inner.knownAbsent(listOf(dir), missing(dir, base))) throw IOException("can't tell whether these are all of $base's files")
    }

    private fun part(dir: String, p: Part, e: SpaceEntry): Whole =
        WholeFiles.read(inner, listOf(dir, e.name), e, p.max).also { if (it.bytes.isEmpty()) throw IOException("${e.name} is empty") }
    private fun srm(dir: String, e: SpaceEntry): Whole = WholeFiles.read(inner, listOf(dir, e.name), e, SRM_MAX, listOf(dir, e.name.removeSuffix(NEW)))
    private fun srmBytes(dir: String, e: SpaceEntry) = srm(dir, e).bytes.also { if (it.isEmpty()) throw IOException("${e.name} is empty") }
    private fun whole(dir: String, parts: Map<Part, SpaceEntry>): Map<Part, Whole> = parts.mapValues { (p, e) -> part(dir, p, e) }
    private fun join(parts: Map<Part, Whole>) = SaveParts.join(parts.mapValues { it.value.bytes })
    private fun joined(dir: String, parts: Map<Part, SpaceEntry>) = join(whole(dir, parts))

    /** Whether the parts are the save, of a game that has both. */
    private fun partsWin(srm: SpaceEntry, parts: Map<Part, SpaceEntry>, a: ByteArray, b: ByteArray): Boolean {
        val blankA = a.size == FzSaves.SRM_SIZE && SaveParts.isBlank(a)
        val blankB = SaveParts.isBlank(b)
        if (blankA != blankB) return blankA
        val at = parts.values.maxOf { it.modified }
        return if (at == srm.modified || at <= 0 || srm.modified <= 0) format == SaveFormat.Rmg else at > srm.modified
    }

    /** The save's bytes and what the folder lists for it, or null when it has none. */
    private fun read(dir: String, base: String): Pair<SpaceEntry, () -> InputStream>? {
        val f = find(dir, base)
        val whole = f.new ?: f.srm
        fun ofParts() = SpaceEntry(base + SRM, false, FzSaves.SRM_SIZE.toLong(), f.parts.values.maxOf { it.modified })
        fun file(e: SpaceEntry) = e.copy(name = base + SRM) to { inner.openRead(listOf(dir, e.name)) ?: throw IOException("can't open ${e.name}") }
        if (f.new == null && f.both) {
            val srm = f.srm!!
            sure(dir, base, f)
            val b = joined(dir, f.parts)
            return if (partsWin(srm, f.parts, srmBytes(dir, srm), b)) ofParts() to { ByteArrayInputStream(b) } else file(srm)
        }
        return when {
            whole != null -> file(whole)
            f.parts.isNotEmpty() -> ofParts() to { sure(dir, base, f); ByteArrayInputStream(joined(dir, f.parts)) }
            else -> null
        }
    }

    override fun listKnown(dir: List<String>): List<SpaceEntry>? = if (inner.listKnown(dir) == null) null else list(dir)

    override fun list(dir: List<String>): List<SpaceEntry> {
        val rows = inner.list(dir)
        val d = dir.singleOrNull()?.takeIf { it == saves || it == backups } ?: return rows
        val gone = rows.filter { it.name.endsWith(SRM + GONE) }.associateBy { it.name.removeSuffix(SRM + GONE) }
        val out = ArrayList<SpaceEntry>(rows.size)
        val found = LinkedHashMap<String, SpaceEntry>()
        fun add(base: String, e: SpaceEntry, size: Long) {
            val g = gone[base]
            if (g != null && !e.name.endsWith(NEW) && (e.modified <= 0 || e.modified <= g.modified + CLOCK_STEP)) return
            val was = found[base]
            // A file under NEW is the save whatever else there is; of the others the newest gives the time.
            if (was == null || was.size == 0L || (size > 0 && e.modified > was.modified)) found[base] = SpaceEntry(base + SRM, false, size, e.modified)
        }
        for (e in rows) {
            val part = if (e.isDir) null else partOf(e)
            val base = part?.let { ownerOf(d, e.name.removeSuffix(".${it.ext}")) }
            when {
                e.isDir -> out += e
                e.name == MARKER || e.name.endsWith(SRM + GONE) -> Unit
                e.name.endsWith(SRM + NEW) -> add(e.name.removeSuffix(SRM + NEW), e, e.size)
                e.name.endsWith(SRM) && e.name.length > SRM.length -> add(e.name.removeSuffix(SRM), e, e.size)
                base != null && filled(d, e) -> add(base, e, FzSaves.SRM_SIZE.toLong())
                else -> out += e
            }
        }
        return out + found.values
    }

    override fun exists(path: List<String>): Boolean = baseOf(path)?.let { find(path[0], it).any } ?: inner.exists(path)
    override fun knownAbsent(path: List<String>): Boolean {
        val base = baseOf(path) ?: return inner.knownAbsent(path) && !exists(path)
        return inner.knownAbsent(path) && inner.knownAbsent(path.dropLast(1), missing(path[0], base)) && !exists(path)
    }
    override fun knownAbsent(dir: List<String>, names: Collection<String>): Boolean = names.all { knownAbsent(dir + it) }
    override fun entry(path: List<String>): SpaceEntry? {
        val base = baseOf(path) ?: return inner.entry(path)
        return read(path[0], base)?.first
    }
    override fun openRead(path: List<String>): InputStream? {
        val base = baseOf(path) ?: return inner.openRead(path)
        return read(path[0], base)?.second?.invoke()
    }
    override fun openFd(path: List<String>, mode: String) = baseOf(path).let { base ->
        if (base == null) inner.openFd(path, mode)
        else if (mode != "r") throw IOException("a save is written whole: ${path[1]}")
        else find(path[0], base).let { f -> (f.new ?: f.srm.takeIf { f.parts.isEmpty() })?.let { inner.openFd(listOf(path[0], it.name), mode) } }
    }
    override fun setModified(path: List<String>, time: Long): Boolean {
        val base = baseOf(path) ?: return inner.setModified(path, time)
        val f = find(path[0], base)
        // Not settled yet: with an older date than a file beside it, it would lose to that one ([savedSince]).
        if (f.new != null) return false
        val files = listOfNotNull(f.srm) + f.parts.values
        return files.isNotEmpty() && files.all { inner.setModified(listOf(path[0], it.name), time) }
    }

    override fun openWrite(path: List<String>): OutputStream {
        val base = baseOf(path) ?: return inner.openWrite(path)
        return object : java.io.ByteArrayOutputStream() {
            private var closed = false
            override fun close() {
                if (closed) return
                closed = true
                if (!FileCopy.writeChecked(toByteArray().inputStream(), this@SaveFormatSpace, listOf(path[0], base + SRM))) throw IOException("can't write ${path[1]}")
            }
        }
    }

    override fun rename(path: List<String>, newName: String): Boolean {
        val to = baseOf(path.dropLast(1) + newName)
        val from = baseOf(path)
        return when {
            to != null && from == null -> synchronized(LOCK) { publish(path, to) { it == null } }
            from == null -> inner.rename(path, newName)
            // Nothing in Joey64 renames a save away; only a plain file could.
            else -> find(path[0], from).let { it.srm != null && it.new == null && it.parts.isEmpty() } && to == null && inner.rename(path, newName)
        }
    }

    override fun replace(part: List<String>, name: String, may: (ByteArray?) -> Boolean): Boolean? {
        val base = baseOf(part.dropLast(1) + name) ?: return inner.replace(part, name, may)
        return synchronized(LOCK) { publish(part, base, may) }
    }

    override fun delete(path: List<String>): Boolean {
        val base = baseOf(path) ?: return inner.delete(path)
        return synchronized(LOCK) {
            val dir = path[0]
            // Every save the one in use hides is kept: it goes with it.
            if (dir == saves && !keepHidden(base)) return false
            val f = find(dir, base)
            val files = listOfNotNull(f.srm) + f.parts.values + f.behind + listOfNotNull(f.new)
            if (files.size > 1) {
                // Cut off half way, what is left isn't a save: this file says so.
                val mark = listOf(dir, base + SRM + GONE)
                try { inner.openWrite(mark).use { it.write(1) } } catch (e: IOException) { return false }
                // A clock behind the files' own, or a provider that rounds: never leave one looking newer than the mark.
                val at = inner.entry(mark)?.modified ?: 0L
                val newest = files.maxOf { it.modified }
                if (at < newest && !inner.setModified(mark, newest)) JLog.w(TAG, "$base: its files are dated after the clock")
            }
            val ok = files.all { inner.delete(listOf(dir, it.name)) }
            ok && (files.size <= 1 || inner.delete(listOf(dir, base + SRM + GONE)))
        }
    }

    /** The files beside the one in use, as whole saves with their format. Reads nothing when there are none. */
    private fun hidden(dir: String, base: String): List<Pair<ByteArray, SaveFormat>> {
        val f = find(dir, base)
        if (f.behind.isEmpty() && (if (f.new != null) f.srm == null && f.parts.isEmpty() else !f.both)) return emptyList()
        sure(dir, base, f)
        val used = read(dir, base)!!.second().use { it.readBytes() }
        val out = ArrayList<Pair<ByteArray, SaveFormat>>()
        fun parts(files: Map<Part, SpaceEntry>) {
            val w = whole(dir, files)
            if (used.size != FzSaves.SRM_SIZE || w.any { (p, part) -> !same(part, p, used) }) out += join(w) to SaveFormat.Rmg
        }
        f.srm?.let { srmBytes(dir, it) }?.takeIf { !it.contentEquals(used) }?.let { out += it to SaveFormat.RetroArch }
        if (f.parts.isNotEmpty()) parts(f.parts)
        for (e in f.behind) parts(mapOf(partOf(e)!! to e))
        return out
    }

    /** Whether there is another save under [path]'s name that reading [path] doesn't give; true too when that can't be told. */
    fun hides(path: List<String>): Boolean {
        val base = baseOf(path) ?: return false
        return try { hidden(path[0], base).isNotEmpty() } catch (e: Exception) { JLog.w(TAG, "$base: can't read what is beside it: $e"); true }
    }

    /** Puts every save [base]'s one in use hides in the backups. False when one can't be. */
    private fun keepHidden(base: String): Boolean = try {
        hidden(saves, base).all { (b, kind) -> aside(base, b, kind).also { if (it) onKept(base) } }
    } catch (e: Exception) {
        JLog.w(TAG, "$base: can't keep the save beside it: $e"); false
    }

    /**
     * Before the folder's saves move: every game with more than one gets down to the one in use, the others in the backups, so
     * they move as those. A game that can't is left as it is ([hides] says which), and the answer is false. [taken]: names the
     * new backups can't have, as those of the backups still to come from another folder.
     */
    fun settleToMove(taken: Set<String> = emptySet()): Boolean = synchronized(LOCK) {
        reserved = taken
        try { oneEach() } finally { reserved = emptySet() }
    }

    /** [settleToMove]'s names, while it runs. */
    private var reserved: Set<String> = emptySet()

    private fun oneEach(): Boolean {
        var all = true
        inner.invalidateListing(listOf(saves))
        for (base in list(listOf(saves)).mapNotNull { baseOf(listOf(saves, it.name)) }) try {
            val f = find(saves, base)
            if (f.new != null || f.parts.isNotEmpty()) sure(saves, base, f)
            if (f.new == null && !f.both && f.behind.isEmpty()) continue
            if ((f.new != null || f.both) && !settle(base) || !keepHidden(base)) { all = false; continue }
            // Kept, or the same as the one in use: gone from here, they can't come back as the game's save.
            for (e in find(saves, base).behind) WholeFiles.remove(inner, part(saves, partOf(e)!!, e))
        } catch (e: Exception) { JLog.w(TAG, "$base: its saves can't be told apart: $e"); all = false }
        return all
    }

    /** What a cut-off [delete] left. */
    private fun clearGone(dir: String, base: String): Boolean {
        val gone = inner.list(listOf(dir)).firstOrNull { it.name == base + SRM + GONE } ?: return true
        fun dead(e: SpaceEntry) = !e.isDir && (e.modified <= 0 || e.modified <= gone.modified + CLOCK_STEP)
        for (e in inner.list(listOf(dir))) {
            val mine = e.name == base + SRM || e.name == base + SRM + NEW ||
                partOf(e)?.let { p -> ownerOf(dir, e.name.removeSuffix(".${p.ext}")) == base } == true
            if (!mine || !dead(e)) continue
            // Dated after the delete, by less than a card's clock shows: it can be a save made since.
            if (dir == saves && e.modified > gone.modified && !e.name.endsWith(NEW) && filled(dir, e)) {
                val p = partOf(e)
                val b = if (p != null) joined(dir, mapOf(p to e)) else srmBytes(dir, e)
                if (!aside(base, b, if (p != null) SaveFormat.Rmg else SaveFormat.RetroArch)) return false
                onKept(base)
            }
            if (!inner.delete(listOf(dir, e.name))) return false
        }
        return inner.delete(listOf(dir, gone.name))
    }

    private fun wanted(dir: String, base: String): SaveFormat =
        if (format == SaveFormat.Rmg && (dir == backups || games.owned(base) != null)) SaveFormat.Rmg else SaveFormat.RetroArch

    /** A save whose place in RMG's format is taken by a file that isn't one stays an .srm. */
    private fun wanted(dir: String, base: String, f: Found): SaveFormat =
        if (f.odd.isNotEmpty() && f.parts.isEmpty()) SaveFormat.RetroArch else wanted(dir, base)

    /** The checked copy [part] becomes [base]'s save, when [may] says so of the one there (null: none). False: that one stays. */
    private fun publish(part: List<String>, base: String, may: (ByteArray?) -> Boolean): Boolean = try {
        publishTo(part[0], part, base, may)
    } catch (e: IOException) {
        JLog.w(TAG, "$base: its save can't be written: $e"); false
    }

    private fun publishTo(dir: String, part: List<String>, base: String, may: (ByteArray?) -> Boolean): Boolean {
        val path = listOf(dir, base + SRM)
        val save = WholeFiles.read(inner, part, inner.entry(part) ?: return false, SRM_MAX, path).bytes
        val whole = save.size == FzSaves.SRM_SIZE
        if (!clearGone(dir, base) || !FileCopy.clearOld(inner, path, whole)) return false
        // The caller has seen the save half way in; with a newer one beside it, settling makes that one the game's.
        val overtaken = dir == saves && find(dir, base).let { f -> f.new != null && srm(dir, f.new).let { it.bytes.size == FzSaves.SRM_SIZE && savedSince(f, f.new, it.bytes) } }
        if (dir == saves && !settle(base)) JLog.w(TAG, "$base: its save isn't in the chosen format yet")
        if (overtaken) { JLog.w(TAG, "$base: another program saved since, nothing goes over that unseen"); return false }
        val f = find(dir, base)
        // Two saves whose loser couldn't be kept, or one half written: nothing goes over them.
        if (f.new != null || f.both) return false
        // Nor over one the listing left out.
        if (f.parts.isNotEmpty() || dir == saves && games.owned(base) != null) sure(dir, base, f)
        val srm = f.srm?.let { srm(dir, it) }
        val before = if (f.parts.isEmpty()) null else joined(dir, f.parts)
        if (!may(srm?.bytes ?: before)) return false
        val target = if (f.srm != null) SaveFormat.RetroArch else if (f.parts.isNotEmpty()) SaveFormat.Rmg
            else if (whole) wanted(dir, base, f) else SaveFormat.RetroArch
        if (target == SaveFormat.RetroArch)
            return WholeFiles.put(inner, listOf(Put(path, save, srm, part)))
        if (!whole) return false
        if (!WholeFiles.put(inner, listOf(Put(listOf(dir, base + SRM + NEW), save, null, part, temp = f.any)))) return false
        // From here the new save is in place, whole; its parts can wait for the next time.
        if (!finish(dir, base, before)) JLog.w(TAG, "$base: saved, its files in the chosen format wait for the next time")
        return true
    }

    /**
     * Puts the save under [NEW] into the wanted format's files, checks them, and removes it. [before]: the save it replaces, as
     * read just now; a file beside it that holds neither goes to the backups first.
     */
    private fun finish(dir: String, base: String, before: ByteArray? = null): Boolean = try {
        val f = find(dir, base)
        val new = srm(dir, f.new ?: throw IOException("nothing to finish"))
        val save = new.bytes
        if (save.size != FzSaves.SRM_SIZE) throw IOException("incomplete save")
        sure(dir, base, f)
        val old = f.srm?.let { srm(dir, it) }
        val parts = whole(dir, f.parts)
        if (dir == saves) for ((b, kind) in listOf(old?.bytes to SaveFormat.RetroArch, (if (parts.isEmpty()) null else join(parts)) to SaveFormat.Rmg)) {
            if (b == null || b.isEmpty() || b.contentEquals(save) || before?.contentEquals(b) == true) continue
            if (kind == SaveFormat.Rmg && parts.all { (p, w) -> same(w, p, save) }) continue
            if (!aside(base, b, kind)) throw IOException("can't keep the save beside the new one")
            onKept(base)
        }
        if (wanted(dir, base, f) == SaveFormat.RetroArch) {
            if (old?.bytes?.contentEquals(save) != true && !WholeFiles.put(inner, listOf(Put(listOf(dir, base + SRM), save, old)))) throw IOException("can't write $base$SRM")
            parts.values.all { WholeFiles.remove(inner, it) } && WholeFiles.remove(inner, new)
        } else {
            val files = SaveParts.split(save, f.parts.keys).filter { (p, b) -> parts[p]?.let { SaveParts.region(join(mapOf(p to it)), p).contentEquals(b) } != true }
            if (!WholeFiles.put(inner, files.map { (p, b) ->
                    Put(listOf(dir, f.parts[p]?.name ?: ((if (dir == saves) games.owned(base)!!.base else base) + ".${p.ext}")), b, parts[p] ?: empty(dir, base, p))
                })) throw IOException("can't write its files")
            inner.invalidateListing(listOf(dir))
            if (!joined(dir, find(dir, base).parts).contentEquals(save)) throw IOException("the files don't read back as the save")
            (old == null || WholeFiles.remove(inner, old)) && WholeFiles.remove(inner, new)
        }
    } catch (e: Exception) {
        JLog.e(TAG, "$base: can't put its save in the chosen format: $e"); false
    }

    private fun same(w: Whole, p: Part, save: ByteArray) = SaveParts.region(join(mapOf(p to w)), p).contentEquals(SaveParts.region(save, p))

    /** A file of no bytes where [p]'s goes: nothing is lost with it. */
    private fun empty(dir: String, base: String, p: Part): Whole? {
        val path = listOf(dir, (if (dir == saves) games.owned(base)!!.base else base) + ".${p.ext}")
        val e = inner.entry(path)?.takeIf { !it.isDir && it.size == 0L } ?: return null
        return WholeFiles.read(inner, path, e).takeIf { it.bytes.isEmpty() }
    }

    /**
     * Brings [base]'s save in `saves/` to one copy in the wanted format. Blocks. False when something stays to be done (a full
     * card, a permission gone); the save is still the one [openRead] gives.
     */
    fun settle(base: String): Boolean = synchronized(LOCK) {
        try {
            if (!clearGone(saves, base)) return false
            repeat(MAX_STEPS) {
                inner.invalidateListing(listOf(saves))
                val f = find(saves, base)
                val new = f.new
                when {
                    new != null -> {
                        val w = srm(saves, new)
                        // Another program saved after the cut-off: its files are the game's save now, ours goes to the backups.
                        if (w.bytes.size == FzSaves.SRM_SIZE && savedSince(f, new, w.bytes)) {
                            if (!aside(base, w.bytes, SaveFormat.RetroArch) || !WholeFiles.remove(inner, w)) return false
                            onKept(base)
                        } else if (!finish(saves, base)) return false
                    }
                    f.both -> {
                        sure(saves, base, f)
                        val old = srm(saves, f.srm!!)
                        val parts = whole(saves, f.parts)
                        val a = old.bytes
                        val b = join(parts)
                        val partsStay = if (a.contentEquals(b)) wanted(saves, base, f) == SaveFormat.Rmg else {
                            val win = partsWin(f.srm, f.parts, a, b)
                            if (!(if (win) aside(base, a, SaveFormat.RetroArch) else aside(base, b, SaveFormat.Rmg))) return false
                            JLog.w(TAG, "$base: a save in both formats; the ${if (win) "RMG" else "RetroArch"} one is used, the other is in the backups")
                            onKept(base)
                            win
                        }
                        if (!(if (partsStay) listOf(old) else parts.values.toList()).all { WholeFiles.remove(inner, it) }) return false
                    }
                    !f.any -> return true
                    (if (f.srm != null) SaveFormat.RetroArch else SaveFormat.Rmg) == wanted(saves, base, f) -> return true
                    else -> {
                        sure(saves, base, f)
                        val srm = f.srm?.let { srmBytes(saves, it) } ?: joined(saves, f.parts)
                        // Another core's save of another size: only RetroArch's format holds it.
                        if (srm.size != FzSaves.SRM_SIZE) return true
                        // The files there now go to the backups first, then the new ones are written and read back.
                        if (!aside(base, srm, if (f.srm != null) SaveFormat.RetroArch else SaveFormat.Rmg)) return false
                        if (!WholeFiles.put(inner, listOf(Put(listOf(saves, base + SRM + NEW), srm, null, temp = true)))) return false
                    }
                }
            }
            false
        } catch (e: Exception) {
            JLog.e(TAG, "$base: can't settle its save: $e"); false
        }
    }

    /** Whether a file beside [new] was written after it and holds something else. */
    private fun savedSince(f: Found, new: SpaceEntry, srm: ByteArray): Boolean {
        fun after(e: SpaceEntry) = new.modified > 0 && e.modified > new.modified + CLOCK_STEP
        if (f.srm?.let { after(it) && !srmBytes(saves, it).contentEquals(srm) } == true) return true
        return f.parts.any { (p, e) -> after(e) &&
            !SaveParts.region(joined(saves, mapOf(p to e)), p).contentEquals(SaveParts.region(srm, p)) }
    }

    /** Finishes everything a cut-off left in `saves/` and `backups/`. */
    fun settleAll() = synchronized(LOCK) {
        for (dir in listOf(saves, backups)) {
            FileCopy.settleSwaps(inner, listOf(dir))
            for (e in inner.list(listOf(dir))) {
                if (e.name.endsWith(SRM + GONE)) clearGone(dir, e.name.removeSuffix(SRM + GONE))
                // Half a copy: the save it was made from is still there.
                if (SRM + NEW + FileCopy.PART_SUFFIX in e.name) inner.delete(listOf(dir, e.name))
                if (!e.name.endsWith(SRM + NEW)) continue
                val base = e.name.removeSuffix(SRM + NEW)
                if (dir == saves) settle(base) else finish(dir, base)
            }
        }
    }

    /** Whether [base]'s save is whole in the wanted format and nowhere else. */
    fun settled(base: String): Boolean = find(saves, base).let { f ->
        f.new == null && !f.both && (if (f.srm != null) SaveFormat.RetroArch else SaveFormat.Rmg) == wanted(saves, base, f)
    }

    /** As [settled], and not left an .srm because a file that isn't a save has its name in RMG's format. */
    fun changed(base: String): Boolean = settled(base) && find(saves, base).let { it.srm == null || it.odd.isEmpty() || format == SaveFormat.RetroArch }

    /** Everything under [base]'s names in `saves/` that a copy would meet, saves or not. */
    fun inTheWay(base: String): List<SpaceEntry> = find(saves, base).let { f ->
        listOfNotNull(f.new, f.srm) + f.parts.values + f.behind + f.odd.values.filter { o -> f.parts.values.none { it.name == o.name } }
    }

    /**
     * [save] as [base]'s files in RMG's format, all of them or none, over what [inTheWay] gave: a one-time copy into another
     * program's folder, where nothing of Joey64's stays in between. [check] gets each file as it was read to be replaced, and
     * throws an IOException when it may not be.
     */
    fun putParts(base: String, save: ByteArray, check: (Whole) -> Unit): Boolean = synchronized(LOCK) {
        try {
            val f = find(saves, base)
            // Another Joey64's folder, with a save half way: that one finishes it.
            if (f.new != null) return false
            if (f.any || f.odd.isNotEmpty()) sure(saves, base, f)
            val name = games.owned(base)?.base ?: return false
            val files = SaveParts.split(save, f.parts.keys + f.odd.keys).map { (p, b) ->
                // The name read first, as the programs do; a file that isn't a save counts as well.
                val there = f.odd[p] ?: f.parts[p]
                Put(listOf(saves, there?.name ?: "$name.${p.ext}"), b, there?.let { WholeFiles.read(inner, listOf(saves, it.name), it).also(check) } ?: empty(saves, base, p))
            }
            WholeFiles.put(inner, files.filter { it.was?.bytes?.contentEquals(it.bytes) != true }, together = true)
        } catch (e: Exception) {
            JLog.w(TAG, "$base: can't be copied: $e"); false
        }
    }

    /** Files of [base]'s names a copy cut off half way left under another. */
    fun restoreCopies(names: List<String>) = WholeFiles.restore(inner, listOf(saves)) { file ->
        Part.entries.firstOrNull { file.endsWith(".${it.ext}") }?.let { p -> ownerOf(saves, file.removeSuffix(".${p.ext}")) }?.takeIf { it in names }
    }

    /** The names of [base]'s files in `saves/`. */
    fun files(base: String): List<String> = find(saves, base).let { f -> listOfNotNull(f.srm?.name) + f.parts.values.map { it.name } }

    /** [srm] into the backups as one of [base]'s, in [format]; true too when its newest backup is the same save. */
    private fun aside(base: String, srm: ByteArray, format: SaveFormat): Boolean {
        val file = listOf(saves, base + SRM)
        val outer = this
        val view = object : FileSpace by outer {
            override fun openRead(path: List<String>) = if (path == file) srm.inputStream() else outer.openRead(path)
            override fun entry(path: List<String>) = if (path == file) SpaceEntry(path[1], false, srm.size.toLong(), 0) else outer.entry(path)
            override fun rename(path: List<String>, newName: String): Boolean {
                val name = baseOf(listOf(path[0], newName)) ?: return outer.rename(path, newName)
                return SaveFormatSpace(inner, format, { games }).let { path[0] == backups && !it.find(backups, name).any && it.publish(path, name) { it == null } }
            }
        }
        return com.joeysretro.joey64.saves.SaveBackups.keepAside(view, base + SRM, taken = reserved)
    }

    companion object {
        private const val TAG = "Joey64SaveFormat"
        private const val SRM = ".srm"
        /** A whole new save, until its parts are written. */
        const val NEW = ".joey64-new"
        /** A save being removed: files no newer than this one aren't a save any more. */
        const val GONE = ".joey64-gone"
        /** The folder's format, for another device or a reinstall that picks it ([SaveFormats]). */
        const val MARKER = ".joey64-format.json"
        private val BACKUP = Regex(""" \d{4}-\d{2}-\d{2} \d{4}(-\d+)?$""")
        /** File dates on a FAT card go in steps of 2 seconds. */
        private const val CLOCK_STEP = 2_000L
        private const val SRM_MAX = 2 shl 20
        private const val MAX_STEPS = 8
        /** A game's last push and the next one's start use a [SaveFormatSpace] each, on the same files. */
        private val LOCK = FileCopy.swapLock
    }
}
