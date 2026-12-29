package com.joeysretro.joey64.companion

import android.graphics.*

internal object PhotoRoom {
    fun title(c:Canvas,image:Bitmap) {
        c.drawColor(0xff251006.toInt())
        c.drawBitmap(image,null,RectF(0f,249f,1240f,831f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(Color.WHITE)
        // Wall ornaments, signs and doors all face down in the texture bank.
        fun hang(key:String,cx:Float,bottom:Float,w:Float,h:Float,src:Rect?=null) {
            c.save()
            c.translate(cx,bottom)
            c.scale(1f,-1f)
            c.drawBitmap(art.getValue(key),src,RectF(-w/2,0f,w/2,h),p)
            c.restore()
        }
        for (x in 0..7) for (y in 0..5) {
            val top=32*((x+y)%8)
            hang("wall",80f+160*x,160f+160*y,160f,160f,Rect(0,top,32,top+32))
        }
        for (x in 0..2) hang("floor",208f+416*x,1200f,416f,416f)
        // The window occupies slot 2. The selectable doors wrap on either side.
        val slot=v.getValue("door")
        val current=if (slot>2) slot-1 else slot
        fun door(index:Int,cx:Float,bottom:Float,width:Float) {
            val height=width*1.32f
            hang("sign$index",cx,bottom-height-16f,width,width)
            hang("door$index",cx,bottom,width,height)
        }
        door((current+6)%7,158f,784f,270f)
        door((current+1)%7,1082f,784f,270f)
        door(current,620f,1000f,408f)
    }
}
