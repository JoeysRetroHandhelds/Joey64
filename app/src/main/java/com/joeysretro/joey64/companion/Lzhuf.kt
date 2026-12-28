package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** LZSS with an adaptive Huffman alphabet, as used for Shadows scene banks. */
internal object Lzhuf {
    private const val SYMBOLS = 314 // literals and matches of 3..60 bytes
    private const val NODES = SYMBOLS * 2 - 1
    private const val ROOT = NODES - 1
    private val counts = intArrayOf(0, 0, 0, 1, 3, 8, 12, 24, 16)

    private class Tree {
        // Siblings occupy adjacent positions, in order of increasing frequency.
        private val weight = IntArray(NODES)
        private val child = IntArray(NODES)
        private val parent = IntArray(NODES + SYMBOLS)

        private fun link(i: Int, first: Int) {
            child[i] = first
            parent[first] = i
            if (first < NODES) parent[first + 1] = i
        }

        init {
            for (i in 0 until SYMBOLS) {
                weight[i] = 1
                link(i, NODES + i)
            }
            for (i in SYMBOLS..ROOT) {
                val left = 2 * (i - SYMBOLS)
                weight[i] = weight[left] + weight[left + 1]
                link(i, left)
            }
        }

        private fun rescale() {
            var end = 0
            for (i in 0..ROOT) if (child[i] >= NODES) {
                child[end] = child[i]
                weight[end++] = (weight[i] + 1) / 2
            }
            // Merge the lightest pair, inserting after ties to preserve code order.
            for (left in 0 until ROOT step 2) {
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
            for (i in 0..ROOT) link(i, child[i])
        }

        fun symbol(input: Bits): Int {
            var leaf = child[ROOT]
            while (leaf < NODES) leaf = child[leaf + input.read(1)]
            if (weight[ROOT] == 32768) rescale()
            var i = parent[leaf]
            while (true) {
                val next = weight[i] + 1
                var j = i
                while (j < ROOT && weight[j + 1] < next) j++
                weight[i] = weight[j]
                weight[j] = next
                if (i != j) {
                    val first = child[i]
                    link(i, child[j])
                    link(j, first)
                }
                if (j == ROOT) return leaf - NODES
                i = parent[j]
            }
        }
    }

    private class Bits(val source: ByteBuffer) {
        private var available = 0
        private var buffer = 0
        fun read(n: Int): Int {
            if (available < n) {
                buffer = (buffer shl 8) or (source.get().toInt() and 255)
                available += 8
            }
            available -= n
            return (buffer ushr available) and ((1 shl n) - 1)
        }

        fun distance(): Int {
            var code = 0
            var base = 0
            for (depth in 1..8) {
                code = code * 2 + read(1)
                if (code < counts[depth]) return (base + code) * 64 + read(6) + 1
                code -= counts[depth]
                base += counts[depth]
            }
            error("Invalid LZHUF distance")
        }
    }

    /** Decode only the prefix containing the requested tiles. */
    fun decode(rom: ByteBuffer, start: Int, size: Int, zeroFill: Boolean = false): ByteBuffer {
        require(start in 0 until rom.limit() && size in 1..1048576)
        val input = Bits(rom.duplicate().apply { position(start) })
        val tree = Tree()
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
