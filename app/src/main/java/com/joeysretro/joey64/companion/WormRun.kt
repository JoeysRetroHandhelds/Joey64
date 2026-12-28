package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Earthworm Jim 3D stores the colour plane separately from the I4 mask. */
internal object WormRun {
    private val levels = intArrayOf(
        0,3,6,7,9,10,11,12,13,14,15,16,17,18,19,20,
        21,21,22,23,24,24,25,26,26,27,28,28,29,30,30,31
    )

    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(length in 2..1048576 && length % 2 == 0 && start in 0..rom.limit()-length)
        require(size in 2..1048576 && size % 2 == 0)
        val input = rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        input.limit(start + length)
        input.position(start)
        val output = ByteBuffer.allocate(size)
        while (input.hasRemaining()) {
            val token = input.short.toInt() and 65535
            val run = token and 1 != 0
            val count = if (run) token ushr 1 else 1
            require(count in 1..output.remaining()/2)
            require(!run || input.hasRemaining())
            val rgb = if (run) input.short.toInt() and 65535 else token
            require(rgb and 1 == 0)
            val pixel = (levels[rgb ushr 11] shl 11) or
                (levels[rgb ushr 6 and 31] shl 6) or (levels[rgb ushr 1 and 31] shl 1) or 1
            repeat(count) { output.putShort(pixel.toShort()) }
        }
        require(!output.hasRemaining())
        output.rewind()
        return output
    }
}
