package com.joeysretro.joey64.companion

import android.graphics.*

internal object ResortFace {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.save()
        c.translate(0f,1080f)
        c.scale(1f,-1f)
        c.drawBitmap(image,Rect(0,170,64,234),RectF(0f,0f,1240f,1080f),p)
        c.restore()
        c.drawBitmap(image,Rect(0,0,192,128),RectF(44f,57f,1196f,825f),p)
        c.drawBitmap(image,Rect(0,128,192,170),RectF(44f,786f,1196f,1038f),p)
    }

    fun selection(v:Map<String,Int>)=v.getValue("row")*4+v.getValue("column")

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val id=selection(v)
        for (y in 0..5) for (x in 0..3) {
            val k=2*(y%2)+(x+y/2)%2
            c.drawBitmap(art.getValue("sea$k"),null,RectF(384f*x,192f*y,384f*x+384,192f*y+192),p)
        }
        for (i in 0..3) {
            val tile=art.getValue("face${id}_$i")
            val x=140f+640*(i%2)
            val y=120f+640*(i/2)
            val w=if (i%2==0) 32 else 16
            c.drawBitmap(tile,Rect(0,0,w,tile.height),RectF(x,y,x+20*w,y+20*tile.height),p)
        }
    }
}
