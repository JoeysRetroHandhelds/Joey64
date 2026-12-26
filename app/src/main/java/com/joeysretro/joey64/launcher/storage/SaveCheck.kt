package com.joeysretro.joey64.launcher.storage

import com.joeysretro.joey64.controls.GameBoyFiles
import com.joeysretro.joey64.launcher.library.FzSaves
import com.joeysretro.joey64.saves.DiskZip
import java.io.InputStream
import java.util.zip.CRC32

/**
 * When a copy of a save may be trusted. Every place that copies, replaces or removes an in-game save asks here, so there is
 * one rule:
 *
 *  1. A read is the whole save when it has the length the storage gives for the file. A document provider can give none (0)
 *     and end a read early without an error. Then a second full read must give the same bytes, and the length must be one a
 *     save of that kind can have ([whole]). Two equal reads alone prove nothing: a provider can stop at the same place each
 *     time. A size the caller had from its own listing (an import's scan) goes along and must match too.
 *  2. A rename can damage a file as well. After a save is put under its name it's read back there, and the old copy or the
 *     original goes only when it's the same ([arrived]).
 *
 *  3. A backup's save of a length no such save has is never restored ([possible]).
 *
 * When one says no, both files stay as they are. Files that aren't saves always pass.
 */
internal object SaveCheck {
    /** What a full read gave. */
    data class Sum(val length: Long, val crc: Long) {
        companion object {
            fun of(bytes: ByteArray) = Sum(bytes.size.toLong(), CRC32().apply { update(bytes) }.value)
        }
    }

    /** The kinds of save by their names, each with the lengths it can have. */
    private enum class Kind(val fits: (Long) -> Boolean) {
        Srm({ it == FzSaves.SRM_SIZE.toLong() }),
        Eeprom({ it == 512L || it == 2048L }),
        /** 256 Kbit, and the bigger ones of a few games and hacks (Dezaemon 3D has three banks). */
        Sram({ it in 32768L..131072L && it % 32768L == 0L }),
        Flash({ it == 131072L }),
        /** Controller Paks: one, all four, or one with more banks (62 at most). */
        Paks({ it in 32768L..62 * 32768L && it % 32768L == 0L }),
        /** Cartridge RAM (or an MBC2's or MBC7's own), with the clock and registers some emulators put after it. */
        GameBoy({ n -> GAME_BOY_RAM.any { n - it in 0L..256L } }),
        /** A whole 64DD disk, in either dump's layout. */
        Ndd({ it == 0x3DEC800L || it == 0x435B0C0L }),
        D64({ it in (1L shl 20)..(80L shl 20) }),
        /** A disk save's backup: what it holds is checked instead ([DiskZip.whole]). */
        Zip({ it > 22L }),
    }

    private val GAME_BOY_RAM = longArrayOf(256, 512, 2048, 8192, 32768, 65536, 131072)

    /** [path] is where the save is kept, or goes, in a data folder: `saves/...` or `backups/...`. */
    private fun kindOf(path: List<String>): Kind? {
        val dir = path.firstOrNull()
        if (path.size < 2 || dir != DataKind.Saves.dir && dir != DataKind.Backups.dir) return null
        val name = path.last().removeSuffix(FileCopy.PART_SUFFIX).removeSuffix(FileCopy.OLD_SUFFIX)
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
            else -> null
        }
    }

    fun isSave(path: List<String>): Boolean = kindOf(path) != null

    /** Whether a save kept at [path] can have [length] bytes. True for a file that isn't a save. */
    fun possible(path: List<String>, length: Long): Boolean = kindOf(path)?.fits?.invoke(length) ?: true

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

    /**
     * Whether [read], just read from [path] in [space], is the whole file. [kept]: where the save goes when [path] is in
     * another program's folder, for what kind it is. [known]: its size in the caller's own listing, 0 without one. One more
     * read only when neither gives a size.
     */
    fun whole(space: FileSpace, path: List<String>, read: Sum, kept: List<String> = path, known: Long = 0L): Boolean {
        val kind = kindOf(kept) ?: return true
        if (known > 0 && read.length != known) return false
        val listed = space.entry(path)?.size?.takeIf { it > 0 } ?: known
        // Joey64's own storage gives the real size, 0 included.
        if (listed > 0 || space is DirSpace) return read.length == listed.coerceAtLeast(0L)
        val own = try { space.openFd(path, "r")?.use { it.statSize } } catch (_: Exception) { null } ?: -1L
        // An empty file only when the file itself says so too.
        if (read.length == 0L) return own == 0L
        if (own > 0 && own != read.length || !kind.fits(read.length)) return false
        return try {
            space.openRead(path)?.use { sum(it, read.length) } == read &&
                (kind != Kind.Zip || space.openRead(path)?.use { DiskZip.whole(it) } == true)
        } catch (_: java.io.IOException) { false }
    }

    /** Whether the file now at [path] reads back as [expected]. */
    fun arrived(space: FileSpace, path: List<String>, expected: Sum): Boolean =
        try { space.openRead(path)?.use { sum(it, expected.length) } == expected } catch (_: Exception) { false }

    /**
     * Whether the save at [path] could be a whole one, by its length: for telling a damaged copy from the one a cut-off
     * replace set aside. Read only when the storage gives no size.
     */
    fun looksWhole(space: FileSpace, path: List<String>): Boolean {
        val listed = space.entry(path)?.size ?: 0L
        return if (listed > 0 || space is DirSpace) possible(path, listed) else readsWhole(space, path)
    }

    /** Whether the save in [from] is a damaged one (shorter, of a length no save has) and the one in [to] a whole one. */
    fun damagedNextTo(from: FileSpace, to: FileSpace, path: List<String>): Boolean =
        isSave(path) && (from.entry(path)?.size ?: 0L) < (to.entry(path)?.size?.takeIf { it > 0 } ?: Long.MAX_VALUE) &&
            looksWhole(to, path) && !looksWhole(from, path)

    /** Whether the save at [path] can be read whole now. */
    fun readsWhole(space: FileSpace, path: List<String>): Boolean = try {
        val read = space.openRead(path)?.use { sum(it) }
        read != null && read.length > 0 && whole(space, path, read)
    } catch (_: Exception) { false }
}
