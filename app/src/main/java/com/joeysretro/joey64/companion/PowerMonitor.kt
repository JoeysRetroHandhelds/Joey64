package com.joeysretro.joey64.companion

import android.graphics.*
import java.nio.ByteBuffer

internal object PowerMonitor {
    // Each segment has two adjacent palette entries. The game switches their
    // alpha bits together. Keep the exact pixels of each lit segment.
    fun digits(data:ByteBuffer,h:Int,art:MutableMap<String,Bitmap>,decode:(Int,Int)->Bitmap) {
        require(h==16 || h==20)
        val palette=16+8*h
        require(data.limit()==palette+512)
        val original=IntArray(14) { data.get(palette+3+2*it).toInt() }
        repeat(7) { segment ->
            for (i in original.indices) {
                val bit=if (i/2==segment) 1 else 0
                data.put(palette+3+2*i,((original[i] and 254) or bit).toByte())
            }
            art["digit$h/$segment"]=decode(h,palette)
        }
    }

    fun title(c:Canvas,art:Map<String,Bitmap>,mark:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(Color.WHITE)
        c.drawBitmap(art.getValue("@title/first"),null,RectF(38f,184f,402f,366f),p)
        c.drawBitmap(art.getValue("@title/second"),null,RectF(38f,386f,548f,568f),p)
        c.drawBitmap(mark,null,RectF(38f,588f,1202f,861f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun image(key:String,x:Float,y:Float,w:Float,h:Float,source:Rect?=null) {
            c.drawBitmap(art.getValue(key),source,RectF(x,y,x+w,y+h),p)
        }
        c.drawColor(Color.BLACK)
        for (i in 0..1) {
            val y=36f+i*310f
            val hp=Float.fromBits(v.getValue("life$i"))
            image("grid",76f,y,1088f,215f,Rect(1,1,67,25))
            c.save()
            if (i==1) {
                c.translate(1240f,0f)
                c.scale(-1f,1f)
            }
            image("wave$i",112f,y+11f,1016f*hp/100f,192f)
            c.restore()
            image("unit$i",if(i==0) 76f else 780f,y+218f,384f,80f)
        }
        val internal=v.getValue("internal")==1
        if (!internal) {
            image("external",302f,756f,636f,222f,Rect(32,12,64,24))
            return
        }
        c.save()
        c.translate(PageInk.start(art.getValue("panel"),620f,1120f)-60f,0f)
        image("panel",60f,655f,1120f,417f)
        image("internal",860f,663f,310f,100f,Rect(32,0,64,12))
        val xs=floatArrayOf(292f,442f,543f,650f,726f)
        for (i in xs.indices) {
            val h=if(i<3) 20 else 16
            val bits=v.getValue("segments$i")
            for (s in 0..6) if (bits and (1 shl s)!=0)
                image("digit$h/$s",xs[i],if(i<3) 683f else 753f,160f,if(i<3) 174f else 104f)
        }
        c.restore()
    }
}
