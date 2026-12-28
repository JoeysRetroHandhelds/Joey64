package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/** The first cabinet in the collection. The game counts points in tens. */
internal object MuseumCabinet {
    private fun surround(c:Canvas) {
        c.drawColor(0xff10102a.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (x in -340..1580 step 48) for (y in 12..1080 step 48) {
            p.color = if (y<72 || y>1000) 0xffe48c63.toInt() else 0xff464d9e.toInt()
            c.drawRoundRect(x-6f,y-6f,x+6f,y+6f,6f,6f,p)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        surround(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.color = 0xffa81a3e.toInt()
        c.drawRect(24f,138f,1216f,942f,p)
        p.color = 0xff101028.toInt()
        c.drawRect(40f,154f,1200f,926f,p)
        c.drawBitmap(mark,null,RectF(40f,154.625f,1200f,901.375f),p)
    }

    // The arcade atlas stores its left texel in the low nibble.
    private val masks = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun ink(source:Bitmap):Bitmap = synchronized(masks) {
        masks.getOrPut(source) {
            val src = IntArray(64)
            source.getPixels(src,0,8,0,0,8,8)
            val white = IntArray(64) { if ((src[it xor 1] ushr 24)>0) -1 else 0 }
            Bitmap.createBitmap(white,8,8,Bitmap.Config.ARGB_8888)
        }
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val score = values.getValue("score")
        val high = values.getValue("high")
        if (score>high) return
        surround(c)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun panel(l:Int,t:Int,r:Int,b:Int,rad:Int,rgb:Long) {
            p.color = rgb.toInt()
            c.drawRoundRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),rad.toFloat(),rad.toFloat(),p)
        }
        panel(30,90,1210,990,68,0xffe33329)
        panel(42,102,1198,978,58,0xffffd642)
        panel(52,112,1188,968,48,0xff090416)
        panel(78,355,1162,938,32,0xff193be1)
        panel(86,363,1154,930,25,0xff000000)
        c.drawBitmap(art.getValue("@padded/marquee"),null,RectF(235f,122f,1005f,342f),Paint(Paint.FILTER_BITMAP_FLAG))
        val pixels = Paint()
        fun line(text:String,cy:Int,scale:Int) {
            val start = 620f - text.length*4*scale
            for ((i,ch) in text.withIndex()) {
                if (ch==' ') continue
                val left = start+(8*i+.5f)*scale
                val top = cy-3.5f*scale
                c.drawBitmap(ink(art.getValue(ch.toString())),null,
                    RectF(left,top,left+8*scale,top+8*scale),pixels)
            }
        }
        line("1UP",431,14)
        line((score*10).toString().padStart(2,'0'),555,20)
        panel(145,644,1095,650,3,0xff193be1)
        line("HIGH SCORE",716,12)
        line((high*10).toString().padStart(2,'0'),838,20)
    }
}
