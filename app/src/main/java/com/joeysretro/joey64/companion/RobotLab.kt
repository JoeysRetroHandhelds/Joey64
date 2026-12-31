package com.joeysretro.joey64.companion

import android.graphics.*

internal object RobotLab {
    fun title(c:Canvas,image:Bitmap) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        val sea=Rect()
        val target=RectF()
        c.drawBitmap(image,Rect(8,0,312,192),RectF(0f,0f,1240f,856f),p)
        for (y in 0 until 56) {
            val width=132+6*y
            sea.set(0,192+y%32,64,193+y%32)
            for (x in 620-width*5 until 1240 step width) {
                target.set(x.toFloat(),856f+y*4,x+width.toFloat(),860f+y*4)
                c.drawBitmap(image,sea,target,p)
            }
        }
    }

    fun frame(address:Int)=when (address) {
        0x9b28 -> 0
        0xbb28 -> 4
        0xdb28 -> 8
        0xe328 -> 9
        else -> null
    }

    // Each texture contains two 32-pixel frames, selected by the first vertex.
    fun left(s:Int)=if (s==2080) 32 else 0

    fun draw(c:Canvas,art:Map<String,Bitmap>,v:Map<String,Int>) {
        val pose=frame(v.getValue("pose")) ?: return
        val p=Paint()
        val src=Rect()
        val dst=RectF()
        fun part(i:Int,x:Int,y:Int,w:Int,h:Int,l:Int,t:Int,r:Int,b:Int) {
            src.set(x,y,x+w,y+h)
            dst.set(l.toFloat(),t.toFloat(),r.toFloat(),b.toFloat())
            c.drawBitmap(art.getValue("part$i"),src,dst,p)
        }
        for (x in 0..3) {
            for (y in 0..3) part(3,0,0,32,32,x*310,y*310,x*310+310,y*310+310)
        }
        part(5,34,0,28,16,0,0,1240,216)
        part(18,0,0,64,64,44,230,604,790)
        part(19,0,0,64,64,636,230,1196,790)
        part(12,0,0,64,32,0,808,620,1080)
        part(11,0,0,64,32,620,808,1240,1080)
        // The name begins one scanline below the top of the HUD capture.
        // Extend its clear first scanline so the letters have a top margin.
        val badge=art.getValue("robot")
        c.drawBitmap(badge,Rect(0,0,72,1),RectF(550f,8f,1090f,28f),p)
        c.drawBitmap(badge,Rect(29,2,30,3),RectF(767.5f,16f,1067.5f,28f),p)
        c.drawBitmap(badge,null,RectF(550f,28f,1090f,208f),p)
        part(21,0,5,16,27,90,14,202,203)
        part(22,0,0,16,32,90,203,202,699)
        part(24,0,0,16,32,90,203,202,699)
        part(23,0,0,16,12,90,699,202,783)
        part(21,16,12,32,20,202,63,426,203)
        part(22,16,0,32,6,202,203,426,245)
        val power=v.getValue("energy")
        var divisor=100
        val digits=PageStrip(c,p)
        for (i in 0..2) {
            val digit=power/divisor%10
            divisor/=10
            val u=digit%5*8
            val top=digit/5*16
            digits.tile(art.getValue("part25"),56f*i,132f,56f,70f,Rect(u,top,u+8,top+10))
        }
        digits.draw(314f)
        val x=left(v.getValue("s"))
        src.set(x,0,x+32,64)
        c.drawCenteredImage(art.getValue("pose$pose"),src,620f,258f,344f,688f,p)
    }
}
