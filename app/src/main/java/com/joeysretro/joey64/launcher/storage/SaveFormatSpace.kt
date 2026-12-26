package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.JLog
import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.launcher.library.FzSaves.Part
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

    /** One save's files. [behind]: files the ones in use hide (the core reads the first name it finds). */
    private class Found(val new: SpaceEntry?, val srm: SpaceEntry?, val parts: Map<Part, SpaceEntry>, val behind: List<SpaceEntry>) {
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
        val name = if (dir == saves) games.owned(base) else null
        if (dir == backups || name != null) for (p in Part.entries) {
            val all = when {
                name == null -> listOfNotNull(named("$base.${p.ext}"))
                rows.isEmpty() -> listOfNotNull(name.legacy?.let { named("$it.${p.ext}") }, named("${name.base}.${p.ext}"))
                else -> rows.filter { it.name.endsWith(".${p.ext}") && games.gameOf(it.name.removeSuffix(".${p.ext}")) == base }
                    .sortedWith(compareBy<SpaceEntry> {
                        when (it.name.removeSuffix(".${p.ext}")) { name.legacy -> 0; name.base -> 1; else -> 2 }
                    }.thenByDescending { it.modified })
            }.filter { partOf(it) == p && !dead(it) && filled(dir, it) }
            all.firstOrNull()?.let { parts[p] = it }
            behind += all.drop(1)
        }
        // An empty .srm (a write cut off) is a save only where there is no other.
        return Found(named(base + SRM + NEW), named(base + SRM)?.takeIf { !dead(it) && (parts.isEmpty() || filled(dir, it)) }, parts, behind)
    }

    private fun bytes(dir: String, e: SpaceEntry, max: Int): ByteArray {
        val input = inner.openRead(listOf(dir, e.name)) ?: throw IOException("can't open ${e.name}")
        val b = input.use { it.readBytes() }
        if (b.isEmpty() || b.size > max || (e.size > 0 && b.size.toLong() != e.size)) throw IOException("incomplete read of ${e.name}")
        return b
    }
    private fun srmBytes(dir: String, e: SpaceEntry) = bytes(dir, e, SRM_MAX)
    private fun joined(dir: String, parts: Map<Part, SpaceEntry>) = SaveParts.join(parts.mapValues { (p, e) -> bytes(dir, e, p.max) })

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
            val b = joined(dir, f.parts)
            return if (partsWin(srm, f.parts, srmBytes(dir, srm), b)) ofParts() to { ByteArrayInputStream(b) } else file(srm)
        }
        return when {
            whole != null -> file(whole)
            f.parts.isNotEmpty() -> ofParts() to { ByteArrayInputStream(joined(dir, f.parts)) }
            else -> null
        }
    }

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
    override fun knownAbsent(path: List<String>): Boolean = inner.knownAbsent(path) && !exists(path)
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
        val files = f.new?.let { listOf(it) } ?: (listOfNotNull(f.srm) + f.parts.values)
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
            to != null && from == null -> synchronized(LOCK) { !find(path[0], to).any && publish(path, to, fresh = true) }
            from == null -> inner.rename(path, newName)
            // Nothing in Joey64 renames a save away; only a plain file could.
            else -> find(path[0], from).let { it.srm != null && it.new == null && it.parts.isEmpty() } && to == null && inner.rename(path, newName)
        }
    }

    override fun replace(part: List<String>, name: String): Boolean? {
        val base = baseOf(part.dropLast(1) + name) ?: return inner.replace(part, name)
        return synchronized(LOCK) { publish(part, base, fresh = false) }
    }

    override fun delete(path: List<String>): Boolean {
        val base = baseOf(path) ?: return inner.delete(path)
        return synchronized(LOCK) {
            val dir = path[0]
            val f = find(dir, base)
            // What the files in use hide would turn up as the game's save next.
            for (e in f.behind) {
                val p = partOf(e) ?: continue
                if (!aside(base, SaveParts.join(mapOf(p to bytes(dir, e, p.max))), SaveFormat.Rmg)) return false
                onKept(base)
            }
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

    /** What a cut-off [delete] left. */
    private fun clearGone(dir: String, base: String): Boolean {
        val gone = inner.list(listOf(dir)).firstOrNull { it.name == base + SRM + GONE } ?: return true
        fun dead(e: SpaceEntry) = !e.isDir && (e.modified <= 0 || e.modified <= gone.modified + CLOCK_STEP)
        for (e in inner.list(listOf(dir))) {
            val mine = e.name == base + SRM || e.name == base + SRM + NEW ||
                partOf(e)?.let { p -> ownerOf(dir, e.name.removeSuffix(".${p.ext}")) == base } == true
            if (mine && dead(e) && !inner.delete(listOf(dir, e.name))) return false
        }
        return inner.delete(listOf(dir, gone.name))
    }

    private fun wanted(dir: String, base: String): SaveFormat =
        if (format == SaveFormat.Rmg && (dir == backups || games.owned(base) != null)) SaveFormat.Rmg else SaveFormat.RetroArch

    /** The checked copy [part] becomes [base]'s save. False: nothing changed. */
    private fun publish(part: List<String>, base: String, fresh: Boolean): Boolean {
        val dir = part[0]
        if (!clearGone(dir, base)) return false
        if (!fresh && dir == saves && !settle(base)) JLog.w(TAG, "$base: its save isn't in the chosen format yet")
        val f = find(dir, base)
        // Two saves whose loser couldn't be kept, or one half written: nothing goes over them.
        if (f.new != null || f.both) return false
        val size = inner.entry(part)?.size ?: 0L
        val whole = size == FzSaves.SRM_SIZE.toLong()
        val target = if (f.srm != null) SaveFormat.RetroArch else if (f.parts.isNotEmpty()) SaveFormat.Rmg
            else if (whole) wanted(dir, base) else SaveFormat.RetroArch
        if (target == SaveFormat.RetroArch) {
            val to = listOf(dir, base + SRM)
            return if (f.srm != null) FileCopy.swapIn(inner, part, to) else inner.rename(part, to[1])
        }
        if (!whole || !inner.rename(part, base + SRM + NEW)) return false
        // From here the new save is in place, whole; its parts can wait for the next time.
        if (!finish(dir, base)) JLog.w(TAG, "$base: saved, its files in the chosen format wait for the next time")
        return true
    }

    /** Puts the save under [NEW] into the wanted format's files, checks them, and removes it. */
    private fun finish(dir: String, base: String): Boolean = try {
        val f = find(dir, base)
        val new = f.new ?: throw IOException("nothing to finish")
        val path = listOf(dir, new.name)
        val srm = srmBytes(dir, new)
        if (srm.size != FzSaves.SRM_SIZE) throw IOException("incomplete save")
        if (wanted(dir, base) == SaveFormat.RetroArch) {
            val to = listOf(dir, base + SRM)
            val ok = if (f.srm != null) FileCopy.writeChecked(srm.inputStream(), inner, to) && inner.delete(path) else inner.rename(path, to[1])
            // Their bytes are in the save just put in place, or in the backups ([settle]).
            ok && f.parts.values.all { inner.delete(listOf(dir, it.name)) }
        } else {
            val files = SaveParts.split(srm, f.parts.keys)
            for ((p, b) in files) {
                val name = f.parts[p]?.name ?: ((if (dir == saves) games.owned(base)!!.base else base) + ".${p.ext}")
                val same = f.parts[p]?.let { SaveParts.region(joined(dir, mapOf(p to it)), p).contentEquals(b) } == true
                if (!same && !FileCopy.writeChecked(b.inputStream(), inner, listOf(dir, name))) throw IOException("can't write $name")
            }
            inner.invalidateListing(listOf(dir))
            val now = find(dir, base)
            if (!joined(dir, now.parts).contentEquals(srm)) throw IOException("the files don't read back as the save")
            (f.srm == null || inner.delete(listOf(dir, f.srm.name))) && inner.delete(path)
        }
    } catch (e: Exception) {
        JLog.e(TAG, "$base: can't put its save in the chosen format: $e"); false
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
                        val srm = srmBytes(saves, new)
                        // Another program saved after the cut-off: its files are the game's save now, ours goes to the backups.
                        if (srm.size == FzSaves.SRM_SIZE && savedSince(f, new, srm)) {
                            if (!aside(base, srm, SaveFormat.RetroArch) || !inner.delete(listOf(saves, new.name))) return false
                            onKept(base)
                        } else if (!finish(saves, base)) return false
                    }
                    f.both -> {
                        val a = srmBytes(saves, f.srm!!)
                        val b = joined(saves, f.parts)
                        val partsStay = if (a.contentEquals(b)) wanted(saves, base) == SaveFormat.Rmg else {
                            val win = partsWin(f.srm, f.parts, a, b)
                            if (!(if (win) aside(base, a, SaveFormat.RetroArch) else aside(base, b, SaveFormat.Rmg))) return false
                            JLog.w(TAG, "$base: a save in both formats; the ${if (win) "RMG" else "RetroArch"} one is used, the other is in the backups")
                            onKept(base)
                            win
                        }
                        val out = if (partsStay) listOf(f.srm) else f.parts.values.toList()
                        if (!out.all { inner.delete(listOf(saves, it.name)) }) return false
                    }
                    !f.any -> return true
                    (if (f.srm != null) SaveFormat.RetroArch else SaveFormat.Rmg) == wanted(saves, base) -> return true
                    else -> {
                        val srm = f.srm?.let { srmBytes(saves, it) } ?: joined(saves, f.parts)
                        // Another core's save of another size: only RetroArch's format holds it.
                        if (srm.size != FzSaves.SRM_SIZE) return true
                        // The files there now go to the backups first, then the new ones are written and read back.
                        if (!aside(base, srm, if (f.srm != null) SaveFormat.RetroArch else SaveFormat.Rmg)) return false
                        if (!FileCopy.createChecked(srm.inputStream(), inner, listOf(saves, base + SRM + NEW))) return false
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
                if (e.name.endsWith(SRM + NEW + FileCopy.PART_SUFFIX)) inner.delete(listOf(dir, e.name))
                if (!e.name.endsWith(SRM + NEW)) continue
                val base = e.name.removeSuffix(SRM + NEW)
                if (dir == saves) settle(base) else finish(dir, base)
            }
        }
    }

    /** Whether [base]'s save is whole in the wanted format and nowhere else. */
    fun settled(base: String): Boolean = find(saves, base).let { f ->
        f.new == null && !f.both && (if (f.srm != null) SaveFormat.RetroArch else SaveFormat.Rmg) == wanted(saves, base)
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
                return SaveFormatSpace(inner, format, { games }).let { path[0] == backups && !it.find(backups, name).any && it.publish(path, name, fresh = true) }
            }
        }
        return com.joeysretro.joey64.saves.SaveBackups.keepAside(view, base + SRM)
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
        private val LOCK = Any()
    }
}
