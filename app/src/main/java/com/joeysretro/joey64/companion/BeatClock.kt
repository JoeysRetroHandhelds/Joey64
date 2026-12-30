package com.joeysretro.joey64.companion

import android.graphics.*

internal object BeatClock {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,188,240,248),RectF(0f,0f,1240f,1080f),p)
        c.drawBitmap(image,Rect(0,0,280,188),RectF(-70f,60f,1310f,1020f),p)
    }

    fun digits(ticks:Int):IntArray {
        val seconds=ticks/30
        return intArrayOf(seconds/60,10,seconds%60/10,seconds%10)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val dst=RectF()
        fun put(key:String,x:Float,y:Float,w:Float,h:Float) {
            dst.set(x,y,x+w,y+h)
            c.drawBitmap(art.getValue(key),null,dst,p)
        }
        put("sky",0f,0f,1240f,1080f)
        p.alpha=110
        for (x in 0..3) for (y in 0..3) put("net",310f*x,310f*y,310f,310f)
        p.alpha=255
        put("left",24f,156f,342f,216f)
        put("right",874f,156f,342f,216f)
        fun glyph(d:Int,x:Float,y:Float,w:Float,h:Float) {
            dst.set(x,y,x+w,y+h)
            c.drawBitmap(art.getValue("clock"),Rect(0,d*10,8,d*10+10),dst,p)
        }
        glyph(v.getValue("home"),380f,164f,160f,200f)
        glyph(11,540f,164f,160f,200f)
        glyph(v.getValue("away"),700f,164f,160f,200f)
        for ((i,d) in digits(v.getValue("ticks")).withIndex()) {
            glyph(d,76f+272*i,508f,272f,340f)
        }
    }
}
