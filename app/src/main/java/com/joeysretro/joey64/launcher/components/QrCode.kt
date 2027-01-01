package com.joeysretro.joey64.launcher.components

/** A QR code (ISO/IEC 18004) of a short text, level M, up to version 10 (213 bytes): [at] says whether a square is dark. Its quiet edge isn't in it. */
class QrCode private constructor(val size: Int, private val dark: BooleanArray, val mask: Int) {
    fun at(x: Int, y: Int) = dark[y * size + x]

    companion object {
        /** For each version: error bytes a block, then blocks and their data bytes, twice. */
        private val M = arrayOf(intArrayOf(10, 1, 16, 0, 0), intArrayOf(16, 1, 28, 0, 0), intArrayOf(26, 1, 44, 0, 0), intArrayOf(18, 2, 32, 0, 0), intArrayOf(24, 2, 43, 0, 0),
            intArrayOf(16, 4, 27, 0, 0), intArrayOf(18, 4, 31, 0, 0), intArrayOf(22, 2, 38, 2, 39), intArrayOf(22, 3, 36, 2, 37), intArrayOf(26, 4, 43, 1, 44))
        private val ALIGN = arrayOf(intArrayOf(), intArrayOf(6, 18), intArrayOf(6, 22), intArrayOf(6, 26), intArrayOf(6, 30), intArrayOf(6, 34), intArrayOf(6, 22, 38), intArrayOf(6, 24, 42), intArrayOf(6, 26, 46), intArrayOf(6, 28, 50))

        private val EXP = IntArray(512); private val LOG = IntArray(256)
        init { var x = 1; for (i in 0 until 255) { EXP[i] = x; LOG[x] = i; x = x shl 1; if (x > 255) x = x xor 0x11d }; for (i in 255 until 512) EXP[i] = EXP[i - 255] }
        private fun times(a: Int, b: Int) = if (a == 0 || b == 0) 0 else EXP[LOG[a] + LOG[b]]

        private fun errors(data: IntArray, n: Int): IntArray {
            var g = intArrayOf(1)
            for (i in 0 until n) { val next = IntArray(g.size + 1); for (j in g.indices) { next[j] = next[j] xor g[j]; next[j + 1] = next[j + 1] xor times(g[j], EXP[i]) }; g = next }
            val rest = data.copyOf(data.size + n)
            for (i in data.indices) { val f = rest[i]; if (f != 0) for (j in g.indices) rest[i + j] = rest[i + j] xor times(g[j], f) }
            return rest.copyOfRange(data.size, rest.size)
        }

        /** [wanted]: this mask instead of the best one. Null when [text] is too long. */
        fun of(text: String, wanted: Int? = null): QrCode? {
            val b = text.toByteArray(Charsets.UTF_8)
            fun room(v: Int) = M[v - 1].let { it[1] * it[2] + it[3] * it[4] }
            val version = (1..M.size).firstOrNull { b.size + (if (it < 10) 2 else 3) <= room(it) } ?: return null
            val all = room(version)
            // 0100 for bytes, the length, the bytes, an end, and filling.
            val bits = ArrayList<Boolean>(all * 8)
            fun add(value: Int, n: Int) { for (i in n - 1 downTo 0) bits += value shr i and 1 == 1 }
            add(4, 4); add(b.size, if (version < 10) 8 else 16); b.forEach { add(it.toInt() and 0xff, 8) }
            repeat(minOf(4, all * 8 - bits.size)) { bits += false }
            while (bits.size % 8 != 0) bits += false
            var fill = 0xec
            while (bits.size < all * 8) { add(fill, 8); fill = fill xor 0xec xor 0x11 }
            val bytes = IntArray(all) { i -> (0 until 8).fold(0) { a, k -> a * 2 + if (bits[i * 8 + k]) 1 else 0 } }

            val spec = M[version - 1]; val blocks = ArrayList<IntArray>(); var from = 0
            for ((count, n) in listOf(spec[1] to spec[2], spec[3] to spec[4])) repeat(count) { blocks += bytes.copyOfRange(from, from + n); from += n }
            val checks = blocks.map { errors(it, spec[0]) }
            val stream = ArrayList<Int>()
            for (i in 0 until blocks.maxOf { it.size }) for (x in blocks) if (i < x.size) stream += x[i]
            for (i in 0 until spec[0]) for (x in checks) stream += x[i]

            val size = 17 + 4 * version
            val dark = BooleanArray(size * size); val fixed = BooleanArray(size * size)
            fun set(x: Int, y: Int, on: Boolean) { if (x in 0 until size && y in 0 until size) { dark[y * size + x] = on; fixed[y * size + x] = true } }
            for ((cx, cy) in listOf(3 to 3, size - 4 to 3, 3 to size - 4)) for (y in -4..4) for (x in -4..4) { val d = maxOf(kotlin.math.abs(x), kotlin.math.abs(y)); set(cx + x, cy + y, d != 2 && d != 4) }
            for (i in 8 until size - 8) { set(i, 6, i % 2 == 0); set(6, i, i % 2 == 0) }
            val a = ALIGN[version - 1]
            for (cy in a) for (cx in a) if (!(cx == 6 && cy == 6 || cx == 6 && cy == a.last() || cx == a.last() && cy == 6)) for (y in -2..2) for (x in -2..2) set(cx + x, cy + y, maxOf(kotlin.math.abs(x), kotlin.math.abs(y)) != 1)
            if (version >= 7) {
                var r = version; repeat(12) { r = (r shl 1) xor ((r ushr 11) * 0x1f25) }
                val v = version shl 12 or r
                for (i in 0 until 18) { val on = v shr i and 1 == 1; set(size - 11 + i % 3, i / 3, on); set(i / 3, size - 11 + i % 3, on) }
            }
            fun format(mask: Int) {
                var r = mask; repeat(10) { r = (r shl 1) xor ((r ushr 9) * 0x537) }   // level M is 00
                val f = (mask shl 10 or r) xor 0x5412
                fun on(i: Int) = f shr i and 1 == 1
                for (i in 0..5) set(8, i, on(i))
                set(8, 7, on(6)); set(8, 8, on(7)); set(7, 8, on(8))
                for (i in 9 until 15) set(14 - i, 8, on(i))
                for (i in 0 until 8) set(size - 1 - i, 8, on(i))
                for (i in 8 until 15) set(8, size - 15 + i, on(i))
                set(8, size - 8, true)
            }
            format(0)
            var i = 0; var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (step in 0 until size) for (x in listOf(right, right - 1)) {
                    val y = if ((right + 1) and 2 == 0) size - 1 - step else step
                    if (!fixed[y * size + x] && i < stream.size * 8) { dark[y * size + x] = stream[i ushr 3] shr (7 - (i and 7)) and 1 == 1; i++ }
                }
                right -= 2
            }
            fun flip(mask: Int) { for (y in 0 until size) for (x in 0 until size) if (!fixed[y * size + x] && when (mask) {
                0 -> (x + y) % 2; 1 -> y % 2; 2 -> x % 3; 3 -> (x + y) % 3; 4 -> (x / 3 + y / 2) % 2; 5 -> x * y % 2 + x * y % 3; 6 -> (x * y % 2 + x * y % 3) % 2; else -> ((x + y) % 2 + x * y % 3) % 2
            } == 0) dark[y * size + x] = !dark[y * size + x] }
            val best = wanted ?: (0..7).minBy { m -> format(m); flip(m); bad(dark, size).also { flip(m) } }
            format(best); flip(best)
            return QrCode(size, dark, best)
        }

        /** How hard it is to read, as the standard counts it. */
        private fun bad(d: BooleanArray, n: Int): Int {
            var sum = 0
            for (turned in listOf(false, true)) for (a in 0 until n) {
                fun at(b: Int) = if (turned) d[b * n + a] else d[a * n + b]
                var run = 1
                for (b in 1..n) if (b < n && at(b) == at(b - 1)) run++ else { if (run >= 5) sum += run - 2; run = 1 }
                for (b in 0..n - 7) if (at(b) && !at(b + 1) && at(b + 2) && at(b + 3) && at(b + 4) && !at(b + 5) && at(b + 6)) {
                    if ((1..4).all { b - it < 0 || !at(b - it) } || (7..10).all { b + it >= n || !at(b + it) }) sum += 40
                }
            }
            for (y in 0 until n - 1) for (x in 0 until n - 1) if (d[y * n + x] == d[y * n + x + 1] && d[y * n + x] == d[y * n + n + x] && d[y * n + x] == d[y * n + n + x + 1]) sum += 3
            return sum + kotlin.math.abs(d.count { it } * 20 - n * n * 10) / (n * n) * 10
        }
    }
}
