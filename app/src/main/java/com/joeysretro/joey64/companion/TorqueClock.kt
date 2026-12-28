package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object TorqueClock {
    private fun track(c:Canvas) {
        c.drawColor(0xff121318.toInt())
        val p = Paint()
        p.color = 0xff282a32.toInt()
        for (i in -15..14) for (j in 0..14) {
            if ((i+j)%2 == 0) {
                val x = 620f+i*72
                c.drawRect(x,j*72f,x+72,j*72f+72,p)
            }
        }
        p.color = 0xffdda620.toInt()
        c.drawRect(-340f,36f,1580f,45f,p)
        c.drawRect(-340f,1035f,1580f,1044f,p)
    }

    fun title(c:Canvas,mark:Bitmap) {
        track(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        p.color = 0xffdda620.toInt()
        c.drawRect(12f,82f,1228f,998f,p)
        c.drawBitmap(mark,null,RectF(20f,90f,1220f,990f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        track(c)
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("@padded/badge"),null,RectF(165f,76f,1075f,622f),p)
        p.color = 0xffaf1411.toInt()
        c.drawRect(24f,655f,1216f,969f,p)
        p.color = 0xffffce4c.toInt()
        c.drawRect(32f,663f,1208f,961f,p)
        p.color = 0xff151416.toInt()
        c.drawRect(38f,669f,1202f,955f,p)

        // The race timer counts hundredths. Keep the game's two colons.
        val t = values.getValue("time")
        var x = 128f
        for (pair in intArrayOf(t/6000,t/100%60,t%100)) {
            if (x>128f) {
                c.drawBitmap(art.getValue("@padded/sep"),null,RectF(x-6,758f,x+78,866f),p)
                x+=72
            }
            for (digit in intArrayOf(pair/10,pair%10)) {
                c.drawBitmap(art.getValue("@padded/"+digit),null,RectF(x-8,716f,x+148,908f),p)
                x+=140
            }
        }
    }
}
