package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** The first Gen-san machine has a 64-step launch gauge and independent ball and spin counters. */
internal object ParlorGauge {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,Rect(14,0,306,240),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(key:String,x:Int,y:Int,w:Int,h:Int,sw:Int,sh:Int,top:Int=0) {
            c.drawBitmap(art.getValue(key),Rect(0,top,sw,top+sh),
                RectF(x.toFloat(),y.toFloat(),(x+w).toFloat(),(y+h).toFloat()),p)
        }
        put("machine",0,0,1240,1080,294,240)
        fun counter(key:String,row:Int,y:Int) {
            put("panel",374,y,492,132,82,22)
            val display=PageStrip(c,p)
            display.tile(art.getValue("type"),752f,y+18f,96f,96f,Rect(0,row*16,16,row*16+16))
            var n=values.getValue(key)
            for (i in 0..6) {
                val top=n%10*16
                display.tile(art.getValue("number"),704f-i*48,y+18f,48f,96f,Rect(0,top,8,top+16))
                n/=10
                if (n==0) break
            }
            display.draw(620f)
        }
        counter("balls",0,488)
        counter("spins",1,620)
        val gauge=art.getValue("gauge")
        val src=Rect(0,0,72,12)
        val x=PageInk.start(gauge,620f,504f,src)
        c.drawBitmap(gauge,src,RectF(x,758f,x+504f,842f),p)
        val strength=values.getValue("strength")
        if (strength>0) for (line in 0..7) {
            val y=772f+line*7
            c.drawBitmap(art.getValue("fill"),Rect(line,0,line+1,1),
                RectF(x+14f,y,x+14f+strength*7,y+7),p)
        }
    }
}
