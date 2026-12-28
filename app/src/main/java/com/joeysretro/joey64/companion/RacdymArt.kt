package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Snowboard Kids 2 texture banks use big-endian 16-bit literal and back-reference tokens. */
internal object RacdymArt {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(size in 1..1048576 && length in 2..2*size && length%2==0)
        require(start in 0..rom.limit()-length)
        val src = rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        val bytes = ByteArray(size)
        var pos = 0
        for (at in start until start+length step 2) {
            val token = src.getShort(at).toInt() and 65535
            val count = token ushr 12
            if (count==0) {
                require(token<=255 && pos<size)
                bytes[pos++] = token.toByte()
            } else {
                val back = token and 4095
                require(back in 1..pos && count<=size-pos)
                // Copies may run into bytes written earlier in this same token.
                repeat(count) {
                    bytes[pos] = bytes[pos-back]
                    pos++
                }
            }
        }
        require(pos==size)
        return ByteBuffer.wrap(bytes)
    }
}
