package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** Nintama Gallery. The mountain scene uses 32-pixel tiles with repeated sky and water. */
internal object NinjaTiles {
    fun landscape(raw: ByteArray, colors: IntArray): IntArray {
        val tiles = List(20) { 0 } + (1..44) + List(6) { 44 } + (45..48) +
            List(6) { 44 } + listOf(49,50) + List(6) { 44 } + (51..57) +
            List(5) { 44 } + (58..217) + List(40) { 218 }
        return IntArray(640*480) { n ->
            val x = n%640
            val y = n/640
            val t = tiles[y/32*20+x/32]
            val palette = when (t) {
                in 0..40, in 186..218 -> 2
                in 41..55, in 58..65 -> 3
                in 56..57, in 70..77 -> 0
                in 66..69, in 86..89, in 106..110 -> 8
                in 78..117 -> 4
                in 118..119, in 138..145 -> 12
                in 120..157 -> 1
                in 158..177 -> 5
                else -> 9
            }
            val pos = if (t == 0) 16 else (t/16*32+y%32)*256+t%16*16+x%32/2
            val v = raw[pos xor 3].toInt() and 255
            colors[palette*16 + if (x%2 == 0) v shr 4 else v and 15]
        }
    }

    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        if (left < -100) c.drawBitmap(image,Rect(0,0,1,480),RectF(left,0f,-100f,1080f),p)
        if (right > 1340) c.drawBitmap(image,Rect(639,0,640,480),RectF(1340f,0f,right,1080f),p)
        c.drawBitmap(image,null,RectF(-100f,0f,1340f,1080f),p)
    }

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        fun picture(key:String, sx:Int, sy:Int, w:Int, h:Int, x:Int, y:Int, size:Int) {
            c.drawBitmap(art.getValue(key),Rect(sx,sy,sx+w,sy+h),
                RectF(x.toFloat(),y.toFloat(),(x+size).toFloat(),y+size*h.toFloat()/w),paint)
        }
        fun number(n:Int, center:Float, y:Int, w:Int) {
            val run=PageStrip(c,paint)
            for (i in 0..1) {
                val x=(if (i==0) n/10 else n%10)*16
                run.tile(art.getValue("glyphs"),i*w.toFloat(),y.toFloat(),w.toFloat(),2f*w,Rect(x,32,x+16,64))
            }
            run.draw(center)
        }
        c.drawColor(0xff000020.toInt())
        paint.color = 0xff000000.toInt()
        for (j in 0..12) for (i in -12..26) if ((i+j)%2 == 0)
            c.drawRect(i*90f,j*90f,i*90f+90,j*90f+90,paint)
        picture("glyphs",0,0,96,32,42,42,264)
        number(values.getValue("stage"),366f,40,46)
        number(values.getValue("clock")/180,620f,16,66)
        for (i in 0 until values.getValue("life")) picture("face",0,0,32,32,1100-112*i,38,96)
        for (i in 0..48) {
            val x = 32+i%7*122
            val y = 178+i/7*122
            val cell = values.getValue("tile$i")
            picture("floor",76,8,48,24,x,y,122)
            picture("floor",76,16,48,16,x,y+61,122)
            picture("floor",324,16,48,8,x,y+101,122)
            when (cell) {
                in 1..4 -> picture("target",(cell-1)%2*48,(cell-1)/2*48,48,48,x,y,122)
                in 100..106 -> picture("block",0,0,48,48,x,y,122)
                12 -> picture("face",0,0,32,32,x+9,y+9,104)
            }
        }
        c.drawCenteredImage(art.getValue("glyphs"),Rect(0,64,192,96),1064f,395f,296f,296f/6,paint)
        c.drawCenteredImage(art.getValue("target"),Rect(0,0,96,96),1064f,468f,296f,296f,paint)
    }
}
