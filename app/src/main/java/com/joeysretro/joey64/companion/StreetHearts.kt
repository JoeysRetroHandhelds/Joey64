package com.joeysretro.joey64.companion

import android.graphics.*

internal object StreetHearts {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(-100f,0f,1340f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff092773.toInt())
        // The two halves form one backdrop, independent of remaining health.
        c.drawBitmap(art.getValue("left"),null,RectF(92f,60f,620f,1116f),p)
        c.drawBitmap(art.getValue("right"),null,RectF(620f,60f,1148f,1116f),p)
        val y=356f-Float.fromBits(v.getValue("rise"))*2f
        c.drawBitmap(art.getValue("face"),null,RectF(348f,y,892f,y+544f),p)
    }
}
