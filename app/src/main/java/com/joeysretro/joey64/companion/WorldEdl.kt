package com.joeysretro.joey64.companion

import java.nio.ByteBuffer

/** Cruis'n World EDL81 texture streams rebuild their trees between blocks.
 * The bit cursor, previous code length and copy history span all blocks.
 * Uses the same symbol coding as PageBanks.edlGlyph.
 */
internal object WorldEdl {
    fun decode(src: ByteBuffer, start: Int, size: Int, outputSize: Int): ByteBuffer {
        require(size in 16..1048576 && size%4==0 && start in 0..src.limit()-size)
        require(outputSize in 1..1048576)
        require(src.getInt(start)==0x45444c81 && src.getInt(start+4)==size && src.getInt(start+8)==outputSize)
        var bit=0
        fun take(n:Int):Int {
            require(bit+n<=(size-12)*8)
            var value=0
            repeat(n) { k ->
                val word=src.getInt(start+12+(bit/32)*4)
                value=value or (((word ushr (bit%32)) and 1) shl k)
                bit++
            }
            return value
        }
        var previous=0
        fun tree(limit:Int):()->Int {
            val count=take(9)
            require(count<=limit)
            val levels=Array(16) { mutableListOf<Int>() }
            repeat(count) { symbol ->
                if(take(1)!=0) previous=take(4)
                if(previous!=0) levels[previous].add(symbol)
            }
            return fun():Int {
                var path=0
                for(depth in 1..15) {
                    path=path*2+take(1)
                    if(path<levels[depth].size) return levels[depth][path]
                    path-=levels[depth].size
                }
                error("Invalid EDL symbol")
            }
        }
        fun expand(index:Int,span:Int):Int {
            val shift=index/span-1
            return if(shift<=0) index else ((span+index%span) shl shift)+take(shift)
        }
        val pixels=ByteArray(outputSize)
        var at=0
        do {
            val begin=at
            require(take(1)==1)
            val literal=tree(286)
            val distance=tree(30)
            while(true) {
                val code=literal()
                if(code==256) break
                if(code<256) {
                    require(at<pixels.size)
                    pixels[at++]=code.toByte()
                } else {
                    val length=if(code==285) 258 else 3+expand(code-257,4)
                    val back=1+expand(distance(),2)
                    require(back<=at && at+length<=pixels.size)
                    repeat(length) {
                        pixels[at]=pixels[at-back]
                        at++
                    }
                }
            }
            require(at>begin)
        } while(take(1)==0)
        require(at==outputSize)
        return ByteBuffer.wrap(pixels)
    }
}
