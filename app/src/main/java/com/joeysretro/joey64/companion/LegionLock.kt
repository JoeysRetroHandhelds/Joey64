package com.joeysretro.joey64.companion

import android.graphics.*

internal object LegionLock {
    fun title(c:Canvas,image:Bitmap) {
        // The opening animation has a transparent mark. Two extra tiles
        // supply the brushed metal from the left edge of the static title.
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val metal = Rect(0, 128, 116, 154)
        repeat(9) { i ->
            val top = i * 120f
            c.save()
            c.translate(0f, if (i % 2 == 0) top else top + 120f)
            if (i % 2 != 0) c.scale(1f, -1f)
            c.drawBitmap(image, metal, RectF(-340f, 0f, 1580f, 120f), paint)
            c.restore()
        }
        c.drawCenteredImage(image, Rect(0,0,320,128), 620f,292f,1240f,496f,paint)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        c.drawColor(0xff0b101e.toInt())
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun gauge(frame:String,fill:String,y:Float) {
            val rim=art.getValue(frame)
            val left=PageInk.start(rim,620f,1120f)
            val rect=RectF(left,y,left+1120f,y+266f)
            c.drawBitmap(rim,null,rect,p)
            // The game's clip edge uses quarter pixels, starting at x=21.
            val w=(v.getValue(frame)-84)*3.5f
            c.save()
            c.clipRect(left,y,left+w,y+266f)
            c.drawBitmap(art.getValue(fill),null,rect,p)
            c.restore()
        }
        gauge("top","shield",94f)
        gauge("base","enemy",720f)
        val frame=(v.getValue("lock")-0x802fbbd0.toInt())/0x2e8
        c.drawCenteredImage(art.getValue(frame.toString()),null,620f,386f,896f,308f,p)
    }
}
