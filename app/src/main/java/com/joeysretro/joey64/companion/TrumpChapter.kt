package com.joeysretro.joey64.companion

import android.graphics.*

internal object TrumpChapter {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff84bdff.toInt())
        fun plant(src:Rect,x:Float,y:Float,size:Float) {
            c.save()
            c.translate(x,y+size)
            c.scale(1f,-1f)
            c.drawBitmap(image,src,RectF(0f,0f,size,size),p)
            c.restore()
        }
        val cloud=Rect(192,168,288,248)
        plant(cloud,12f,28f,230f)
        plant(cloud,912f,64f,200f)
        plant(Rect(128,168,192,232),1050f,4f,174f)
        val bush=Rect(0,168,128,296)
        for (i in 0..4) plant(bush,i*290f-188,if (i==0 || i==4) 600f else 788f,510f)
        c.drawBitmap(image,Rect(0,0,304,168),RectF(12f,169f,1228f,841f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff97c7ff.toInt())
        fun item(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.save()
            c.translate(x,y)
            if (key=="contents" || key.startsWith("entry")) {
                c.translate(0f,h)
                c.scale(1f,-1f)
            }
            c.drawBitmap(art.getValue(key),null,RectF(0f,0f,w,h),p)
            c.restore()
        }
        item("cloud",15f,22f,260f,210f)
        item("cloud",951f,104f,240f,200f)
        item("wood",300f,58f,640f,245f)
        item("contents",364f,85f,512f,192f)
        for (i in 0..4) item("hill",i*300f-214,720f,478f,478f)
        item("bush",-110f,684f,454f,454f)
        item("bush",898f,684f,454f,454f)
        item("flower",506f,774f,228f,285f)
        item("entry${v.getValue("chapter")}",156f,334f,928f,348f)
    }
}
