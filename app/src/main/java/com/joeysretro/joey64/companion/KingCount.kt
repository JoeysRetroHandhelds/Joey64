package com.joeysretro.joey64.companion

import android.graphics.*

internal object KingCount {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(240,64,272,72),RectF(0f,0f,1240f,1080f),p)
        c.drawCenteredImage(image,Rect(0,0,240,153),620f,158f,1200f,765f,p)
        c.drawCenteredImage(image,Rect(240,0,304,50),620f,668f,320f,250f,p)
    }

    fun strikes(pitch:Int)=pitch ushr 3 and 3
    fun balls(pitch:Int)=pitch and 7
    fun outs(value:Int)=value ushr 5

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint()
        val dst=RectF()
        fun put(key:String,x:Float,y:Float,w:Float,h:Float) {
            dst.set(x,y,x+w,y+h)
            c.drawBitmap(art.getValue(key),null,dst,p)
        }
        for (y in 0..2) for (x in 0..2) put("field",x*420f,y*420f,420f,420f)
        put("lines",84f,4f,1072f,1072f)
        // Preserve the common letter and lamp columns as the count changes.
        val counts=PageStrip(c,p)
        fun row(key:String,color:String,y:Float,n:Int) {
            counts.tile(art.getValue(key),376f,y,256f,144f)
            // Both lamp columns are present in the layout even at 0-0.
            counts.reserve(art.getValue(color),664f,256f)
            repeat(n) { counts.tile(art.getValue(color),536f+it*128f,y+16f,256f,112f) }
        }
        val pitch=v.getValue("pitch")
        row("s","yellow",316f,strikes(pitch))
        row("b","green",468f,balls(pitch).coerceAtMost(3))
        row("o","red",620f,outs(v.getValue("outs")))
        counts.draw(620f)
    }
}
