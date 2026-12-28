package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Hot Wheels Turbo Racing title. Each block starts with its own literal history. */
internal object TurboBlocks {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        val bytes = unpack(rom,start,length,size)
        // This CI8 background ignores the low bit in its RGB555 palette.
        for (i in 1 until 512 step 2) bytes[i] = (bytes[i].toInt() or 1).toByte()
        return ByteBuffer.wrap(bytes)
    }

    internal fun unpack(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteArray {
        require(size == 512+640*480)
        require(start >= 0 && length in 16..minOf(524288,rom.limit()-start))
        val src = rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        val end = start+length
        val result = ByteArray(size)
        var pos = start
        var out = 0
        while (out < size) {
            require(pos <= end-16)
            val block = src.getInt(pos+8)
            val offsetBits = src.getShort(pos+12).toInt()
            val runBits = src.getShort(pos+14).toInt()
            require(block == minOf(16384,size-out))
            require(offsetBits in 1..12 && runBits in 1..8)
            val stop = out+block
            val seed = (1 shl offsetBits)+1
            pos += 16
            require(seed <= block && seed <= end-pos)
            src.position(pos)
            src.get(result,out,seed)
            pos += seed
            out += seed
            var bits = 0
            var available = 0
            fun take(width: Int): Int {
                while (available < width) {
                    require(pos < end)
                    bits = bits or ((src.get(pos++).toInt() and 255) shl available)
                    available += 8
                }
                val value = bits and ((1 shl width)-1)
                bits = bits ushr width
                available -= width
                return value
            }
            while (out < stop) {
                if (take(1)==0) {
                    result[out++] = take(8).toByte()
                } else {
                    val count = take(runBits)+1
                    val distance = take(offsetBits)+1
                    require(count <= stop-out)
                    repeat(count) {
                        result[out] = result[out-distance]
                        out++
                    }
                }
            }
            pos += (start-pos) and 7
        }
        require(pos == end)
        return result
    }
}
