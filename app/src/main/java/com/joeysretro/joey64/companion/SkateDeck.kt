package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

internal object SkateDeck {
    private fun floor(c: Canvas,p: Paint) {
        val l=c.clipBounds.left.toFloat()
        val r=c.clipBounds.right.toFloat()
        for (i in 0..11) {
            p.color = 0xff5e3324.toInt()
            c.drawRect(l,90f*i,r,90f*i+90,p)
            p.color = if (i%2==0) 0xffab6233.toInt() else 0xff934c29.toInt()
            c.drawRect(l,90f*i,r,90f*i+86,p)
            for (j in -4..6) {
                val x=30f+354*j+((i*171)%354)
                p.color = 0xff673921.toInt()
                c.drawRect(x,90f*i,x+3,90f*i+88,p)
                for (y in listOf(14f,70f)) c.drawCircle(x+14,90*i+y,4f,p)
            }
        }
    }

    private fun deck(c: Canvas,p: Paint,y: Float,w: Float,h: Float) {
        fun shell(d: Float, shift: Float, ink: Long) {
            p.color = ink.toInt()
            c.drawRoundRect(620-w+d,y-h+d+shift,620+w-d,y+h-d+shift,h,h,p)
        }
        shell(0f,8f,0xff3a2017)
        shell(0f,0f,0xffe8b26a)
        shell(6f,0f,0xff231f1d)
        shell(11f,0f,0xff000000)
        for (side in listOf(-1,1)) for (dx in listOf(0f,26f)) for (dy in listOf(-.23f,.23f)) {
            val x = 620+side*(w-45-dx)
            p.color = 0xff777677.toInt()
            c.drawCircle(x,y+h*dy,7f,p)
            p.color = 0xff29272c.toInt()
            c.drawCircle(x,y+h*dy,3f,p)
        }
    }

    fun title(c: Canvas,art: Map<String,Bitmap>,mark: Bitmap) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        floor(c,p)
        val w=minOf(866f,598f-c.clipBounds.left*.8f)
        for (x in listOf(620-w+146,620+w-146)) for (y in listOf(330f,750f)) {
            p.color=0xff381b11.toInt()
            c.drawRoundRect(x-63,y-49,x+63,y+56,22f,22f,p)
            p.color=0xffeee1be.toInt()
            c.drawRoundRect(x-60,y-50,x+60,y+46,22f,22f,p)
        }
        deck(c,p,540f,w,205f)
        val half=minOf(w-87f,720f)
        val h=half*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(620-half,540-h,620+half,540+h),p)
    }

    fun draw(c: Canvas,art: Map<String,Bitmap>,values: Map<String,Int>) {
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        floor(c,p)
        deck(c,p,214f,597f,194f)
        for (i in 0..3) {
            val y=500f+160*i
            deck(c,p,y,597f,72f)
            if (i==3) continue
            val key=listOf("high","pro","sick")[i]
            p.color=0xff494440.toInt()
            c.drawRect(146f,y+22,1094f,y+39,p)
            p.color=0xfff4893f.toInt()
            c.drawRect(146f,y+22,146+948f*values.getValue(key+"meter")/values.getValue(key),y+39,p)
        }
    }
}
