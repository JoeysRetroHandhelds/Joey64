package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Size-prefixed LZSS with a zero-filled sliding window. */
internal object RingTextures {
    fun unpack(rom:ByteBuffer,start:Int,length:Int,size:Int):ByteBuffer {
        require(length in 6..1048576 && size in 1..1048576 && start in 0..rom.limit()-length)
        val source=rom.duplicate().order(ByteOrder.BIG_ENDIAN)
        source.position(start)
        source.limit(start+length)
        require(source.int==size)
        val window=ByteArray(4096)
        var cursor=0xfee
        val output=ByteBuffer.allocate(size)
        fun emit(b:Byte) {
            output.put(b)
            window[cursor]=b
            cursor=(cursor+1) and 4095
        }
        while(output.hasRemaining()) {
            val flags=source.get().toInt()
            for(bit in 0..7) {
                if(!output.hasRemaining()) break
                if(flags and (1 shl bit)!=0) emit(source.get())
                else {
                    val low=source.get().toInt() and 255
                    val high=source.get().toInt()
                    val offset=low or ((high and 240) shl 4)
                    val count=3+(high and 15)
                    require(count<=output.remaining())
                    repeat(count) { emit(window[(offset+it) and 4095]) }
                }
            }
        }
        require(!source.hasRemaining())
        output.flip()
        return output
    }
}
