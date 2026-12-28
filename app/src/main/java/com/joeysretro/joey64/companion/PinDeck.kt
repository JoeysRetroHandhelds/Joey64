package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object PinDeck {
    private fun lane(c:Canvas,wood:Bitmap?) {
        c.drawColor(0xff111d34.toInt())
        val p=Paint()
        for (x in -340..1580 step 120) {
            if (wood!=null) {
                for (y in 0..960 step 240) {
                    c.drawBitmap(wood,null,RectF(x.toFloat(),y.toFloat(),x+120f,y+240f),p)
                }
            } else {
                p.color=if (x%240==20 || x%240 == -220) 0xffb7814c.toInt() else 0xffd69e61.toInt()
                c.drawRect(x.toFloat(),0f,x+120f,1080f,p)
            }
        }
        for (x in listOf(48f,1192f)) {
            p.color=0xff12263a.toInt()
            c.drawRect(x-52,0f,x+52,1080f,p)
            p.color=0xff375368.toInt()
            c.drawRect(x-34,0f,x+34,1080f,p)
            p.color=0xff0d1726.toInt()
            c.drawRect(x-22,0f,x+22,1080f,p)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        lane(c,null)
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color=0xff632b1d.toInt()
        for (x in 0..6) {
            c.drawCircle(248f+124*x,68f,10f,p)
            c.drawCircle(248f+124*x,1012f,10f,p)
        }
        // The source frame has double horizontal resolution.
        c.drawBitmap(mark,Rect(156,7,484,144),RectF(128f,129f,1112f,951f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        lane(c,art.getValue("wood"))
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color=0xff0d2246.toInt()
        c.drawRect(100f,0f,1140f,144f,p)
        c.drawBitmap(art.getValue("@padded/sign"),null,RectF(193f,16f,1047f,128f),p)
        val pin=art.getValue("@padded/pin")
        // The settled rack updates after the roll. The physics array predicts the
        // result before impact, so use only the recorded down flags here.
        for (row in 0..3) for (column in 0..row) {
            val n=1+row*(row+1)/2+column
            val x=620f+(2*column-row)*130f
            val y=949f-224f*row
            if (values.getValue("p$n")==0) {
                c.drawBitmap(pin,null,RectF(x-51,y-102,x+51,y+102),p)
            } else {
                p.color=0xff764627.toInt()
                c.drawCircle(x,y,20f,p)
            }
        }
    }
}
