package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Flying Dragon builds its title from separate model, ornament and portrait
 * banks. Skipping the intro can leave the portrait slot occupied by other art. */
internal object TempleTitle {
    fun unpack(rom: ByteBuffer, at: Int, length: Int, size: Int, stage:Boolean=false): ByteArray {
        require(size in 1..78752 && length >= 5 && at in 0..rom.limit()-length)
        val src = rom.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        src.position(at)
        src.limit(at+length)
        require(src.int == size)
        val out = ByteArray(size)
        var next = 0
        fun byte() = src.get().toInt() and 255
        while (next < size) {
            val flags = byte()
            for (bit in 7 downTo 0) {
                if (next == size) break
                val code = byte()
                if (flags and (1 shl bit) == 0) {
                    out[next++] = code.toByte()
                } else {
                    val short = code < 128
                    val distance = 1 + if (short) code else (code and 15)*256 + byte()
                    val count = if (short) 2 else (code ushr 4 and 7)+1
                    require(distance <= next)
                    // The final copy in the palette banks extends into alignment padding.
                    repeat(minOf(count,size-next)) {
                        out[next] = out[next-distance]
                        next++
                    }
                }
            }
        }
        // The stage directory stores the next aligned bank address as its end.
        require(!src.hasRemaining() || stage && src.remaining()<32)
        return out
    }

    fun plane(rom: ByteBuffer): ByteArray {
        val raw = ByteArray(512*152)
        val model = unpack(rom,0x790be0,10762,20952)
        model.copyInto(raw,0,40,40+0x25d0)
        val commands = ByteBuffer.wrap(model)
        val dst = ByteBuffer.wrap(raw)
        // Convert the packed model commands to the same vertex loads and pairs
        // of triangles that the existing title renderer reads in game memory.
        for (i in 0x25d0 until 0x51a8 step 8) {
            val command = commands.getLong(40+i)
            when (model[41+i].toInt()) {
                8 -> {
                    val count = (command ushr 39 and 127).toInt()
                    val slot = (command ushr 32 and 127).toInt()
                    val vertex = (command and 65535).toInt()
                    require(count in 1..32 && slot+count<=64 && (vertex+count)*16<=0x25d0)
                    dst.putInt(i,0x04000000 or (slot shl 17) or (count shl 10) or (count*16-1))
                    dst.putInt(i+4,0x8003c670.toInt()+vertex*16)
                }
                10 -> {
                    raw[i] = 0xb1.toByte()
                    for (j in 0..5) {
                        val index = (command ushr (35-7*j) and 127).toInt()
                        require(index < 64)
                        raw[i+1+j+j/3] = (2*index).toByte()
                    }
                }
                else -> error("Unknown title command")
            }
        }
        unpack(rom,0x78e1a0,10806,32928).copyInto(raw,41*512,120,120+56*512)
        unpack(rom,0x7935f0,4389,10480).copyInto(raw,97*512,56,56+19*512)
        unpack(rom,0x794cc0,1070,3680).copyInto(raw,116*512,32,64)
        unpack(rom,0x7950f0,304,896).copyInto(raw,117*512,32,64)
        unpack(rom,0x876d40,0x236c,16920).copyInto(raw,118*512,24)
        return raw
    }
}
