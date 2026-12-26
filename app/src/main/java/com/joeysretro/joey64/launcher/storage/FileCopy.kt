package com.joeysretro.joey64.launcher.storage

import java.io.InputStream
import java.io.OutputStream

/**
 * Copies between [FileSpace]s that never leave a broken file behind (DataMover, RetroArch
 * import). The copy is written under a temporary name, read back and checked against the
 * source's CRC-32 and length (taken while copying, so the source is read once), and only then
 * renamed into place. Cut off at any point (app killed, card pulled), the target
 * has either its old file or the new one, whole, plus at most a temporary file the next run
 * clears.
 */
object FileCopy {
    const val PART_SUFFIX = ".joey64-part"
    const val OLD_SUFFIX = ".joey64-old"

    /**
     * Copies [fromPath] to [toPath], which must not exist yet. False (and nothing left behind) when it couldn't.
     * [expected]: the size the caller's own listing had for it, which the copy must still have; 0 when it had none.
     * [readBack]: read again under its name ([putNew]); a caller that compares the two itself can leave it out.
     */
    fun copyChecked(from: FileSpace, fromPath: List<String>, to: FileSpace, toPath: List<String>, expected: Long = 0L,
                    readBack: Boolean = wantsReadBack(toPath)): Boolean {
        val part = writePart(from, fromPath, to, toPath, expected) ?: return false
        return putNew(to, part, toPath, readBack)
    }

    /**
     * Puts a checked copy of [fromPath] in place of the file at [toPath]. The old file is
     * renamed aside first and removed only once the new one is in place; if that fails it's put
     * back. Used only after the user chose to replace that file. [expected] as in [copyChecked].
     */
    fun replaceChecked(from: FileSpace, fromPath: List<String>, to: FileSpace, toPath: List<String>, expected: Long = 0L): Boolean {
        if (!to.exists(toPath)) return copyChecked(from, fromPath, to, toPath, expected)
        val part = writePart(from, fromPath, to, toPath, expected) ?: return false
        return swapIn(to, part, toPath)
    }

    /**
     * Puts the rest of [input] (read to its end, left open: a zip entry) at [toPath], a new file or in place
     * of the one there, the same checked way: a restore or a folder copy cut off leaves the old file whole.
     */
    fun writeChecked(input: InputStream, to: FileSpace, toPath: List<String>, stillGood: (() -> Boolean)? = null): Boolean {
        val part = writePartFrom(input, to, toPath) ?: return false
        // [stillGood]: asked once the copy is written and read back; false (its source changed while it was read) drops it.
        if (stillGood != null && !stillGood()) { to.delete(part.path); return false }
        if (!to.exists(toPath)) return putNew(to, part, toPath)
        return swapIn(to, part, toPath)
    }

    /**
     * Finishes [swapIn]s in [dir] that were cut off (the app killed between its renames): an old copy set aside whose file
     * has no copy under its own name goes back under it; one whose file is there is junk (the swap was whole). The same
     * rule as a data folder move (DataMover). The number put back.
     */
    /**
     * Held by [swapIn]'s two renames and by [settleSwaps]: a new game's pull settling swaps could see the old screen's push
     * between its renames, take its ".joey64-old" for a crash's leftover and put the older save back (0.2.16 audit, low).
     */
    private val swapLock = Any()

    fun settleSwaps(space: FileSpace, dir: List<String>): Int = synchronized(swapLock) {
        val entries = space.list(dir).filter { !it.isDir }
        val names = entries.map { it.name }.toSet()
        var back = 0
        for (e in entries) {
            if (!e.name.endsWith(OLD_SUFFIX)) continue
            val real = e.name.removeSuffix(OLD_SUFFIX)
            if (real.isEmpty()) continue
            if (real in names && !damagedSwap(space, dir + real, dir + e.name)) space.delete(dir + e.name)
            else if ((real !in names || space.delete(dir + real)) && space.rename(dir + e.name, real)) back++
        }
        back
    }

    /** A save a replace put in place damaged, cut off before that was seen: the [old] one set aside is the good one. */
    private fun damagedSwap(space: FileSpace, path: List<String>, old: List<String>) =
        SaveCheck.isSave(path) && !SaveCheck.looksWhole(space, path) && SaveCheck.looksWhole(space, old)

    /**
     * For [WholeFile]: [bytes] as a new file at [path] ([was] null; never over one there), or in place of the file there while
     * that still holds [was]. The temporary file has a name of its own, so two callers never share or remove one.
     */
    internal fun putBytes(space: FileSpace, path: List<String>, bytes: ByteArray, was: SaveCheck.Sum?): Boolean {
        val own = sibling(path, ".${java.util.UUID.randomUUID().toString().take(8)}$PART_SUFFIX")
        val part = writePartFrom(bytes.inputStream(), space, path, bytes.size.toLong(), own) ?: return false
        space.invalidateListing(path.dropLast(1))
        if (space.exists(path) != (was != null)) { space.delete(part.path); return false }
        return if (was == null) putNew(space, part, path, readBack = true) else swapIn(space, part, path, was)
    }

    /** For [WholeFile]: removes the file at [path] while it still holds [was]. */
    internal fun deleteStill(space: FileSpace, path: List<String>, was: SaveCheck.Sum): Boolean = synchronized(swapLock) {
        val old = sibling(path, OLD_SUFFIX)
        if (!space.exists(path)) return@synchronized false
        space.delete(old)
        if (!space.rename(path, old.last())) return@synchronized false
        if (SaveCheck.arrived(space, old, was) && space.delete(old)) return@synchronized true
        space.rename(old, path.last())
        false
    }

    /** A checked temporary copy, and what it holds. */
    private class Part(val path: List<String>, val sum: SaveCheck.Sum)

    /** Whether a new file at [path] is read back under its name: saves and save states, the ones a player can't get again. */
    private fun wantsReadBack(path: List<String>) = SaveCheck.isSave(path) || path.firstOrNull() == DataKind.States.dir

    /** The checked copy [part] under its name, where there is no file yet. [readBack]: read again there ([SaveCheck.arrived]). */
    private fun putNew(to: FileSpace, part: Part, toPath: List<String>, readBack: Boolean = wantsReadBack(toPath)): Boolean {
        if (!to.rename(part.path, toPath.last())) { to.delete(part.path); return false }
        if (!readBack || SaveCheck.arrived(to, toPath, part.sum)) return true
        to.delete(toPath)
        return false
    }

    /**
     * The checked copy [part] in place of the file at [toPath]: the old one aside first, put back if that fails or if the new
     * one doesn't read back whole under its name ([SaveCheck.arrived]). [was]: what the old one must still hold; looked at
     * once it's aside, so nothing can write to it between the look and the swap.
     */
    private fun swapIn(to: FileSpace, part: Part, toPath: List<String>, was: SaveCheck.Sum? = null): Boolean = synchronized(swapLock) {
        val old = sibling(toPath, OLD_SUFFIX)
        // One an earlier replace left: junk, unless that replace left a damaged save.
        if (SaveCheck.isSave(toPath) && to.exists(old) && damagedSwap(to, toPath, old)) {
            to.delete(part.path)
            if (to.delete(toPath)) to.rename(old, toPath.last())
            return@synchronized false
        }
        to.delete(old)
        if (!to.rename(toPath, old.last())) { to.delete(part.path); return@synchronized false }
        if (was != null && !SaveCheck.arrived(to, old, was)) {
            to.rename(old, toPath.last())
            to.delete(part.path)
            return@synchronized false
        }
        if (!to.rename(part.path, toPath.last())) {
            to.rename(old, toPath.last())
            to.delete(part.path)
            return@synchronized false
        }
        if (!SaveCheck.arrived(to, toPath, part.sum)) {
            if (to.delete(toPath)) to.rename(old, toPath.last())
            return@synchronized false
        }
        to.delete(old)
        true
    }

    private fun writePart(from: FileSpace, fromPath: List<String>, to: FileSpace, toPath: List<String>, expected: Long): Part? {
        return try {
            val listed = from.entry(fromPath)?.size ?: 0L
            // It changed since the caller's listing.
            if (expected > 0 && listed > 0 && listed != expected) return null
            val size = maxOf(expected, listed)
            val part = from.openRead(fromPath)?.use { writePartFrom(it, to, toPath, size) } ?: return null
            val whole = try { SaveCheck.whole(from, fromPath, part.sum, toPath, expected) } catch (_: Exception) { false }
            if (whole) part else { to.delete(part.path); null }
        } catch (_: Exception) { null }
    }

    /**
     * [input] written to [toPath] only when no file is there (checked after the write, on a fresh listing): never replaces
     * one, so a stale listing can't put this copy over another device's. False when written nowhere.
     */
    fun createChecked(input: InputStream, to: FileSpace, toPath: List<String>): Boolean =
        createChecked(input, to, toPath, 0L)

    /** Check the independent source length before publishing, even if two truncated reads agree. */
    internal fun createChecked(input: InputStream, to: FileSpace, toPath: List<String>, expectedSize: Long): Boolean {
        val part = writePartFrom(input, to, toPath, expectedSize) ?: return false
        if (!to.exists(toPath)) return putNew(to, part, toPath)
        to.delete(part.path); return false
    }

    private fun writePartFrom(i: InputStream, to: FileSpace, toPath: List<String>, expectedSize: Long = 0L,
                              part: List<String> = sibling(toPath, PART_SUFFIX)): Part? {
        return try {
            to.delete(part)
            val crc = java.util.zip.CRC32()
            var length = 0L
            run {
                to.openWrite(part).use { o ->
                    val buf = ByteArray(BUFFER)
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        if (n == 0) throw java.io.IOException("stalled file read")
                        if (expectedSize > 0 && n > expectedSize - length) throw java.io.IOException("source grew")
                        crc.update(buf, 0, n)
                        o.write(buf, 0, n)
                        length += n
                    }
                }
            }
            if ((expectedSize > 0 && length != expectedSize) || !matches(to, part, crc.value, length)) {
                to.delete(part)
                return null
            }
            Part(part, SaveCheck.Sum(length, crc.value))
        } catch (e: Exception) {
            runCatching { to.delete(part) }
            null
        }
    }

    /** True when the file at [path] has [length] bytes with CRC-32 [crc]: the copy reads back whole. */
    private fun matches(space: FileSpace, path: List<String>, crc: Long, length: Long): Boolean {
        val input = space.openRead(path) ?: return false
        val check = java.util.zip.CRC32()
        var n = 0L
        input.use { i ->
            val buf = ByteArray(BUFFER)
            while (true) {
                val r = i.read(buf)
                if (r < 0) break
                if (r == 0) throw java.io.IOException("stalled file read")
                check.update(buf, 0, r)
                n += r
            }
        }
        return n == length && check.value == crc
    }

    private const val BUFFER = 256 * 1024

    private fun sibling(path: List<String>, suffix: String) = path.dropLast(1) + (path.last() + suffix)

    fun sameContent(a: FileSpace, pathA: List<String>, b: FileSpace, pathB: List<String>): Boolean {
        val source = a.openRead(pathA) ?: return false
        return source.use { x ->
            val target = b.openRead(pathB) ?: return false
            target.use { y ->
                // Matching prefixes are not proof when either provider stopped early.
                val sizeA = a.entry(pathA)?.size ?: 0L
                val sizeB = b.entry(pathB)?.size ?: 0L
                if (sizeA > 0 && sizeB > 0 && sizeA != sizeB) return false
                // Nor are two reads of a save that ended at the same place: [a] is the one the caller may remove.
                val read = streamsEqual(x, y, maxOf(sizeA, sizeB)) ?: return false
                SaveCheck.whole(a, pathA, read, pathB)
            }
        }
    }

    /** What both hold, or null when they differ or don't have [expectedSize] bytes. */
    private fun streamsEqual(a: InputStream, b: InputStream, expectedSize: Long): SaveCheck.Sum? {
        var count = 0L
        val crc = java.util.zip.CRC32()
        val ba = ByteArray(64 * 1024)
        val bb = ByteArray(64 * 1024)
        while (true) {
            val na = a.readNBytesCompat(ba)
            val nb = b.readNBytesCompat(bb)
            if (na != nb) return null
            if (na == 0) return if (expectedSize <= 0 || count == expectedSize) SaveCheck.Sum(count, crc.value) else null
            count += na
            for (i in 0 until na) if (ba[i] != bb[i]) return null
            crc.update(ba, 0, na)
        }
    }

    /** Fills [buf] unless the stream ends first (InputStream.readNBytes is API 33). */
    fun InputStream.readNBytesCompat(buf: ByteArray, off: Int = 0, len: Int = buf.size - off): Int {
        var n = 0
        while (n < len) {
            val r = read(buf, off + n, len - n)
            if (r < 0) break
            if (r == 0) throw java.io.IOException("stalled file read")
            n += r
        }
        return n
    }
}

/**
 * Another app's folder (RetroArch's), seen read-only: Joey64 reads and copies from it and the
 * type makes any write, rename or delete fail, so a mistake can't touch the other app's files.
 */
class ReadOnlySpace(private val inner: FileSpace) : FileSpace by inner {
    override fun openWrite(path: List<String>): OutputStream = throw UnsupportedOperationException("read-only: ${path.joinToString("/")}")
    override fun rename(path: List<String>, newName: String): Boolean = throw UnsupportedOperationException("read-only: ${path.joinToString("/")}")
    override fun delete(path: List<String>): Boolean = throw UnsupportedOperationException("read-only: ${path.joinToString("/")}")
    override fun openFd(path: List<String>, mode: String) =
        if (mode == "r") inner.openFd(path, mode) else throw UnsupportedOperationException("read-only: ${path.joinToString("/")}")
}
