package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** The Clancer banks mix literal runs, repeats and references to the two previous rows. */
internal object TreasureArt {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(length in 2..1048576 && start in 0..rom.limit()-length && size in 1..1048576)
        val data = rom.duplicate().apply { position(start); limit(start+length) }
        val out = ByteArray(size)
        var end = 0
        var stride = 4
        fun read(): Int {
            require(data.hasRemaining())
            return data.get().toInt() and 255
        }
        fun repeatByte(value: Byte, count: Int) {
            require(count <= size-end)
            out.fill(value,end,end+count)
            end += count
        }
        fun copy(distance: Int, count: Int) {
            require(distance in 1..end && count <= size-end)
            repeat(count) {
                out[end] = out[end-distance]
                end++
            }
        }
        while (true) {
            val cmd = read()
            val count = (cmd and 15)+1
            when (cmd) {
                in 0..127 -> {
                    val line = cmd ushr 4
                    copy(if (line < 5) stride+line-2 else 2*stride+line-6, count)
                }
                128 -> stride = read()*256 + read()
                in 129..159 -> copy(read(),cmd-127)
                in 160..191 -> {
                    val n = cmd-159
                    require(n <= size-end && n <= data.remaining())
                    data.get(out,end,n)
                    end += n
                }
                in 192..207 -> repeatByte(read().toByte(), count+1)
                in 208..223 -> repeatByte(0,count)
                in 224..254 -> {
                    require(end > 0)
                    repeatByte(out[end-1],if (cmd < 240) count*16 else count)
                }
                else -> {
                    require(end == size && !data.hasRemaining())
                    return ByteBuffer.wrap(out)
                }
            }
        }
    }
}
