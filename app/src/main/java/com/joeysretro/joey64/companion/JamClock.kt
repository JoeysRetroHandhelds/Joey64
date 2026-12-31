package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object JamClock {
    // Odd rows of each upload exchange adjacent 32-bit words.
    private fun unpack(src: Bitmap, rows: Int, swap: Int, width:Int):Bitmap {
        val w=src.width
        val pixels=IntArray(w*src.height)
        src.getPixels(pixels,0,w,0,0,w,src.height)
        for(y in 0 until src.height) if(y%rows%2==1) {
            for(x in 0 until w) if(x and swap==0) {
                val a=y*w+x
                val tmp=pixels[a]
                pixels[a]=pixels[a+swap]
                pixels[a+swap]=tmp
            }
        }
        if(width==584) {
            // The prompt is baked into the title. Extend the court texture from
            // the right and feather the boundary without changing the lettering.
            for(y in 312..348) for(x in 277..428) {
                val ball=18-kotlin.math.sqrt(((x-295)*(x-295)+(y-333)*(y-333)).toFloat()).toInt()
                val text=minOf(x-307,428-x,y-318,347-y)
                val weight=maxOf(ball,text).coerceIn(0,6)
                if(weight==0) continue
                val source=pixels[(y-34)*w+x+90]
                val dest=pixels[y*w+x]
                fun blend(k:Int)=((((source ushr k) and 255)*weight+
                    ((dest ushr k) and 255)*(6-weight))/6) shl k
                pixels[y*w+x]=-0x1000000 or blend(16) or blend(8) or blend(0)
            }
        }
        return Bitmap.createBitmap(IntArray(width*src.height) { pixels[it/width*w+it%width] },width,src.height,Bitmap.Config.ARGB_8888)
    }

    fun compose(mark:Bitmap)=unpack(mark,3,4,584)

    fun title(c: Canvas, art: Map<String,Bitmap>, mark:Bitmap) {
        val p=Paint(3)
        val s=minOf(1080f/438,(c.clipBounds.right-c.clipBounds.left)/584f)
        val box=RectF(620-292*s,540-219*s,620+292*s,540+219*s)
        c.drawBitmap(mark,android.graphics.Rect(0,120,160,240),RectF(-340f,-180f,1580f,1260f),p)
        c.drawBitmap(mark,android.graphics.Rect(500,130,584,319),RectF(1200f,0f,1680f,1080f),p)
        p.color=0x7f00000a
        c.drawRect(-340f,0f,1580f,1080f,p)
        p.color=-1
        c.drawBitmap(mark,null,box,p)
    }

    private val cache=java.util.WeakHashMap<Bitmap,Bitmap>()

    // The digits index a grey ramp; twice its level is how solid the ink is.
    private fun ink(src:Bitmap,ramp:Bitmap):Bitmap {
        val w=9
        val levels=IntArray(16)
        ramp.getPixels(levels,0,16,0,0,16,1)
        val pixels=IntArray(16*src.height)
        src.getPixels(pixels,0,16,0,0,16,src.height)
        val border=IntArray(w*(src.height+2))
        for(y in 0 until src.height) for(x in 0 until 7) {
            val level=levels[(pixels[y*16+x] ushr 24)/17]
            if(level ushr 24==0) continue
            border[(y+1)*w+1+x]=(minOf(255,(level and 255)*2) shl 24) or 0xffffff
        }
        return Bitmap.createBitmap(border,w,src.height+2,Bitmap.Config.ARGB_8888)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(3)
        fun kept(key:String,make:(Bitmap)->Bitmap):Bitmap {
            val src=art.getValue(key)
            return synchronized(cache) { cache.getOrPut(src) { make(src) } }
        }
        val row=PageStrip(c,p)
        fun digit(n:Int,x:Float,y:Float,height:Float) {
            val glyph=kept("digit$n") { ink(it,art.getValue("ramp")) }
            val half=height*9/24
            val h=height*glyph.height/24
            row.tile(glyph,x-half,y-h,2*half,2*h)
        }
        val l=c.clipBounds.left.toFloat()
        val r=c.clipBounds.right.toFloat()
        p.color=0xff090f20.toInt()
        c.drawRect(l,0f,r,1080f,p)
        for(i in 0..1) {
            val x=310f+620*i
            p.color=if(i==0) 0xff851e30.toInt() else 0xff164881.toInt()
            c.drawRect(if(i==0) l else 620f,42f,if(i==0) 620f else r,692f,p)
            val club=kept("club${values.getValue(if(i==0) "teamA" else "teamB")}") {
                val pixels=IntArray(it.width*it.height)
                it.getPixels(pixels,0,it.width,0,0,it.width,it.height)
                Bitmap.createBitmap(IntArray(84*84) { n -> pixels[n/84*it.width+n%84] },84,84,Bitmap.Config.ARGB_8888)
            }
            row.tile(club,0f,72f,376f,376f)
            row.draw(x)
            val score=values.getValue(if(i==0) "home" else "away").toString()
            for(j in score.indices) digit(score[j]-'0',x+(j-(score.length-1)*.5f)*142,570f,196f)
            row.draw(x)
        }
        p.color=0xffe59032.toInt()
        c.drawRect(l,692f,r,704f,p)
        val clock=intArrayOf(values.getValue("tens")-48,values.getValue("minute")-48,10,
            values.getValue("sec")-48,values.getValue("unit")-48)
        for(i in clock.indices) digit(clock[i],if(i==2) 666f else 620+(i-2)*146f,888f,220f)
        row.draw(620f)
    }
}
