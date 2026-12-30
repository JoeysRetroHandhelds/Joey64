package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

/** Kiwame's opening table. The hand stays at the local seat even during another player's turn. */
internal object KiwameTable {
    fun title(c:Canvas,image:Bitmap) {
        c.drawBitmap(image,Rect(44,0,596,480),RectF(0f,0f,1240f,1080f),Paint(Paint.FILTER_BITMAP_FLAG))
    }

    fun dragons(raw:ByteArray):IntArray {
        require(raw.size==39072+32+153600+512+307200)
        fun byte(i:Int)=raw[i xor 3].toInt() and 255
        fun color(i:Int):Int {
            val v=byte(i)*256+byte(i+1)
            return if (v and 1==0) 0 else -0x1000000 or ((v shr 11)*255/31 shl 16) or
                ((v shr 6 and 31)*255/31 shl 8) or ((v shr 1 and 31)*255/31)
        }
        val palette=39072+32+153600
        val pixels=IntArray(640*480) { n ->
            val x=n%640
            val y=n/640
            val i=(y/32*20+x/32)*1024+y%32*32+(x%32 xor (y%2*4))
            color(palette+2*byte(palette+512+i)) or -0x1000000
        }
        fun tile(p:Int,a:Int,x:Int,y:Int,w:Int,h:Int) {
            for (v in 0 until h) for (u in 0 until w) {
                val n=v*w+u
                val data=byte(a+(n/2 xor (v%2*4)))
                val rgb=color(p+2*((data shr (if (n%2==0) 4 else 0)) and 15))
                if (rgb!=0) pixels[(y+v)*640+x+u]=rgb
            }
        }
        for (i in 0 until 300) tile(39072,39104+i*512,i%20*32,i/20*32,32,32)
        for (i in 0..8) tile(0,32+i*2048,208+i%3*64,143+i/3*64,64,64)
        for (i in 0..3) {
            tile(0x4820,0x4840+i*2048,208+i*64,95,if (i==3) 16 else 64,64)
            tile(0x7a60,0x7a80+i*2048,208+i*64,336,if (i==3) 48 else 64,64)
        }
        for (i in 0..3) tile(0x6240,0x6260+minOf(i*2048,5120),
            320+i%2*64,255+i/2*64,64,if (i<2) 64 else 32)
        return pixels
    }

    internal fun face(code:Int):Int = when (code) {
        in 1..9 -> code+27
        in 17..25 -> code-17
        in 33..41 -> code-19
        in 49..55 -> code-7
        else -> -1
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        fun put(k:String,v:Int,w:Int,h:Int,x:Int,y:Int,dw:Int,dh:Int) {
            c.drawBitmap(art.getValue(k),Rect(0,v,w,v+h),
                RectF(x.toFloat(),y.toFloat(),(x+dw).toFloat(),(y+dh).toFloat()),p)
        }
        for (j in 0..5) for (i in 0..6) put("felt",0,64,64,i*192,j*192,192,192)
        for (i in 0..2) for (j in 0..14) {
            val h=if (j<10) 64 else 32
            val top=if (j<10) j*64 else 640+(j-10)*32
            put("seat"+i,top,32,h,90+370*i+j%5*64,18+j/5*128,64,h*2)
        }
        val count=if (face(values.getValue("tile13"))<0) 13 else 14
        for (i in 0 until count) {
            val slot=face(values.getValue("tile"+i))
            if (slot<0) continue
            val columns=minOf(7,count-i/7*7)
            val x=620-80-(columns-1)*171/2+i%7*171
            val y=451+i/7*354
            put("edge",0,32,16,x,y-75,160,80)
            put("faces"+(slot/20),slot%20*48,32,48,x,y,160,240)
            if (values.getValue("turn")==14 && values.getValue("cursor")==i)
                put("arrow",0,32,32,x+32,y-108,96,96)
        }
    }
}
