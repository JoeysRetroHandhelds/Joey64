package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** LZSS with an adaptive Huffman alphabet for scene banks and map resources. */
internal object Lzhuf {
    private val counts = intArrayOf(0, 0, 0, 1, 3, 8, 12, 24, 16)

    private class Tree(private val symbols: Int) {
        private val nodes = symbols * 2 - 1
        private val root = nodes - 1
        // Siblings occupy adjacent positions, in order of increasing frequency.
        private val weight = IntArray(nodes)
        private val child = IntArray(nodes)
        private val parent = IntArray(nodes + symbols)

        private fun link(i: Int, first: Int) {
            child[i] = first
            parent[first] = i
            if (first < nodes) parent[first + 1] = i
        }

        init {
            for (i in 0 until symbols) {
                weight[i] = 1
                link(i, nodes + i)
            }
            for (i in symbols..root) {
                val left = 2 * (i - symbols)
                weight[i] = weight[left] + weight[left + 1]
                link(i, left)
            }
        }

        private fun rescale() {
            var end = 0
            for (i in 0..root) if (child[i] >= nodes) {
                child[end] = child[i]
                weight[end++] = (weight[i] + 1) / 2
            }
            // Merge the lightest pair, inserting after ties to preserve code order.
            for (left in 0 until root step 2) {
                val sum = weight[left] + weight[left + 1]
                var at = end++
                while (weight[at - 1] > sum) {
                    weight[at] = weight[at - 1]
                    child[at] = child[at - 1]
                    at--
                }
                weight[at] = sum
                child[at] = left
            }
            for (i in 0..root) link(i, child[i])
        }

        fun symbol(input: Bits): Int {
            var leaf = child[root]
            while (leaf < nodes) leaf = child[leaf + input.read(1)]
            if (weight[root] == 32768) rescale()
            var i = parent[leaf]
            while (true) {
                val next = weight[i] + 1
                var j = i
                while (j < root && weight[j + 1] < next) j++
                weight[i] = weight[j]
                weight[j] = next
                if (i != j) {
                    val first = child[i]
                    link(i, child[j])
                    link(j, first)
                }
                if (j == root) return leaf - nodes
                i = parent[j]
            }
        }
    }

    private class Bits(val source: ByteBuffer, val lowFirst: Boolean) {
        private var available = 0
        private var buffer = 0
        fun read(n: Int): Int {
            if (lowFirst) {
                if (available < n) {
                    buffer = buffer or ((source.get().toInt() and 255) shl available)
                    available += 8
                }
                available -= n
                val value = buffer and ((1 shl n)-1)
                buffer = buffer ushr n
                return value
            }
            if (available < n) {
                buffer = (buffer shl 8) or (source.get().toInt() and 255)
                available += 8
            }
            available -= n
            return (buffer ushr available) and ((1 shl n) - 1)
        }

        fun distance(): Int {
            // Map streams pack each byte low bit first. The distance prefix
            // is still looked up by the high bits of the first eight.
            val prefix = if (lowFirst) read(8) else 0
            var code = 0
            var base = 0
            for (depth in 1..8) {
                code = code * 2 + if (lowFirst) (prefix shr (8-depth)) and 1 else read(1)
                if (code < counts[depth]) {
                    val low = if (lowFirst) ((prefix shl (depth-2)) or read(depth-2)) and 63 else read(6)
                    return (base + code) * 64 + low + 1
                }
                code -= counts[depth]
                base += counts[depth]
            }
            error("Invalid LZHUF distance")
        }
    }

    /** Decode only the prefix containing the requested tiles. */
    fun decode(rom: ByteBuffer, start: Int, size: Int, zeroFill: Boolean = false,
               mapStream: Boolean = false): ByteBuffer {
        require(start in 0 until rom.limit() && size in 1..1048576)
        val input = Bits(rom.duplicate().apply { position(start) },mapStream)
        val tree = Tree(if (mapStream) 382 else 314) // matches up to 128 or 60 bytes
        val bytes = ByteArray(size)
        var pos = 0
        while (pos < size) {
            val symbol = tree.symbol(input)
            if (symbol < 256) {
                bytes[pos++] = symbol.toByte()
            } else {
                val distance = input.distance()
                repeat(minOf(symbol - 253, size - pos)) {
                    bytes[pos] = when {
                        pos >= distance -> bytes[pos - distance]
                        zeroFill -> 0
                        else -> 32
                    }
                    pos++
                }
            }
        }
        return ByteBuffer.wrap(bytes)
    }
}
