package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Vigilante 8 uses absolute positions in a 2 KiB history ring. */
internal object RoadLz {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(length in 9..1048576 && start in 0..rom.limit()-length)
        require(size in 1..1048576)
        val input = rom.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        input.position(start)
        input.limit(start+length)
        require(input.int == 0x53535a4c && input.int == size)
        val out = ByteArray(size)
        var pos = 0
        while (pos < size) {
            val flags = input.get().toInt()
            for (bit in 7 downTo 0) {
                if (pos == size) break
                if ((flags and (1 shl bit)) != 0) {
                    out[pos++] = input.get()
                } else {
                    val token = input.short.toInt() and 65535
                    val slot = token ushr 5
                    val source = pos-1-((pos-1-slot) and 2047)
                    require(source >= 0)
                    // The digit bank ends partway through its last run.
                    val count = minOf((token and 31)+2,size-pos)
                    repeat(count) { out[pos++] = out[source+it] }
                }
            }
        }
        require(!input.hasRemaining())
        return ByteBuffer.wrap(out)
    }
}
