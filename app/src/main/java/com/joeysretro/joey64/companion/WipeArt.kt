package com.joeysretro.joey64.companion

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Wipeout 64 title still. The CMP stream holds columns of bottom-up TIM tiles. */
internal object WipeArt {
    fun decode(rom: ByteBuffer, start: Int, length: Int, size: Int): ByteBuffer {
        val tileBytes = 1504
        require(size==80*tileBytes && length in 1..2*size && start in 0..rom.limit()-length)
        val input = rom.duplicate()
        input.position(start)
        input.limit(start+length)
        var word = 0
        var left = 0
        fun bits(n: Int): Int {
            while (left<n) {
                require(input.hasRemaining())
                word = (word shl 8) or (input.get().toInt() and 255)
                left += 8
            }
            left -= n
            return (word ushr left) and ((1 shl n)-1)
        }
        val ring = ByteArray(8192)
        val tiles = ByteArray(size)
        var pos = 0
        while (true) {
            val literal = bits(1)!=0
            val offset = if (literal) 0 else bits(13)
            if (!literal && offset==0) break
            val count = if (literal) 1 else bits(4)+3
            require(count<=size-pos)
            for (i in 0 until count) {
                val value = if (literal) bits(8).toByte() else ring[(offset+i) and 8191]
                ring[(pos+1) and 8191] = value
                tiles[pos++] = value
            }
        }
        require(pos==size && !input.hasRemaining())
        val src = ByteBuffer.wrap(tiles).order(ByteOrder.LITTLE_ENDIAN)
        val frame = ByteBuffer.allocate(320*240*2)
        for (tile in 0 until 80) {
            val base = tile*tileBytes
            require(src.getInt(base)==16 && src.getInt(base+4)==9 && src.getInt(base+8)==524)
            require(src.getInt(base+16)==0x10100 && src.getInt(base+532)==972)
            require(src.getInt(base+540)==0x1e0010)
            val palette = ShortArray(256) {
                val v = src.getShort(base+20+it*2).toInt() and 65535
                // The opaque title also uses zero for black.
                (((v and 31) shl 11) or ((v and 992) shl 1) or ((v and 31744) ushr 9) or 1).toShort()
            }
            for (row in 0 until 30) {
                val y = (7-tile%8)*30+row
                val x = tile/8*32
                for (col in 0 until 32) {
                    val index = tiles[base+544+row*32+col].toInt() and 255
                    frame.putShort(2*(y*320+x+col),palette[index])
                }
            }
        }
        return frame
    }
}
