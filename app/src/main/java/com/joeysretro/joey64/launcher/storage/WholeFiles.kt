package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.JLog
import java.io.IOException

/**
 * Small files (saves) read, replaced and removed so that no other copy of them is ever lost: a file is only read whole or not
 * at all, one that is there goes only while it is still the one that was read, and only after what comes in its place has been
 * read back under its own name.
 */
internal object WholeFiles {
    private const val TAG = "Joey64Storage"
    /** Larger than any save there is. */
    const val MAX = 16 shl 20

    /** A file as it was read: what the folder listed for it, and every byte. */
    class Whole(val path: List<String>, val entry: SpaceEntry, val bytes: ByteArray)

    /** [bytes] for [path]. [was]: the file they replace; null: there must be none. [part]: a file beside it that holds them already. */
    class Put(val path: List<String>, val bytes: ByteArray, val was: Whole?, val part: List<String>? = null)

    /**
     * Reads [path] to its end. A length the folder knows must be exact; one it doesn't know (0) is read twice and must be one
     * [fits] takes, since a provider can stop short the same way every time. The folder must list the same file afterwards.
     */
    fun read(space: FileSpace, path: List<String>, max: Int = MAX, fits: (Int) -> Boolean = { true }): Whole {
        val e = space.entry(path)?.takeIf { !it.isDir } ?: throw IOException("${path.last()} isn't there")
        return read(space, path, e, max, fits)
    }

    fun read(space: FileSpace, path: List<String>, e: SpaceEntry, max: Int = MAX, fits: (Int) -> Boolean = { true }): Whole {
        val b = bytes(space, path, max)
        if (e.size > 0) { if (b.size.toLong() != e.size) throw IOException("incomplete read of ${path.last()}") }
        else if (b.isNotEmpty() && (!fits(b.size) || !b.contentEquals(bytes(space, path, max)))) throw IOException("can't tell whether ${path.last()} was read whole")
        val now = space.entry(path)
        if (now == null || now.size != e.size || now.modified != e.modified) throw IOException("${path.last()} changed while it was read")
        return Whole(path, e, b)
    }

    private fun bytes(space: FileSpace, path: List<String>, max: Int): ByteArray {
        val input = space.openRead(path) ?: throw IOException("can't open ${path.last()}")
        return input.use { i ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                if (n == 0) throw IOException("stalled file read")
                if (n > max - out.size()) throw IOException("${path.last()} is larger than a save")
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
    }

    private fun holds(space: FileSpace, path: List<String>, b: ByteArray) =
        try { bytes(space, path, maxOf(b.size, 1)).contentEquals(b) } catch (_: IOException) { false }

    /** Whether [w]'s file is still the one that was read: size, time and every byte. */
    fun still(space: FileSpace, w: Whole): Boolean {
        space.invalidateListing(w.path.dropLast(1))
        val e = space.entry(w.path) ?: return false
        return !e.isDir && e.size == w.entry.size && e.modified == w.entry.modified && holds(space, w.path, w.bytes)
    }

    /**
     * Deletes the file of [w] if it is still the one that was read. It is renamed aside and read once more first: whatever
     * another program writes under its name from then on is a file of its own.
     */
    fun remove(space: FileSpace, w: Whole): Boolean {
        if (!still(space, w)) return false
        val old = free(space, w.path, FileCopy.OLD_SUFFIX)
        if (!space.rename(w.path, old.last())) return false
        if (holds(space, old, w.bytes) && space.delete(old)) return true
        if (absent(space, w.path)) space.rename(old, w.path.last())
        return false
    }

    private fun absent(space: FileSpace, path: List<String>): Boolean {
        space.invalidateListing(path.dropLast(1))
        return space.entry(path) == null && !space.exists(path)
    }

    /** [path] with [suffix], numbered when a file has that name: one that is there may not be ours. */
    private fun free(space: FileSpace, path: List<String>, suffix: String): List<String> {
        for (n in 1..99) (path.dropLast(1) + (path.last() + suffix + if (n == 1) "" else "-$n")).let { if (absent(space, it)) return it }
        throw IOException("no free name beside ${path.last()}")
    }

    /**
     * All of [files], or none: each is written beside its place and read back first, then the files they replace are renamed
     * aside, and those go only once every new one has been read back under its own name. On any failure the files that were
     * there are put back and only what this call wrote is removed.
     */
    fun put(space: FileSpace, files: List<Put>): Boolean {
        val parts = ArrayList<List<String>>()
        val aside = ArrayList<Pair<List<String>, Whole>>()
        val placed = ArrayList<Put>()
        fun must(ok: Boolean, why: () -> String) { if (!ok) throw IOException(why()) }
        try {
            for (f in files) {
                val part = f.part ?: free(space, f.path, FileCopy.PART_SUFFIX)
                parts += part
                if (f.part == null) space.openWrite(part).use { it.write(f.bytes) }
                must(holds(space, part, f.bytes)) { "${part.last()} doesn't read back" }
            }
            for (f in files) must(if (f.was == null) absent(space, f.path) else still(space, f.was)) { "${f.path.last()} isn't as it was" }
            for (f in files) {
                val was = f.was ?: continue
                val old = free(space, f.path, FileCopy.OLD_SUFFIX)
                must(space.rename(f.path, old.last())) { "can't set ${f.path.last()} aside" }
                aside += old to was
            }
            for ((i, f) in files.withIndex()) {
                must(absent(space, f.path)) { "${f.path.last()} was written by something else" }
                must(space.rename(parts[i], f.path.last())) { "can't put ${f.path.last()} in place" }
                placed += f
            }
            space.invalidateListing(files.firstOrNull()?.path?.dropLast(1).orEmpty())
            for (f in files) must(holds(space, f.path, f.bytes)) { "${f.path.last()} doesn't read back" }
            for ((old, was) in aside) must(holds(space, old, was.bytes)) { "${was.path.last()} changed while it was replaced" }
        } catch (e: Exception) {
            JLog.w(TAG, "not written: $e")
            runCatching { back(space, parts, aside, placed) }.onFailure { JLog.e(TAG, "can't put everything back: $it") }
            return false
        }
        for ((old, _) in aside) if (!space.delete(old)) JLog.w(TAG, "${old.last()} stays")
        return true
    }

    private fun back(space: FileSpace, parts: List<List<String>>, aside: List<Pair<List<String>, Whole>>, placed: List<Put>) {
        for (f in placed) {
            val now = try { bytes(space, f.path, MAX) } catch (_: IOException) { null }
            // As long as ours but not ours: another program has saved there since, and that stays.
            if (now != null && now.size == f.bytes.size && !now.contentEquals(f.bytes)) JLog.w(TAG, "${f.path.last()} was written by something else and stays")
            else space.delete(f.path)
        }
        for ((old, was) in aside) if (absent(space, was.path)) space.rename(old, was.path.last())
        for (p in parts) if (!absent(space, p)) space.delete(p)
    }

    /** Puts back what a cut-off [put] left renamed aside in [dir]: only where no file has the name again. [mine]: the names looked after. */
    fun restore(space: FileSpace, dir: List<String>, mine: (String) -> Boolean) {
        for (e in space.list(dir)) {
            val name = ASIDE.matchEntire(e.name)?.groupValues?.get(1) ?: continue
            if (!e.isDir && mine(name) && absent(space, dir + name)) space.rename(dir + e.name, name)
        }
    }

    private val ASIDE = Regex("(.+)" + Regex.escape(FileCopy.OLD_SUFFIX) + """(-\d+)?""")
}
