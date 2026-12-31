package com.joeysretro.joey64.companion

import com.joeysretro.joey64.HeldRom
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** A cartridge file as its page needs it, whatever its byte order (.z64, .v64, .n64): never while a game waits for it. */
internal object RomImage {
    const val MOST = 64 * 1024 * 1024
    private const val BLOCK = 64 * 1024
    /** Left free for the rest of the app: an allocation on another thread that fails meanwhile would close it. */
    const val SPARE = 48L * 1024 * 1024

    /** Whether [keep] bytes of a cartridge fit in the [free] heap with [SPARE] left. */
    fun fits(keep: Long, free: Long) = free - keep >= SPARE

    /** The four characters that name the game and its region ("NSME"), null for a file that isn't a cartridge or names none. */
    fun code(file: File): String? = code(file.path)
    fun code(rom: String): String? {
        if (HeldRom.length(rom) !in 0x1000L..MOST.toLong()) return null
        val head = HeldRom.open(rom).use { s -> ByteArray(0x40).also { if (fill(s, it) < it.size) return null } }
        if (!straighten(head, head.size, order(head) ?: return null)) return null
        return String(head, 0x3b, 4, Charsets.ISO_8859_1).takeIf { c -> c.all { it in 'A'..'Z' || it in '0'..'9' } }
    }

    /** SHA-256 of the whole cartridge, and its bytes from [from] on, [size] of them (null: every byte). Null: it changed or ended early. */
    fun read(file: File, from: Int, size: Int?, stop: () -> Boolean): Pair<String, ByteArray>? = read(file.path, from, size, stop)
    fun read(rom: String, from: Int, size: Int?, stop: () -> Boolean): Pair<String, ByteArray>? {
        val whole = HeldRom.length(rom).toInt()
        val kept = ByteArray(size ?: whole)
        require(from >= 0 && from + kept.size <= whole && whole % 4 == 0)
        val sum = MessageDigest.getInstance("SHA-256")
        val block = ByteArray(BLOCK)
        HeldRom.open(rom).use { s ->
            var at = 0
            var how: Int? = null
            while (at < whole) {
                if (stop()) return null
                val n = fill(s, block)
                if (n != minOf(BLOCK, whole - at)) return null
                if (how == null) how = order(block) ?: return null
                straighten(block, n, how)
                sum.update(block, 0, n)
                val a = maxOf(at, from); val b = minOf(at + n, from + kept.size)
                if (a < b) System.arraycopy(block, a - at, kept, a - from, b - a)
                at += n
            }
        }
        return sum.digest().joinToString("") { "%02x".format(it) } to kept
    }

    private fun fill(s: InputStream, into: ByteArray): Int {
        var n = 0
        while (n < into.size) { val r = s.read(into, n, into.size - n); if (r < 0) break; n += r }
        return n
    }

    /** What an address is XORed with to find its byte: 0, 1 (.v64) or 3 (.n64). */
    private fun order(b: ByteArray): Int? = when (0x80.toByte()) { b[0] -> 0; b[1] -> 1; b[3] -> 3; else -> null }

    private fun straighten(b: ByteArray, n: Int, how: Int): Boolean {
        if (n % 4 != 0) return false
        fun swap(i: Int, j: Int) { val t = b[i]; b[i] = b[j]; b[j] = t }
        if (how == 1) for (i in 0 until n step 2) swap(i, i + 1)
        if (how == 3) for (i in 0 until n step 4) { swap(i, i + 3); swap(i + 1, i + 2) }
        return true
    }
}
