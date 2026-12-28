package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import org.json.JSONObject

/** Camelot picture blocks. Signed run lengths count bytes or pairs, including literals. */
internal object GolfBank {
    fun decode(rom: ByteBuffer, start: Int, bank: JSONObject): ByteBuffer {
        val length = bank.getInt("length")
        val size = bank.getInt("size")
        require(start >= 0 && length in 5..minOf(1048576, rom.limit() - start))
        require(size in 1..1048576)
        val input = rom.duplicate().apply { position(start); limit(start + length) }
        val unit = input.get().toInt()
        require(unit in 1..2 && size % unit == 0)
        var declared = 0
        repeat(3) { declared = declared * 256 + (input.get().toInt() and 255) }
        require(declared == size)
        val output = ByteArray(size)
        var at = 0
        while (at < size) {
            require(input.hasRemaining())
            val run = input.get().toInt()
            val count = kotlin.math.abs(run) * unit
            require(count in 1..size-at)
            if (run < 0) {
                require(input.remaining() >= count)
                input.get(output, at, count)
            } else {
                require(input.remaining() >= unit)
                input.get(output, at, unit)
                for (i in unit until count) output[at+i] = output[at+i-unit]
            }
            at += count
        }
        require(!input.hasRemaining())
        return ByteBuffer.wrap(output)
    }
}
