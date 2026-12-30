package com.joeysretro.joey64.companion

import android.graphics.*

internal object MahjongMode {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun card(handX:Int)=when (handX) {
        45 -> "family"
        105 -> "study"
        else -> error("Outside the two mode cards")
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        c.drawBitmap(art.getValue(card(v.getValue("handX"))),null,
            RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }
}
