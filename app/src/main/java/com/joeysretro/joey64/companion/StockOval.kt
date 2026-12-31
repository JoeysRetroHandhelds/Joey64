package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF

internal object StockOval {
    private val titles=java.util.WeakHashMap<Bitmap,Bitmap>()

    // Continue the road across the three small print lines below the cars.
    private fun road(mark:Bitmap):Bitmap = synchronized(titles) {
        titles.getOrPut(mark) {
            val pixels=IntArray(320*240)
            mark.getPixels(pixels,0,320,0,0,320,240)
            for (y in 205..225) {
                val left=when {
                    y<213 -> 146
                    y<220 -> 109-(y-213)
                    else -> 205
                }
                for (x in left..287) {
                    val row=226+(225-y)%14
                    val road=pixels[row*320+(if (x<170) x+65 else x)]
                    val light=(x+5*y-1244).coerceIn(0,24)
                    val shade=pixels[224*320+108]
                    val bumper=if (x<128) pixels[211*320+108] else pixels[207*320+139]
                    val blend=(x+6*y-1384).coerceIn(0,24)
                    val lip=if (x in 146..169) (6-kotlin.math.abs(x+6*y-1390)).coerceAtLeast(0) else 0
                    fun channel(shift:Int):Int {
                        fun part(rgb:Int)=(rgb ushr shift) and 255
                        val base=(part(bumper)*(24-blend)+part(shade)*blend)/24
                        val dark=(base*(6-lip)+part(pixels[208*320+142])*lip)/6
                        return ((part(road)*light+dark*(24-light))/24) shl shift
                    }
                    pixels[y*320+x]=0xff000000.toInt() or channel(16) or channel(8) or channel(0)
                }
            }
            Bitmap.createBitmap(pixels,320,240,Bitmap.Config.ARGB_8888)
        }
    }

    private fun flags(c:Canvas) {
        c.drawColor(0xff101116.toInt())
        val p=Paint()
        p.color=0xff474b54.toInt()
        for (x in -11..10) for (y in 0..11) {
            if ((x+y)%2==0) c.drawRect(620+x*90f,y*90f,710+x*90f,y*90f+90,p)
        }
        for (y in listOf(30f,1020f)) {
            p.color=0xffec243a.toInt()
            c.drawRect(-340f,y,300f,y+30,p)
            p.color=0xffffcf25.toInt()
            c.drawRect(300f,y,940f,y+30,p)
            p.color=0xff187cea.toInt()
            c.drawRect(940f,y,1580f,y+30,p)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        flags(c)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        p.color=0xffffcf25.toInt()
        c.drawRect(20f,88f,1220f,992f,p)
        c.drawBitmap(road(mark),null,RectF(28f,96f,1212f,984f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff25262b.toInt())
        for (i in -3..2) {
            val x=620+480f*i
            c.drawBitmap(art.getValue("pave"),null,RectF(x,600f,x+480,1080f),p)
            for (j in 0..2) {
                val y=120f*j
                c.drawBitmap(art.getValue("crowd"),null,RectF(x,y,x+480,y+120),p)
            }
            c.drawBitmap(art.getValue("line"),null,RectF(x,890f,x+480,1370f),p)
        }
        c.drawBitmap(art.getValue("tower"),null,RectF(380f,0f,860f,240f),p)
        val yellow=0xffffcf25.toInt()
        p.color=yellow
        c.drawRect(28f,245f,1212f,835f,p)
        p.color=0xff090d16.toInt()
        c.drawRect(38f,255f,1202f,825f,p)
        fun line(text:String,y:Float,color:Int) {
            val glyphs=text.map { if (it==' ') null else art.getValue("@padded/"+it) }
            val width=glyphs.sumOf { it?.width ?: 5 }-2
            val s=minOf(20f,1080f/width)
            val strip=PageStrip(c,p)
            var x=0f
            p.colorFilter=PorterDuffColorFilter(color,PorterDuff.Mode.SRC_IN)
            for (b in glyphs) {
                if (b!=null) {
                    val h=b.height*s/2
                    strip.tile(b,x,y-h,b.width*s,2*h)
                }
                x+=(b?.width ?: 5)*s
            }
            strip.draw(620f)
        }
        fun part(key:String,n:Int)=values.getValue(key).toString().padStart(n,'0')
        line("LAP TIME",413f,yellow)
        line(part("minute",2)+"t"+part("sec",2)+"t"+part("ms",3),661f,-1)
    }
}
