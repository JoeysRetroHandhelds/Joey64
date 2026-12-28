package com.joeysretro.joey64.companion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF

internal object NitroRing {
    private fun ropes(c: Canvas, p: Paint, y: Float) {
        val left = c.clipBounds.left.toFloat()
        val right = c.clipBounds.right.toFloat()
        fun band(top: Float, h: Float, color: Long) {
            p.color = color.toInt()
            c.drawRect(left,top,right,top+h,p)
        }
        band(0f,1080f,0xff080808)
        for (j in 0..2) {
            val top = y + j*63
            band(top,23f,0xff292c3d)
            band(top+3,11f,0xff65667a)
            band(top+4,3f,0xffa5a6ac)
        }
        p.alpha = 255
    }

    fun title(c: Canvas, art: Map<String, Bitmap>, mark: Bitmap) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        ropes(c,p,813f)
        val h = 562f*mark.height/mark.width
        c.drawBitmap(mark,null,RectF(58f,421-h,1182f,421+h),p)
    }

    fun draw(c: Canvas, art: Map<String, Bitmap>, values: Map<String, Int>) {
        val p = Paint(Paint.FILTER_BITMAP_FLAG)
        ropes(c,p,568f)
        val clock = values.getValue("minutes").toString().padStart(2,'0') + ":" +
            values.getValue("seconds").toString().padStart(2,'0')
        // Visible bounds differ substantially between 1 and 0 in the 16px clock.
        val starts = intArrayOf(0,4,1,1,1,1,1,1,1,1,5)
        val widths = intArrayOf(15,8,14,13,13,14,14,13,13,14,6)
        val keys = clock.map { if (it==':') 10 else it-'0' }
        var left = 620f - (keys.sumOf { widths[it] }*11 + 4*26)/2f
        for (i in clock.indices) {
            val x = left - starts[keys[i]]*11
            c.drawBitmap(art.getValue(clock[i].toString()),null,RectF(x,36f,x+176,212f),p)
            left += widths[keys[i]]*11 + 26
        }
        c.drawBitmap(art.getValue("ref"),null,RectF(482f,490f,758f,766f),p)
        for (side in 0..1) {
            val y = 269f+521*side
            val plate = if (side==0) "player" else "cpu"
            // Keep the player and CPU badges intact, extending the top rail below the meter.
            val sprite = art.getValue(plate)
            val split = if (side==0) 23 else 72
            val l = if (side==0) split else 0
            val r = if (side==0) 96 else split
            val badge = if (side==0) 0 else split
            val edge = if (side==0) split else 96
            fun part(a: Int,b: Int,top: Int,bottom: Int) {
                c.drawBitmap(sprite,Rect(a,top,b,bottom),RectF(44f+12*a,y+12*top,44f+12*b,y+12*bottom),p)
            }
            part(badge,edge,0,16)
            part(l,r,0,8)
            c.save()
            c.scale(1f,-1f,620f,y+96)
            part(l,r,0,8)
            c.restore()
            val spirit = values.getValue(plate+"Spirit")
            val width = 720f*spirit/100
            val x = if (side==0) 380f else 860f-width
            p.color = when {
                spirit >= 80 -> 0xffff4122.toInt()
                spirit >= 60 -> 0xffffd943.toInt()
                spirit >= 40 -> 0xffaee743.toInt()
                spirit >= 20 -> 0xff25e3c8.toInt()
                else -> 0xff4199fa.toInt()
            }
            c.drawRect(x,y+72,x+width,y+120,p)
            p.color = 0xfffeffdf.toInt()
            c.drawRect(x,y+72,x+width,y+78,p)
        }
    }
}
