package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.ByteBuffer

/** Packed files of the football games: a type byte and a block size, then bits. No token
 * crosses a block, counted from the type byte. */
internal object MaddenBank {
    fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteArray {
        require(length in 6..1048576 && size in 1..1048576 && start in 0..rom.limit() - length)
        require(rom.get(start).toInt() == 3)
        val block = rom.getInt(start + 1)
        require(block in 256..65536)
        // The last token may read ahead a few bytes past the file; those bits are never used.
        val last = (start + length) * 8L
        var bit = (start + 5) * 8L
        fun next(n: Int): Int {
            var v = 0
            repeat(n) {
                val at = (bit shr 3).toInt()
                val b = if (at < rom.limit()) rom.get(at).toInt() else 0
                v = (v shl 1) or ((b shr (7 - (bit and 7).toInt())) and 1)
                bit++
            }
            return v
        }
        val out = ByteArray(size)
        var at = 0
        while (at < size) {
            val from = bit
            val end = (start + ((from shr 3).toInt() - start) / block * block + block) * 8L
            require(from < last)
            // Read the token first: one that would cross the block starts in the next instead.
            var literals = -1
            var count = 0
            var back = 0
            if (next(1) == 1) {
                literals = next(7)
            } else {
                var z = 0
                while (z <= 18 && next(1) == 0) z++
                if (z > 18) {
                    require(bit > end)
                } else {
                    count = ((1 shl z) or next(z)) + 2
                    val n = at + 1
                    val k = 31 - Integer.numberOfLeadingZeros(n)
                    val u = (2 shl k) - n
                    back = next(k)
                    if (back >= u) back = ((back shl 1) or next(1)) - u
                }
            }
            if (literals == 0 || bit + 8L * maxOf(literals, 0) > end) {
                require(end < last)
                bit = end
                continue
            }
            if (literals > 0) {
                repeat(literals) { val b = next(8); if (at < size) out[at++] = b.toByte() }
            } else {
                require(back in 1..at)
                repeat(count) { if (at < size) { out[at] = out[at - back]; at++ } }
            }
        }
        return out
    }

    /** The scoreboard letters lie some way into their file, which may stop short of the last row's margin. */
    fun lettering(rom: ByteBuffer, start: Int, packed: Int, unpacked: Int, skip: Int, length: Int, size: Int): ByteBuffer {
        require(skip in 0 until unpacked)
        val file = unpack(rom, start, packed, unpacked).copyOf(maxOf(unpacked, skip + length))
        return MaddenDrive.decode(ByteBuffer.wrap(file.copyOfRange(skip, skip + length)), 0, length, size)
    }

    private val tints = java.util.WeakHashMap<Bitmap, Int>()

    /** A team's strongest colour in its own picture. */
    fun colour(mark: Bitmap): Int = synchronized(tints) {
        tints.getOrPut(mark) {
            val pixels = IntArray(mark.width * mark.height)
            mark.getPixels(pixels, 0, mark.width, 0, 0, mark.width, mark.height)
            val weight = mutableMapOf<Int, Int>()
            for (p in pixels) {
                val r = Color.red(p); val g = Color.green(p); val b = Color.blue(p)
                val top = maxOf(r, g, b)
                if (Color.alpha(p) > 127 && top > 70 && (top - minOf(r, g, b)) * 2 > top)
                    weight.merge(p and 0xe0e0e0, 1, Int::plus)
            }
            val key = weight.maxByOrNull { it.value }?.key ?: return@getOrPut 0x8a94a6
            val near = pixels.filter { it and 0xe0e0e0 == key && Color.alpha(it) > 127 }
            (near.sumOf { Color.red(it) } / near.size shl 16) or
                (near.sumOf { Color.green(it) } / near.size shl 8) or (near.sumOf { Color.blue(it) } / near.size)
        }
    }

    /** The same colour at a panel's depth, so light plates stay readable on it. */
    fun panel(mark: Bitmap): Int {
        val c = colour(mark)
        val top = maxOf(Color.red(c), Color.green(c), Color.blue(c)).coerceAtLeast(1)
        fun part(v: Int) = v * 112 / top
        return Color.rgb(part(Color.red(c)), part(Color.green(c)), part(Color.blue(c)))
    }
}
