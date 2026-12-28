package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** BattleTanx CI8 cards use a big-endian size followed by an LZARI bitstream. */
internal object TankArchive {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(length % 4 == 0 && start >= 0 && length in 7..minOf(1048576,rom.limit()-start))
        require(size in 1..1048576)
        val input = rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        require(input.getInt(start) == size)
        val bits = Reader(input,start+4,length-4)
        val output = ByteArray(size)
        val symbols = IntArray(314) { it }
        val freq = IntArray(314) { 1 }
        val totals = IntArray(315) { 314-it }
        val distance = IntArray(4097)
        for (i in 4096 downTo 1) distance[i-1] = distance[i]+10000/(200+i)
        var at = 0
        while (at < size) {
            val slot = bits.read(totals)
            val symbol = symbols[slot]
            if (symbol < 256) {
                output[at++] = symbol.toByte()
            } else {
                val back = bits.read(distance)+1
                val run = symbol-253
                require(run <= size-at)
                repeat(run) {
                    output[at] = if (back > at) 32 else output[at-back]
                    at++
                }
            }
            // Rescale after selection, before promoting to the front of the frequency group.
            if (totals[0] >= 32767) {
                for (i in freq.indices.reversed()) {
                    freq[i] = (freq[i]+1)/2
                    totals[i] = totals[i+1]+freq[i]
                }
            }
            var first = slot
            while (first > 0 && freq[first-1] == freq[slot]) first--
            symbols[slot] = symbols[first]
            symbols[first] = symbol
            freq[first]++
            for (i in 0..first) totals[i]++
        }
        bits.finish()
        return ByteBuffer.wrap(output)
    }

    private class Reader(val input: ByteBuffer, val start: Int, length: Int) {
        private val end = length*8
        private var pos = 0
        private var low = 0L
        private var high = 131072L
        private var value = 0L
        init { repeat(17) { value = value*2+bit() } }

        // The final arithmetic interval reads ahead by up to 16 zero bits.
        private fun bit(): Int {
            require(pos < end+16)
            val n = pos++
            return if (n >= end) 0 else (input.get(start+n/8).toInt() ushr (7-n%8)) and 1
        }

        fun finish() = require(pos > end)

        fun read(totals: IntArray): Int {
            val span = high-low
            val target = ((value-low+1)*totals[0]-1)/span
            var a = 0
            var b = totals.lastIndex
            while (b-a > 1) {
                val mid = (a+b)/2
                if (totals[mid] > target) a = mid else b = mid
            }
            high = low+span*totals[a]/totals[0]
            low += span*totals[b]/totals[0]
            while (true) {
                val shift = when {
                    low >= 65536 -> 65536
                    high <= 65536 -> 0
                    low >= 32768 && high <= 98304 -> 32768
                    else -> return a
                }
                value = 2*(value-shift)+bit()
                low = 2*(low-shift)
                high = 2*(high-shift)
            }
        }
    }
}
