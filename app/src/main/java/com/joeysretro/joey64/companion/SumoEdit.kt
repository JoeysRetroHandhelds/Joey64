package com.joeysretro.joey64.companion

import android.graphics.*

internal object SumoEdit {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawColor(Color.BLACK)
        for (y in 0..8) for (x in 0..9) {
            c.drawBitmap(image,Rect(0,88,32,112),RectF(x*128f,y*128f,x*128f+128,y*128f+128),p)
        }
        c.drawBitmap(image,Rect(0,0,288,84),RectF(44f,372f,1196f,708f),p)
    }

    fun choices(v:Map<String,Int>)=listOf(
        "body" to "size${v.getValue("size")}",
        "head" to "digit${v.getValue("head")}",
        "eyes" to "digit${v.getValue("eyes")}",
        "mouth" to "digit${v.getValue("mouth")}"
    )

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun tile(key:String,x:Float,y:Float,w:Float,h:Float) {
            c.drawBitmap(art.getValue(key),null,RectF(x,y,x+w,y+h),p)
        }
        for (y in 0..8) for (x in 0..9) tile("wave",128f*x,128f*y,128f,128f)
        for (i in 0..3) tile("wood",320f*i,34f,320f,160f)
        tile("wrestler",204f,47f,320f,128f)
        tile("edit",524f,47f,512f,128f)
        p.color=0xff123055.toInt()
        c.drawRect(78f,224f,1162f,1020f,p)
        p.color=Color.WHITE
        c.drawRect(100f,246f,1140f,998f,p)
        choices(v).forEachIndexed { i,(label,value) ->
            val y=276f+i*186f
            tile(label,176f,y,art.getValue(label).width*4f,128f)
            val w=art.getValue(value).width*4f
            tile(value,862f-w/2,y,w,128f)
        }
    }
}
