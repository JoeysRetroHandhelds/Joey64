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
            put("type",752,y+18,96,96,16,16,row*16)
            var n=values.getValue(key)
            for (i in 0..6) {
                put("number",704-i*48,y+18,48,96,8,16,n%10*16)
                n/=10
                if (n==0) break
            }
        }
        counter("balls",0,488)
        counter("spins",1,620)
        put("gauge",368,758,504,84,72,12)
        val strength=values.getValue("strength")
        if (strength>0) for (line in 0..7) {
            val y=772f+line*7
            c.drawBitmap(art.getValue("fill"),Rect(line,0,line+1,1),
                RectF(396f,y,396f+strength*7,y+7),p)
        }
    }
}
