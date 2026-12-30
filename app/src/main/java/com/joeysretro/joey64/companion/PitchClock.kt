package com.joeysretro.joey64.companion

import android.graphics.*

internal object PitchClock {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        c.drawBitmap(image,Rect(0,0,256,256),RectF(0f,0f,1240f,1080f),p)
        c.drawBitmap(image,Rect(0,256,320,416),RectF(0f,-30f,1240f,590f),p)
    }

    fun digits(minutes:Int,seconds:Int)=intArrayOf(12,11,minutes,10,seconds/10,seconds%10,13)

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val p=Paint()
        val src=Rect()
        val dst=RectF()
        val field=art.getValue("pitch")
        src.set(0,0,64,64)
        dst.set(0f,0f,1240f,785f)
        c.drawBitmap(field,src,dst,p)
        src.set(0,0,64,24)
        dst.set(0f,785f,1240f,1080f)
        c.drawBitmap(art.getValue("goal"),src,dst,p)
        p.alpha=100
        for (y in 0..3) for (x in 0..3) {
            dst.set(x*310f,y*270f,x*310f+310,y*270f+270)
            c.drawBitmap(art.getValue("grass"),null,dst,p)
        }
        p.alpha=255
        val board=art.getValue("board")
        for ((i,d) in digits(v.getValue("minutes"),v.getValue("seconds")).withIndex()) {
            val x=(d%8)*8
            val y=(d/8)*16
            src.set(x,y,x+8,y+16)
            dst.set(i*180f-10,360f,i*180f+170,720f)
            c.drawBitmap(board,src,dst,p)
        }
    }
}
