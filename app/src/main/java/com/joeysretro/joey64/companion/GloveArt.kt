package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Glover FLA2 texture streams. The declared length ends at the last output token. */
internal object GloveArt {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..1048576 && length in 10..8+size+(size+7)/8)
        require(start in 0..rom.limit()-length)
        val input = rom.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        input.position(start)
        input.limit(start+length)
        require(input.int==0x32414c46 && input.int==size)
        val out = ByteArray(size)
        var pos = 0
        fun octet(): Int {
            require(input.hasRemaining())
            return input.get().toInt() and 255
        }
        while (pos<size) {
            val flags = octet()
            var bit = 128
            while (bit!=0 && pos<size) {
                if (flags and bit==0) {
                    out[pos++] = octet().toByte()
                } else {
                    val code = octet()
                    val count = (code and 15)+2
                    val distance = ((code and 240) shl 4) or octet()
                    require(code!=0 && distance in 1..pos && count<=size-pos)
                    repeat(count) {
                        out[pos] = out[pos-distance]
                        pos++
                    }
                }
                bit = bit ushr 1
            }
        }
        require(!input.hasRemaining())
        return ByteBuffer.wrap(out)
    }
}
