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
        if(swap==8) {
            val border=IntArray((width+2)*(src.height+2))
            for(y in 0 until src.height) for(x in 0 until width) {
                val sample=pixels[y*w+x]
                if(sample ushr 24!=0) {
                    val opacity=minOf(255,(sample and 255)*2)
                    border[(y+1)*(width+2)+1+x]=(opacity shl 24) or 0xffffff
                }
            }
            return Bitmap.createBitmap(border,width+2,src.height+2,Bitmap.Config.ARGB_8888)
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

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(3)
        fun asset(key:String,club:Boolean=false):Bitmap {
            val src=art.getValue(key)
            return synchronized(cache) {
                cache.getOrPut(src) {
                    if(club) unpack(src,23,4,84) else unpack(src,12,8,7)
                }
            }
        }
        val row=PageStrip(c,p)
        fun digit(n:Int,x:Float,y:Float,height:Float) {
            val glyph=asset("digit$n")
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
            row.tile(asset("club$i",true),0f,72f,376f,376f)
            row.draw(x)
            val score=values.getValue(if(i==0) "home" else "away").toString()
            for(j in score.indices) digit(score[j]-'0',x+(j-(score.length-1)*.5f)*142,570f,196f)
            row.draw(x)
        }
        p.color=0xffe59032.toInt()
        c.drawRect(l,692f,r,704f,p)
        val clock=intArrayOf(0,values.getValue("minute")-48,10,
            values.getValue("sec")-48,values.getValue("unit")-48)
        for(i in clock.indices) digit(clock[i],if(i==2) 666f else 620+(i-2)*146f,888f,220f)
        row.draw(620f)
    }
}
