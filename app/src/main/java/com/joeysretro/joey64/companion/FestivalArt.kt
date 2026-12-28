package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Goemon PIC. Each change starts a run and can propagate down a chain of nearby columns. */
internal object FestivalArt {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(length in 14..262144 && start in 0..rom.limit()-length)
        val src = rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        src.limit(start+length)
        src.position(start)
        require(src.int == 0x5049431a || src.getInt(start) == 0x3030301a)
        src.position(start+8)
        val depth = src.get().toInt()
        val w = src.short.toInt()
        val h = src.short.toInt()
        require(depth == 8 || depth == 15 || depth == 16)
        require(w in 1..512 && h in 1..512 && size == w*h*(if (depth == 8) 1 else 2))
        var bits = 0
        var left = 0
        fun read(n: Int): Int {
            while (left < n) {
                bits = (bits shl 8) or (src.get().toInt() and 255)
                left += 8
            }
            left -= n
            return (bits ushr left) and ((1 shl n)-1)
        }

        // References identify stable slots. Only their eviction order changes.
        val colors = IntArray(128)
        val order = ArrayList<Int>(128)
        repeat(128) { order.add((it+1) and 127) }
        fun color(): Int {
            if (depth == 8) return read(8)
            val slot = if (read(1) != 0) {
                val index = read(7)
                order.remove(index)
                index
            } else {
                val index = order.removeAt(0)
                val grba = if (depth == 15) read(15)*2+1 else read(16)
                colors[index] = ((grba and 0x07c0) shl 5) or
                    ((grba and 0xf800) ushr 5) or (grba and 63)
                index
            }
            order.add(slot)
            return colors[slot]
        }

        val changes = IntArray(w*h) { -1 }
        var at = -1
        while (true) {
            var n = 1
            while (read(1) != 0) require(++n <= 19)
            at += (1 shl n)-1+read(n)
            if (at >= changes.size) break
            val pixel = color()
            changes[at] = pixel
            if (read(1) == 0) continue
            var x = at%w
            var y = at/w
            while (true) {
                val step = read(2)
                if (step != 0) x += step-2
                else if (read(1) == 0) break
                else x += if (read(1) == 0) -2 else 2
                require(++y < h && x in 0 until w)
                changes[y*w+x] = pixel
            }
        }
        require(!src.hasRemaining())
        val out = ByteBuffer.allocate(size)
        var last = 0
        for (change in changes) {
            if (change >= 0) last = change
            if (depth == 8) out.put(last.toByte())
            else out.putShort((if (depth == 15 && last == 1) 0 else last).toShort())
        }
        out.flip()
        return out
    }
}
