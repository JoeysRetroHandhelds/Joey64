package com.joeysretro.joey64.companion

import android.graphics.*

internal object HamsterVoice {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun face(speaker:Int)=when (speaker) {
        0xd190 -> "boy"
        0x6990 -> "professor"
        else -> error("Unknown dialogue portrait")
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("paper"),Rect(0,0,160,168),RectF(0f,0f,1240f,1080f),p)
        c.drawBitmap(art.getValue(face(v.getValue("speaker"))),Rect(0,0,42,48),RectF(158f,60f,1082f,1020f),p)
    }
}
