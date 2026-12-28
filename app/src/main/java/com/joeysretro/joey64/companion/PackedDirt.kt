package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.json.JSONObject

/** Excitebike's sWd archives reset the dictionary at each 8 KiB block.
 * Decode only the consecutive full blocks containing a requested picture. */
internal object PackedDirt {
    fun decode(rom: ByteBuffer, start: Int, bank: JSONObject): ByteBuffer {
        val sizes = bank.getJSONArray("blocks")
        require(sizes.length() in 1..128 && start >= 0)
        val dst = ByteArray(8192 * sizes.length())
        var pos = start
        for (block in 0 until sizes.length()) {
            val size = sizes.getInt(block)
            require(size in 1..minOf(8192, rom.limit() - pos))
            val base = block * 8192
            val src = rom.duplicate().apply { limit(pos + size); position(pos) }
            if (size == 8192) src.get(dst, base, size)
            else unpack(src, dst, base)
            pos += size
        }
        // Menu sprites are stored bottom row first.
        bank.optJSONArray("bottomUp")?.let { flips ->
            for (i in 0 until flips.length()) {
                val row = flips.getJSONArray(i)
                val offset = row.getInt(0)
                val stride = row.getInt(1)
                val height = row.getInt(2)
                require(offset in dst.indices && stride > 0 && height in 1..((dst.size-offset)/stride))
                for (y in 0 until height / 2) {
                    var a = offset + y * stride
                    var b = offset + (height - y - 1) * stride
                    repeat(stride) {
                        val tmp = dst[a]
                        dst[a++] = dst[b]
                        dst[b++] = tmp
                    }
                }
            }
        }
        return ByteBuffer.wrap(dst)
    }

    private fun unpack(src: ByteBuffer, dst: ByteArray, base: Int) {
        var flags = 1
        fun byte() = src.get().toInt() and 255
        fun bit(): Int {
            if (flags == 1) flags = 256 or byte()
            val next = flags and 1
            flags = flags ushr 1
            return next
        }
        fun bits(n: Int): Int {
            var value = 0
            repeat(n) { value = value * 2 + bit() }
            return value
        }
        var p = base
        val end = base + 8192
        while (true) {
            if (bit() == 0) {
                require(p < end)
                dst[p++] = src.get()
                continue
            }
            var count = 2
            if (bit() != 0) {
                count += bits(2)
                if (count == 2) {
                    count = 5 + bits(4)
                    if (count == 5) {
                        val extra = byte()
                        if (extra == 0) {
                            require(p == end && src.remaining() <= 3)
                            return
                        }
                        count = 20 + extra
                    }
                }
            }
            val distance = when (bits(2)) {
                0 -> 1 + bits(5)
                1 -> 33 + bits(7)
                2 -> 161 + byte() * 2 + bit()
                else -> 673 + byte() * 4 + bits(2)
            }
            require(distance <= p - base && count <= end - p)
            repeat(count) {
                dst[p] = dst[p - distance]
                p++
            }
        }
    }
}
