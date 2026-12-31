package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object SteelArena {
    // The two columns of logo tiles follow the background in the same sheet.
    fun compose(mark:Bitmap):Bitmap {
        val pixels = IntArray(320*416)
        mark.getPixels(pixels,0,320,0,0,320,416)
        for (y in 0 until 160) for (x in 32 until 288) {
            val color = pixels[(256+y)*320+x]
            if (color<0) pixels[(y+53)*320+x+(if (x<160) 5 else 0)] = color
        }
        return Bitmap.createBitmap(pixels,320,256,Bitmap.Config.ARGB_8888)
    }

    fun title(c:Canvas,mark:Bitmap) {
        c.drawColor(0xff141324.toInt())
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.color = 0xffc82446.toInt()
        c.drawRect(10f,42f,1230f,1038f,p)
        p.color = 0xffced2e8.toInt()
        c.drawRect(17f,54f,1223f,1026f,p)
        c.drawBitmap(mark,null,RectF(20f,60f,1220f,1020f),p)
    }

    // Clear dark compression speckles outside the blue timer digits.
    private val digits = java.util.WeakHashMap<Bitmap,Bitmap>()
    private fun clean(src:Bitmap):Bitmap = synchronized(digits) {
        digits.getOrPut(src) {
            val w = src.width
            val h = src.height
            val px = IntArray(w*h)
            src.getPixels(px,0,w,0,0,w,h)
            for (i in px.indices) if ((px[i] and 255)<40) px[i]=0
            Bitmap.createBitmap(px,w,h,Bitmap.Config.ARGB_8888)
        }
    }

    // Every name sits at its own place in an equal sheet.
    private val lettering = java.util.WeakHashMap<Bitmap,Rect>()
    internal fun letters(src:Bitmap):Rect = synchronized(lettering) {
        lettering.getOrPut(src) {
            val w = src.width
            val px = IntArray(w*src.height)
            src.getPixels(px,0,w,0,0,w,src.height)
            val seen = px.indices.filter { px[it] ushr 24 > 0 }
            require(seen.isNotEmpty())
            Rect(seen.minOf { it%w },seen.first()/w,seen.maxOf { it%w }+1,seen.last()/w+1)
        }
    }

    /** The game shows its endless sign for that time limit, and always in practice. */
    fun endless(values:Map<String,Int>) = values.getValue("limit")==120 || values.getValue("mode")==4

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        c.drawColor(0xff100d1e.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        fun panel(l:Int,t:Int,r:Int,b:Int,color:Long) {
            p.color = color.toInt()
            c.drawRect(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat(),p)
        }
        for (i in 0..4) {
            panel(-340,164+i*26,310,175+i*26,0xff991b3b)
            panel(930,164+i*26,1580,175+i*26,0xff3c48ac)
        }
        panel(310,50,930,393,0xff9592ae)
        panel(319,59,921,384,0xff27223c)
        panel(328,68,912,375,0xff04040c)
        val time = values.getValue("time")
        if (endless(values)) {
            c.drawBitmap(clean(art.getValue("@padded/endless")),null,RectF(356f,78f,900f,366f),p)
        } else for (i in 0..1) {
            val x = 338f+i*276f
            val digit = if (i==0) time/10 else time%10
            c.drawBitmap(clean(art.getValue("@padded/"+digit)),null,RectF(x,78f,x+288,366f),p)
        }
        fun fighter(key:String,top:Int,accent:Long,mirror:Boolean) {
            panel(44,top,1196,top+262,accent)
            panel(52,top+8,1188,top+254,0xffb9b7c9)
            val name = art.getValue("@padded/"+key)
            val part = letters(name)
            val half = (part.right-part.left)*5f
            val tall = (part.bottom-part.top)*5f
            c.drawBitmap(name,part,RectF(620-half,top+97-tall,620+half,top+97+tall),p)
            panel(74,top+184,1166,top+242,0xff171123)
            // The HUD clips a 72-texel strip measured from the timer end.
            val width = (values.getValue(key)*72/250)*15f
            c.save()
            if (mirror) {
                c.translate(1240f,0f)
                c.scale(-1f,1f)
            }
            c.clipRect(1160-width,top+190f,1160f,top+236f)
            c.drawBitmap(art.getValue("bar"),null,RectF(80f,top+190f,1160f,top+236f),p)
            c.restore()
        }
        fighter("left",438,0xffb71a31,false)
        fighter("right",744,0xff3053d1,true)
    }
}
