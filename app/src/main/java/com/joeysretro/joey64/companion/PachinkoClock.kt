package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** Opening hall in Pachinko 365. The counter uses a separate strip of four digits per row. */
internal object PachinkoClock {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,Rect(24,0,296,240),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun draw(key:String,u:Int,v:Int,w:Int,h:Int,x:Int,y:Int,scale:Int) {
            c.drawBitmap(art.getValue(key),Rect(u,v,u+w,v+h),
                RectF(x.toFloat(),y.toFloat(),(x+w*scale).toFloat(),(y+h*scale).toFloat()),p)
        }
        val fabric=if (values.getValue("floor")==0) "carpet" else "wall"
        for (row in 0..5) for (col in -3..5) draw(fabric,0,0,64,32,col*384,row*192,6)
        for (i in 0..5) {
            val x=19+i*202
            draw("upper$i",0,0,64,32,x,22,3)
            draw("lower$i",0,0,64,32,x,118,3)
        }
        fun digit(n:Int,x:Int,y:Int,scale:Int) {
            val slot=n+1
            draw("digits",slot%4*16,slot/4*12,8,10,x,y,scale)
        }
        draw("panel",0,32,64,16,68,256,12)
        draw("panel",0,48,28,16,836,256,12)
        var amount=values.getValue("cash")
        for (i in 7 downTo 0) {
            digit(amount%10,68+(18+i*8)*12,292,12)
            amount/=10
            if (amount==0) break
        }
        draw("panel",0,16,64,16,44,448,18)
        val h=values.getValue("hour")
        val m=values.getValue("minute")
        digit(h/10,44+18*18,502,18)
        digit(h%10,44+26*18,502,18)
        digit(m/10,44+42*18,502,18)
        digit(m%10,44+50*18,502,18)
        val hours=PageStrip(c,p)
        hours.tile(art.getValue("hoursL"),0f,764f,558f,288f,Rect(1,0,63,32))
        hours.tile(art.getValue("hoursR"),558f,764f,279f,288f,Rect(1,0,32,32))
        hours.draw(620f)
    }
}
