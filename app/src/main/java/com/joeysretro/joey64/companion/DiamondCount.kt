package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF

internal object DiamondCount {
    private fun surround(c:Canvas) {
        c.drawColor(0xff101c33.toInt())
        val p=Paint()
        p.color=0xff203350.toInt()
        for (x in -340..1580 step 32) c.drawRect(x.toFloat(),0f,x+3f,1080f,p)
        for (y in listOf(38f,1020f)) {
            p.color=0xffbf152c.toInt()
            c.drawRect(-340f,y,1580f,y+22,p)
            p.color=0xffe8ddbc.toInt()
            c.drawRect(-340f,y+9,1580f,y+13,p)
        }
    }

    fun title(c:Canvas,mark:Bitmap) {
        surround(c)
        val p=Paint(Paint.FILTER_BITMAP_FLAG)
        p.color=0xffecdfc2.toInt()
        c.drawRect(28f,94f,1212f,986f,p)
        c.drawBitmap(mark,null,RectF(36f,102f,1204f,978f),p)
        // Continue the adjacent sky across the Start prompt in the upper left.
        c.drawBitmap(mark,Rect(58,0,112,69),RectF(36f,102f,260f,240f),p)
    }

    fun draw(c:Canvas,art:Map<String,Bitmap>,values:Map<String,Int>) {
        surround(c)
        val p=Paint(Paint.ANTI_ALIAS_FLAG)
        val ink=Paint(Paint.FILTER_BITMAP_FLAG)
        fun glyph(ch:Char)=art.getValue("@padded/"+ch)
        fun stamp(row:PageStrip,b:Bitmap,x:Float,y:Float,s:Float,height:Float) {
            val w=b.width*s/2
            val h=height*b.height/(b.height-2)/2
            row.tile(b,x-w,y-h,w*2,h*2)
        }
        for ((i,name) in listOf("BALLS","STRIKES","OUTS").withIndex()) {
            val y=240f+300*i
            p.color=0xffded7bb.toInt()
            c.drawRoundRect(68f,y-134,1172f,y+134,16f,16f,p)
            p.color=0xff142c50.toInt()
            c.drawRoundRect(74f,y-128,1166f,y+128,12f,12f,p)
            p.color=0xff080f20.toInt()
            c.drawRoundRect(846f,y-114,1150f,y+114,8f,8f,p)
            p.color=0xffc82e40.toInt()
            c.drawRect(90f,y-110,106f,y+110,p)
            val scale=12f
            val label=PageStrip(c,ink)
            var x=0f
            ink.colorFilter=PorterDuffColorFilter(0xfff8f3e4.toInt(),PorterDuff.Mode.SRC_IN)
            for (ch in name) {
                val b=glyph(ch)
                stamp(label,b,x+(b.width-2)*scale/2,y,scale,120f)
                x+=(b.width-1)*scale
            }
            label.draw(476f)
            ink.colorFilter=PorterDuffColorFilter(0xffffcf46.toInt(),PorterDuff.Mode.SRC_IN)
            val digit=PageStrip(c,ink)
            stamp(digit,glyph(values.getValue(name.lowercase()).toChar()),0f,y,13f,182f)
            digit.draw(998f)
        }
    }
}
