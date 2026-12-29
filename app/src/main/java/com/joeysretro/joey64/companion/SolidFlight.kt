package com.joeysretro.joey64.companion

import android.graphics.*

internal object SolidFlight {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(0xff031813.toInt())
        c.drawBitmap(image,null,RectF(20f,350f,1220f,730f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff100e1a.toInt())
        val ships=v.getValue("ships")
        repeat(ships) { i ->
            val x=620f+(i-(ships-1)*0.5f)*396f
            c.drawBitmap(art.getValue("ships"),Rect(0,0,16,16),RectF(x-184f,150f,x+184f,518f),p)
        }
        val score=v.getValue("score").toString()
        val w=minOf(280f,1184f/score.length)
        val y=if (ships==0) 540f else 756f
        score.forEachIndexed { i,ch ->
            val sx=ch.digitToInt()*12
            val x=620f+(i-score.length/2f)*w
            c.drawBitmap(art.getValue("digits"),Rect(sx,0,sx+12,12),RectF(x,y-w/2,x+w,y+w/2),p)
        }
    }
}
