package com.joeysretro.joey64.companion

import android.graphics.*

internal object ScenarioPair {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(Color.BLACK)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(124,0,388,88),RectF(26f,192f,1214f,588f),p)
        c.drawBitmap(image,Rect(96,88,416,216),RectF(0f,584f,1240f,1080f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        // MatchPlans changes both portraits together on a scenario switch.
        c.drawColor(0xff00051b.toInt())
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(art.getValue("rival"),null,RectF(548f,36f,1208f,696f),p)
        c.drawBitmap(art.getValue("hero"),null,RectF(32f,324f,752f,1044f),p)
    }
}
