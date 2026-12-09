package com.joeysretro.joey64.launcher.library

import java.util.Locale

/**
 * What a file the scan refused as "not an N64 ROM" really is, by its first bytes (2026-11-30:
 * a player's Ocarina of Time .z64 was 25 MB, played in another emulator and never showed; a renamed archive was the
 * likely cause, and ). The tag goes in front of the name in the reports' library record and
 * in the scan log, so a cut-off long name never loses it: "[zip, 25.1 MB] Ocarina.z64".
 */
object FileKind {
    /** Bytes [of] looks at. */
    const val PEEK = 8

    /** The kind from the first [n] bytes of [b]: an archive or other known format by its magic, else the bytes in hex. */
    fun of(b: ByteArray, n: Int): String {
        fun starts(vararg m: Int) = n >= m.size && m.indices.all { (b[it].toInt() and 0xff) == m[it] }
        return when {
            n <= 0 -> "empty"
            starts(0x50, 0x4b, 0x03, 0x04) || starts(0x50, 0x4b, 0x05, 0x06) -> "zip"
            starts(0x37, 0x7a, 0xbc, 0xaf, 0x27, 0x1c) -> "7z"
            starts(0x52, 0x61, 0x72, 0x21) -> "rar"
            starts(0x1f, 0x8b) -> "gzip"
            starts(0x42, 0x5a, 0x68) -> "bzip2"
            starts(0xfd, 0x37, 0x7a, 0x58, 0x5a, 0x00) -> "xz"
            starts(0x28, 0xb5, 0x2f, 0xfd) -> "zstd"
            starts(0x3c) -> "text/html"
            else -> "bytes " + (0 until minOf(n, 4)).joinToString(" ") { "%02x".format(b[it].toInt() and 0xff) }
        }
    }

    /** The kind of a 64DD IPL dump (2026-12-09): 4 MiB starting 80 27 07 40 in any byte order ([of] with a size). */
    const val BIOS = "64DD BIOS"

    /** [of], and [BIOS] for a file of [size] that is a 64DD IPL dump (reports 316 and 356 listed them as "bytes 80 27 07 40"). */
    fun of(b: ByteArray, n: Int, size: Long): String =
        if (n >= 4 && com.joeysretro.joey64.launcher.storage.BiosImport.isIplDump(b, size)) BIOS else of(b, n)

    /** True for a [tagged] name whose kind is [BIOS]. */
    fun isBios(tagged: String) = tagged.startsWith("[$BIOS,")

    /** "[zip, 25.1 MB] name"; [kind] null = the file couldn't be opened now. */
    fun tagged(name: String, kind: String?, size: Long): String =
        "[${kind ?: "can't open"}, ${mb(size)}] $name"

    internal fun mb(size: Long): String =
        if (size < 1024 * 1024) "${(size + 1023) / 1024} KB" else String.format(Locale.US, "%.1f MB", size / 1048576.0)
}
