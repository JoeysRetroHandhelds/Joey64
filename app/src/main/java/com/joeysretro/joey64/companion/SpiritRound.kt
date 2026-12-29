package com.joeysretro.joey64.companion

import android.graphics.*

internal object SpiritRound {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Texture rectangles use quarter pixels. The two bars drain in opposite directions.
    fun fraction(word:Int,first:Boolean):Float {
        val edge=(word ushr 12) and 4095
        return ((if (first) 576-edge else edge-712)/404f).coerceIn(0f,1f)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        c.drawColor(0xff060e24.toInt())
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val src=Rect(0,0,101,8)
        fun bar(label:String,key:String,y:Float,first:Boolean) {
            c.drawBitmap(art.getValue(label),null,RectF(140f,y,1100f,y+208f),p)
            val dst=RectF(64f,y+246f,1175f,y+358f)
            c.drawBitmap(art.getValue("red"),src,dst,p)
            val w=1111f*fraction(v.getValue(key),first)
            c.save()
            c.clipRect(if(first) 1175f-w else 64f,dst.top,if(first) 1175f else 64f+w,dst.bottom)
            c.drawBitmap(art.getValue("green"),src,dst,p)
            c.restore()
        }
        bar("one","left",91f,true)
        bar("two","right",631f,false)
    }
}
