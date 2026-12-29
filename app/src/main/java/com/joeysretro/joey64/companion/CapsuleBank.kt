package com.joeysretro.joey64.companion

import android.graphics.*

internal object CapsuleBank {
    fun title(c:Canvas,image:Bitmap) {
        // The copyright block begins below the figures on the original screen.
        c.drawBitmap(image,Rect(20,0,300,182),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        c.drawColor(0xff050d24.toInt())
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        // The center three tiles of each row contain the capsule dispensers.
        for (i in 0 until 18) {
            val x=20f+400f*(i%3)
            val y=144f*(i/3)
            c.drawBitmap(art.getValue(i.toString()),null,RectF(x,y,x+400f,y+144f),p)
        }
        v.getValue("balance").toString().padStart(6,'0').forEachIndexed { i,ch ->
            val y=ch.digitToInt()*8
            val x=76f+152f*i
            c.drawBitmap(art.getValue("digits"),Rect(0,y,8,y+8),RectF(x,904f,x+152f,1056f),p)
        }
        c.drawBitmap(art.getValue("unit"),null,RectF(1012f,904f,1164f,1056f),p)
    }
}
