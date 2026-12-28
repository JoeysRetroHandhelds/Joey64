package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** BFF2 raster packets used by Puzzle League. Offsets point past the image name. */
internal object PuzzleBff {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        require(length in 2..524288 && start in 0..rom.limit()-length && size in 1..524288)
        val input = rom.duplicate()
        input.limit(start+length)
        input.position(start)
        val pixels = ByteArray(size)
        var pos = 0
        while (input.hasRemaining()) {
            val code = input.get().toInt() and 255
            if (code < 128) {
                val count = code+1
                require(count <= size-pos && count <= input.remaining())
                input.get(pixels,pos,count)
                pos += count
            } else {
                val width = if (code < 192) 1 else ((code ushr 4)-11)*2
                val copies = 2+(code and (if (width == 1) 63 else 15))
                require(width*copies <= size-pos && width <= input.remaining())
                input.get(pixels,pos,width)
                val first = pos
                pos += width
                repeat(copies-1) {
                    pixels.copyInto(pixels,pos,first,first+width)
                    pos += width
                }
            }
        }
        require(pos == size)
        return ByteBuffer.wrap(pixels)
    }
}
