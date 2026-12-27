package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.controls.GameBoyFiles
import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.saves.DiskZip
import java.io.InputStream
import java.util.zip.CRC32

/**
 * What is known about a save file. Every place that copies, replaces, renames or removes an in-game save asks here, so there
 * is one rule. The check has three answers:
 *
 *  - [Answer.Whole]: read to its end, and of a length a save of its kind can have.
 *  - [Answer.Damaged]: read to its end too, and of a length no such save has. Its bytes are known, so a copy of it is exact.
 *  - [Answer.Unknown]: it can't be told. The read failed, gave nothing or ended somewhere else than the size says, or the
 *    storage gives no size and the kind has more than one possible length.
 *
 * "To its end" needs a size: from the storage's listing, from the caller's own scan, or from the open file. A document
 * provider can give none of them and end a read early without an error, at the same place every time, so reading twice proves
 * nothing. Without a size only a kind with a single possible length, or an archive that checks itself, can be told.
 *
 * On Unknown nothing is removed and nothing is replaced: not the file, not the old copy beside it. Both stay and it's looked at
 * again next time. A whole save is never replaced by a damaged one ([mayReplace]). The only files removed without asking are
 * temporary copies a call made itself, while what they were made from is still in place.
 */
internal object SaveCheck {
    /** What a full read gave. */
    data class Sum(val length: Long, val crc: Long) {
        companion object {
            fun of(bytes: ByteArray) = Sum(bytes.size.toLong(), CRC32().apply { update(bytes) }.value)
        }
    }

    enum class Answer { Whole, Damaged, Unknown }

    /** The kinds of save by their names, each with the lengths it can have. */
    private enum class Kind(val single: Boolean = false, val fits: (Long) -> Boolean) {
        Srm(single = true, { it == FzSaves.SRM_SIZE.toLong() }),
        Eeprom(fits = { it == 512L || it == 2048L }),
        /** 256 Kbit, and the bigger ones of a few games and hacks (Dezaemon 3D has three banks). */
        Sram(fits = { it in 32768L..131072L && it % 32768L == 0L }),
        Flash(single = true, { it == 131072L }),
        /** Controller Paks: one, all four, or one with more banks (62 at most). */
        Paks(fits = { it in 32768L..62 * 32768L && it % 32768L == 0L }),
        /** Cartridge RAM (or an MBC2's or MBC7's own), with the clock and registers some emulators put after it. */
        GameBoy(fits = { n -> GAME_BOY_RAM.any { n - it in 0L..256L } }),
        /** A whole 64DD disk, in either dump's layout. */
        Ndd(fits = { it == 0x3DEC800L || it == 0x435B0C0L }),
        D64(fits = { it in (1L shl 20)..(80L shl 20) }),
        /** A disk save's backup: what it holds is checked instead ([DiskZip.whole]). */
        Zip(fits = { it > 22L }),
        /** Anything else kept with the saves and states: no length says it's damaged but none at all. */
        Other(fits = { it > 0L }),
    }

    private val GAME_BOY_RAM = longArrayOf(256, 512, 2048, 8192, 32768, 65536, 131072)

    /** The file a temporary copy or an old one set aside belongs to ([FileCopy]; a temporary copy's name can hold 8 hex digits of its own). */
    fun realName(name: String): String =
        if (name.endsWith(FileCopy.PART_SUFFIX)) name.removeSuffix(FileCopy.PART_SUFFIX).replace(OWN_PART, "")
        else name.removeSuffix(FileCopy.OLD_SUFFIX)
    private val OWN_PART = Regex("\\.[0-9a-f]{8}$")

    /** [path] is where the save is kept, or goes, in a data folder: `saves/...` or `backups/...`. */
    private fun kindOf(path: List<String>): Kind? {
        val dir = path.firstOrNull()
        if (path.size < 2) return null
        val name = realName(path.last()).removeSuffix(SaveFormatSpace.NEW)
        if (dir == DataKind.States.dir) return if (name == DataKind.NO_MEDIA) null else Kind.Other
        if (dir != DataKind.Saves.dir && dir != DataKind.Backups.dir) return null
        return when {
            name.endsWith(".gb.sav") -> Kind.GameBoy
            name.endsWith(".srm") -> if (path.size == 3 && path[1] == GameBoyFiles.COPY_DIR ||
                dir == DataKind.Backups.dir && " (Transfer Pak) " in name) Kind.GameBoy else Kind.Srm
            name.endsWith(".ndd.disk_save") -> Kind.Ndd
            name.endsWith(".d64.disk_save") -> Kind.D64
            name.endsWith(".disk_save.zip") -> Kind.Zip
            name.endsWith(".eep") -> Kind.Eeprom
            name.endsWith(".sra") -> Kind.Sram
            name.endsWith(".fla") -> Kind.Flash
            name.endsWith(".mpk") -> Kind.Paks
            name == DataKind.NO_MEDIA -> null
            else -> Kind.Other
        }
    }

    fun isSave(path: List<String>): Boolean = kindOf(path) != null

    /** Whether a save kept at [path] can have [length] bytes. True for a file of no known kind. */
    fun possible(path: List<String>, length: Long): Boolean = kindOf(path)?.let { it == Kind.Other || it.fits(length) } ?: true

    /** No save is longer (a 64DD disk is the longest): a stream that never ends is stopped there. */
    private const val MOST = 80L shl 20

    /** Reads [input] to its end (left open); an IOException past [most] bytes. */
    fun sum(input: InputStream, most: Long = MOST): Sum {
        val crc = CRC32()
        val buf = ByteArray(256 * 1024)
        var n = 0L
        while (true) {
            val r = input.read(buf)
            if (r < 0) return Sum(n, crc.value)
            if (r == 0) throw java.io.IOException("stalled file read")
            crc.update(buf, 0, r)
            n += r
            if (n > most) throw java.io.IOException("longer than it can be")
        }
    }

    /** [path]'s size as the storage gives it, by its listing or by the open file; null when it gives none. */
    private fun sizeOf(space: FileSpace, path: List<String>): Long? {
        val listed = space.entry(path)?.size ?: 0L
        // Joey64's own storage gives the real size, 0 included.
        if (listed > 0 || space is DirSpace) return listed
        val own = try { space.openFd(path, "r")?.use { it.statSize } } catch (_: Exception) { null }
        return own?.takeIf { it > 0 }
    }

    /** Whether [path] has [length] bytes by the size the storage gives; null when it gives none. */
    fun hasLength(space: FileSpace, path: List<String>, length: Long): Boolean? =
        try { sizeOf(space, path)?.let { it == length } } catch (_: Exception) { null }

    /** Whether [path] can be read and holds something, and all of it when the storage gives a size. */
    fun readable(space: FileSpace, path: List<String>): Boolean = try {
        space.openRead(path)?.use { sum(it) }?.let { it.length > 0 && hasLength(space, path, it.length) != false } == true
    } catch (_: Exception) { false }

    /** Whether the file at [path] is known to hold nothing: the open file's own size is 0 (a stream has none), and a read ends at once. */
    fun empty(space: FileSpace, path: List<String>): Boolean = try {
        (if (space.raw() is DirSpace) space.entry(path)?.size == 0L else space.openFd(path, "r")?.use { it.statSize } == 0L) &&
            space.openRead(path)?.use { it.read() } == -1
    } catch (_: Exception) { false }

    private fun answer(kind: Kind?, length: Long) = if (kind == null || kind.fits(length)) Answer.Whole else Answer.Damaged

    /**
     * What [read], just read from [path] in [space], says about that file; null when the read gave nothing. [kept]: where the
     * save goes when [path] is in another program's folder, for what kind it is. [known]: its size in the caller's own
     * listing, 0 without one. Read once more only when there's no size.
     */
    fun judge(space: FileSpace, path: List<String>, read: Sum?, kept: List<String> = path, known: Long = 0L): Answer {
        if (read == null) return Answer.Unknown
        val kind = kindOf(kept)
        val size = try { sizeOf(space, path) } catch (_: Exception) { null }
        // The scan's and today's size differ: it changed, or one of them is wrong.
        if (known > 0 && size != null && size != known) return Answer.Unknown
        val end = size ?: known.takeIf { it > 0 }
        if (end != null) return if (read.length == end) answer(kind, read.length) else Answer.Unknown
        if (kind == null || !kind.fits(read.length)) return Answer.Unknown
        val proof = kind.single && again(space, path, read) ||
            kind == Kind.Zip && try { space.openRead(path)?.use { DiskZip.whole(it) } == true } catch (_: Exception) { false }
        return if (proof) Answer.Whole else Answer.Unknown
    }

    /** [judge] on a fresh listing and a full read of the file at [path]. Unknown when it can't be read. */
    fun look(space: FileSpace, path: List<String>): Answer = try {
        space.invalidateListing(path.dropLast(1))
        judge(space, path, space.openRead(path)?.use { sum(it) })
    } catch (_: Exception) { Answer.Unknown }

    /**
     * For a file whose [judge] is Unknown, whether [read] may still be a whole one: enough to put a copy where nothing is
     * yet, never to remove or replace anything.
     */
    fun plausible(space: FileSpace, path: List<String>, read: Sum, kept: List<String> = path, known: Long = 0L): Boolean {
        if ((try { sizeOf(space, path) } catch (_: Exception) { null }) != null || known > 0) return false
        val kind = kindOf(kept)
        // An archive tells by itself: one [judge] couldn't open whole isn't.
        return read.length > 0 && kind != Kind.Zip && (kind == null || kind.fits(read.length)) && again(space, path, read)
    }

    private fun again(space: FileSpace, path: List<String>, read: Sum) =
        try { space.openRead(path)?.use { sum(it, read.length) } == read } catch (_: Exception) { false }

    /**
     * What the file now at [path] is of a copy that must hold [expected]: Whole when it reads back as that, Damaged when it was
     * read to its end and holds something else, else Unknown.
     */
    fun readBack(space: FileSpace, path: List<String>, expected: Sum): Answer = try {
        val read = space.openRead(path)?.use { sum(it) }
        if (read == expected) Answer.Whole
        else {
            space.invalidateListing(path.dropLast(1))
            val size = sizeOf(space, path)
            if (read != null && size != null && size == read.length) Answer.Damaged else Answer.Unknown
        }
    } catch (_: Exception) { Answer.Unknown }

    /** Whether [from]'s save may take the place of [to]'s: both are known, and a whole one isn't replaced by a damaged one. */
    fun mayReplace(from: FileSpace, fromPath: List<String>, to: FileSpace, toPath: List<String>, known: Long = 0L): Boolean {
        val old = look(to, toPath)
        if (old == Answer.Unknown) return false
        val new = try {
            from.invalidateListing(fromPath.dropLast(1))
            judge(from, fromPath, from.openRead(fromPath)?.use { sum(it) }, toPath, known)
        } catch (_: Exception) { Answer.Unknown }
        return new == Answer.Whole || new == Answer.Damaged && old == Answer.Damaged
    }
}
