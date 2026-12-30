package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object ShogiDesk {
    fun title(c: Canvas, image: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff000000.toInt())
        c.drawBitmap(image,Rect(60,22,580,338),RectF(0f,0f,1240f,1080f),p)
    }

    /** The high bit marks the opponent. The empty square is zero. */
    fun piece(code: Int): Int = when (val id = code and 127) {
        in 1..12 -> id-1
        14,15 -> id-2
        else -> -1
    }

    // A promoted move sets the high bit. Square 81 means no destination yet.
    fun destination(raw: Int): Int = (raw and 127).takeIf { it < 81 } ?: -1

    fun draw(c: Canvas, art: Map<String,Bitmap>, values: Map<String,Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        fun strip(key:String, n:Int, w:Int, h:Int, x:Float, y:Float, width:Float, height:Float) {
            c.drawBitmap(art.getValue(key),Rect(0,n*h,w,(n+1)*h),RectF(x,y,x+width,y+height),p)
        }
        val lesson = "stone0" in art
        val shape = if (lesson) LessonBoard.pieceShape() else null
        if (lesson) {
            for (i in -12..24) for (j in 0..8)
                strip("side",0,32,32,i*128f,j*128f,129f,129f)
        } else for (i in -12..24) for (j in 0..10)
            strip("side",1+j%4,64,16,i*128f,j*108f,129f,109f)
        val left = 116f
        val top = 36f
        val step = 112f
        if (lesson) {
            for (j in 0..5) for (i in 0..2)
                strip("wood",j*6+i,32,16,620f-1063f/2+i*354,6f+j*178,355f,179f)
        } else for (j in 0..5) for (i in 0..3)
            strip("wood",j*3+i%2,64,32,left-26+i*265,6f+j*178,266f,179f)
        p.color = 0xff251708.toInt()
        for (i in 0..9) {
            val x = left+step*i
            val y = top+step*i
            c.drawRect(x-2,top-2,x+2,top+step*9+2,p)
            c.drawRect(left-2,y-2,left+step*9+2,y+2,p)
        }
        fun mark(at:Int) {
            if (at !in 0..80) return
            val x = left+step*(at%9)
            val y = top+step*(at/9)
            if (lesson) {
                LessonBoard.mark(c,p,x,y)
                return
            }
            for (i in 0..8) if (i != 4)
                strip("cursor",if (i<4) i else i-1,16,16,x+i%3*37,y+i/3*37,38f,38f)
        }
        for (sq in 0..80) {
            val code = values.getValue("sq$sq")
            val id = piece(code)
            if (id < 0) continue
            c.save()
            c.translate(left+step*(sq%9)+56,top+step*(sq/9)+56)
            if (code >= 128) c.rotate(180f)
            if (shape != null) {
                c.clipPath(shape)
                strip("stone$id",0,32,32,-57f,-50f,114f,100f)
            } else for (i in 0..8) strip(if (id<7) "pieces" else "upper",id%7*9+i,16,16,
                -75f+(i%3)*50,-75f+(i/3)*50,50f,50f)
            c.restore()
        }
        // The two move records keep the most recent destination for each side.
        mark(destination(values.getValue("firstTo")))
        mark(destination(values.getValue("secondTo")))
    }
}
