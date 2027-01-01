package com.joeysretro.joey64.companion

import org.json.JSONObject
import java.nio.ByteBuffer

/** Rakugakids keeps its art in packed files, and most pictures are packed once more inside their file.
 * A bank lists the pieces it needs and gets them back one after the other. */
internal object CrayonBox {
    private const val LIMIT = 262144

    /** Each part: file offset, packed length, whole size, "lz" or "huff", and for a packed picture its place and size. */
    fun load(rom: ByteBuffer, bank: JSONObject): ByteBuffer {
        val parts = bank.getJSONArray("parts")
        require(parts.length() in 1..64)
        val files = HashMap<Int, ByteArray>()
        val pieces = (0 until parts.length()).map { index ->
            val part = parts.getJSONArray(index)
            val start = part.getString(0).toInt(16)
            val file = files.getOrPut(start) {
                when (part.getString(3)) {
                    "lz" -> CupPitch.runs(rom, start + 4, part.getInt(1) - 4, part.getInt(2), true)
                    "huff" -> huff(rom, start, part.getInt(1), part.getInt(2))
                    else -> error("unknown file")
                }
            }
            require(file.size == part.getInt(2))
            if (part.length() == 4) file else picture(file, part.getString(4).toInt(16), part.getInt(5))
        }
        val whole = ByteArray(pieces.sumOf { it.size }.also { require(it <= 2 * LIMIT) })
        var at = 0
        for (piece in pieces) {
            piece.copyInto(whole, at)
            at += piece.size
        }
        return ByteBuffer.wrap(whole)
    }

    /** HR1: a code table for the 256 bytes, a run and the end, then the codes, high bit first. */
    fun huff(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteArray {
        require(size in 1..LIMIT && length in 12..LIMIT && start in 0..rom.limit() - length)
        require(rom.getInt(start) == 0x48523100 && rom.getInt(start + 4) == size)
        var at = start + 8
        val end = start + length
        fun next(): Int {
            require(at < end)
            return rom.get(at++).toInt() and 255
        }
        val count = IntArray(2 * 258)
        count[256] = next()
        var first = true
        while (true) {
            val from = next()
            if (from == 0 && !first) break
            first = false
            for (symbol in from..next()) count[symbol] = next()
        }
        count[257] = 1
        val zero = IntArray(count.size)
        val one = IntArray(count.size)
        val live = (0..257).filter { count[it] > 0 }.toMutableList()
        require(live.size > 1)
        var nodes = 258
        fun lowest(): Int {
            val node = live.minWith(compareBy({ count[it] }, { it }))
            live.remove(node)
            return node
        }
        while (live.size > 1) {
            zero[nodes] = lowest()
            one[nodes] = lowest()
            count[nodes] = count[zero[nodes]] + count[one[nodes]]
            live.add(nodes++)
        }
        var bit = 0
        fun bits(n: Int): Int {
            var value = 0
            repeat(n) {
                require(at + bit / 8 < end)
                value = value * 2 + (rom.get(at + bit / 8).toInt() shr (7 - bit % 8) and 1)
                bit++
            }
            return value
        }
        fun symbol(): Int {
            var node = nodes - 1
            while (node > 257) node = if (bits(1) == 0) zero[node] else one[node]
            return node
        }
        val out = ByteArray(size)
        var pos = 0
        while (true) {
            val value = symbol()
            if (value == 257) break
            if (value < 256) {
                require(pos < size)
                out[pos++] = value.toByte()
                continue
            }
            var run = 3
            var kind = bits(2)
            while (kind == 3) {
                run += 84
                require(run <= size)
                kind = bits(2)
            }
            run += intArrayOf(0, 4, 20)[kind] + bits(2 + 2 * kind)
            val fill = symbol()
            require(fill < 256 && run <= size - pos)
            out.fill(fill.toByte(), pos, pos + run)
            pos += run
        }
        require(pos == size)
        return out
    }

    /** One picture inside a file. Its header says where the codes for bytes, runs and blanks begin. */
    fun picture(file: ByteArray, start: Int, size: Int): ByteArray {
        require(size in 1..LIMIT && start in 0..file.size - 8)
        fun byte(i: Int) = file[i].toInt() and 255
        val stop = start + 4 + byte(start) * 256 + byte(start + 1)
        require(byte(start + 2) * 256 + byte(start + 3) == size && stop <= file.size)
        val runs = byte(start + 4)
        val blanks = byte(start + 5)
        val long = byte(start + 6)
        val shift = byte(start + 7)
        require(runs in 128..blanks && blanks <= long && shift in 0..8)
        var at = start + 8
        fun next(): Int {
            require(at < stop)
            return byte(at++)
        }
        val out = ByteArray(size)
        var pos = 0
        while (pos < size) {
            val code = next()
            when {
                code < 128 -> {
                    val pair = code * 256 + next()
                    val back = (pair and (1023 shr shift)) + 1
                    val count = (pair shr (10 - shift)) + 2
                    require(back <= pos && count <= size - pos)
                    repeat(count) {
                        out[pos] = out[pos - back]
                        pos++
                    }
                }
                code < runs -> repeat(code - 127) {
                    require(pos < size)
                    out[pos++] = next().toByte()
                }
                else -> {
                    val fill = code < blanks
                    val count = if (fill) code - runs + 2 else if (code < long) code - blanks + 2 else (code - long) * 256 + next() + 2
                    require(count <= size - pos)
                    out.fill(if (fill) next().toByte() else 0, pos, pos + count)
                    pos += count
                }
            }
        }
        return out
    }
}
