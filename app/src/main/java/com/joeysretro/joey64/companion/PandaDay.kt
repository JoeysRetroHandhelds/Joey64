package com.joeysretro.joey64.companion

import android.graphics.*

internal object PandaDay {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,136,320,376),RectF(0f,0f,1240f,1080f),p)
        c.drawBitmap(image,Rect(0,0,280,136),RectF(25f,251f,1215f,829f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        c.drawColor(0xff311c33.toInt())
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun bar(key:String,y:Float,base:Int,fill:Int) {
            p.color=base
            c.drawRect(498f,y,1197f,y+68f,p)
            p.color=fill
            c.drawRect(498f,y,498f+699f*v.getValue(key)/255f,y+68f,p)
        }
        for (i in 0..3) {
            val y=73f+248f*i
            c.drawBitmap(art.getValue(i.toString()),null,RectF(36f,y-10f,236f,y+190f),p)
            val labelCenter=(236f+498f)/2
            c.drawCenteredImage(art.getValue("looks"),null,labelCenter,y-12f,230f,92f,p)
            c.drawCenteredImage(art.getValue("energy"),null,labelCenter,y+94f,230f,92f,p)
            bar("looks$i",y,0xffffbabb.toInt(),0xfff93242.toInt())
            bar("energy$i",y+106f,0xffa6dcfa.toInt(),0xff1772ec.toInt())
        }
    }
}
