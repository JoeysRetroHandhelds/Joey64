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
    internal fun copyChecked(from: FileSpace, fromPath: List<String>, to: FileSpace, toPath: List<String>, expected: Long = 0L,
                             readBack: Boolean = wantsReadBack(toPath), named: ((SaveCheck.Sum) -> Unit)? = null): Boolean {
        val part = writePart(from, fromPath, to, toPath, expected, fresh = true) ?: return false
        return putNew(to, part, toPath, readBack, named)
    }

    /**
     * Puts a checked copy of [fromPath] in place of the file at [toPath]. The old file is
     * renamed aside first and removed only once the new one is in place; if that fails it's put
     * back. Used only after the user chose to replace that file. [expected] as in [copyChecked]. False, with both left as they
     * are, when either can't be told whole or a damaged save would replace a whole one ([SaveCheck.mayReplace]). [was]: what
     * the old file must still hold when it goes, as the caller has a copy of that and of nothing else.
     */
    internal fun replaceChecked(from: FileSpace, fromPath: List<String>, to: FileSpace, toPath: List<String>, expected: Long = 0L, was: SaveCheck.Sum? = null): Boolean {
        if (!to.exists(toPath)) return copyChecked(from, fromPath, to, toPath, expected)
        if (SaveCheck.isSave(toPath) && !SaveCheck.mayReplace(from, fromPath, to, toPath, expected)) return false
        val part = writePart(from, fromPath, to, toPath, expected, fresh = false) ?: return false
        return swapIn(to, part, toPath, was, known = true)
    }

    /**
     * Puts the rest of [input] (read to its end, left open: a zip entry) at [toPath], a new file or in place
     * of the one there, the same checked way: a restore or a folder copy cut off leaves the old file whole. A save that can't
     * be told, or a whole one this would replace with a damaged one, stays (false) ([swapIn]). [known]: the caller has looked
     * at the one there itself. [onlyNew]: asked last; true when there was none then, so one there now stays (false).
     */
    fun writeChecked(input: InputStream, to: FileSpace, toPath: List<String>, known: Boolean = false, onlyNew: () -> Boolean = { false },
                     stillGood: (() -> Boolean)? = null): Boolean {
        val part = writePartFrom(input, to, toPath) ?: return false
        // [stillGood]: asked once the copy is written and read back; false (its source changed while it was read) drops it.
        if (stillGood != null && !stillGood()) { to.delete(part.path); return false }
        if (!to.exists(toPath)) return putNew(to, part, toPath)
        if (onlyNew()) { to.delete(part.path); return false }
        return swapIn(to, part, toPath, known = known)
    }

    /**
     * Held by [swapIn]'s two renames and by [settleSwaps]: a new game's pull settling swaps could see the old screen's push
     * between its renames, take its ".joey64-old" for a crash's leftover and put the older save back (0.2.16 audit, low).
     * [SaveFormatSpace] takes the same one: each calls the other with it held.
     */
    internal val swapLock = Any()

    /**
     * Finishes [swapIn]s in [dir] that were cut off (the app killed between its renames): an old copy set aside whose file
     * has no copy under its own name goes back under it. With both there, the old one goes when the file is whole and comes
     * back when the file is damaged and the old one whole; when it can't be told both stay for the next time ([settle]).
     * A data folder move does the same (DataMover). Files that were put there together come first, all finished or all taken
     * back; of those that can't be, none is touched ([WholeFiles.settleGroups]). The number put back.
     */
    fun settleSwaps(space: FileSpace, dir: List<String>): Int = synchronized(swapLock) {
        var entries = space.list(dir).filter { !it.isDir }
        var held = emptySet<String>()
        if (entries.any { WholeFiles.isGroup(it.name) }) {
            held = WholeFiles.settleGroups(space, dir)
            entries = space.list(dir).filter { !it.isDir }
        }
        val names = entries.map { it.name }.toSet()
        var back = 0
        for (e in entries) {
            if (!e.name.endsWith(OLD_SUFFIX) || e.name in held) continue
            val real = e.name.removeSuffix(OLD_SUFFIX)
            if (real.isEmpty()) continue
            if (real in names) { if (settle(space, dir + real, dir + e.name) == Settled.OldBack) back++ }
            else if (space.rename(dir + e.name, real)) back++
        }
        back
    }

    private enum class Settled { OldGone, OldBack, BothDamaged, Both }

    /** The file at [path] and the [old] one a replace set aside, both there: which one stays. Files that aren't saves keep the new one. */
    private fun settle(space: FileSpace, path: List<String>, old: List<String>): Settled {
        val now = if (SaveCheck.isSave(path)) SaveCheck.look(space, path) else SaveCheck.Answer.Whole
        return when (now) {
            SaveCheck.Answer.Whole -> if (space.delete(old)) Settled.OldGone else Settled.Both
            SaveCheck.Answer.Unknown -> Settled.Both
            SaveCheck.Answer.Damaged -> when (SaveCheck.look(space, old)) {
                SaveCheck.Answer.Whole -> if (space.delete(path) && space.rename(old, path.last())) Settled.OldBack else Settled.Both
                SaveCheck.Answer.Damaged -> Settled.BothDamaged
                SaveCheck.Answer.Unknown -> Settled.Both
            }
        }
    }

    /**
     * Settles the old copy an earlier replace left beside [path], if there is one. True once nothing is aside, so a new copy
     * may go in; with both there damaged only a whole one ([good]) may. Held under [swapLock].
     */
    internal fun clearOld(space: FileSpace, path: List<String>, good: Boolean): Boolean {
        val old = sibling(path, OLD_SUFFIX)
        if (!space.exists(old)) return true
        return when (settle(space, path, old)) {
            Settled.OldGone -> true
            Settled.BothDamaged -> good && space.delete(old)
            else -> false
        }
    }

    /**
     * For [WholeFile]: [bytes] as a new file at [path] ([was] null; never over one there), or in place of the file there while
     * that still holds [was]. The temporary file has a name of its own, so two callers never share or remove one.
     */
    internal fun putBytes(space: FileSpace, path: List<String>, bytes: ByteArray, was: SaveCheck.Sum?): Boolean {
        val own = sibling(path, ".${java.util.UUID.randomUUID().toString().take(8)}$PART_SUFFIX")
        return noted(space, own) {
            val part = writePartFrom(bytes.inputStream(), space, path, bytes.size.toLong(), own) ?: return@noted false
            space.invalidateListing(path.dropLast(1))
            if (space.exists(path) != (was != null)) { space.delete(part.path); return@noted false }
            if (was == null) putNew(space, part, path, readBack = true) else swapIn(space, part, path, was)
        }
    }

    /**
     * For Save sync: the file [from], which holds [what], as a new file at [path] ([was] null; never over one there), or in
     * place of the file there while that still holds [was]. False with the one there as it was.
     */
    internal fun putFile(space: FileSpace, path: List<String>, from: java.io.File, what: SaveCheck.Sum, was: SaveCheck.Sum?): Boolean {
        val own = sibling(path, ".${java.util.UUID.randomUUID().toString().take(8)}$PART_SUFFIX")
        return noted(space, own) {
            val part = from.inputStream().use { writePartFrom(it, space, path, what.length, own) } ?: return@noted false
            if (part.sum != what) { space.delete(part.path); return@noted false }
            space.invalidateListing(path.dropLast(1))
            if (space.exists(path) != (was != null)) { space.delete(part.path); return@noted false }
            if (was == null) putNew(space, part, path, readBack = true) else swapIn(space, part, path, was)
        }
    }

    /** [write] with its temporary file [part] noted, until that isn't there any more. */
    private inline fun noted(space: FileSpace, part: List<String>, write: () -> Boolean): Boolean {
        PartNotes.begin(part)
        val done = write()
        if (done || !space.exists(part)) PartNotes.end(part)
        return done
    }

    /** For [WholeFile]: removes the file at [path] while it still holds [was]. */
    internal fun deleteStill(space: FileSpace, path: List<String>, was: SaveCheck.Sum): Boolean = synchronized(swapLock) {
        val old = sibling(path, OLD_SUFFIX)
        if (!space.exists(path) || space.exists(old) && settle(space, path, old) != Settled.OldGone) return@synchronized false
        if (!space.rename(path, old.last())) return@synchronized false
        if (SaveCheck.readBack(space, old, was) == SaveCheck.Answer.Whole && space.delete(old)) return@synchronized true
        space.rename(old, path.last())
        false
    }

    /** A checked temporary copy, and what it holds. */
    private class Part(val path: List<String>, val sum: SaveCheck.Sum)

    /** Whether a new file at [path] is read back under its name: saves and save states, the ones a player can't get again. */
    private fun wantsReadBack(path: List<String>) = SaveCheck.isSave(path)

    /**
     * The checked copy [part] under its name, where there is no file yet. [readBack]: read again there ([SaveCheck.readBack]);
     * a damaged one goes, one that can't be told stays there, not counted.
     */
    private fun putNew(to: FileSpace, part: Part, toPath: List<String>, readBack: Boolean = wantsReadBack(toPath), named: ((SaveCheck.Sum) -> Unit)? = null): Boolean {
        if (!to.rename(part.path, toPath.last())) { to.delete(part.path); return false }
        named?.invoke(part.sum)
        val there = if (readBack) SaveCheck.readBack(to, toPath, part.sum) else SaveCheck.Answer.Whole
        if (there == SaveCheck.Answer.Damaged) to.delete(toPath)
        return there == SaveCheck.Answer.Whole
    }

    /**
     * The checked copy [part] in place of the file at [toPath]: the old one aside first, put back if that fails or if the new
     * one is damaged under its name ([SaveCheck.readBack]). When that can't be told both stay, for the next [settle]. [was]:
     * what the old one must still hold; looked at once it's aside, so nothing can write to it between the look and the swap.
     * Without it, and unless the caller has looked ([known]), a save there that can't be told stays, and a whole one isn't
     * replaced by one of a length no save has.
     */
    private fun swapIn(to: FileSpace, part: Part, toPath: List<String>, was: SaveCheck.Sum? = null, known: Boolean = false): Boolean = synchronized(swapLock) {
        val old = sibling(toPath, OLD_SUFFIX)
        val good = SaveCheck.possible(toPath, part.sum.length)
        // A space with a step of its own asks the same of the save there, and reads its files back itself.
        to.replace(part.path, toPath.last()) { there ->
            if (was != null || there == null) there?.let { SaveCheck.Sum.of(it) } == was
            else known || good || !SaveCheck.isSave(toPath) || !SaveCheck.possible(toPath, there.size.toLong())
        }?.let { done -> if (!done) to.delete(part.path); return@synchronized done }
        if (!clearOld(to, toPath, good)) { to.delete(part.path); return@synchronized false }
        if (!known && was == null && SaveCheck.isSave(toPath)) {
            val there = SaveCheck.look(to, toPath)
            if (there == SaveCheck.Answer.Unknown || there == SaveCheck.Answer.Whole && !good) { to.delete(part.path); return@synchronized false }
        }
        if (!to.rename(toPath, old.last())) { to.delete(part.path); return@synchronized false }
        if (was != null && SaveCheck.readBack(to, old, was) != SaveCheck.Answer.Whole) {
            to.rename(old, toPath.last())
            to.delete(part.path)
            return@synchronized false
        }
        if (!to.rename(part.path, toPath.last())) {
            to.rename(old, toPath.last())
            to.delete(part.path)
            return@synchronized false
        }
        when (SaveCheck.readBack(to, toPath, part.sum)) {
            SaveCheck.Answer.Whole -> { to.delete(old); true }
            SaveCheck.Answer.Damaged -> { if (to.delete(toPath)) to.rename(old, toPath.last()); false }
            SaveCheck.Answer.Unknown -> false
        }
    }

    /** [fresh]: nothing is at [toPath] yet, so a source that can't be told whole may go there when it still can be one. */
    private fun writePart(from: FileSpace, fromPath: List<String>, to: FileSpace, toPath: List<String>, expected: Long, fresh: Boolean): Part? {
        return try {
            val listed = from.entry(fromPath)?.size ?: 0L
            // It changed since the caller's listing.
            if (expected > 0 && listed > 0 && listed != expected) return null
            val size = maxOf(expected, listed)
            val part = from.openRead(fromPath)?.use { writePartFrom(it, to, toPath, size) } ?: return null
            val good = SaveCheck.judge(from, fromPath, part.sum, toPath, expected) != SaveCheck.Answer.Unknown ||
                fresh && SaveCheck.plausible(from, fromPath, part.sum, toPath, expected)
            if (good) part else { to.delete(part.path); null }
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

    /** Whether [a]'s file was read to its end and [b]'s holds the same: enough to remove [a]'s ([SaveCheck.judge] isn't Unknown). */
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
                SaveCheck.judge(a, pathA, read, pathB) != SaveCheck.Answer.Unknown
            }
        }
    }

    /**
     * Whether both files hold the same, null when that can't be told: one can't be read, or ends where the other goes on (or
     * both end) and no size says it's all there is.
     */
    fun compare(a: FileSpace, pathA: List<String>, b: FileSpace, pathB: List<String>): Boolean? = try {
        a.openRead(pathA)?.use { x -> b.openRead(pathB)?.use { y ->
            val ba = ByteArray(64 * 1024)
            val bb = ByteArray(64 * 1024)
            var count = 0L
            var same: Boolean? = null
            while (true) {
                val na = x.readNBytesCompat(ba)
                val nb = y.readNBytesCompat(bb)
                val n = minOf(na, nb)
                if ((0 until n).any { ba[it] != bb[it] }) { same = false; break }
                count += n
                if (na != nb) {
                    if ((if (na < nb) SaveCheck.hasLength(a, pathA, count) else SaveCheck.hasLength(b, pathB, count)) == true) same = false
                    break
                }
                if (n < ba.size) {
                    if (SaveCheck.hasLength(a, pathA, count) != false && SaveCheck.hasLength(b, pathB, count) != false) same = true
                    break
                }
            }
            same
        } }
    } catch (_: Exception) { null }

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
