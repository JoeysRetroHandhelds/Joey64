package com.joeysretro.joey64.companion

import android.graphics.*

internal object BeatClock {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,188,240,248),RectF(0f,0f,1240f,1080f),p)
        c.drawCenteredImage(image,Rect(0,0,280,188),620f,60f,1380f,960f,p)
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
        fun row(numbers:IntArray,y:Float,w:Float,h:Float) {
            val strip=PageStrip(c,p)
            for ((i,d) in numbers.withIndex()) {
                val glyph=art.getValue("clock")
                if (d==10) {
                    // Leave daylight between the two dots of the native colon.
                    // Its touching outlines read as an eight at panel scale.
                    for (j in 0..1) {
                        val top=101+j*4
                        strip.tile(glyph,w*(i+.275f),y+h*(.10f+j*.44f),w*.45f,h*.36f,
                            Rect(2,top,6,top+4))
                    }
                } else strip.tile(glyph,w*i,y,w,h,Rect(0,d*10,8,d*10+10))
            }
            strip.draw(620f)
        }
        row(intArrayOf(v.getValue("home"),11,v.getValue("away")),164f,160f,200f)
        row(digits(v.getValue("ticks")),508f,272f,340f)
    }
}
