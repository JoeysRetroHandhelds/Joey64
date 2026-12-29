package com.joeysretro.joey64.companion

/** The Japanese title stores CI4 squares in 16-column strips, with a palette
 * change at each of the two seams between the blue and red lettering. */
internal object StadiumMark {
    fun pixels(raw: ByteArray, colors: IntArray): IntArray {
        val out = IntArray(448*224)
        fun row(bank:Int, first:Int, count:Int, x:Int, y:Int, palette:(Int)->Int) {
            for (col in 0 until count) {
                val tile = first+col
                val start = bank + tile/16*8192 + tile%16*16
                val base = 16*palette(x/32+col)
                for (j in 0..31) for (i in 0..31) {
                    val pair = raw[(start+j*256+i/2) xor 3].toInt()
                    val color = colors[base + ((pair shr (if (i%2==0) 4 else 0)) and 15)]
                    if (color ushr 24 != 0) out[(y+j)*448+x+32*col+i] = color
                }
            }
        }
        row(0x600,1,10,64,0){0}
        for (r in 1..4) row(0x600,r*11,11,64,r*32){0}
        fun lettering(col:Int) = when {
            col<8 -> 22
            col==8 -> 25
            else -> 1
        }
        row(0x8600,10,14,0,64,::lettering)
        row(0xa600,8,14,0,96,::lettering)
        row(0xa600,24,13,32,128,::lettering)
        row(0xa600,37,14,0,160,::lettering)
        row(0x8600,0,10,64,192){14}
        return out
    }
}
