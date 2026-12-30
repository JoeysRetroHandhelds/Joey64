package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** North Sea island. The terrain uses 16-pixel tiles. The shop and bridge
 * sprites have separate placement records and their own palettes. */
internal object NorthIsland {
    private const val LEFT = 17
    private const val TOP = 11
    private const val W = 32*16
    private const val H = 28*16

    fun title(c:Canvas, image:Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(19,0,277,194),RectF(0f,0f,1240f,1080f),p)
    }

    fun map(bytes:ByteArray):Map<String,Bitmap> {
        // Skip the per-frame display list pointers between the immutable banks.
        require(bytes.size == 0xf8f8+0xc2f8+0x19c00)
        fun byte(at:Int):Int {
            val i = when (at) {
                in 0x211000 until 0x2208f8 -> at-0x211000
                in 0x220908 until 0x22cc00 -> at-0x220908+0xf8f8
                in 0x22cd00 until 0x246900 -> at-0x22cd00+0xf8f8+0xc2f8
                else -> error("Island art offset")
            }
            return bytes[i].toInt() and 255
        }
        fun word(at:Int) = (byte(at) shl 8) or byte(at+1)
        fun address(at:Int) = (byte(at+1) shl 16) or word(at+2)
        fun rgb(v:Int) = -0x1000000 or ((v shr 11)*255/31 shl 16) or
            ((v shr 6 and 31)*255/31 shl 8) or ((v shr 1 and 31)*255/31)
        val pixels = IntArray(W*H)
        fun place(objectArt:Boolean, id:Int, col:Int, row:Int, flip:Int) {
            require(id in 0 until if (objectArt) 91 else 365)
            val record = (if (objectArt) 0x22c0a0 else 0x21db58)+id*32
            val start = address(record+28)
            val width = word(record+8)
            val height = word(record+10)
            val shadow = objectArt && address(record+24)==0x22cbf0
            val palette = if (objectArt) 0x246700+(address(record+24)-0x22cc00)*2
                else 0x22bf88+byte(record+5)*32
            val x = (col-LEFT)*16
            val y = (row-TOP)*16
            require(width in 1..256 && height in 1..256)
            if (x>=W || y>=H || x+width<=0 || y+height<=0) return
            val colors = IntArray(16) { rgb(word(palette+2*it)) }
            for (j in maxOf(0,-y) until minOf(height,H-y)) {
                val v = if (flip and 2 != 0) height-1-j else j
                for (i in maxOf(0,-x) until minOf(width,W-x)) {
                    val u = if (flip and 1 != 0) width-1-i else i
                    val pair = byte((start+(v*width+u)/2) xor ((v and 1)*4))
                    val color = if (u%2==0) pair shr 4 else pair and 15
                    if (objectArt && color==0) continue
                    val pos = (y+j)*W+x+i
                    pixels[pos] = if (shadow) -0x1000000 or ((pixels[pos] and 0xfefefe) shr 1)
                        else colors[color]
                }
            }
        }
        for (row in TOP until 39) for (col in LEFT until 49) {
            val i=row*108+col
            val id=word(0x21106c+2*i)
            place(false,if (id==0) 1 else id-1,col,row,byte(0x213154+i))
        }
        for (i in 0 until 694) {
            val a=0x21a480+i*8
            if (byte(a+6) in 1..8) place(true,word(a+4),word(a),word(a+2),byte(a+7))
        }
        return mapOf("island" to Bitmap.createBitmap(pixels,W,H,Bitmap.Config.ARGB_8888))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("island"),null,RectF(0f,0f,1240f,1080f),p)
        val x=(values.getValue("east")/4f-LEFT*16)*1240/W
        val y=(values.getValue("south")/4f-(TOP-1)*16)*1080/H
        p.color=0xff172235.toInt()
        c.drawCircle(x,y,25f,p)
        p.color=-1
        c.drawCircle(x,y,21f,p)
        p.color=0xffef4122.toInt()
        c.drawCircle(x,y,15f,p)
    }
}
