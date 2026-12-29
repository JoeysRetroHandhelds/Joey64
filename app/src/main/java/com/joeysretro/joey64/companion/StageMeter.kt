package com.joeysretro.joey64.companion

import android.graphics.*

internal object StageMeter {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff18123b.toInt())
        // The original gauge has 26 positions, eight source pixels each.
        c.drawBitmap(art.getValue("rim"),Rect(10,0,128,20),RectF(30f,20f,1210f,160f),p)
        val bar=art.getValue("meter")
        val w=v.getValue("level")*8
        p.alpha=62
        c.drawBitmap(bar,Rect(0,0,208,11),RectF(100f,58f,1140f,113f),p)
        p.alpha=255
        c.drawBitmap(bar,Rect(0,0,w,11),RectF(100f,58f,100f+w*5,113f),p)
        fun arrow(i:Int,mask:Int,x:Float,y:Float) {
            val down=v.getValue("buttons") and mask!=0
            p.alpha=if (down) 255 else 145
            val r=if (down) 217f else 172f
            c.drawBitmap(art.getValue(i.toString()),null,RectF(x-r,y-r,x+r,y+r),p)
        }
        arrow(0,2,231f,607f)
        arrow(1,8,620f,373f)
        arrow(2,4,620f,840f)
        arrow(3,1,1009f,607f)
    }
}
