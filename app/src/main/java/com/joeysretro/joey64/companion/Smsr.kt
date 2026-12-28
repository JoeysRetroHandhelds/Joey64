package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** Yoshi's Story CMPR blocks contain a command stream followed by literal bytes. */
internal object Smsr {
    fun decode(rom: ByteBuffer, start: Int, size: Int): ByteBuffer {
        require(start in 16..rom.limit()-16 && size in 1..1048576)
        require(rom.getInt(start-16) == 0x434d5052 && rom.getInt(start) == 0x534d5352)
        require(rom.getInt(start+4) == 0x30300000 && rom.getInt(start+8) == size)
        val length = rom.getInt(start-12)
        require(length in 18..rom.limit()-start)
        val commands = rom.getInt(start+12)
        require(commands in 2..length-16)
        val split = start + 16 + commands
        val input = rom.duplicate().apply { position(start+16); limit(split) }
        val literals = rom.duplicate().apply { position(split); limit(start+length) }
        val output = ByteArray(size)
        var written = 0
        while (written < size) {
            val flags = input.short.toInt()
            for (bit in 15 downTo 0) {
                if (flags and (1 shl bit) != 0) {
                    output[written++] = literals.get()
                } else {
                    val pair = input.short.toInt() and 65535
                    val distance = (pair and 4095) + 1
                    val count = (pair ushr 12) + 3
                    require(distance <= written && count <= size-written)
                    repeat(count) {
                        output[written] = output[written-distance]
                        written++
                    }
                }
                if (written == size) break
            }
        }
        return ByteBuffer.wrap(output)
    }
}
