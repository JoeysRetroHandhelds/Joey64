package com.joeysretro.joey64.companion

import android.graphics.*

internal object BoardGoods {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,null,RectF(-28f,0f,1268f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(0xff241448.toInt())
        fun card(key:String,x:Float,y:Float,scale:Float) {
            val image=art.getValue(v.getValue(key).toString())
            val h=image.height*scale/2
            c.drawBitmap(image,null,RectF(x-scale*16,y-h,x+scale*16,y+h),p)
        }
        card("left",189f,564f,10f)
        card("right",1051f,564f,10f)
        card("selected",620f,540f,16f)
        val border=if (v.getValue("border")==0x80291e78.toInt()) "cross" else "frame"
        c.drawBitmap(art.getValue(border),null,RectF(236f,28f,1004f,1052f),p)
    }
}
