package com.joeysretro.joey64.companion

import android.graphics.*

internal object SumoRing {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun wrestler(first:Int)=when (first) {
        0xac60 -> 0
        0x5be0 -> 1
        0x20e0 -> 2
        0x7260 -> 3
        0x3760 -> 4
        else -> error("Unknown wrestler")
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val id=wrestler(v.getValue("first"))
        c.drawColor(0xff545492.toInt())
        c.drawBitmap(art.getValue("paper"),Rect(8,0,128,104),RectF(0f,0f,1240f,1080f),p)
        val count=if (id==1) 3 else 2
        for (i in 0 until count) {
            val top=540f-156*count+312*i
            c.drawBitmap(art.getValue("name${id}_$i"),null,RectF(185f,top,497f,top+312),p)
        }
        for (i in 0..11) {
            val x=if (i%2==0) 680f else 872f
            val y=48f+192*(i/2)
            val w=if (i%2==0) 32 else 29
            val tile=art.getValue("flag$i")
            c.drawBitmap(tile,Rect(0,0,w,tile.height),RectF(x,y,x+6*w,y+6*tile.height),p)
        }
        for (i in 0..3) {
            val tile=art["type${id}_$i"] ?: continue
            val top=132f+192*i
            c.drawBitmap(tile,null,RectF(830f,top,998f,top+6*tile.height),p)
        }
    }
}
