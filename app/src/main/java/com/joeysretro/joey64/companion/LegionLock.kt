package com.joeysretro.joey64.companion

import android.graphics.*

internal object LegionLock {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(Color.BLACK)
        c.drawBitmap(image,null,RectF(0f,292f,1240f,788f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        c.drawColor(0xff0b101e.toInt())
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun gauge(frame:String,fill:String,y:Float) {
            val rect=RectF(60f,y,1180f,y+266f)
            c.drawBitmap(art.getValue(frame),null,rect,p)
            // The game's clip edge uses quarter pixels, starting at x=21.
            val w=(v.getValue(frame)-84)*3.5f
            c.save()
            c.clipRect(60f,y,60f+w,y+266f)
            c.drawBitmap(art.getValue(fill),null,rect,p)
            c.restore()
        }
        gauge("top","shield",94f)
        gauge("base","enemy",720f)
        val frame=(v.getValue("lock")-0x802fbbd0.toInt())/0x2e8
        c.drawBitmap(art.getValue(frame.toString()),null,RectF(172f,386f,1068f,694f),p)
    }
}
