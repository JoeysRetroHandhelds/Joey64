package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

@Suppress("UNUSED_PARAMETER")
internal object SecondRound {

    // A clear one-texel gutter lets bilinear filtering taper off at the edges.
    private val sprites=java.util.WeakHashMap<Bitmap,MutableMap<Int,Bitmap>>()
    private fun padded(src: Bitmap, y: Int=0, w: Int=src.width, h: Int=src.height): Bitmap =
        synchronized(sprites) {
            sprites.getOrPut(src) { mutableMapOf() }.getOrPut(y) {
                val pixels=IntArray((w+2)*(h+2))
                src.getPixels(pixels,w+3,w+2,0,y,w,h)
                Bitmap.createBitmap(pixels,w+2,h+2,Bitmap.Config.ARGB_8888)
            }
        }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p=Paint(1)
        p.isFilterBitmap=true
        ring(c,p)
        p.color=-1
        fun piece(y:Int,w:Int,h:Int,x:Float,top:Float,scale:Float) {
            c.drawBitmap(padded(mark,y,w,h),null,RectF(x-scale,top-scale,x+(w+1)*scale,top+(h+1)*scale),p)
        }
        piece(0,168,63,184f,140f,4.1f)
        piece(63,228,68,54f,589f,4.1f)
        piece(131,180,59,148f,396f,4.1f)
        piece(190,84,40,336f,315f,4.1f)
        piece(230,64,64,884f,545f,5.6f)
    }

    // Perspective of the opening bout. Keep the far ropes and the two
    // padded corners behind the menu lettering, with the canvas in front.
    private fun ring(c:Canvas,p:Paint) {
        fun box(l:Float,t:Float,r:Float,b:Float,color:Long) {
            p.color=color.toInt()
            c.drawRect(l,t,r,b,p)
        }
        fun rope(x:Float,y:Float,end:Float,h:Float,width:Float,color:Long) {
            p.strokeWidth=width
            p.color=color.toInt()
            c.drawLine(x,y,end,h,p)
        }
        box(-340f,0f,1580f,1080f,0xff0b0c1c)
        for(row in 0..7) {
            val y=177f+row*65
            box(-340f,y,1580f,y+50,0xff181d30)
            for(i in -25..25) {
                val x=620+i*42f+17*(row%2)
                p.color=if((i*7+row*5)%3==0) 0xff323647.toInt() else 0xff252638.toInt()
                c.drawCircle(x,y+16,10f,p)
                c.drawCircle(x,y+45,19f,p)
            }
        }
        for(i in -6..6) {
            val x=620+i*165f
            rope(x,0f,x+30,122f,9f,0xff414453)
            box(x-46,57f,x+46,115f,0xff25283b)
            for(j in -1..1) {
                p.color=0xfff0e3b2.toInt()
                c.drawCircle(x+28*j,87f,11f,p)
            }
        }
        box(-340f,680f,1580f,1080f,0xffbc9466)
        c.save()
        c.scale(1f,150f/586f,620f,900f)
        p.color=0xffb52029.toInt()
        c.drawCircle(620f,900f,586f,p)
        c.restore()
        c.save()
        c.scale(1f,99f/455f,620f,900f)
        p.color=0xffd7b782.toInt()
        c.drawCircle(620f,900f,455f,p)
        c.restore()
        for(j in 0..3) {
            val y=300f+j*109
            val color=if(j%2==0) 0xff182d96 else 0xffaf1924
            for(k in 0..1) {
                val h=y-5*k
                val size=if(k==0) 24f else 5f
                val paint=if(k==0) color else 0x80ffffff
                rope(66f,h,1174f,h,size,paint)
                rope(66f,h,-340f,h+305,size,paint)
                rope(1174f,h,1580f,h+305,size,paint)
            }
        }
        for(x in listOf(67f,1173f)) {
            box(x-19,214f,x+19,689f,0xff766e61)
            box(x-30,262f,x+30,655f,0xffb5b2ad)
            box(x-23,262f,x+6,655f,0xffebe8dc)
            for(j in 0..3) box(x-31,299f+j*109,x+31,310f+j*109,0xff444453)
        }
        box(-340f,0f,1580f,1080f,0x42061027)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String,Int>) {
        val p=Paint(1)
        p.isFilterBitmap=true
        val l=c.clipBounds.left.toFloat()
        val r=c.clipBounds.right.toFloat()
        fun box(x:Float,y:Float,w:Float,h:Float,color:Long) {
            p.color=color.toInt()
            c.drawRect(x,y,x+w,y+h,p)
        }
        box(l,0f,r-l,1080f,0xff080910)
        for(i in 0..1) {
            val key=if(i==0) "thunder" else "samchay"
            val tint=if(i==0) 0xffc61915 else 0xff153ec4
            val y=226f+i*428
            for(j in 0..2) {
                box(l,y+38+j*140,r-l,24f,tint)
                box(l,y+41+j*140,r-l,4f,0x66ffffff)
            }
            box(211f,y,991f,378f,0xff11131c)
            box(38f,y,345f,346f,tint)
            box(50f,y+12,321f,322f,0xff080910)
            c.drawBitmap(art.getValue(key),null,RectF(99f,y+13,322f,y+333),p)
            for(j in 0..1) {
                val top=y+105+78*j
                val n=values.getValue(key+if(j==0) "HP" else "Energy")
                box(418f,top,750f,62f,0xff828292)
                box(422f,top+4,742f,54f,0xff04040c)
                val width=742f*n/100
                box(422f,top+4,width,54f,if(j==0) 0xffea4018 else 0xff204bf5)
                box(422f,top+4,width,10f,0x44ffffff)
            }
            val count=values.getValue(key+"Letters")
            // The first red letter is the last transition captured for this bout.
            if(count>7) continue
            for(j in 0..5) {
                val x=427f+124*j
                p.alpha=if(j<count) 255 else 80
                c.drawBitmap(padded(art.getValue(if(j==0 && count==7) "r" else "RUMBLE"[j].toString())),null,RectF(x-7,y+244,x+119,y+370),p)
            }
        }
    }
}
