package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.json.JSONObject

/** Rush texture archives use an absolute 4096-byte window starting at position 1. */
internal object RushBank {
    fun decode(rom: ByteBuffer, start: Int, bank: JSONObject): ByteBuffer {
        val length = bank.getInt("length")
        val size = bank.getInt("size")
        require(start >= 0 && length in 3..minOf(2097152, rom.limit() - start))
        require(size in 1..2097152)
        val input = rom.duplicate().apply { position(start); limit(start + length) }
        fun take(): Int {
            require(input.hasRemaining())
            return input.get().toInt() and 255
        }
        val window = ByteArray(4096)
        val output = ByteArray(size)
        var at = 0
        fun put(value: Byte) {
            require(at < size)
            window[(at+1) and 4095] = value
            output[at++] = value
        }
        while (true) {
            val flags = take()
            for (bit in 0..7) {
                if (flags and (1 shl bit) != 0) {
                    put(take().toByte())
                } else {
                    val token = take()
                    val source = ((token and 240) shl 4) or take()
                    if (source == 0) {
                        require(at == size && !input.hasRemaining())
                        return ByteBuffer.wrap(output)
                    }
                    repeat((token and 15)+2) { put(window[(source+it) and 4095]) }
                }
            }
        }
    }
}
