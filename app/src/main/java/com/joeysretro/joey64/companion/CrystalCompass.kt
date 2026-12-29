package com.joeysretro.joey64.companion

import android.graphics.*

internal object CrystalCompass {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(0xff7bc3ef.toInt())
        c.drawBitmap(image,null,RectF(18f,333.5f,1222f,746.5f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff112e22.toInt())
        c.drawBitmap(art.getValue("dial"),null,RectF(44f,44f,1196f,716f),p)
        c.drawBitmap(art.getValue("star"),null,RectF(764f,212f,1052f,500f),p)
        c.save()
        c.translate(320f,356f)
        c.rotate(v.getValue("heading").toFloat())
        c.drawBitmap(art.getValue("hand"),null,RectF(-48f,-144f,48f,144f),p)
        c.restore()
        c.drawBitmap(art.getValue("gem"),null,RectF(157f,727f,445f,1015f),p)
        // The counter is always three places, even before the first pickup.
        v.getValue("crystals").toString().padStart(3,'0').forEachIndexed { i,ch ->
            val y=ch.digitToInt()*16
            val x=459f+i*208f
            c.drawBitmap(art.getValue("digits"),Rect(0,y,16,y+16),RectF(x,767f,x+208f,975f),p)
        }
    }
}
