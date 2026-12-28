package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** Rocket's title image uses groups of eight literals or 10:6 match tokens. */
internal object RocketArt {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(start >= 0 && length in 513..minOf(524288,rom.limit()-start))
        require(size in 513..524288)
        val end = start+length-512
        val pixels = size-512
        val data = ByteArray(size)
        var pos = start
        var out = 0
        fun take(): Int {
            require(pos < end)
            return rom.get(pos++).toInt() and 255
        }
        while (out < pixels) {
            val flags = take()
            for (bit in 7 downTo 0) {
                if (out == pixels) break
                if (flags and (1 shl bit) == 0) {
                    data[out++] = take().toByte()
                } else {
                    val token = take()*256+take()
                    val distance = token ushr 6
                    val count = (token and 63)+2
                    require(distance in 1..out && count <= pixels-out)
                    repeat(count) {
                        data[out] = data[out-distance]
                        out++
                    }
                }
            }
        }
        // Palette is word aligned, with at most one zero pad byte.
        if ((pos-start)%2 != 0) require(take()==0)
        require(pos==end)
        rom.duplicate().apply { position(end) }.get(data,pixels,512)
        return ByteBuffer.wrap(data)
    }
}
