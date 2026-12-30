package com.joeysretro.joey64.companion

import android.graphics.*

internal object OldCourse {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,Rect(22,0,618,367),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    // Read the displayed strings together. The stroke counter advances during flight.
    fun text(vararg words:Int)=buildString {
        for (word in words) for (shift in 24 downTo 0 step 8) {
            val code=word ushr shift and 255
            if (code!=0) append(code.toChar())
        }
    }.trim()

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint()
        val dst=RectF()
        fun put(key:String,x:Float,y:Float,w:Float,h:Float) {
            dst.set(x,y,x+w,y+h)
            c.drawBitmap(art.getValue(key),null,dst,p)
        }
        val src=Rect(2,3,61,26)
        dst.set(0f,0f,1240f,1080f)
        c.drawBitmap(art.getValue("panel"),src,dst,p)
        for (i in 0..7) put("map$i",-52f+i%2*394,40f+i/2*250,394f,250f)
        put("player",790f,76f,284f,284f)
        fun line(label:String,y:Float,size:Float) {
            val left=932f-label.length*size/2
            label.forEachIndexed { i,ch ->
                val d="ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789".indexOf(ch)
                if (d>=0) {
                    val x=d%8*6
                    val top=d/8*8
                    src.set(x,top,x+6,top+8)
                    dst.set(left+i*size,y,left+(i+1)*size,y+size*4/3)
                    c.drawBitmap(art.getValue("type"),src,dst,p)
                }
            }
        }
        line(text(v.getValue("ordinal"),v.getValue("shot")),414f,64f)
        val distance=text(v.getValue("distance"),v.getValue("unit"),v.getValue("left"))
        line(distance.substringBefore(' '),690f,112f)
        line(distance.substringAfter(' '),864f,72f)
    }
}
