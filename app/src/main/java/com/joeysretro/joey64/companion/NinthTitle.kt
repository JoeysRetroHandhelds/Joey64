package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt

/** Bottom of the 9th rotates the title photo. Read the same portrait each boot,
 * before the game chooses one. HUFF uses baseline JPEG codes, column-first
 * coefficients, unsigned component DC levels and one quantizer for all planes. */
internal object NinthTitle {
    private class Codes(counts: IntArray, symbols: List<Int>) {
        private val base = IntArray(16)
        private val limit = IntArray(16)
        private val values = symbols.toIntArray()

        init {
            var code = 0
            var index = 0
            for (i in counts.indices) {
                base[i] = index-code
                index += counts[i]
                code += counts[i]
                limit[i] = code
                code *= 2
            }
            require(index == values.size)
        }

        fun read(bits: Bits): Int {
            var n = 0
            for (i in 0..15) {
                n = 2*n + bits.bit()
                if (n < limit[i]) return values[base[i]+n]
            }
            error("Invalid picture code")
        }
    }

    private class Bits(val data: ByteBuffer) {
        private var mask = 0
        private var value = 0
        fun bit(): Int {
            if (mask == 0) {
                value = data.get().toInt()
                mask = 128
            }
            val n = if (value and mask == 0) 0 else 1
            mask = mask shr 1
            return n
        }

        fun signed(n: Int): Int {
            if (n == 0) return 0
            var v = 0
            repeat(n) { v = 2*v + bit() }
            return if (v < (1 shl (n-1))) v+1-(1 shl n) else v
        }
    }

    // JPEG Annex K. The last run/size symbols are in ascending order.
    private fun runs(first: String): List<Int> {
        val start = first.chunked(2).map { it.toInt(16) }
        return start + (0..255).filter { it and 15 in 1..10 && it !in start }
    }
    private val yDC = Codes(intArrayOf(0,1,5,1,1,1,1,1,1), (0..11).toList())
    private val cDC = Codes(intArrayOf(0,3,1,1,1,1,1,1,1,1,1), (0..11).toList())
    private val yAC = Codes(intArrayOf(0,2,1,3,3,2,4,3,5,5,4,4,0,0,1,125),
        runs("01020300041105122131410613516107227114328191a1082342b1c11552d1f02433627282"))
    private val cAC = Codes(intArrayOf(0,2,1,2,4,4,3,4,7,5,4,4,0,1,2,119),
        runs("000102031104052131061241510761711322328108144291a1b1c109233352f0156272d10a162434e125f1"))
    private val order = intArrayOf(
        0,8,1,2,9,16,24,17,10,3,4,11,18,25,32,40,
        33,26,19,12,5,6,13,20,27,34,41,48,56,49,42,35,
        28,21,14,7,15,22,29,36,43,50,57,58,51,44,37,30,
        23,31,38,45,52,59,60,53,46,39,47,54,61,62,55,63)
    private val scale = intArrayOf(
        4,3,3,4,6,10,13,15, 3,3,4,5,7,15,15,14,
        4,3,4,6,10,14,17,14, 4,4,6,7,13,22,20,16,
        5,6,9,14,17,27,26,19, 6,9,14,16,20,26,28,23,
        12,16,20,22,26,30,30,25, 18,23,24,25,28,25,26,25)
    private val basis = DoubleArray(64) {
        val k = it%8
        if (k == 0) 1.0/kotlin.math.sqrt(8.0) else cos(PI*(it/8+.5)*k/8)*.5
    }

    private fun pass(src: DoubleArray, dst: DoubleArray) {
        for (x in 0..7) for (y in 0..7) {
            var sum = 0.0
            for (k in 0..7) sum += basis[x*8+k]*src[y*8+k]
            dst[x*8+y] = sum
        }
    }

    fun pixels(rom: ByteBuffer): IntArray {
        val src = rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        require(src.limit() >= 0x19de10)
        src.position(0x198490)
        src.limit(0x19de10)
        return decode(src)
    }

    internal fun decode(src: ByteBuffer): IntArray {
        require(src.int == 0x48554646 && src.short.toInt() == 300)
        val bits = Bits(src)
        val dc = IntArray(3)
        val tiles = Array(6) { DoubleArray(64) }
        val work = DoubleArray(64)
        val pixels = IntArray(328*240)
        for (by in 0..14) for (bx in 0..19) {
            for (j in tiles.indices) {
                val channel = maxOf(0,j-3)
                val out = tiles[j]
                out.fill(0.0)
                val length = (if (j<4) yDC else cDC).read(bits)
                dc[channel] += bits.signed(length)
                out[0] = dc[channel]*4.0
                val ac = if (j<4) yAC else cAC
                var position = 1
                while (position < 64) {
                    val pair = ac.read(bits)
                    if (pair == 0) break
                    position += pair ushr 4
                    require(position < 64)
                    val k = order[position++]
                    out[k] = scale[k]*bits.signed(pair and 15).toDouble()
                }
                pass(out,work)
                pass(work,out)
            }
            for (y in 0..15) for (x in 0..15) {
                val luma = tiles[y/8*2+x/8][y%8*8+x%8]
                val i = y/2*8+x/2
                val u = tiles[4][i]-128
                val v = tiles[5][i]-128
                val light = 1.164*(luma-16)
                fun channel(n: Double) = (light+n).roundToInt().coerceIn(0,255)
                pixels[(16*by+y)*328+16*bx+x] = -0x1000000 or
                    (channel(1.596*v) shl 16) or (channel(-.392*u-.813*v) shl 8) or channel(2.017*u)
            }
        }
        return pixels
    }
}

